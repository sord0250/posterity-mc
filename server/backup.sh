#!/usr/bin/env bash
# Saves the world and archives it to /opt/minecraft/backups, keeping 7 days.
# Runs nightly as the minecraft user (minecraft-backup.timer), or now with:
#   sudo systemctl start minecraft-backup
#
# Off-site copy: if rclone has a remote set up for the minecraft user
# (sudo -u minecraft -H rclone config), the new backup is uploaded and older
# ones there are deleted, so only the latest is kept off the VM. Where it goes:
#   - the destination in /opt/minecraft/backup-offsite, if that file exists
#     (one line, e.g. "b2:my-bucket" or "gdrive:Posterity-Backups");
#   - otherwise a remote named "gdrive" -> gdrive:Posterity-Backups;
#   - otherwise a remote named "b2" -> its (only) bucket.
# A failed upload is logged and never fails the backup itself.
# What it did: journalctl -u minecraft-backup -n 30
set -euo pipefail
BACKUPS=/opt/minecraft/backups
cd /opt/minecraft/server
say() { tmux send-keys -t minecraft "$1" Enter 2>/dev/null || true; }
if tmux has-session -t minecraft 2>/dev/null; then
  say "save-off"; say "save-all flush"; sleep 15
fi
trap 'say "save-on"' EXIT
stamp="$(date +%Y-%m-%d_%H%M)"
file="$BACKUPS/world-$stamp.tar.gz"
# Every world folder (world, world_nether, world_the_end...) and the plugins' data, not their jars.
# tar exits 1 when a file changed while it was read (a plugin saving its data mid-backup): the
# archive is still complete, so that's only a warning. 2 or more is a real failure.
rc=0
tar -czf "$file" --warning=no-file-changed --exclude='plugins/*.jar' --exclude='plugins/.paper-remapped' \
  $(ls -d world* plugins server.properties whitelist.json ops.json 2>/dev/null) || rc=$?
if [ "$rc" -gt 1 ]; then
  echo "tar failed (exit $rc); no backup made." >&2
  rm -f "$file"
  exit "$rc"
fi
say "save-on"
# Only the archives at the top: never into folders like world-before-import-* (root's, unreadable here).
find "$BACKUPS" -maxdepth 1 -type f -name 'world-*.tar.gz' -mtime +7 -delete \
  || echo "Couldn't delete some old backups in $BACKUPS." >&2
echo "Backed up to $file ($(du -h "$file" | cut -f1))."

# ---- Off-site copy -----------------------------------------------------------
command -v rclone >/dev/null 2>&1 || exit 0
remotes="$(rclone listremotes 2>/dev/null || true)"
dest=""
if [ -s /opt/minecraft/backup-offsite ]; then
  dest="$(head -1 /opt/minecraft/backup-offsite | tr -d '[:space:]')"
elif grep -qx 'gdrive:' <<<"$remotes"; then
  dest="gdrive:Posterity-Backups"
elif grep -qx 'b2:' <<<"$remotes"; then
  bucket="$(rclone lsd b2: 2>/dev/null | awk '{print $NF}' || true)"
  if [ "$(grep -c . <<<"$bucket")" = 1 ]; then
    dest="b2:$bucket"
  else
    echo "Off-site copy skipped: b2 has no bucket or several; put the destination in /opt/minecraft/backup-offsite." >&2
  fi
fi
[ -n "$dest" ] || exit 0

name="$(basename "$file")"
# Skip the trash / old versions, so replaced backups don't keep using up the free storage.
flags=(--drive-use-trash=false --b2-hard-delete)
if rclone copy "$file" "$dest" "${flags[@]}"; then
  # Only after the new one is safely up: remove every older backup there.
  rclone delete "$dest" "${flags[@]}" --filter "- /$name" --filter "+ /world-*.tar.gz" --filter "- **" \
    || echo "Uploaded $name, but couldn't remove older copies from $dest." >&2
  echo "Uploaded $name to $dest (older copies there removed)."
else
  echo "Off-site upload to $dest failed; the backup is still in $BACKUPS." >&2
fi
exit 0
