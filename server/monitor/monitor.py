#!/usr/bin/env python3
"""Posterity server monitor: a small password-protected web dashboard.

Shows, live and over the last 7 days, how the VM and the Minecraft server are
doing: CPU (including Azure "steal"), memory, disk, network, the server's TPS
and tick times, players online, lag warnings and why players disconnected.

Standard library only (Python 3.10+). install-monitor.sh sets it up as the
posterity-monitor systemd service, running as the minecraft user, on
https://<address>:8102/ with a self-signed certificate.

    monitor.py --data-dir /opt/minecraft/monitor --server-dir /opt/minecraft/server
    monitor.py --set-password                     (asks for a new password)

Where the numbers come from:
  - VM:        /proc/stat, /proc/meminfo, /proc/net/dev, statvfs, /proc/uptime
  - Minecraft: the java process running in --server-dir (/proc/<pid>/...),
               a server-list ping to localhost:25565 (online, players), and the
               server's own "tps" and "mspt" console commands, typed into its
               tmux session once a minute (every 10 s while the page is open)
  - Events:    logs/latest.log ("Can't keep up!", joins, disconnects, warnings)
"""
import argparse
import base64
import getpass
import hashlib
import hmac
import json
import os
import re
import signal
import socket
import ssl
import struct
import subprocess
import sys
import threading
import time
from collections import deque
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from urllib.parse import parse_qs, urlparse

HERE = os.path.dirname(os.path.abspath(__file__))
SAMPLE_SECONDS = 2
FINE_KEEP = 3600 // SAMPLE_SECONDS        # 1 hour of 2-second samples
MINUTE_KEEP = 7 * 24 * 60                 # 7 days of 1-minute samples
EVENT_KEEP = 3000
MAX_POINTS = 720                          # most points sent per chart
CLK_TCK = os.sysconf("SC_CLK_TCK")
NCPU = os.cpu_count() or 1


# --------------------------------------------------------------------------- #
# Password (PBKDF2-SHA256, stored as iterations$salt$hash)
# --------------------------------------------------------------------------- #
def hash_password(pw, iterations=300_000):
    salt = os.urandom(16)
    digest = hashlib.pbkdf2_hmac("sha256", pw.encode(), salt, iterations)
    return f"{iterations}${salt.hex()}${digest.hex()}"


def check_password(pw, stored):
    try:
        it, salt, digest = stored.strip().split("$")
        got = hashlib.pbkdf2_hmac("sha256", pw.encode(), bytes.fromhex(salt), int(it))
        return hmac.compare_digest(got.hex(), digest)
    except ValueError:
        return False


# --------------------------------------------------------------------------- #
# Reading /proc
# --------------------------------------------------------------------------- #
def read(path):
    with open(path) as f:
        return f.read()


def cpu_times():
    # user nice system idle iowait irq softirq steal
    parts = read("/proc/stat").splitlines()[0].split()[1:9]
    return [int(x) for x in parts]


def meminfo():
    out = {}
    for line in read("/proc/meminfo").splitlines():
        k, v = line.split(":", 1)
        out[k] = int(v.split()[0]) * 1024
    return out


def net_bytes():
    rx = tx = 0
    for line in read("/proc/net/dev").splitlines()[2:]:
        name, data = line.split(":", 1)
        if name.strip() == "lo":
            continue
        f = data.split()
        rx += int(f[0])
        tx += int(f[8])
    return rx, tx


def find_java(server_dir):
    """PID of the java process whose working directory is server_dir."""
    want = os.path.realpath(server_dir)
    fallback = None
    for pid in os.listdir("/proc"):
        if not pid.isdigit():
            continue
        try:
            if read(f"/proc/{pid}/comm").strip() != "java":
                continue
            if os.path.realpath(f"/proc/{pid}/cwd") == want:
                return int(pid)
            fallback = fallback or int(pid)
        except OSError:
            continue
    return fallback


