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
#   - adds a nightly world backup to /opt/minecraft/backups (keeps 7 days);
#   - keeps the server up to date with GitHub: every 5 minutes it checks the
#     branch it follows (main), and when the plugins change it builds them and
#     restarts the server once nobody is online (see auto-update.sh).
#
# The server runs what's on GitHub, not what's in the folder you run this from:
# push your changes first. Running it again rebuilds and restarts right away;
# the world and all settings are kept.
#
# Options: --address HOST (required)  --heap SIZE (default 2560M)  --accept-eula
#          --branch NAME (default main)  --repo-url URL (default: this clone's origin)
set -euo pipefail

ADDRESS="" HEAP="2560M" ACCEPT_EULA=0 BRANCH="main" REPO_URL=""
while [ $# -gt 0 ]; do
  case "$1" in
    --address) ADDRESS="$2"; shift 2 ;;
    --heap) HEAP="$2"; shift 2 ;;
    --accept-eula) ACCEPT_EULA=1; shift ;;
    --branch) BRANCH="$2"; shift 2 ;;
    --repo-url) REPO_URL="$2"; shift 2 ;;
    -h|--help) sed -n '2,30p' "$0"; exit 0 ;;
    *) echo "Unknown option: $1 (see --help)" >&2; exit 2 ;;
  esac
done
die() { echo "error: $*" >&2; exit 1; }
[ "$(id -u)" = 0 ] || die "run it with sudo"
[ -n "$ADDRESS" ] || die "--address is required: the DNS name or IP players connect to"

HERE="$(cd "$(dirname "$0")/.." && pwd)"
[ -n "$REPO_URL" ] || REPO_URL="$(git -C "$HERE" remote get-url origin 2>/dev/null || echo https://github.com/sord0250/posterity-mc.git)"
BASE=/opt/minecraft
SERVER="$BASE/server"
REPO="$BASE/repo"

echo "==> Installing Java 25, Maven, git, tmux, unzip"
export DEBIAN_FRONTEND=noninteractive
apt-get update -q
apt-get install -y -q openjdk-25-jdk-headless maven git tmux unzip curl

if ! id minecraft >/dev/null 2>&1; then
  echo "==> Creating the minecraft user"
  useradd --system --home-dir "$BASE" --create-home --shell /bin/bash minecraft
fi
mkdir -p "$BASE/backups"

# The server builds from its own clone, owned by the minecraft user, which
# auto-update.sh keeps on the newest commit of $BRANCH.
rm -rf "$BASE/src"   # from older versions of this script
chown minecraft:minecraft "$BASE" "$BASE/backups"
mc() { runuser -u minecraft -- env HOME="$BASE" "$@"; }
if [ -d "$REPO/.git" ]; then
  echo "==> Updating $REPO to the newest $BRANCH"
  mc git -C "$REPO" remote set-url origin "$REPO_URL"
  mc git -C "$REPO" fetch -q origin "$BRANCH"
  mc git -C "$REPO" checkout -q -B "$BRANCH" "origin/$BRANCH"
else
  echo "==> Cloning $REPO_URL ($BRANCH) to $REPO"
  rm -rf "$REPO"
  mc git clone -q --branch "$BRANCH" "$REPO_URL" "$REPO"
fi

cat > "$BASE/posterity.conf" <<CONF
# Read by auto-update.sh. Change these by re-running install-azure.sh.
ADDRESS="$ADDRESS"
HEAP="$HEAP"
BRANCH="$BRANCH"
CONF
install -m 755 "$REPO/server/auto-update.sh" "$BASE/auto-update.sh"

WAS_RUNNING=0
if systemctl is-active --quiet minecraft; then
  WAS_RUNNING=1
  echo "==> Stopping the running server for the update"
  systemctl stop minecraft
fi

mc "$REPO/server/build-server.sh" --mode production --dir "$SERVER" --address "$ADDRESS" --heap "$HEAP"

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
# "stop" saves the world and shuts down cleanly; wait for that to finish. It's
# typed again every 10 s, in case the server was still starting up and missed it.
ExecStop=/bin/sh -c 'while /usr/bin/tmux has-session -t minecraft 2>/dev/null; do /usr/bin/tmux send-keys -t minecraft stop Enter; for _ in 1 2 3 4 5 6 7 8 9 10; do /usr/bin/tmux has-session -t minecraft 2>/dev/null || exit 0; sleep 1; done; done'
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

cat > /etc/systemd/system/minecraft-update.service <<'UNIT'
[Unit]
Description=Update the Posterity server from GitHub
After=network-online.target minecraft.service
Wants=network-online.target

[Service]
Type=oneshot
ExecStart=/opt/minecraft/auto-update.sh
TimeoutStartSec=900
UNIT

cat > /etc/systemd/system/minecraft-update.timer <<'UNIT'
[Unit]
Description=Check GitHub for Posterity updates every 5 minutes

[Timer]
OnBootSec=2min
OnUnitActiveSec=5min

[Install]
WantedBy=timers.target
UNIT

systemctl daemon-reload
systemctl enable --now minecraft-backup.timer
systemctl enable --now minecraft-update.timer
systemctl enable minecraft
systemctl start minecraft

cat <<EOF

Posterity is running (Paper on Java 25), and starts by itself after a reboot.

  Console:   sudo -u minecraft tmux attach -t minecraft    (leave: Ctrl+B, then D)
  Logs:      sudo tail -f $SERVER/logs/latest.log
  Restart:   sudo systemctl restart minecraft
  Backup:    sudo systemctl start minecraft-backup   (nightly at 04:30 anyway)

Updates: push to $BRANCH on GitHub. Within 5 minutes the server builds it and
restarts as soon as nobody is online. A commit that doesn't build is skipped.
  What it did:        journalctl -u minecraft-update
  Update right now:   sudo /opt/minecraft/auto-update.sh --now   (warns players, 60 s)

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
