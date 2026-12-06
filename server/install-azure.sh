#!/usr/bin/env bash
# Installs the Posterity server on a fresh Ubuntu Server 24.04 VM (Azure or
# anywhere else). Run it from a clone of this repo:
#
#   git clone https://github.com/sord0250/posterity-mc.git
#   sudo posterity-mc/server/install-azure.sh --address <your server's DNS name or IP>
#
# What it does:
#   - installs Java 25, Maven, tmux and unzip from Ubuntu's own packages;
#   - creates a "minecraft" user and builds the server in /opt/minecraft/server
#     (server/build-server.sh --mode production);
#   - adds a systemd service (minecraft.service) that starts it at boot, inside
#     tmux so you can reach the console: sudo -u minecraft tmux attach -t minecraft
#     (leave the console again with Ctrl+B then D, not Ctrl+C);
#   - adds a nightly world backup to /opt/minecraft/backups (keeps 7 days).
#
# Running it again updates Paper and the plugins from the repo and restarts the
# server; the world and all settings are kept.
#
# Options: --address HOST (required)  --heap SIZE (default 2560M)  --accept-eula
set -euo pipefail

ADDRESS="" HEAP="2560M" ACCEPT_EULA=0
while [ $# -gt 0 ]; do
  case "$1" in
    --address) ADDRESS="$2"; shift 2 ;;
    --heap) HEAP="$2"; shift 2 ;;
    --accept-eula) ACCEPT_EULA=1; shift ;;
    -h|--help) sed -n '2,22p' "$0"; exit 0 ;;
    *) echo "Unknown option: $1 (see --help)" >&2; exit 2 ;;
  esac
done
die() { echo "error: $*" >&2; exit 1; }
[ "$(id -u)" = 0 ] || die "run it with sudo"
[ -n "$ADDRESS" ] || die "--address is required: the DNS name or IP players connect to"

REPO="$(cd "$(dirname "$0")/.." && pwd)"
BASE=/opt/minecraft
SERVER="$BASE/server"

echo "==> Installing Java 25, Maven, tmux, unzip"
export DEBIAN_FRONTEND=noninteractive
apt-get update -q
apt-get install -y -q openjdk-25-jdk-headless maven tmux unzip curl

if ! id minecraft >/dev/null 2>&1; then
  echo "==> Creating the minecraft user"
  useradd --system --home-dir "$BASE" --create-home --shell /bin/bash minecraft
fi
mkdir -p "$BASE/backups"

# Build from a copy the minecraft user owns, so nothing runs as root but apt.
echo "==> Copying the repo to $BASE/src"
rm -rf "$BASE/src"
mkdir -p "$BASE/src"
cp -a "$REPO/server" "$REPO/plugins" "$BASE/src/"
find "$BASE/src" -type d -name target -prune -exec rm -rf {} +
chown -R minecraft:minecraft "$BASE"

WAS_RUNNING=0
if systemctl is-active --quiet minecraft; then
  WAS_RUNNING=1
  echo "==> Stopping the running server for the update"
  systemctl stop minecraft
fi

sudo -u minecraft -H "$BASE/src/server/build-server.sh" --mode production --dir "$SERVER" --address "$ADDRESS" --heap "$HEAP"

if ! grep -q "^eula=true" "$SERVER/eula.txt" 2>/dev/null; then
  if [ "$ACCEPT_EULA" = 0 ]; then
    echo "Running a Minecraft server means accepting Mojang's EULA: https://aka.ms/MinecraftEULA"
    read -r -p "Do you accept it? [y/N] " answer
    case "$answer" in y|Y|yes|YES) ;; *) die "not accepted; nothing started" ;; esac
  fi
  echo "eula=true" > "$SERVER/eula.txt"
  chown minecraft:minecraft "$SERVER/eula.txt"
fi

echo "==> Installing the backup script"
cat > "$BASE/backup.sh" <<'EOF'
#!/usr/bin/env bash
# Saves the world and archives it to /opt/minecraft/backups, keeping 7 days.
set -euo pipefail
cd /opt/minecraft/server
say() { tmux send-keys -t minecraft "$1" Enter 2>/dev/null || true; }
if tmux has-session -t minecraft 2>/dev/null; then
  say "save-off"; say "save-all flush"; sleep 15
fi
trap 'say "save-on"' EXIT
stamp="$(date +%Y-%m-%d_%H%M)"
# Every world folder (world, world_nether, world_the_end...) and the plugins' data, not their jars.
tar -czf "/opt/minecraft/backups/world-$stamp.tar.gz" --exclude='plugins/*.jar' --exclude='plugins/.paper-remapped' \
  $(ls -d world* plugins server.properties whitelist.json ops.json 2>/dev/null)
find /opt/minecraft/backups -name 'world-*.tar.gz' -mtime +7 -delete
EOF
chmod +x "$BASE/backup.sh"
chown minecraft:minecraft "$BASE/backup.sh"

echo "==> Installing systemd units"
cat > /etc/systemd/system/minecraft.service <<EOF
[Unit]
Description=Posterity Minecraft server (Paper)
After=network-online.target
Wants=network-online.target

[Service]
Type=forking
User=minecraft
WorkingDirectory=$SERVER
ExecStart=/usr/bin/tmux new-session -d -s minecraft $SERVER/start.sh
# "stop" saves the world and shuts down cleanly; wait for that to finish.
ExecStop=/bin/sh -c '/usr/bin/tmux send-keys -t minecraft stop Enter; while /usr/bin/tmux has-session -t minecraft 2>/dev/null; do sleep 1; done'
TimeoutStopSec=120
Restart=on-failure
RestartSec=15

[Install]
WantedBy=multi-user.target
EOF

cat > /etc/systemd/system/minecraft-backup.service <<'EOF'
[Unit]
Description=Back up the Posterity world

[Service]
Type=oneshot
User=minecraft
ExecStart=/opt/minecraft/backup.sh
EOF

cat > /etc/systemd/system/minecraft-backup.timer <<'EOF'
[Unit]
Description=Nightly Posterity world backup

[Timer]
OnCalendar=*-*-* 04:30:00
Persistent=true

[Install]
WantedBy=timers.target
EOF

systemctl daemon-reload
systemctl enable --now minecraft-backup.timer
systemctl enable minecraft
systemctl start minecraft

cat <<EOF

Posterity is running (Paper on Java 25), and starts by itself after a reboot.

  Console:   sudo -u minecraft tmux attach -t minecraft    (leave: Ctrl+B, then D)
  Logs:      sudo tail -f $SERVER/logs/latest.log
  Restart:   sudo systemctl restart minecraft
  Backup:    sudo systemctl start minecraft-backup   (nightly at 04:30 anyway)

First steps in the console:
  whitelist add <player>     (the whitelist is on: add everyone who plays)
  op <your name>             (ops ignore the NPC limits; see server/README.md)

Open these ports in the VM's network security group (Azure portal > VM > Networking):
  25565/TCP  Minecraft
  24454/UDP  Simple Voice Chat
  8101/TCP   NPC blueprint upload page and 3D planner (http://$ADDRESS:8101/)
EOF
[ "$WAS_RUNNING" = 1 ] && echo "(Updated and restarted.)"
exit 0
