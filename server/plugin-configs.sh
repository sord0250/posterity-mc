#!/usr/bin/env bash
# Writes Posterity's settings for the third-party plugins that need any, the
# first time only (an existing config is never touched, so changes made on
# the server stay). Used by build-server.sh and smoke-test.sh, so the smoke
# test runs exactly what the real server gets.
#
#   server/plugin-configs.sh <server>/plugins
#
# The plugin jars must already be in that folder.
set -euo pipefail

PLUGINS="${1:?usage: plugin-configs.sh <plugins folder>}"
die() { echo "plugin-configs.sh: $*" >&2; exit 1; }
jar_of() { ls "$PLUGINS"/$1*.jar 2>/dev/null | head -1; }

# ── SmartShulkers ────────────────────────────────────────────────────────────
#  - No Sell Shulker: it needs Vault and an economy plugin, and we have neither.
#  - No "off hand + sneak + click the air" filter shortcut: the same click with a
#    Mending tool repairs it (BetterMending), and with a shulker box in the main
#    hand it opens it (ShulkerPlus). Filters are still set by clicking the
#    shulker in your inventory with the item.
JAR="$(jar_of SmartShulkers-)"
CFG="$PLUGINS/SmartShulkers/config.yml"
if [ -n "$JAR" ] && [ ! -f "$CFG" ]; then
  echo "==> Writing SmartShulkers' config"
  mkdir -p "$(dirname "$CFG")"
  unzip -p "$JAR" config.yml \
    | sed 's|^      hand-shortcut: true|      hand-shortcut: false|' \
    | awk '/^  [a-z]/ { section = $1 }
           section == "sellshulker:" && /^    enabled: true/ { sub(/true/, "false") }
           { print }' > "$CFG"
  grep -q '^      hand-shortcut: false' "$CFG" || die "couldn't turn off hand-shortcut in $CFG"
  [ "$(awk '/^  [a-z]/ { s = $1 } s == "sellshulker:" && /^    enabled: false/' "$CFG")" ] \
    || die "couldn't turn off the Sell Shulker in $CFG"
fi

# ── ShulkerPlus: English messages (it defaults to Portuguese) ────────────────
JAR="$(jar_of ShulkerPlus-)"
CFG="$PLUGINS/ShulkerPlus/config.yml"
if [ -n "$JAR" ] && [ ! -f "$CFG" ]; then
  echo "==> Writing ShulkerPlus' config"
  mkdir -p "$(dirname "$CFG")"
  unzip -p "$JAR" config.yml | sed 's|^locale: pt_PT|locale: en_US|' > "$CFG"
  grep -q '^locale: en_US' "$CFG" || die "couldn't set ShulkerPlus' locale in $CFG"
fi
