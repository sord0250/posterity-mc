# Running the Posterity server

Everything the server needs is built by one script, `build-server.sh`, from this repo and the
pinned downloads in `versions.env`:

| What | Version | Why |
|---|---|---|
| Paper | 26.3 | The server. Players need Minecraft **26.3** to join. Comes with the `spark` profiler built in (`/spark tps`, `/spark profiler`). |
| Posterity NPCs | from this repo | NPC workers |
| Posterity Kingdoms | from this repo | Kingdoms and NPC ownership |
| WorldEdit | 7.4.6 | Builders read schematics with it; NPC starter houses need it |
| Simple Voice Chat | 2.6.25 | Proximity voice. Players install the client mod (Fabric/NeoForge) to talk |
| Chunky | 1.5.66 | Pre-generates the world |
| SmartShulkers | 1.2.0 | Shulker boxes that pick up (Smart Shulker: box + book) or delete (Garbage Shulker: box + lava bucket) the items you choose |
| ShulkerPlus | 2.1.0 | Sneak + right-click the air to open the shulker box in your hand. Built for 26.3 only: update it whenever Paper changes version |
| BetterMending | 3.1.0 | Sneak + right-click with a Mending item to repair it with XP (`/btm toggle` turns it off for you) |

At startup SmartShulkers warns `VAULT NOT FOUND OR NO ECONOMY PLUGIN INSTALLED`: that's expected, it only
means its Sell Shulker is off. The settings Posterity gives the extra plugins (no Sell Shulker, no
click-the-air filter shortcut, ShulkerPlus in English) are written once by `plugin-configs.sh`.

There's no Vault or economy plugin: NPCs work for food and a home. The NPC limits are 2 per
player and 6 per kingdom.

## On the Azure VM (Ubuntu Server 24.04)

1. In the Azure portal, open these inbound ports in the VM's network security group:

   | Port | For |
   |---|---|
   | 22/TCP | SSH. Limit it to your own IP address |
   | 25565/TCP | Minecraft |
   | 24454/UDP | Simple Voice Chat |
   | 8101/TCP | NPC blueprint upload page and 3D planner |

   Also give the VM a DNS name (VM > Overview > DNS name > Configure), e.g.
   `posterity.eastus.cloudapp.azure.com`. It stays the same when the VM is stopped and started.

2. SSH in and run:

   ```bash
   git clone https://github.com/sord0250/posterity-mc.git
   ```

   ```bash
   sudo posterity-mc/server/install-azure.sh --address posterity.eastus.cloudapp.azure.com
   ```

   It asks you to accept Mojang's EULA, installs Java 25, builds everything into
   `/opt/minecraft/server` and starts it as a systemd service that comes back after reboots. The
   world is backed up every night to `/opt/minecraft/backups`, and the last 7 days are kept. Those
   disappear with the VM, so set up an off-site copy (next section).

3. In the server console (`sudo -u minecraft tmux attach -t minecraft`, leave with Ctrl+B then D):

   ```
   whitelist add <each player>
   op <your name>
   ```

## Off-site backups

