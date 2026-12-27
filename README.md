# Posterity MC

Two Paper plugins for the Posterity server: **Posterity NPCs**, which gives kingdoms citizens
and runs the **NPCBA** (NPC Banking Association: a bank that mints coins from diamonds and a guild
of workers you hire with them), and **Posterity Kingdoms**, a stripped-down way to mark whose
base is whose. Neither plugin requires the other, but together a new kingdom comes with its
first two citizens.

Needs [Paper](https://papermc.io) **26.3** on **Java 25**. **WorldEdit** is strongly recommended
(builders read schematics with it, and NPC starter houses are only created when it's there). No
economy plugin is needed: workers are paid in NPCBA Coins. Vault plus an economy plugin only
matters if you turn on the optional merchant market.

**Before merging:** `server/smoke-test.sh` builds both plugins and boots a real Paper server with them, failing on any
error from our code (GitHub runs it on every push too).

**Setting up a server:** see [`server/README.md`](server/README.md). One script installs everything
on a fresh Ubuntu VM (Paper, both plugins, WorldEdit, Simple Voice Chat, Chunky, BetterMending, a systemd service
and nightly backups), and the same script can build a creative test server for your own computer.

## Posterity Kingdoms

Claiming a kingdom is just planting a flag: one block becomes your kingdom's **Core**. There's
no territory to claim and nothing to buy or sell - a kingdom is a home for its citizens, and
NPCBA workers keep 150 blocks away from every kingdom's Core but their hirer's. Land claiming/protection may come
later as a separate feature.

| Command | What it does |
|---|---|
| `/kingdom claim <name>` | Claims the block you're standing on as your kingdom's Core. Your first kingdom's first two citizens (with Posterity NPCs installed) move in next to you. |
| `/kingdom info [kingdom]` | Shows a kingdom's owner, rulers, Core location and citizens (n/10), with an NPCBA button. |
| `/kingdom addruler <player>` / `removeruler <player>` | Owner-only: puts another player in charge of the kingdom too (or removes them). A ruler can invite and manage the kingdom's citizens, same as the owner. |
| `/kingdom rename <name>` | Owner-only: gives the kingdom a new name. Its citizens, rulers and flag stay; the old name stays reserved. Also a button on the kingdom screen. |
| `/kingdom movecore` | Owner-only: gives you a Core Mover. Place it and the Core moves there (the old one crumbles); the usual distance from other kingdoms still applies. Also a button on the kingdom screen. |
| `/kingdom leave` | A ruler (not the owner) gives up their place in the kingdom. |
| `/kingdom delete [kingdom]` | Owner or admin: disbands a kingdom. |

Aliases: `/kd`, `/kingdoms`. Permissions: `posteritykingdoms.use` (default: everyone),
`posteritykingdoms.admin` (default: op).

## Posterity NPCs

### Citizens

The people who live in your kingdom. They don't work: they sleep in their own bed, wander,
visit hangout spots in the evening, and tell you a bit of lore and the local gossip (who was
seen, who died, what the workers are up to, the weather, other kingdoms) when you right-click
them. Rulers also get **Manage**: rename, change skin, move to another bed, ask to leave.

- **Invite one:** shift-right-click a natural villager. It costs 16 bread and needs a free bed
  with a roof over it within 128 blocks of your Core. Up to 10 citizens per kingdom.
- Citizens only move and think while a player is within 64 blocks, and never keep chunks loaded.

### The NPCBA

**Coins.** An NPCBA Coin is a gold-tinted nether star (stacks to 64; the tint comes from a small
optional resource pack offered on join). Coins can't be crafted with, traded to villagers, or
picked up by mobs. 1 coin = 1 diamond.

**Bank.** `/npcba deposit` (survival only) mints coins from diamonds (1), diamond blocks (9),
ancient debris (2), netherite scrap (2), netherite ingots (8) and echo shards (2); renamed items
are refused. Up to 500 coins a week per player. Everyone gets 10 starter coins on first join.
Anything a worker leaves behind, and every refund, goes to your **mailbox** (`/npcba mailbox`).

**Guild.** The NPCBA keeps a roster of named workers (twice the players active in the last 14
days, 10 to 40), at least one per job, the rest following what people hire most. Hire one with
coins up front (`/npcba`, or the website it links to): pick a job and a size (Small 10 /
Medium 25 / Large 50 coins, or an exact amount; builders price per blueprint; farmers and
ranchers are hired by the day: Small 3 / Medium 7 / Large 14 days). You can have 2
contracts at a time. If no worker of that job is free you join its queue. The contract ends
when the work is done, when you cancel it, or after you've been offline for 7 days; unused
coins come back to your mailbox.

| Job | One coin buys |
|---|---|
| Lumberjack | 64 logs cut |
| Farmer | daily wage: 1 coin per Minecraft day on duty (up to 14 days a contract) |
| Miner | 64 ore blocks of coal, copper, redstone, lapis or quartz; 32 of iron or gold; 16 of emerald |
| Quarry | 256 blocks dug |
| Builder | 100 blocks placed |
| Smelter | 320 items smelted |
| Rancher | daily wage: 1 coin per Minecraft day on duty (up to 14 days a contract) |
| Trader | 32 trades (plus enchantment orders: 1 / 2 top level / 3 prized, charged only on success) |
| Courier | 1280 items carried |
| Bodyguard | 2 Minecraft days on duty |

Workers don't eat or need a house (they sleep on a bedroll at work), never mine diamond ore or
ancient debris, never pick up coins or bank materials, and never work within 150 blocks of another
kingdom's Core. They rest while the server is empty.

Main commands:

| Command | What it does |
|---|---|
| `/npcba` (`/bank`, `/coins`) | Your coins, contracts and mailbox, and a link to the NPCBA website. |
| `/npcba deposit` / `mailbox` | The deposit window / your mailbox. |
| `/npcba hire <job> <small\|medium\|large\|coins> [miner: ores...]` | Hires a worker (or queues for one). A miner can be told which ores to mine. |
| `/npcba start [worker]` | Tells a worker assigned to you to start where you stand. |
| `/npcba contracts` / `topup` / `cancel <worker>` | Manage your contracts. |
| `/npcba enchant <trader> <enchantment> [level] [stall]` | Asks a trader worker to reroll the librarian in that stall (only that one) until it sells it. |
| `/npcba admin give\|take\|info` | Admin: coins and the bank's books (minted vs spent). |
| `/employees list` / `info <name>` | Your workers and citizens. |
| `/employees area`, `storage`, `supply`, `filter`, `build`, `route` | Point a worker at its job. |

Ops (`employees.admin`) can still create NPCs out of thin air with `/employees hire <job>`.

**Shulker boxes:** right-click a shulker box in your inventory to open it without placing it (left-click
still picks it up). `shulker-boxes.open-from-inventory: false` in the config turns it off.

A few related commands round things out: `/sort` (tidy nearby or virtual chests by category),
`/map` (sign in to the 3D build planner in your browser, plus a BlueMap web map if BlueMap is
installed), `/trades` (find villagers selling an item), `/guide` (walk, don't teleport, to a
warp/coordinate/employee).

The NPCBA website, the upload page and the planner come from the NPC plugin's own small web server (`web` in its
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
