# Running the Posterity server

Everything the server needs is built by one script, `build-server.sh`, from this repo and the
pinned downloads in `versions.env`:

| What | Version | Why |
|---|---|---|
| Paper | 26.2 | The server. Players need Minecraft **26.2** to join. Comes with the `spark` profiler built in (`/spark tps`, `/spark profiler`). |
| Posterity NPCs | from this repo | NPC workers |
| Posterity Kingdoms | from this repo | Kingdoms and NPC ownership |
| WorldEdit | 7.4.6 | Builders read schematics with it; NPC starter houses need it |
| Simple Voice Chat | 2.6.25 | Proximity voice. Players install the client mod (Fabric/NeoForge) to talk |
| Chunky | 1.5.66 | Pre-generates the world |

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
   world is backed up every night to `/opt/minecraft/backups`, and the last 7 days are kept. Copy
   backups off the VM now and then: they disappear with it.

3. In the server console (`sudo -u minecraft tmux attach -t minecraft`, leave with Ctrl+B then D):

   ```
   whitelist add <each player>
   op <your name>
   ```

**Updating:** `git pull` in `posterity-mc`, then run the same `install-azure.sh` command again. It
rebuilds the plugins, updates Paper and the other plugins to what `versions.env` says, and
restarts. The world and every config file are kept.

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
it asks you to accept the EULA. Then connect Minecraft 26.2 to `localhost`. Type `stop` in the
server window to shut it down safely.

### Test checklist

Ops ignore the NPC limits, so test those while **not** op (`deop <name>` in the server window).
Use `op <name>` for admin commands.

- [ ] `/kingdom claim Test`: a Core is placed and 2 free settlers appear. Hire both (shift-right-click).
- [ ] Try to hire a 3rd NPC while not op: it's refused (2 per player).
- [ ] With a second account (or a friend on your LAN), `/kingdom addruler <them>` and fill the kingdom
      to 6, then try a 7th: it's refused (6 per kingdom).
- [ ] Put bread in an NPC's pantry chest (`/emp pantry <name>`); take it away and check that it stops working.
- [ ] `/emp house <name>`: pick a starter house and its site is marked where you stand. Build it
      (or `/emp house <name> self on` to have the NPC build it); once it's 90% done, the NPC moves in.
      Or look at a bed you built (with a door within 8 blocks) and run `/emp house <name>`.
- [ ] Builder: `/emp blueprints upload`, click the link (http://localhost:8101/...), drop a
      `.schem` file, then give it to a builder with `/emp build <builder> <blueprint>`.
- [ ] `/map`: opens the 3D planner in your browser.
- [ ] Voice chat: with the Simple Voice Chat mod installed in your game, press V to open its menu.
- [ ] `/spark tps` and `/spark profiler` with all NPCs working.
- [ ] `/chunky radius 500` then `/chunky start`: pre-generation runs.
