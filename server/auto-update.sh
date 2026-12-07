#!/usr/bin/env bash
# Keeps the server on the newest commit of the branch it follows (main by
# default). install-azure.sh installs it as /opt/minecraft/auto-update.sh and
# runs it every 5 minutes (minecraft-update.timer), and once shortly after boot.
#
# When plugins/ or server/ changed on GitHub:
#   1. the plugins are built first, while the server keeps running. A commit
#      that doesn't build is skipped (and logged) until a newer one arrives;
#   2. if players are online it says so in chat once and waits: the update goes
#      in at the first check after everyone has logged off;
#   3. the server is stopped (the world is saved), the new jars and any new
#      Paper/plugin versions from versions.env go in, and it starts again.
# Changes anywhere else (READMEs...) are pulled without a restart.
#
# Plugin config files on the server are never overwritten, so a changed
# default in a plugin's config.yml only reaches new installs: edit
# /opt/minecraft/server/plugins/<plugin>/config.yml for the live server.
#
#   sudo /opt/minecraft/auto-update.sh          check now (what the timer does)
#   sudo /opt/minecraft/auto-update.sh --now    don't wait for players: warn them, restart in 60 s
#   journalctl -u minecraft-update               what it did
set -euo pipefail

BASE="${POSTERITY_BASE:-/opt/minecraft}"   # override only for testing
CONF="$BASE/posterity.conf"     # ADDRESS, HEAP, BRANCH (written by install-azure.sh)
REPO="$BASE/repo"
SERVER="$BASE/server"
STATE="$BASE/.update-state"     # failed=<commit> / announced=<commit>
NOW=0
[ "${1:-}" = "--now" ] && NOW=1

[ "$(id -u)" = 0 ] || { echo "run it with sudo" >&2; exit 1; }
# shellcheck source=/dev/null
. "$CONF"
BRANCH="${BRANCH:-main}"

mc() { runuser -u minecraft -- env HOME="$BASE" "$@"; }
git_() { mc git -C "$REPO" "$@"; }
state_get() { sed -n "s/^$1=//p" "$STATE" 2>/dev/null | tail -1; }
state_set() { { grep -v "^$1=" "$STATE" 2>/dev/null || true; echo "$1=$2"; } > "$STATE.tmp"; mv "$STATE.tmp" "$STATE"; }
running() { mc tmux has-session -t minecraft 2>/dev/null; }
console() { mc tmux send-keys -t minecraft "$1" Enter; }

# Players online, from the server's own "list" command (0 if it isn't running;
# 99 if the answer can't be read, so nobody is ever restarted on by mistake).
players_online() {
  running || { echo 0; return; }
  local log="$SERVER/logs/latest.log" before n i
  before=$(wc -l < "$log")
  console "list"
  for i in 1 2 3 4 5 6 7 8 9 10; do   # the answer can take a few seconds to reach the log
    sleep 1
    n=$(tail -n +"$((before + 1))" "$log" | sed -n 's/.*There are \([0-9][0-9]*\) of a max.*/\1/p' | tail -1)
    [ -n "$n" ] && { echo "$n"; return; }
  done
  echo 99
}

# The monitor (install-monitor.sh) runs from a copy in $BASE/monitor/app. Keep
# that copy current and restart only the monitor, never Minecraft, for it.
update_monitor() {
  local app="$BASE/monitor/app" f changed=0
  [ -d "$app" ] || return 0
  for f in monitor.py dashboard.html; do
    if ! cmp -s "$REPO/server/monitor/$f" "$app/$f"; then
      install -m 644 "$REPO/server/monitor/$f" "$app/$f" && changed=1
    fi
  done
  [ "$changed" = 1 ] && systemctl try-restart posterity-monitor && echo "Updated the monitor."
  return 0
}

# The nightly backup script runs from $BASE/backup.sh. Keep it in step with
# the repo on every run; it needs no restart.
if [ -f "$REPO/server/backup.sh" ] && ! cmp -s "$REPO/server/backup.sh" "$BASE/backup.sh"; then
  install -m 755 -o minecraft -g minecraft "$REPO/server/backup.sh" "$BASE/backup.sh" && echo "Updated the backup script."
fi

git_ fetch -q origin "$BRANCH"
HERE=$(git_ rev-parse HEAD)
THERE=$(git_ rev-parse "origin/$BRANCH")
[ "$HERE" = "$THERE" ] && exit 0
SHORT=${THERE:0:7}

if git_ diff --quiet "$HERE" "$THERE" -- plugins server ':(exclude)server/monitor' ':(exclude)server/install-monitor.sh' ':(exclude)server/*.md' ':(exclude)server/backup.sh'; then
  git_ merge -q --ff-only "origin/$BRANCH"
  echo "Pulled $SHORT (no plugin or server changes, no restart)."
  update_monitor
  exit 0
fi

if [ "$(state_get failed)" = "$THERE" ]; then
  exit 0   # already tried this commit and it didn't build; wait for the next push
fi

if [ "$NOW" = 0 ]; then
  n=$(players_online)
  if [ "$n" -gt 0 ]; then
    if [ "$(state_get announced)" != "$THERE" ]; then
      console "say A server update is ready. It goes in (a short restart) once everyone has logged off."
      state_set announced "$THERE"
      echo "Update $SHORT waiting: $n player(s) online."
    fi
    exit 0
  fi
fi

echo "Updating $HERE -> $THERE"
git_ merge -q --ff-only "origin/$BRANCH"
if ! mc bash -c "cd '$REPO/plugins/posterity-npcs/source' && mvn -q -B package && cd '$REPO/plugins/posterity-kingdoms/source' && mvn -q -B package"; then
  echo "Commit $SHORT doesn't build; the server keeps running the previous version." >&2
  git_ reset -q --hard "$HERE"
  state_set failed "$THERE"
  exit 1
fi

if [ "$NOW" = 1 ] && running; then
  console "say The server restarts in 60 seconds for an update."
  sleep 50
  console "say Restarting in 10 seconds."
  sleep 10
fi

systemctl stop minecraft
if ! mc "$REPO/server/build-server.sh" --mode production --dir "$SERVER" --address "$ADDRESS" --heap "$HEAP" --skip-build; then
  echo "build-server.sh failed; starting the server with what's there." >&2
fi
systemctl start minecraft
update_monitor

# Pick up a newer copy of this script for next time (rename, so this run isn't disturbed).
cp "$REPO/server/auto-update.sh" "$BASE/auto-update.sh.new" && chmod 755 "$BASE/auto-update.sh.new" && mv "$BASE/auto-update.sh.new" "$BASE/auto-update.sh"
echo "Updated to $SHORT and restarted."
