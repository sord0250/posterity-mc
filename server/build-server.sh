#!/usr/bin/env bash
# Assembles a ready-to-run Posterity server folder: Paper, our two plugins
# (built from this repo), WorldEdit, Simple Voice Chat, Chunky, BetterMending,
# SmartShulkers and ShulkerPlus, with
# Posterity's settings.
#
#   server/build-server.sh --mode production --dir /opt/minecraft/server --address mc.example.com
#   server/build-server.sh --mode test --dir ~/posterity-test
#
#   --mode production   survival, whitelist on, the address players use for the
#                       NPC upload/planner page (--address is required).
#   --mode test         a creative world on your own computer (localhost),
#                       no whitelist. Otherwise set up exactly like production.
#   --dir DIR           where the server goes (created if missing).
#   --address HOST      production: the server's public DNS name or IP.
#   --heap SIZE         Java heap (default 2560M production, 2G test).
#   --skip-build        reuse the plugin jars already in each plugin's target/.
#
# Re-running it on an existing folder updates Paper and the plugins but never
# overwrites the world, server.properties or any plugin's config.
#
# Needs Java 25 (and Maven, unless --skip-build), curl, and unzip.
# MAVEN_ARGS, if set, is passed to Maven (e.g. MAVEN_ARGS="-s my-settings.xml").
set -euo pipefail

HERE="$(cd "$(dirname "$0")" && pwd)"
REPO="$(cd "$HERE/.." && pwd)"
# shellcheck source=versions.env
. "$HERE/versions.env"

MODE="" DIR="" ADDRESS="" HEAP="" SKIP_BUILD=0
while [ $# -gt 0 ]; do
  case "$1" in
    --mode) MODE="$2"; shift 2 ;;
    --dir) DIR="$2"; shift 2 ;;
    --address) ADDRESS="$2"; shift 2 ;;
    --heap) HEAP="$2"; shift 2 ;;
    --skip-build) SKIP_BUILD=1; shift ;;
    -h|--help) sed -n '2,24p' "$0"; exit 0 ;;
    *) echo "Unknown option: $1 (see --help)" >&2; exit 2 ;;
  esac
done

die() { echo "error: $*" >&2; exit 1; }
[ "$MODE" = production ] || [ "$MODE" = test ] || die "--mode must be production or test"
[ -n "$DIR" ] || die "--dir is required"
if [ "$MODE" = production ]; then
  [ -n "$ADDRESS" ] || die "--address is required for production (the server's public DNS name or IP)"
  HEAP="${HEAP:-2560M}"
else
  HEAP="${HEAP:-2G}"
fi
for tool in curl unzip java; do command -v "$tool" >/dev/null || die "$tool is not installed"; done

JAVA_MAJOR="$(java -version 2>&1 | sed -n 's/.*version "\([0-9]*\).*/\1/p' | head -1)"
[ "${JAVA_MAJOR:-0}" -ge 25 ] || die "Java 25 or newer is needed (found: ${JAVA_MAJOR:-none})"

mkdir -p "$DIR/plugins"
DIR="$(cd "$DIR" && pwd)"

# ── 1. our plugins ───────────────────────────────────────────────────────────
NPC_SRC="$REPO/plugins/posterity-npcs/source"
KD_SRC="$REPO/plugins/posterity-kingdoms/source"
if [ "$SKIP_BUILD" = 0 ]; then
  command -v mvn >/dev/null || die "Maven (mvn) is not installed"
  echo "==> Building Posterity NPCs and Posterity Kingdoms"
  # shellcheck disable=SC2086
  (cd "$NPC_SRC" && mvn -q -B ${MAVEN_ARGS:-} package)
  # shellcheck disable=SC2086
  (cd "$KD_SRC" && mvn -q -B ${MAVEN_ARGS:-} package)
