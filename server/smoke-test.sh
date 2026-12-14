#!/usr/bin/env bash
# Smoke test: builds both plugins, starts a real Paper server (the version in
# versions.env, with WorldEdit and the other plugins the real server has) on a throwaway flat world with nobody online,
# runs a set of console commands, and fails if either plugin didn't start
# cleanly or anything of ours threw an error.
#
# It doesn't play the game: NPC pathing, menus and clicks still need a person
# (see TESTING.md). It catches the "compiles, but breaks the server" kind of
# mistake: a plugin that errors on startup and disables itself, a command that
# throws, a scheduled task that crashes every tick.
#
#   server/smoke-test.sh               build, then test
#   server/smoke-test.sh --skip-build  test the jars already in target/
#   server/smoke-test.sh --keep        leave the test server's folder behind to look at
#
# Needs Java 25 (java on PATH, or JAVA_HOME), Maven, curl and internet the
# first time (Paper and WorldEdit are downloaded once, then cached in
# $SMOKE_CACHE, default ~/.cache/posterity-smoke). Running it accepts the
# Minecraft EULA for the throwaway test server (https://aka.ms/MinecraftEULA).
# Exit code 0 = passed.
set -euo pipefail

HERE="$(cd "$(dirname "$0")" && pwd)"
REPO="$(cd "$HERE/.." && pwd)"
CACHE="${SMOKE_CACHE:-${XDG_CACHE_HOME:-$HOME/.cache}/posterity-smoke}"
PORT="${SMOKE_PORT:-25599}"
BUILD=1
KEEP=0
for a in "$@"; do
  case "$a" in
    --skip-build) BUILD=0 ;;
    --keep) KEEP=1 ;;
    *) echo "unknown option: $a" >&2; exit 2 ;;
  esac
done

die() { echo "SMOKE TEST FAILED: $*" >&2; exit 1; }
step() { echo "==> $*"; }

# ── Java 25 ───────────────────────────────────────────────────────────────────
if [ -n "${JAVA_HOME:-}" ]; then export PATH="$JAVA_HOME/bin:$PATH"; fi
command -v java >/dev/null || die "no java on PATH (needs Java 25)"
JAVA_MAJOR=$(java -XshowSettings:properties -version 2>&1 | sed -n 's/.*java.specification.version = \([0-9]*\).*/\1/p')
[ "${JAVA_MAJOR:-0}" -ge 25 ] || die "Java 25+ needed, found Java ${JAVA_MAJOR:-?} (set JAVA_HOME)"

# ── 1. build ──────────────────────────────────────────────────────────────────
NPCS_SRC="$REPO/plugins/posterity-npcs/source"
KD_SRC="$REPO/plugins/posterity-kingdoms/source"
if [ "$BUILD" = 1 ]; then
  step "Building Posterity NPCs"
  (cd "$NPCS_SRC" && mvn -B -q package -DskipTests) || die "Posterity NPCs doesn't compile"
  step "Building Posterity Kingdoms"
  (cd "$KD_SRC" && mvn -B -q package -DskipTests) || die "Posterity Kingdoms doesn't compile"
fi
NPCS_JAR=$(ls "$NPCS_SRC"/target/ArcEmployees-*.jar 2>/dev/null | grep -v original | head -1)
KD_JAR=$(ls "$KD_SRC"/target/PosterityKingdoms-*.jar 2>/dev/null | grep -v original | head -1)
[ -f "$NPCS_JAR" ] && [ -f "$KD_JAR" ] || die "plugin jars not found in target/ (run without --skip-build)"

