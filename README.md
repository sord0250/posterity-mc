# Posterity MC

Two Paper plugins for the Posterity server: **Posterity NPCs**, which turns villagers into
working NPC employees, and **Posterity Kingdoms**, a stripped-down way to mark whose base is
whose so those NPCs can be told apart. Neither plugin requires the other, but together a new
kingdom comes with two free NPCs to put to work.

Needs [Paper](https://papermc.io) **26.3** on **Java 25**. **WorldEdit** is strongly recommended
(builders read schematics with it, and NPC starter houses are only created when it's there). No
economy is needed: NPCs work for food and a home. Vault plus an economy plugin only matters if you
turn on the optional merchant market.

**Before merging:** `server/smoke-test.sh` builds both plugins and boots a real Paper server with them, failing on any
error from our code (GitHub runs it on every push too).

**Setting up a server:** see [`server/README.md`](server/README.md). One script installs everything
on a fresh Ubuntu VM (Paper, both plugins, WorldEdit, Simple Voice Chat, Chunky, a systemd service
and nightly backups), and the same script can build a creative test server for your own computer.

## Posterity Kingdoms

Claiming a kingdom is just planting a flag: one block becomes your kingdom's **Core**. There's
no territory to claim, nothing to buy or sell, and NPCs can build anywhere - a kingdom only
exists so NPCs can be sorted by whose base they belong to. Land claiming/protection may come
later as a separate feature.

| Command | What it does |
|---|---|
| `/kingdom claim <name>` | Claims the block you're standing on as your kingdom's Core. Your first kingdom's first two NPCs (with Posterity NPCs installed) spawn next to you, free to hire; until you give one a job, it wanders no more than 50 blocks from the Core. |
| `/kingdom info [kingdom]` | Shows a kingdom's owner, rulers and Core location. |
| `/kingdom addruler <player>` / `removeruler <player>` | Owner-only: puts another player in charge of the kingdom too (or removes them). A ruler can buy/hire NPCs that count as the kingdom's, same as the owner. |
| `/kingdom rename <name>` | Owner-only: gives the kingdom a new name. Its NPCs, rulers and flag stay; the old name stays reserved. Also a button on the kingdom screen. |
| `/kingdom movecore` | Owner-only: gives you a Core Mover. Place it and the Core moves there (the old one crumbles); the usual distance from other kingdoms still applies. Also a button on the kingdom screen. |
| `/kingdom leave` | A ruler (not the owner) gives up their place in the kingdom. |
| `/kingdom money <amount>` | **Admin-only stub.** Gives the sender money through Vault (does nothing without Vault and an economy). Standing in for a real economy until merchants and trading are built out. |
| `/kingdom delete [kingdom]` | Owner or admin: disbands a kingdom. |

Aliases: `/kd`, `/kingdoms`. Permissions: `posteritykingdoms.use` (default: everyone),
`posteritykingdoms.admin` (default: op).

## Posterity NPCs

Shift-right-click a grown-up villager (or `/employees hire <job>`) to hire it: the villager is
replaced by a skinned NPC that does a job - farming, chopping trees, mining, quarrying, building
from a schematic, smelting, ranching, trading, guarding, running courier routes between chests,
and more. Employees aren't paid: they eat food from a pantry chest (about a bread a day, and they
stop working when it runs out) and want a home (without one they work at 75% speed). They store
their work in regular chests or their own backpack. If Posterity Kingdoms is installed, a newly
hired NPC is automatically tagged with the kingdom its owner (or ruler) belongs to, so
`/employees info` shows which kingdom it's part of.

**Limits:** 2 NPCs per player and 6 per kingdom (kingdoms are shared with `/kingdom addruler`).
A new kingdom's founder gets 2 free settlers. Ops (`employees.admin`) ignore both limits.
NPCs rest, and don't eat, while nobody is online, unless their owner sets
`/employees away <name> work`.

Main commands (aliases `/emp`, `/staff`):

| Command | What it does |
|---|---|
| `/employees list` / `info <name>` | Lists your employees, or details on one. |
| `/employees hire <job>` | Hires the villager you're looking at. |
| `/employees fire <name>` | Lets an employee go (a former villager becomes one again). |
| `/employees area`, `storage`, `supply`, `filter` | Sets where an employee works and where it stores/pulls materials. |
| `/employees build`, `blueprints` | Builder jobs: assign a schematic to build. |
| `/employees skin`, `rename`, `herd` | Cosmetic and job-specific settings. |
| `/employees pause` / `resume` / `move` / `tp` | Pauses work, relocates, or teleports to an employee. |
| `/employees pantry <name>` | Sets the chest an employee takes its food from. |
| `/employees house <name>` | Picks a house for an employee and places it where you stand. |
| `/employees blueprints upload [name]` | Gives a link to a web page where you drop schematic files for your builders. |

A few related commands round things out: `/sort` (tidy nearby or virtual chests by category),
`/map` (sign in to the 3D build planner in your browser, plus a BlueMap web map if BlueMap is
installed), `/trades` (find villagers selling an item), `/guide` (walk, don't teleport, to a
warp/coordinate/employee).

The upload page and the planner come from the NPC plugin's own small web server (`web` in its
config, port 8101). It's on by default; on a real server set `web.public-url` to the server's
address (the install script does this) and open TCP port 8101.

## Building

Each plugin is its own Maven project:

```
cd plugins/posterity-npcs/source && mvn package
cd plugins/posterity-kingdoms/source && mvn package
```

Both need Java 25. The jars land in each project's `target/` folder. `server/build-server.sh`
builds them and puts them in a server folder for you.