fi
NPC_JAR="$(ls "$NPC_SRC"/target/ArcEmployees-*.jar 2>/dev/null | head -1)"
KD_JAR="$(ls "$KD_SRC"/target/PosterityKingdoms-*.jar 2>/dev/null | head -1)"
[ -f "$NPC_JAR" ] && [ -f "$KD_JAR" ] || die "plugin jars not found in target/ (build them first)"
rm -f "$DIR"/plugins/ArcEmployees-*.jar "$DIR"/plugins/PosterityKingdoms-*.jar
cp "$NPC_JAR" "$KD_JAR" "$DIR/plugins/"

# ── 2. Paper and the other plugins, checksum-verified ────────────────────────
hash_of() { # algo file
  if command -v "sha$1sum" >/dev/null; then "sha$1sum" "$2" | cut -d' ' -f1
  else shasum -a "$1" "$2" | cut -d' ' -f1; fi
}
fetch() { # url algo hash dest
  local url="$1" algo="$2" want="$3" dest="$4"
  if [ -f "$dest" ] && [ "$(hash_of "$algo" "$dest")" = "$want" ]; then return 0; fi
  echo "==> Downloading $(basename "$dest")"
  curl -fsSL --retry 3 -o "$dest.part" "$url"
  [ "$(hash_of "$algo" "$dest.part")" = "$want" ] || { rm -f "$dest.part"; die "checksum mismatch for $url"; }
  mv "$dest.part" "$dest"
}
replace_plugin() { # glob-prefix url hash filename
  local keep="$DIR/plugins/$4"
  for old in "$DIR"/plugins/"$1"*.jar; do [ -e "$old" ] && [ "$old" != "$keep" ] && rm -f "$old"; done
  fetch "$2" 512 "$3" "$keep"
}
fetch "$PAPER_URL" 256 "$PAPER_SHA256" "$DIR/paper.jar"
replace_plugin worldedit- "$WORLDEDIT_URL" "$WORLDEDIT_SHA512" "$(basename "$WORLDEDIT_URL")"
replace_plugin voicechat- "$VOICECHAT_URL" "$VOICECHAT_SHA512" "$(basename "$VOICECHAT_URL")"
replace_plugin Chunky- "$CHUNKY_URL" "$CHUNKY_SHA512" "$(basename "$CHUNKY_URL")"
replace_plugin BetterMending- "$BETTERMENDING_URL" "$BETTERMENDING_SHA512" "$(basename "$BETTERMENDING_URL")"
replace_plugin SmartShulkers- "$SMARTSHULKERS_URL" "$SMARTSHULKERS_SHA512" "$(basename "$SMARTSHULKERS_URL")"
replace_plugin ShulkerPlus- "$SHULKERPLUS_URL" "$SHULKERPLUS_SHA512" "$(basename "$SHULKERPLUS_URL" | sed "s/%2B/+/g")"

# ── 3. settings (only written the first time) ────────────────────────────────
if [ ! -f "$DIR/server.properties" ]; then
  echo "==> Writing server.properties ($MODE)"
  if [ "$MODE" = production ]; then
    GAMEMODE=survival FORCE=false WHITELIST=true MOTD="Posterity"
  else
    GAMEMODE=creative FORCE=true WHITELIST=false MOTD="Posterity (local test)"
  fi
  cat > "$DIR/server.properties" <<EOF
# Posterity ($MODE). Other settings are added by the server on first start.
motd=$MOTD
level-name=world
gamemode=$GAMEMODE
force-gamemode=$FORCE
difficulty=normal
max-players=12
view-distance=8
simulation-distance=6
online-mode=true
white-list=$WHITELIST
enforce-whitelist=$WHITELIST
spawn-protection=0
enable-rcon=false
server-port=25565
EOF
fi