# ── 2. Paper and WorldEdit (cached) ───────────────────────────────────────────
# shellcheck source=/dev/null
. "$HERE/versions.env"
mkdir -p "$CACHE"
hash_of() { "sha$1sum" "$2" | cut -d' ' -f1; }
fetch() { # url algo hash dest
  local url="$1" algo="$2" want="$3" dest="$4"
  if [ -f "$dest" ] && [ "$(hash_of "$algo" "$dest")" = "$want" ]; then return 0; fi
  step "Downloading $(basename "$dest")"
  curl -fsSL --retry 3 -o "$dest.part" "$url" || die "couldn't download $url"
  [ "$(hash_of "$algo" "$dest.part")" = "$want" ] || { rm -f "$dest.part"; die "checksum mismatch for $url"; }
  mv "$dest.part" "$dest"
}
fetch "$PAPER_URL" 256 "$PAPER_SHA256" "$CACHE/paper.jar"
fetch "$WORLDEDIT_URL" 512 "$WORLDEDIT_SHA512" "$CACHE/worldedit.jar"
fetch "$BETTERMENDING_URL" 512 "$BETTERMENDING_SHA512" "$CACHE/bettermending.jar"
fetch "$SMARTSHULKERS_URL" 512 "$SMARTSHULKERS_SHA512" "$CACHE/smartshulkers.jar"
fetch "$SHULKERPLUS_URL" 512 "$SHULKERPLUS_SHA512" "$CACHE/shulkerplus.jar"

# ── 3. a fresh test server ────────────────────────────────────────────────────
# Paper's own downloads (libraries, the Mojang jar) stay between runs in $CACHE/run;
# the world, plugins and their data are wiped every time, so it starts like a new install.
RUN="$CACHE/run"
mkdir -p "$RUN"
rm -rf "$RUN/smoke" "$RUN/smoke_nether" "$RUN/smoke_the_end" "$RUN/plugins" "$RUN/logs" "$RUN/console"
mkdir -p "$RUN/plugins"
cp "$NPCS_JAR" "$RUN/plugins/ArcEmployees.jar"
cp "$KD_JAR" "$RUN/plugins/PosterityKingdoms.jar"
cp "$CACHE/worldedit.jar" "$RUN/plugins/worldedit.jar"
cp "$CACHE/bettermending.jar" "$RUN/plugins/BetterMending-smoke.jar"
cp "$CACHE/smartshulkers.jar" "$RUN/plugins/SmartShulkers-smoke.jar"
cp "$CACHE/shulkerplus.jar" "$RUN/plugins/ShulkerPlus-smoke.jar"
"$HERE/plugin-configs.sh" "$RUN/plugins"
echo "eula=true" > "$RUN/eula.txt"
cat > "$RUN/server.properties" <<EOF
level-name=smoke
level-type=minecraft\:flat
generate-structures=false
online-mode=false
server-port=$PORT
server-ip=127.0.0.1
view-distance=3
simulation-distance=3
spawn-protection=0
max-players=2
enable-query=false
enable-rcon=false
EOF

# ── 4. run it ─────────────────────────────────────────────────────────────────
LOG="$RUN/logs/latest.log"
OUT="$RUN/console.out"
mkfifo "$RUN/console"
step "Starting Paper $MC_VERSION (this takes a minute; longer the first time)"
(cd "$RUN" && exec java -Xms512M -Xmx2G -jar "$CACHE/paper.jar" --nogui < "$RUN/console" > "$OUT" 2>&1) &
PID=$!
exec 3>"$RUN/console"   # held open, so the server keeps reading commands
cleanup() {
  exec 3>&- 2>/dev/null || true
  if kill -0 "$PID" 2>/dev/null; then kill "$PID" 2>/dev/null || true; sleep 3; kill -9 "$PID" 2>/dev/null || true; fi
  if [ "$KEEP" = 0 ]; then rm -rf "$RUN/smoke" "$RUN/smoke_nether" "$RUN/smoke_the_end"; fi
}
trap cleanup EXIT
send() { echo "$1" >&3; }

for _ in $(seq 1 300); do
  grep -q 'Done (' "$OUT" 2>/dev/null && break
  kill -0 "$PID" 2>/dev/null || { tail -40 "$OUT" >&2; die "the server stopped while starting"; }
  sleep 1
done
grep -q 'Done (' "$OUT" || { tail -40 "$OUT" >&2; die "the server didn't finish starting in 5 minutes"; }
step "Server is up; running console commands"