The nightly backup (`server/backup.sh`) also uploads the newest backup with
[rclone](https://rclone.org) and deletes the older ones there, so only the latest is kept off the
VM. Set up a remote once, as the `minecraft` user:

```bash
sudo -u minecraft -H rclone config
```

- **Google Drive:** name the remote `gdrive`, scope `drive.file`. Backups go to a
  *Posterity-Backups* folder. Use your own client ID (Google Cloud console, *Desktop app* client,
  app published): rclone's shared one is often rate-limited, and an unpublished app's sign-in
  expires after 7 days.
- **Backblaze B2** (10 GB free): name the remote `b2`, with a key limited to one bucket. Backups go
  to that bucket; set its lifecycle to keep only the last version.
- **Anywhere else:** put the destination (e.g. `myremote:some/folder`) on one line in
  `/opt/minecraft/backup-offsite`.

Test it with `sudo systemctl start minecraft-backup`, then `journalctl -u minecraft-backup -n 30`.
A failed upload is logged and never affects the backup on the VM. Automatic updates keep
`/opt/minecraft/backup.sh` current, with no restart.

## Monitoring dashboard

A password-protected web page shows how the VM and the server are doing, live and for the last 7
days: CPU (including Azure *steal*, which means a burstable VM ran out of CPU credits), memory,
disk, network, how much of each Minecraft uses, TPS and tick times, players online, "Can't keep
up!" lag spikes, and why players disconnected. It also measures the ping from your browser to the
VM, and its report says whether lag came from the server or from the connection.

```bash
sudo /opt/minecraft/repo/server/install-monitor.sh
```

It asks for a password, then serves `https://<your address>:8102/`. Open TCP port **8102** in the
network security group (set *Source* to your own IP if you can). The certificate is self-signed,
so the browser warns once: choose *Advanced > Continue*. Sign in with any username and your
password; ten wrong tries lock an address out for 15 minutes.

Rather not open a port? Install it with `--local-only` and reach it through SSH:

```bash
ssh -L 8102:localhost:8102 azureuser@posterity.eastus.cloudapp.azure.com
```

then open `http://localhost:8102/` while that SSH session is open.

Worth knowing:

- To read TPS, it types `tps` and `mspt` into the server console once a minute (every 10 seconds
  while the page is open), so those show up in the console and log.
- Change the password with `--reset-password`; remove it with `--uninstall`. Its log:
  `journalctl -u posterity-monitor`.
- Automatic updates keep it current and restart only the monitor, never Minecraft, for it.

## Bringing in an existing world

The installer starts the server on a brand-new world. To use a world you already have instead:

1. **Open it once in Minecraft 26.3** (singleplayer), then quit to the title screen. That upgrades
   it to 26.3. The server can upgrade a world, never downgrade one, so a world from a newer
   snapshot won't load.
2. **Zip it.** A singleplayer world is a folder in `%APPDATA%\.minecraft\saves\` (Windows) or
   `~/Library/Application Support/minecraft/saves/` (macOS). In PowerShell:

   ```powershell
   Compress-Archive "$env:APPDATA\.minecraft\saves\My World" "$HOME\Desktop\world.zip"
   ```

   A zip of another server's `world` folder works too, including a Spigot/Paper server's
   separate `world_nether` and `world_the_end` folders, if they're in the same zip.
3. **Copy it to the VM:**

   ```powershell
   scp -i path\to\your-key.pem "$HOME\Desktop\world.zip" azureuser@posterity.eastus.cloudapp.azure.com:~
   ```

4. **On the VM**, after `install-azure.sh` has run:

   ```bash
   sudo /opt/minecraft/repo/server/import-world.sh ~/world.zip
   ```

   It stops the server, moves the current world to `/opt/minecraft/backups/world-before-import-…`
   (nothing is deleted), puts yours in, and starts the server again. Watch it load with
   `sudo tail -f /opt/minecraft/server/logs/latest.log`.

Worth knowing:

- **Items in your own inventory may not come across.** In singleplayer, the host's inventory is
  stored in the world's `level.dat`, not under the player's ID as on a server. Put anything
  you want to keep in a chest first.
- Blocks and items from **mods** disappear: Paper runs vanilla Minecraft.
- **The Guide** (the welcome NPC) moves to your world's spawn point. To put it somewhere else,
  stand there and type `/employees greeter here`; it faces the way you face.
- Villagers already in the world count as natural, so they can be hired. Kingdoms and NPCs start
  empty.
- The nightly backup and the automatic updates both leave the world alone: updates only replace
  plugin and server jars.
- To pre-generate land beyond what you've explored: `chunky radius 3000` then `chunky start`
  in the console.

## Automatic updates

The server follows the `main` branch on GitHub. Push a change to `main` and, within 5 minutes:

1. the server pulls it and **builds the plugins while it keeps running**. If the build fails, it
   keeps running the previous version and skips that commit until you push a fix. GitHub shows
   the same failure as a red ❌ on the commit (the *Build plugins* check);
2. if **anyone is online**, it posts once in chat that an update is ready and waits. The update
   goes in at the first check after everyone has logged off;
3. it **stops the server** (saving the world), puts in the new plugin jars (and any new Paper,
   WorldEdit, Voice Chat or Chunky versions from `versions.env`), and **starts it again**. That's
   about 20 seconds of downtime.

Pushes that only change other files (READMEs and the like) are pulled without a restart. If the VM
was shut down, it checks 2 minutes after it boots.

```bash
journalctl -u minecraft-update -n 30
```

shows what it did, and this installs a waiting update now, warning players first and restarting
60 seconds later:

```bash
sudo /opt/minecraft/auto-update.sh --now
```

Worth knowing:

- **Config files aren't overwritten.** If you change a default in a plugin's `config.yml` in the
  repo, that only applies to new installs. For the live server, edit
  `/opt/minecraft/server/plugins/<plugin>/config.yml` (then restart, or `/employees reload` for
  the NPC plugin).
- **Changes to `install-azure.sh` itself** (systemd units, backups) need the installer to be run
  again. So does a different `--heap` or `--address`. Re-running it updates and restarts right away.
- Only `main` deploys, so work on another branch and merge when it's ready. To follow a different
  branch, re-run the installer with `--branch <name>`.

**Memory:** the Java heap is 2560M, which suits the 4 GiB VM. After resizing the VM for an event,
re-run the installer with `--heap 6G` (8 GiB VM) or `--heap 12G` (16 GiB VM), and run it with
`--heap 2560M` again after scaling back down.

## A test server on your own computer

A creative copy of the real server, on `localhost`, set up exactly like production except:

- everyone is in creative, and there's no whitelist;
- villagers from spawn eggs can be hired (`villager-hiring.natural-only: false`), so you don't
  have to find a village. The real server only allows natural villagers.

You need **Java 25**: [Temurin 25](https://adoptium.net/temurin/releases/?version=25).

Get the ready-made folder, or build one with this script (Linux/macOS, with Java 25 and Maven):

```bash
server/build-server.sh --mode test --dir ~/posterity-test
```

Start it with `start.bat` (Windows), `start.command` (macOS) or `start.sh` (Linux). The first time,
it asks you to accept the EULA. Then connect Minecraft 26.3 to `localhost`. Type `stop` in the
server window to shut it down safely.

### Testing everything

[`TESTING.md`](TESTING.md) walks through every feature on the test server: kingdoms, hiring and
the limits, each of the 10 NPC jobs, blueprints, voice chat and performance. It also covers which
Minecraft version to open (26.3, plus Fabric for voice chat).