NPC_CFG="$DIR/plugins/ArcEmployees/config.yml"
if [ ! -f "$NPC_CFG" ]; then
  echo "==> Writing the NPC plugin's config"
  mkdir -p "$(dirname "$NPC_CFG")"
  unzip -p "$NPC_JAR" config.yml > "$NPC_CFG"
  if [ "$MODE" = production ]; then
    # The upload page and planner are reached at the server's own address.
    sed -i.bak "s|^  public-url: \"http://localhost:8101/\"|  public-url: \"http://$ADDRESS:8101/\"|" "$NPC_CFG"
    grep -q "public-url: \"http://$ADDRESS:8101/\"" "$NPC_CFG" || die "couldn't set web.public-url in $NPC_CFG"
  else
    # Test only: hire villagers from spawn eggs too, so creative testing is quick.
    sed -i.bak 's|^  natural-only: true|  natural-only: false|' "$NPC_CFG"
  fi
  rm -f "$NPC_CFG.bak"
fi

"$HERE/plugin-configs.sh" "$DIR/plugins"

# ── 4. start scripts ─────────────────────────────────────────────────────────
# Paper's recommended flags for 26.3 (https://fill.papermc.io/v3/projects/paper/versions/26.3)
JVM_FLAGS="-XX:+UseG1GC -XX:+ParallelRefProcEnabled -XX:MaxGCPauseMillis=200 -XX:+UnlockExperimentalVMOptions -XX:+UseCompactObjectHeaders -XX:+DisableExplicitGC -XX:+AlwaysPreTouch -XX:G1NewSizePercent=30 -XX:G1MaxNewSizePercent=40 -XX:G1HeapRegionSize=8M -XX:G1ReservePercent=20 -XX:G1MixedGCCountTarget=4 -XX:InitiatingHeapOccupancyPercent=15 -XX:G1MixedGCLiveThresholdPercent=90 -XX:G1RSetUpdatingPauseTimePercent=5 -XX:SurvivorRatio=32 -XX:+PerfDisableSharedMem -XX:MaxTenuringThreshold=1"

cat > "$DIR/start.sh" <<EOF
#!/usr/bin/env bash
# Starts the Posterity server. Type "stop" in this window to shut it down safely.
cd "\$(dirname "\$0")"
if ! grep -q "^eula=true" eula.txt 2>/dev/null; then
  echo "Running a Minecraft server means accepting Mojang's EULA: https://aka.ms/MinecraftEULA"
  read -r -p "Do you accept it? [y/N] " answer
  case "\$answer" in
    y|Y|yes|YES) echo "eula=true" > eula.txt ;;
    *) echo "Not starting."; exit 1 ;;
  esac
fi
if ! java -version 2>&1 | grep -Eq 'version "(2[5-9]|[3-9][0-9])'; then
  echo "This server needs Java 25 or newer: https://adoptium.net/temurin/releases/?version=25"
  exit 1
fi
exec java -Xms$HEAP -Xmx$HEAP $JVM_FLAGS -jar paper.jar --nogui
EOF
chmod +x "$DIR/start.sh"

if [ "$MODE" = test ]; then
  # Double-clickable launchers for Windows and macOS.
  cat > "$DIR/start.command" <<'EOF'
#!/usr/bin/env bash
cd "$(dirname "$0")" && ./start.sh
EOF
  chmod +x "$DIR/start.command"
  printf '%s\r\n' \
    '@echo off' \
    'rem Starts the Posterity test server. Type "stop" in this window to shut it down safely.' \
    'cd /d "%~dp0"' \
    'findstr /b /c:"eula=true" eula.txt >nul 2>&1 && goto run' \
    "echo Running a Minecraft server means accepting Mojang's EULA: https://aka.ms/MinecraftEULA" \
    'set /p ANSWER=Do you accept it? [y/N] ' \
    'if /i not "%ANSWER%"=="y" if /i not "%ANSWER%"=="yes" goto no' \
    '>eula.txt echo eula=true' \
    ':run' \
    "java -Xms$HEAP -Xmx$HEAP $JVM_FLAGS -jar paper.jar --nogui" \
    'if errorlevel 1 echo. & echo The server stopped with an error. It needs Java 25: https://adoptium.net/temurin/releases/?version=25' \
    'pause' \
    'goto :eof' \
    ':no' \
    'echo Not starting.' \
    'pause' > "$DIR/start.bat"
fi

echo
echo "Done: $DIR ($MODE, Minecraft $MC_VERSION, heap $HEAP)"