# Commands that work from the console (player-only ones just answer "Players only", which is fine:
# what matters is that nothing throws).
COMMANDS=(
  "plugins"
  "kingdom list"
  "kingdom info"
  "kingdom reload"
  "kingdom nosuchcommand"
  "employees list"
  "employees help"
  "employees homes list"
  "employees reload"
  "employees info nobody"
  "employees nosuchcommand"
  "npcba"
  "npcba roster"
  "npcba admin info"
  "npcba nosuchcommand"
  "sort"
  "trades"
  "guide"
  "map"
)
for c in "${COMMANDS[@]}"; do send "$c"; sleep 0.5; done

# Let the plugins' timers (NPC ticks, saves, settler checks) run for a while.
sleep 20
STOP_AT=$(wc -l < "$OUT")
send "stop"
for _ in $(seq 1 90); do kill -0 "$PID" 2>/dev/null || break; sleep 1; done
kill -0 "$PID" 2>/dev/null && die "the server didn't stop within 90 seconds of 'stop'"

# ── 5. what went wrong, if anything ───────────────────────────────────────────
PROBLEMS="$RUN/problems.txt"
: > "$PROBLEMS"
check() { # description, grep pattern (extended), file
  local hits
  hits=$(grep -nE "$2" "$3" | head -15 || true)
  [ -n "$hits" ] && printf '%s\n%s\n\n' "$1" "$hits" >> "$PROBLEMS"
  return 0
}
BEFORE_STOP="$RUN/before-stop.out"
head -n "$STOP_AT" "$OUT" > "$BEFORE_STOP"

grep -q '\[PosterityKingdoms\] Loaded [0-9]* kingdom' "$OUT" || echo "PosterityKingdoms never finished starting (no 'Loaded N kingdom(s)')" >> "$PROBLEMS"
grep -qE '\[ArcEmployees\] Enabling ArcEmployees' "$OUT" || echo "ArcEmployees was never enabled" >> "$PROBLEMS"
check "A plugin failed to load:" "Could not load '.*(ArcEmployees|PosterityKingdoms)" "$OUT"
check "A plugin threw while starting:" "Error occurred while enabling (ArcEmployees|PosterityKingdoms)" "$OUT"
check "A plugin shut itself down while the server was running:" "Disabling (ArcEmployees|PosterityKingdoms)" "$BEFORE_STOP"
check "A command threw an exception:" "Unhandled exception executing (command|'?/?(kingdom|employees|npcba|sort|trades|guide|map))" "$OUT"
check "Errors from our plugins:" "(ERROR|SEVERE)\]: \[(ArcEmployees|PosterityKingdoms)\]" "$OUT"
check "Stack traces through our code:" "at site\.remotearc\." "$OUT"
for pl in BetterMending SmartShulkers ShulkerPlus; do
  grep -qE "\[$pl\] Enabling $pl" "$OUT" || echo "$pl was never enabled" >> "$PROBLEMS"
done
check "Another plugin failed to load or start:" "(Could not load '.*(BetterMending|SmartShulkers|ShulkerPlus)|Error occurred while enabling (BetterMending|SmartShulkers|ShulkerPlus))" "$OUT"
check "Another plugin shut itself down while the server was running:" "Disabling (BetterMending|SmartShulkers|ShulkerPlus)" "$BEFORE_STOP"
check "Plugin errors while shutting down:" "Error occurred while disabling (ArcEmployees|PosterityKingdoms)" "$OUT"

if [ -s "$PROBLEMS" ]; then
  cat "$PROBLEMS" >&2
  echo "Full server output: $OUT" >&2
  KEEP=1
  die "see above"
fi
echo "SMOKE TEST PASSED: both plugins started, ${#COMMANDS[@]} commands ran, 20 s of ticking and a clean shutdown with no errors from our code."
[ "$KEEP" = 1 ] && echo "Test server left in $RUN"
exit 0