def proc_stats(pid):
    stat = read(f"/proc/{pid}/stat")
    f = stat[stat.rindex(")") + 2:].split()
    ticks = int(f[11]) + int(f[12])            # utime + stime
    start = int(f[19]) / CLK_TCK               # seconds after boot
    rss = threads = 0
    for line in read(f"/proc/{pid}/status").splitlines():
        if line.startswith("VmRSS:"):
            rss = int(line.split()[1]) * 1024
        elif line.startswith("Threads:"):
            threads = int(line.split()[1])
    return ticks, start, rss, threads


def boot_uptime():
    return float(read("/proc/uptime").split()[0])


# --------------------------------------------------------------------------- #
# Server list ping (what the multiplayer screen does): online? players?
# --------------------------------------------------------------------------- #
def _varint(n):
    out = b""
    n &= 0xFFFFFFFF
    while True:
        b = n & 0x7F
        n >>= 7
        out += bytes([b | (0x80 if n else 0)])
        if not n:
            return out


def _read_varint(sock):
    n = shift = 0
    while True:
        b = sock.recv(1)
        if not b:
            raise OSError("closed")
        n |= (b[0] & 0x7F) << shift
        if not b[0] & 0x80:
            return n
        shift += 7
        if shift > 35:
            raise OSError("bad varint")


def server_ping(host, port, timeout=3.0):
    t0 = time.monotonic()
    with socket.create_connection((host, port), timeout=timeout) as s:
        s.settimeout(timeout)
        hs = _varint(0) + _varint(-1 & 0xFFFFFFFF) + _varint(len(host)) + host.encode() \
            + struct.pack(">H", port) + _varint(1)
        s.sendall(_varint(len(hs)) + hs + b"\x01\x00")
        _read_varint(s)                 # packet length
        _read_varint(s)                 # packet id
        n = _read_varint(s)
        data = b""
        while len(data) < n:
            chunk = s.recv(n - len(data))
            if not chunk:
                raise OSError("closed")
            data += chunk
    status = json.loads(data.decode("utf-8", "replace"))
    players = status.get("players", {})
    return {
        "online": players.get("online", 0),
        "max": players.get("max", 0),
        "names": sorted(p.get("name", "?") for p in players.get("sample", []) or []),
        "version": (status.get("version") or {}).get("name", ""),
        "ms": round((time.monotonic() - t0) * 1000, 1),
    }


# --------------------------------------------------------------------------- #
# The monitor
# --------------------------------------------------------------------------- #
LOG_TIME = re.compile(r"^\[(\d\d:\d\d:\d\d)(?: (\w+))?\]:?\s*(.*)$")
RE_TPS = re.compile(r"TPS from last 1m, 5m, 15m: \*?([\d.]+), \*?([\d.]+), \*?([\d.]+)")
RE_MSPT = re.compile(r"([\d.]+)/([\d.]+)/([\d.]+),\s*([\d.]+)/([\d.]+)/([\d.]+),\s*([\d.]+)/([\d.]+)/([\d.]+)")
RE_LAG = re.compile(r"Can't keep up!.*?Running (\d+)ms or (\d+) ticks behind")
RE_JOIN = re.compile(r"^(\w{1,16}) joined the game")
RE_LEFT = re.compile(r"^(\w{1,16}) left the game")
RE_LOST = re.compile(r"^(\w{1,16}) lost connection: (.*)")
RE_DONE = re.compile(r"^Done \(([\d.]+)s\)! For help")
RE_STOP = re.compile(r"^Stopping (the )?server")
NOISE = ("TPS from last", "Server tick times", "issued server command")


