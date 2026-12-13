#!/usr/bin/env bash
# Puts an existing world (a .zip of a singleplayer save, or of another server's
# world folder) in place of the server's world.
#
#   sudo /opt/minecraft/repo/server/import-world.sh ~/my-world.zip
#
# It stops the server, moves the current world to
# /opt/minecraft/backups/world-before-import-<date> (nothing is deleted), unpacks
# the zip, finds the folder with level.dat in it (however deep it is in the zip,
# spaces in the name are fine) and puts it in as the server's world, then
# starts the server again.
#
# The world has to be from Minecraft 26.3 or older: a server can upgrade a world,
# never downgrade one.
set -euo pipefail

BASE="${POSTERITY_BASE:-/opt/minecraft}"   # override only for testing
SERVER="$BASE/server"
ZIP="${1:-}"

die() { echo "error: $*" >&2; exit 1; }
[ "$(id -u)" = 0 ] || die "run it with sudo"
[ -n "$ZIP" ] && [ -f "$ZIP" ] || die "usage: sudo $0 <world.zip>"
command -v unzip >/dev/null || die "unzip is not installed (sudo apt-get install -y unzip)"
[ -d "$SERVER" ] || die "no server at $SERVER: run install-azure.sh first"

TMP="$(mktemp -d)"
trap 'rm -rf "$TMP"' EXIT
echo "==> Unpacking $ZIP"
# Exit code 1 is only a warning, e.g. for a zip made by Windows PowerShell's
# Compress-Archive, which writes "\" in paths: unzip warns, then unpacks it right.
rc=0; unzip -q "$ZIP" -d "$TMP" || rc=$?
[ "$rc" -le 1 ] || die "couldn't unpack $ZIP (unzip exit code $rc)"

# The world is the folder holding level.dat (the shallowest one, if there are several).
LEVEL="$(find "$TMP" -maxdepth 4 -name level.dat -type f -printf '%d %p\n' | sort -n | head -1 | cut -d' ' -f2-)"
[ -n "$LEVEL" ] || die "no level.dat in the zip: zip the world folder itself (the one with level.dat in it)"
NEW="$(dirname "$LEVEL")"
if [ "$NEW" = "$TMP" ]; then
  # The zip holds the world's files directly: give them a folder of their own.
  mkdir "$TMP/.world"
  find "$TMP" -mindepth 1 -maxdepth 1 ! -name .world -exec mv {} "$TMP/.world/" \;
  NEW="$TMP/.world"
  echo "    found the world (at the top of the zip)"
else
  echo "    found the world: ${NEW#"$TMP"/}"
fi
# An older Bukkit/Spigot/Paper server keeps the Nether and End next to the
# world. Only ever looked for inside the zip.
NETHER="" END=""
PARENT="$(dirname "$NEW")"
case "$PARENT" in "$TMP"|"$TMP"/*)
  for d in "$NEW"_nether "$PARENT/world_nether"; do [ -d "$d" ] && [ "$d" != "$NEW" ] && NETHER="$d" && break; done
  for d in "$NEW"_the_end "$PARENT/world_the_end"; do [ -d "$d" ] && [ "$d" != "$NEW" ] && END="$d" && break; done
esac
rm -f "$NEW/session.lock"

# Where the current world goes: a new folder every time, made before anything is stopped.
mkdir -p "$BASE/backups"
KEEP="$(mktemp -d "$BASE/backups/world-before-import-$(date +%Y-%m-%d_%H%M%S)-XXXX")"
chmod 755 "$KEEP"   # mktemp makes it private to root; the nightly backup (as minecraft) lists this folder

WAS_RUNNING=0
if systemctl is-active --quiet minecraft; then
  WAS_RUNNING=1
  echo "==> Stopping the server (it saves first)"
  systemctl stop minecraft
fi

moved=0
for w in world world_nether world_the_end; do
  if [ -e "$SERVER/$w" ]; then mv "$SERVER/$w" "$KEEP/"; moved=1; fi
done
[ "$moved" = 1 ] && echo "==> The old world is kept in $KEEP" || rmdir "$KEEP"

echo "==> Putting the new world in place"
mv "$NEW" "$SERVER/world"
[ -n "$NETHER" ] && mv "$NETHER" "$SERVER/world_nether" && echo "    (and its Nether)"
[ -n "$END" ] && mv "$END" "$SERVER/world_the_end" && echo "    (and its End)"
chown -R minecraft:minecraft "$SERVER/world"*

# The Guide (welcome NPC) remembers where it stood in the old world. Forget
# that, so it appears at the new world's spawn (its skin is kept). Move it
# later by standing somewhere and typing /employees greeter here.
GUIDE="$SERVER/plugins/ArcEmployees/greeter.yml"
if [ -f "$GUIDE" ]; then sed -i '/^world:/d' "$GUIDE"; echo "    (the Guide moves to the new world's spawn)"; fi

if [ "$WAS_RUNNING" = 1 ]; then
  echo "==> Starting the server"
  systemctl start minecraft
fi
echo
echo "Done. Watch it load:  sudo tail -f $SERVER/logs/latest.log"
echo "If it won't load, put the old world back from $KEEP."
