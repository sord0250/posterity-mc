#!/usr/bin/env bash
# Installs the Posterity server monitor: a password-protected web page showing,
# live and for the last 7 days, the VM's CPU, memory, disk and network, how
# much of it Minecraft uses, the server's TPS and tick times, players online,
# lag spikes and why players disconnected. Run it on the VM after
# install-azure.sh, from a clone of this repo:
#
#   sudo posterity-mc/server/install-monitor.sh
#
# It asks for a password, then serves https://<address>:8102/ (address from
# install-azure.sh). The certificate is self-signed, so the browser warns once:
# choose Advanced > Continue. When it asks you to sign in, type anything as
# the username and your password.
#
# Open TCP port 8102 in the VM's network security group, ideally only for your
# own IP address. Or skip that and use --local-only plus an SSH tunnel:
#
#   sudo posterity-mc/server/install-monitor.sh --local-only
#   ssh -L 8102:localhost:8102 azureuser@<address>     (then open http://localhost:8102/)
#
# Options: --port N (default 8102)  --local-only  --reset-password  --uninstall
# Running it again updates the monitor and keeps the password and history.
set -euo pipefail

PORT=8102 LOCAL=0 RESET=0 UNINSTALL=0
while [ $# -gt 0 ]; do
  case "$1" in
    --port) PORT="$2"; shift 2 ;;
    --local-only) LOCAL=1; shift ;;
    --reset-password) RESET=1; shift ;;
    --uninstall) UNINSTALL=1; shift ;;
    -h|--help) sed -n '2,24p' "$0"; exit 0 ;;
    *) echo "Unknown option: $1 (see --help)" >&2; exit 2 ;;
  esac
done
die() { echo "error: $*" >&2; exit 1; }
[ "$(id -u)" = 0 ] || die "run it with sudo"

BASE=/opt/minecraft
DATA="$BASE/monitor"
APP="$DATA/app"
UNIT=/etc/systemd/system/posterity-monitor.service

if [ "$UNINSTALL" = 1 ]; then
  systemctl disable --now posterity-monitor 2>/dev/null || true
  rm -f "$UNIT"
  systemctl daemon-reload
  echo "Monitor removed. Its password and history are still in $DATA (delete that folder to remove them)."
  exit 0
fi

id minecraft >/dev/null 2>&1 || die "no minecraft user: run install-azure.sh first"
[ -f "$BASE/posterity.conf" ] || die "$BASE/posterity.conf is missing: run install-azure.sh first"
# shellcheck source=/dev/null
. "$BASE/posterity.conf"
HERE="$(cd "$(dirname "$0")" && pwd)"
[ -f "$HERE/monitor/monitor.py" ] || die "can't find monitor/monitor.py next to this script"

if ! command -v python3 >/dev/null || ! command -v openssl >/dev/null; then
  echo "==> Installing python3 and openssl"
  apt-get update -q && DEBIAN_FRONTEND=noninteractive apt-get install -y -q python3 openssl
fi

echo "==> Installing the monitor in $APP"
install -d -o minecraft -g minecraft -m 700 "$DATA"
install -d -o root -g root -m 755 "$APP"
install -m 644 "$HERE/monitor/monitor.py" "$HERE/monitor/dashboard.html" "$APP/"

mcrun() { runuser -u minecraft -- "$@"; }
if [ "$RESET" = 1 ] || [ ! -s "$DATA/password" ]; then
  echo "==> Choose the dashboard password (at least 8 characters)"
  mcrun python3 "$APP/monitor.py" --data-dir "$DATA" --set-password
fi

# A self-signed certificate for the server's address, remade if the address changes.
if [ "$LOCAL" = 0 ] && { [ ! -s "$DATA/cert.pem" ] || [ "$(cat "$DATA/cert.address" 2>/dev/null)" != "$ADDRESS" ]; }; then
  echo "==> Making a certificate for $ADDRESS"
  if [[ "$ADDRESS" =~ ^[0-9.]+$ ]]; then san="IP:$ADDRESS"; else san="DNS:$ADDRESS"; fi
  mcrun openssl req -x509 -newkey rsa:2048 -nodes -days 3650 -subj "/CN=$ADDRESS" \
    -addext "subjectAltName=$san" -keyout "$DATA/key.pem" -out "$DATA/cert.pem" 2>/dev/null
  echo "$ADDRESS" | mcrun tee "$DATA/cert.address" >/dev/null
fi

if [ "$LOCAL" = 1 ]; then
  ARGS="--bind 127.0.0.1 --no-tls --port $PORT"
  URL="http://localhost:$PORT/   (through: ssh -L $PORT:localhost:$PORT <you>@$ADDRESS)"
else
  ARGS="--port $PORT"
  URL="https://$ADDRESS:$PORT/"
fi

echo "==> Installing posterity-monitor.service"
cat > "$UNIT" <<EOF
[Unit]
Description=Posterity server monitor (web dashboard)
After=network-online.target
Wants=network-online.target

[Service]
User=minecraft
ExecStart=/usr/bin/python3 $APP/monitor.py --base-dir $BASE --data-dir $DATA --server-dir $BASE/server $ARGS
Restart=always
RestartSec=5
# It only reads /proc and the server log, and types "tps"/"mspt" into the
# server's tmux console; it never needs more than that.
NoNewPrivileges=yes
ProtectSystem=full
ProtectHome=yes
Nice=10

[Install]
WantedBy=multi-user.target
EOF
systemctl daemon-reload
systemctl enable posterity-monitor >/dev/null 2>&1
systemctl restart posterity-monitor
sleep 2
systemctl is-active --quiet posterity-monitor || { journalctl -u posterity-monitor -n 20 --no-pager; die "the monitor didn't start"; }

cat <<EOF

The monitor is running and starts by itself after a reboot.

  Open:            $URL
  Sign in:         any username, your password
  New password:    sudo $HERE/install-monitor.sh --reset-password
  Its log:         journalctl -u posterity-monitor

EOF
if [ "$LOCAL" = 0 ]; then
  cat <<EOF
Open TCP port $PORT in the VM's network security group (Azure portal > VM >
Networking > Add inbound port rule). Set "Source" to your own IP address if you
can; ten wrong passwords lock an address out for 15 minutes either way.

Your browser will warn that the certificate isn't trusted (it's self-signed):
choose Advanced > Continue. The connection is still encrypted.
EOF
fi