class Monitor:
    def __init__(self, args):
        self.args = args
        self.lock = threading.Lock()
        self.fine = deque(maxlen=FINE_KEEP)
        self.minutes = deque(maxlen=MINUTE_KEEP)
        self.events = deque(maxlen=EVENT_KEEP)
        self.current = {}
        self.tps = None          # (1m, 5m, 15m), time
        self.mspt = None         # {avg, max} over the last minute, time
        self.ping = None
        self.last_view = 0.0
        self.last_console = 0.0
        self.mspt_next = False
        self.history_file = os.path.join(args.data_dir, "history.json")
        self.log_path = os.path.join(args.server_dir, "logs", "latest.log")
        self.log_pos = None
        self.log_ino = None
        self.heap = self._heap_setting()
        self._load()

    # ---- persistence -------------------------------------------------------
    def _load(self):
        try:
            with open(self.history_file) as f:
                data = json.load(f)
            cutoff = time.time() - MINUTE_KEEP * 60
            self.minutes.extend(m for m in data.get("minutes", []) if m["t"] >= cutoff)
            self.events.extend(e for e in data.get("events", []) if e["t"] >= cutoff)
        except (OSError, ValueError, KeyError):
            pass

    def save(self):
        with self.lock:
            data = {"minutes": list(self.minutes), "events": list(self.events)}
        tmp = self.history_file + ".tmp"
        with open(tmp, "w") as f:
            json.dump(data, f, separators=(",", ":"))
        os.replace(tmp, self.history_file)

    def _heap_setting(self):
        try:
            m = re.search(r'HEAP="?([0-9]+[KMG]?)', read(os.path.join(self.args.base_dir, "posterity.conf")))
            if m:
                v = m.group(1)
                mult = {"K": 1 << 10, "M": 1 << 20, "G": 1 << 30}.get(v[-1], 1)
                return int(v.rstrip("KMG")) * mult
        except OSError:
            pass
        return None

    def event(self, kind, text, **extra):
        with self.lock:
            self.events.append({"t": round(time.time(), 1), "kind": kind, "text": text[:300], **extra})

    # ---- console commands (tps / mspt) -------------------------------------
    def console(self, cmd):
        subprocess.run(["tmux", "send-keys", "-t", self.args.tmux_session, cmd, "Enter"],
                       stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL, timeout=5, check=False)

    def maybe_ask_tps(self, now, running):
        if not running or self.args.no_console:
            return
        viewing = now - self.last_view < 120
        every = 10 if viewing else 60
        if now - self.last_console >= every:
            self.last_console = now
            try:
                self.console("tps")
                self.console("mspt")
            except (OSError, subprocess.SubprocessError):
                pass

    # ---- log tailing --------------------------------------------------------
    def tail_log(self):
        try:
            st = os.stat(self.log_path)
        except OSError:
            return
        if self.log_pos is None:                      # first look: start at the end
            self.log_pos, self.log_ino = st.st_size, st.st_ino
            return
        if st.st_ino != self.log_ino or st.st_size < self.log_pos:
            self.log_pos, self.log_ino = 0, st.st_ino  # log rotated (new day / restart)
        if st.st_size == self.log_pos:
            return
        with open(self.log_path, "rb") as f:
            f.seek(self.log_pos)
            chunk = f.read(4 << 20)
        end = chunk.rfind(b"\n")
        if end < 0:
            return
        self.log_pos += end + 1
        for raw in chunk[:end].decode("utf-8", "replace").splitlines():
            self.parse_line(raw)

    def parse_line(self, raw):
        m = LOG_TIME.match(raw)
        level, msg = (m.group(2) or "INFO", m.group(3)) if m else ("INFO", raw.strip())
        if self.mspt_next:
            self.mspt_next = False
            mm = RE_MSPT.search(msg)
            if mm:
                self.mspt = ({"avg": float(mm.group(7)), "max": float(mm.group(9))}, time.time())
                return
        if "Server tick times" in msg:
            self.mspt_next = True
            return
        mm = RE_TPS.search(msg)
        if mm:
            self.tps = (tuple(float(x) for x in mm.groups()), time.time())
            return
        mm = RE_LAG.search(msg)
        if mm:
            self.event("lag", f"Server fell {int(mm.group(1)) / 1000:.1f} s ({mm.group(2)} ticks) behind",
                       ms=int(mm.group(1)))
            return
        for rx, kind in ((RE_JOIN, "join"), (RE_LEFT, "leave")):
            mm = rx.match(msg)
            if mm:
                self.event(kind, msg, player=mm.group(1))
                return
        mm = RE_LOST.match(msg)
        if mm:
            reason = mm.group(2).strip()
            if reason.lower() not in ("disconnected", "you logged in from another location"):
                self.event("disconnect", f"{mm.group(1)} lost connection: {reason}", player=mm.group(1))
            return
        mm = RE_DONE.match(msg)
        if mm:
            self.event("start", f"Server started (took {mm.group(1)} s)")
            return
        if RE_STOP.match(msg):
            self.event("stop", "Server stopping")
            return
        if level in ("WARN", "ERROR") and not any(n in msg for n in NOISE) and "Can't keep up" not in msg:
            self.event("warn" if level == "WARN" else "error", msg)

    # ---- sampling -----------------------------------------------------------
    def run(self):
        prev_cpu = cpu_times()
        prev_net = net_bytes()
        prev_proc = None           # (pid, ticks, time)
        prev_t = time.monotonic()
        last_minute = int(time.time() // 60)
        last_save = time.time()
        last_ping = 0.0
        was_online = None
        while True:
            time.sleep(SAMPLE_SECONDS)
            try:
                now_m = time.monotonic()
                now = time.time()
                dt = max(now_m - prev_t, 0.001)
                prev_t = now_m

                cpu = cpu_times()
                d = [b - a for a, b in zip(prev_cpu, cpu)]
                prev_cpu = cpu
                total = sum(d) or 1
                busy = total - d[3] - d[4]
                mem = meminfo()
                rx, tx = net_bytes()
                rx_rate, tx_rate = (rx - prev_net[0]) / dt, (tx - prev_net[1]) / dt
                prev_net = (rx, tx)
                disk = os.statvfs(self.args.server_dir)

                pid = find_java(self.args.server_dir)
                mc = None
                if pid:
                    try:
                        ticks, start, rss, threads = proc_stats(pid)
                        pct = None
                        if prev_proc and prev_proc[0] == pid:
                            pct = (ticks - prev_proc[1]) / CLK_TCK / dt * 100 / NCPU
                        prev_proc = (pid, ticks)
                        mc = {"pid": pid, "cpu": None if pct is None else round(max(pct, 0), 1),
                              "rss": rss, "threads": threads,
                              "uptime": round(boot_uptime() - start)}
                    except OSError:
                        prev_proc = None
                else:
                    prev_proc = None

                if now - last_ping >= 10 or self.ping is None:
                    last_ping = now
                    try:
                        self.ping = server_ping("127.0.0.1", self.args.mc_port)
                        self.ping["t"] = now
                    except (OSError, ValueError):
                        self.ping = {"online": None, "t": now, "error": True}
                online = bool(self.ping and not self.ping.get("error"))
                if was_online is not None and online != was_online:
                    self.event("up" if online else "down",
                               "Server is answering again" if online else "Server stopped answering pings")
                was_online = online

                self.tail_log()
                self.maybe_ask_tps(now, mc is not None)
                tps = self.tps[0] if self.tps and now - self.tps[1] < 180 and online else None
                mspt = self.mspt[0] if self.mspt and now - self.mspt[1] < 180 and online else None

                sample = {
                    "t": round(now, 1),
                    "cpu": round(busy / total * 100, 1),
                    "steal": round(d[7] / total * 100, 1),
                    "iowait": round(d[4] / total * 100, 1),
                    "mem": mem["MemTotal"] - mem["MemAvailable"],
                    "mc_cpu": mc["cpu"] if mc else None,
                    "mc_rss": mc["rss"] if mc else None,
                    "rx": round(rx_rate), "tx": round(tx_rate),
                    "tps": tps[0] if tps else None,
                    "mspt": mspt["avg"] if mspt else None,
                    "players": self.ping.get("online") if online else None,
                }
                current = {
                    **sample,
                    "mem_total": mem["MemTotal"],
                    "swap_used": mem.get("SwapTotal", 0) - mem.get("SwapFree", 0),
                    "swap_total": mem.get("SwapTotal", 0),
                    "disk_used": (disk.f_blocks - disk.f_bfree) * disk.f_frsize,
                    "disk_total": disk.f_blocks * disk.f_frsize,
                    "load": [float(x) for x in read("/proc/loadavg").split()[:3]],
                    "ncpu": NCPU,
                    "vm_uptime": round(boot_uptime()),
                    "mc": mc,
                    "heap": self.heap,
                    "online": online,
                    "server": self.ping,
                    "tps3": tps, "mspt_detail": mspt,
                    "hostname": socket.gethostname(),
                }
                with self.lock:
                    self.fine.append(sample)
                    self.current = current

                minute = int(now // 60)
                if minute != last_minute:
                    self.roll_minute(last_minute)
                    last_minute = minute
                if now - last_save >= 300:
                    last_save = now
                    self.save()
            except Exception as e:  # keep sampling whatever happens
                print(f"sample failed: {e!r}", file=sys.stderr, flush=True)

    def roll_minute(self, minute):
        lo, hi = minute * 60, minute * 60 + 60
        with self.lock:
            rows = [s for s in self.fine if lo <= s["t"] < hi]
        if not rows:
            return
        agg = {"t": lo + 30}
        for k in ("cpu", "steal", "iowait", "mem", "mc_cpu", "mc_rss", "rx", "tx", "tps", "mspt"):
            vals = [r[k] for r in rows if r.get(k) is not None]
            agg[k] = round(sum(vals) / len(vals), 1) if vals else None
            if k in ("cpu", "mc_cpu", "mspt", "steal"):
                agg[k + "_max"] = max(vals) if vals else None
        tps_vals = [r["tps"] for r in rows if r.get("tps") is not None]
        agg["tps_min"] = min(tps_vals) if tps_vals else None
        pl = [r["players"] for r in rows if r.get("players") is not None]
        agg["players"] = max(pl) if pl else None
        with self.lock:
            self.minutes.append(agg)

    # ---- API ----------------------------------------------------------------
    def data(self, seconds):
        now = time.time()
        since = now - seconds
        with self.lock:
            if seconds <= 3600:
                rows = [s for s in self.fine if s["t"] >= since]
            else:
                rows = [m for m in self.minutes if m["t"] >= since]
            current = dict(self.current)
            events = [e for e in self.events if e["t"] >= since]
            # Under an hour: the 2-second samples (the minutes haven't been rolled up yet).
            interval = SAMPLE_SECONDS if seconds <= 3600 else 60
            report_rows = [r for r in (self.fine if interval == SAMPLE_SECONDS else self.minutes) if r["t"] >= since]
        if len(rows) > MAX_POINTS:
            rows = downsample(rows, MAX_POINTS)
        keys = ("cpu", "steal", "mc_cpu", "mem", "mc_rss", "rx", "tx", "tps", "mspt", "players")
        series = {"t": [r["t"] for r in rows]}
        for k in keys:
            series[k] = [r.get(k) for r in rows]
        return {"now": now, "current": current, "series": series,
                "report": report(report_rows, events, seconds, interval),
                "events": events[-200:][::-1]}


def downsample(rows, n):
    step = len(rows) / n
    out = []
    for i in range(n):
        bucket = rows[int(i * step):int((i + 1) * step)] or [rows[min(int(i * step), len(rows) - 1)]]
        r = {"t": bucket[len(bucket) // 2]["t"]}
        for k in bucket[0]:
            if k == "t":
                continue
            vals = [b[k] for b in bucket if b.get(k) is not None]
            if not vals:
                r[k] = None
            elif k == "tps" or k.endswith("_min"):
                r[k] = min(vals)          # keep dips visible
            elif k in ("players",) or k.endswith("_max"):
                r[k] = max(vals)
            else:
                r[k] = sum(vals) / len(vals)
        out.append(r)
    return out


def report(rows, events, seconds, interval):
    def col(k):
        return [r[k] for r in rows if r.get(k) is not None]

    def stats(k, kmax=None):
        vals = col(k)
        peaks = col(kmax) if kmax else vals
        if not vals:
            return None
        return {"avg": round(sum(vals) / len(vals), 1), "max": round(max(peaks or vals), 1)}

    tps = col("tps_min") or col("tps")
    lags = [e for e in events if e["kind"] == "lag"]
    worst = max(lags, key=lambda e: e.get("ms", 0)) if lags else None
    return {
        "seconds": seconds,
        "cpu": stats("cpu", "cpu_max"),
        "mc_cpu": stats("mc_cpu", "mc_cpu_max"),
        "steal": stats("steal", "steal_max"),
        "mem_max": max(col("mem"), default=None),
        "mc_rss_max": max(col("mc_rss"), default=None),
        "tps_avg": round(sum(col("tps")) / len(col("tps")), 2) if col("tps") else None,
        "tps_min": min(tps) if tps else None,
        "low_tps_seconds": sum(interval for v in tps if v < 18) if tps else None,
        "mspt": stats("mspt", "mspt_max"),
        "players_peak": max(col("players"), default=None),
        "lag_count": len(lags),
        "lag_worst_ms": worst.get("ms") if worst else None,
        "lag_seconds": round(sum(e.get("ms", 0) for e in lags) / 1000, 1),
        "disconnects": sum(1 for e in events if e["kind"] == "disconnect"),
        "timeouts": sum(1 for e in events if e["kind"] == "disconnect" and "timed out" in e["text"].lower()),
        "restarts": sum(1 for e in events if e["kind"] == "start"),
        "warnings": sum(1 for e in events if e["kind"] in ("warn", "error")),
        "rx_total": round(sum(col("rx")) * interval),
        "tx_total": round(sum(col("tx")) * interval),
    }


# --------------------------------------------------------------------------- #
# HTTP
# --------------------------------------------------------------------------- #
class Handler(BaseHTTPRequestHandler):
    protocol_version = "HTTP/1.1"
    server_version = "PosterityMonitor"
    monitor = None
    password = ""
    failures = {}          # ip -> [count, first_failure_time]
    fail_lock = threading.Lock()

    timeout = 30

    def log_message(self, fmt, *args):
        pass

    def handle(self):
        try:
            super().handle()
        except (OSError, ssl.SSLError):
            pass   # browsers that reject the self-signed certificate, dropped connections

    def send(self, code, body, ctype="application/json", extra=None):
        if isinstance(body, str):
            body = body.encode()
        self.send_response(code)
        self.send_header("Content-Type", ctype)
        self.send_header("Content-Length", str(len(body)))
        self.send_header("Cache-Control", "no-store")
        self.send_header("X-Content-Type-Options", "nosniff")
        self.send_header("X-Frame-Options", "DENY")
        self.send_header("Referrer-Policy", "no-referrer")
        for k, v in (extra or {}).items():
            self.send_header(k, v)
        self.end_headers()
        self.wfile.write(body)

    def authorized(self):
        ip = self.client_address[0]
        with self.fail_lock:
            count, first = self.failures.get(ip, (0, 0))
            if count >= 10 and time.time() - first < 900:
                self.send(429, '{"error":"too many wrong passwords, try again in 15 minutes"}')
                return False
        header = self.headers.get("Authorization", "")
        if header.startswith("Basic "):
            try:
                _, _, pw = base64.b64decode(header[6:]).decode().partition(":")
            except (ValueError, UnicodeDecodeError):
                pw = None
            if pw is not None and check_password(pw, self.password):
                with self.fail_lock:
                    self.failures.pop(ip, None)
                return True
            with self.fail_lock:
                count, first = self.failures.get(ip, (0, time.time()))
                if time.time() - first >= 900:
                    count, first = 0, time.time()
                self.failures[ip] = (count + 1, first)
            time.sleep(1)
        self.send(401, '{"error":"password needed"}',
                  extra={"WWW-Authenticate": 'Basic realm="Posterity monitor (any username)", charset="UTF-8"'})
        return False

    def do_GET(self):
        if not self.authorized():
            return
        url = urlparse(self.path)
        if url.path in ("/", "/index.html"):
            with open(os.path.join(HERE, "dashboard.html"), "rb") as f:
                self.send(200, f.read(), "text/html; charset=utf-8",
                          {"Content-Security-Policy": "default-src 'self'; style-src 'self' 'unsafe-inline'; "
                                                      "script-src 'self' 'unsafe-inline'; img-src 'self' data:"})
        elif url.path == "/api/ping":
            self.send(200, "{}")
        elif url.path == "/api/data":
            q = parse_qs(url.query)
            try:
                seconds = max(60, min(int(q.get("range", ["3600"])[0]), MINUTE_KEEP * 60))
            except ValueError:
                seconds = 3600
            self.monitor.last_view = time.time()
            self.send(200, json.dumps(self.monitor.data(seconds), separators=(",", ":")))
        else:
            self.send(404, '{"error":"not found"}')


def main():
    p = argparse.ArgumentParser(description="Posterity server monitor")
    p.add_argument("--base-dir", default="/opt/minecraft")
    p.add_argument("--data-dir", default="/opt/minecraft/monitor")
    p.add_argument("--server-dir", default="/opt/minecraft/server")
    p.add_argument("--bind", default="0.0.0.0")
    p.add_argument("--port", type=int, default=8102)
    p.add_argument("--mc-port", type=int, default=25565)
    p.add_argument("--tmux-session", default="minecraft")
    p.add_argument("--no-tls", action="store_true", help="plain HTTP (only sensible with --bind 127.0.0.1)")
    p.add_argument("--no-console", action="store_true", help="never type tps/mspt into the server console")
    p.add_argument("--set-password", action="store_true", help="ask for a new password and exit")
    args = p.parse_args()

    pw_file = os.path.join(args.data_dir, "password")
    if args.set_password:
        pw = getpass.getpass("New dashboard password: ")
        if len(pw) < 8:
            sys.exit("Use at least 8 characters.")
        if getpass.getpass("Again: ") != pw:
            sys.exit("They don't match; nothing changed.")
        os.makedirs(args.data_dir, exist_ok=True)
        old = os.umask(0o077)
        with open(pw_file, "w") as f:
            f.write(hash_password(pw) + "\n")
        os.umask(old)
        print(f"Saved to {pw_file}. Restart the monitor to use it: sudo systemctl restart posterity-monitor")
        return

    try:
        Handler.password = read(pw_file).strip()
    except OSError:
        sys.exit(f"No password set. Run: {sys.argv[0]} --data-dir {args.data_dir} --set-password")

    signal.signal(signal.SIGTERM, lambda *_: sys.exit(0))   # so the history is saved on stop
    monitor = Monitor(args)
    Handler.monitor = monitor
    threading.Thread(target=monitor.run, daemon=True).start()

    httpd = ThreadingHTTPServer((args.bind, args.port), Handler)
    httpd.daemon_threads = True
    scheme = "http"
    if not args.no_tls:
        ctx = ssl.SSLContext(ssl.PROTOCOL_TLS_SERVER)
        ctx.minimum_version = ssl.TLSVersion.TLSv1_2
        ctx.load_cert_chain(os.path.join(args.data_dir, "cert.pem"), os.path.join(args.data_dir, "key.pem"))
        # The handshake happens in each request's own thread, so one slow client can't block the rest.
        httpd.socket = ctx.wrap_socket(httpd.socket, server_side=True, do_handshake_on_connect=False)
        scheme = "https"
    print(f"Posterity monitor on {scheme}://{args.bind}:{args.port}/", flush=True)
    try:
        httpd.serve_forever()
    finally:
        monitor.save()


if __name__ == "__main__":
    main()
