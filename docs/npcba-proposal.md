# Proposal: the NPCBA, residents and NPC contracts

**Goal:** a system that is simple for players, hard to abuse, and needs no upkeep from the admin.

**The problem it fixes:** NPCs are close to free forever. A hire costs some tools and 16 bread once, and
upkeep is about one bread a day, which a farmer NPC can grow itself. A lumberjack chops at player
speed all day, so one lumberjack filled a chest with logs in two days.

**The fix in one paragraph:** existing NPCs become **residents**. They live in your kingdom, keep their
names, skins and beds, and talk to you, but they don't work. Work is done by **workers** contracted from
the **NPC Banking Association (NPCBA)**, a guild with a website. You pay for a contract with **coins**, and
coins come only from handing the NPCBA materials that can't be farmed. Every log, ore or block placed
costs coins, priced at about the playing time the work would have taken you. Workers take the boring
work off your hands, but they never make the game easier than playing it.

---

## 1. What a player needs to know

1. Hand **diamonds, netherite or echo shards** to the bank with `/npcba deposit` to get **coins**.
2. `/npcba` gives you a link to the **NPCBA website**. Pick a worker, a job and how much work you want,
   and pay up front.
3. Back in the game, click **[Start here]** where you want them to work. They arrive, work through the
   contract, then hand over their backpack and leave. If you cancel, you get back whatever wasn't used.
4. You can have **2 workers** at a time.
5. Your kingdom can have up to **10 residents**. Shift-right-click a villager and offer it a bed and some
   bread to move in. Right-click a resident to talk to it.

That's the whole system.

---

## 2. Decisions

| Question | Decision | Why |
|---|---|---|
| Physical coins or bank balance? | **Balance only.** No coin item. | The website can only spend a balance. A balance can't be duplicated by an item dupe bug, lost in lava or stolen from a chest. |
| What the bank buys | **Diamonds, ancient debris, netherite scrap and ingots, echo shards** | None of these can be farmed, and our workers are never allowed to collect them (see 4.7). |
| Fixed or market prices? | **Fixed.** | Coins are spent only on contracts, at fixed prices, so they can't lose value over time. Nothing for the admin to tune, and no outside price feed that can break. |
| How abuse is limited | **Prices that cost about the same playing time as doing the work yourself**, plus a **weekly deposit cap** (1,000 coins) | Workers never make the game easier than playing it. The cap limits what a dupe bug that slips through can earn. |
| Rent by time or pay per job? | **Per unit of work** (per log, ore, block placed...), prepaid | Pay grows with output, which is exactly what was broken. A builder's price follows the size of the build. |
| How workers end | Quota reached, cancelled, or renter away 7 days | Ends on its own and refunds itself. Nobody has to clean up. |
| Worker food and houses | **None.** Workers sleep on a bedroll at their work site. | Bread upkeep cost almost nothing. Wages replace it. |
| What a resident is | **The same player-shaped NPC as today**, with no job | Keeps skins and names. Reuses the existing code for homes, sleep, hangouts and personalities. Avoids vanilla villager side effects (breeding, iron golems, raids). |
| Resident cap | **1 per bed, at most 10 per kingdom** | Easy to understand, and caps server load. |
| Do residents trade or eat? | **No and no.** One-time bread to move in. | They just live there. Nothing to farm from them, nothing to maintain. |
| Where hiring happens | **Website** to choose and pay. **Game** to deposit and to choose the work spot. | Items and places only exist in the game. Everything else is easier on a page. |
| Guild size | **2 × active players**, max 40 | Everyone can always get their 2. The 40 cap protects the server. |
| Workers working while nobody is online | **No.** "Away mode" is removed. | Saves the server's resources and is one less setting to explain. |
| Player-to-player payments | **Yes,** `/npcba pay` | Lets players trade. It can't create coins, so it can't be abused for free money. |

---

## 3. The bank

### 3.1 Coins and what the bank pays

| Item | Coins |
|---|---|
| Diamond | 10 |
| Block of diamond | 90 |
| Ancient debris | 15 |
| Netherite scrap | 15 |
| Netherite ingot | 60 |
| Echo shard | 15 |

**Every price is measured in a player's time,** using a player with good gear, because that's who will use
the bank most. **A Fortune III pickaxe gets about 50 diamonds an hour** (somewhere between 40 and 60). So:

- **1 diamond is about 72 seconds of play.**
- **10 coins = 1 diamond, so 1 coin is about 7 seconds of play.**

Each of the other materials is priced by how long it takes to get compared with diamonds:
- **Ancient debris:** about 30 an hour with bed mining, and Fortune doesn't help, so about 1.5 diamonds.
- **Netherite scrap:** the same as the debris it smelts from.
- **Netherite ingot:** 4 scrap. The gold in it isn't paid for, because gold is farmable.
- **Echo shards:** about 25 an hour looting an ancient city. Cities run out and the Warden is a risk, so
  they're rounded down a little.

A player without Fortune finds about 20 diamonds an hour, so contracts cost them about 2.5 times as much
playing time. That's fine: workers get cheaper as you progress.

Why these items and nothing else:
- **Quartz**: piglins give it in exchange for gold, and gold farms are easy.
- **Emeralds**: villager trading makes them without limit.
- **Iron, gold, copper, redstone, lapis, amethyst**: all have mob or villager farms.
- **Diamonds, ancient debris and echo shards** come only from mining or one-time loot chests. Each is
  real time spent playing.

### 3.2 Weekly cap
- Each player can turn in up to **1,000 coins' worth a week**, counted over the last 7 days rather than
  resetting on a fixed day. That's 100 diamonds, about 2 hours of Fortune mining.
- Prices are set so a player pays roughly the time the work would have taken them (4.3), so the cap isn't
  what keeps contracts fair. It's a safety limit: it caps what a dupe bug or an unforeseen trick could earn.
- Past the cap the deposit window refuses the items and says when there's room again. Players keep their
  diamonds for next week.
- Players see this as a bar on the website and in the deposit window: "320 / 1000 this week".

### 3.3 Depositing
- `/npcba deposit` opens a 3-row window anywhere. Put items in and the bottom row shows their value.
  **Confirm** takes them, **Cancel** or closing the window gives them back.
- Items that aren't bank materials, or that have been renamed, go straight back.
- **Survival only.** The window refuses players in creative or spectator mode, so nobody can turn
  creative diamonds into coins.

### 3.4 Other money rules
- **Starter grant:** every player gets **100 coins** once, the first time they use `/npcba`. That pays for
  a first small contract.
- `/npcba pay <player> <amount>` moves coins between players.
- Every change to a balance is recorded with time, amount and reason. The last 100 per player show on
  the website.
- `/npcba admin give|take <player> <amount>` is for fixing mistakes only. The system never needs it.

---

## 4. Guild workers and contracts

### 4.1 The roster
- The NPCBA keeps a **roster of named workers**. Each has a name, a skin and a personality, kept for life.
  Each works for one player at a time, so players get to know "Bram the lumberjack".
- **Roster size = 2 × active players, at least 6, at most 40.** A player is active if they joined in the
  last 14 days, which the server already tracks. The roster resizes once a day. New workers get a random
  name, skin and personality. Extra workers leave only when they're free.
- Free workers **don't exist in the world**, so they cost the server nothing.
- There's no job attached to a worker. Any worker can take any job.

### 4.2 Limits
- **2 contracts per player** at once. This replaces both of today's caps (2 per player, 6 per kingdom).

### 4.3 Prices

Each job is charged by a counter the plugin already keeps (`Employee.Stats`).

| Job | You pay | Counted from |
|---|---|---|
| Lumberjack | 1 coin per 2 logs | `logsCut` |
| Farmer | 1 coin per 4 crops | `cropsHarvested` |
| Miner | 1 coin per ore | `oresMined` |
| Quarry | 1 coin per 5 blocks | `blocksMined` |
| Builder | 1 coin per 10 blocks placed or repaired | `blocksPlaced` + `blocksRepaired` |
| Smelter | 1 coin per 32 items | `itemsSmelted` |
| Rancher | 1 coin per animal bred, culled or sheared | `animalsBred` + `animalsCulled` + `sheepSheared` |
| Trader | 1 coin per 2 trades | `tradesMade` |
| Courier | 1 coin per 128 items moved | `itemsMoved` |
| Guard / Bodyguard | 10 coins per Minecraft day on duty | time spawned and not resting |

**How these were set: a contract costs about the same playing time as doing the work yourself.** That's
mining time, at 1 coin = 7 seconds, compared with the time the work would take a player with good tools:

| Work | A player with good tools does about | Time per unit | Price |
|---|---|---|---|
| Chopping (Efficiency axe, tree farm) | 1,000 logs/hour | 3.6 s | 2 logs per coin |
| Harvesting and replanting | 2,000 crops/hour | 1.8 s | 4 crops per coin |
| Caving for ores | 500 ore blocks/hour | 7 s | 1 ore per coin |
| Digging stone (Efficiency V) | 2,500 blocks/hour | 1.4 s | 5 blocks per coin |
| Placing blocks from a schematic | 2,400 blocks/hour | 1.5 s | 5 per coin at cost, **10 per coin after the builder discount** |
| Loading and emptying furnaces | a few seconds a stack | ~0.2 s | 32 items per coin |
| Breeding, culling or shearing | ~7 s an animal | 7 s | 1 per coin |

**Why a worker is still worth hiring at roughly the same cost:**
- You swap boring work (chopping, digging stone) for the more fun kind (mining diamonds, exploring).
- The work happens while you're doing something else, and two workers can run at once.

**The builder is half price** because its output can't flood the economy. It only places blocks you
already gathered, so collecting the materials, which is most of a build, is still yours to do.

**What things cost now (old price → new):**

| | Before | Now |
|---|---|---|
| What 1 diamond buys from a lumberjack | 80 logs | **20 logs** |
| A stack of logs | 8 coins (under 1 diamond) | **32 coins (about 3 diamonds)** |
| 512 logs | 64 coins | **256 coins** (about 30 min of Fortune mining for 30 min of chopping) |
| A 12,000-block build | 480 coins | **1,200 coins** (about 2.4 h of mining for 5 h of placing) |
| A 9×9 quarry hole, 32 deep (2,592 blocks) | 108 coins | **518 coins** |
| Most logs a player can buy in a week (the cap all spent on lumberjacks) | ~4,000 | **~2,000 (about 31 stacks)** |

For comparison, the current lumberjack produces roughly 12,000 logs a week (a double chest every two
days), for one bread a day.

### 4.4 A contract from start to finish
1. **Buy (website):** pick a job, then a size: Small, Medium or Large (100, 250 or 500 coins), or type a
   quota ("1,000 logs"). Then pick a worker, or take the first free one.
   - **Builders:** you pick one of your uploaded blueprints, and the price is its block count with air
     left out. That's the most it can cost: you pay only for blocks actually placed, and any block already
     in place is refunded at the end.
   - The **minimum contract is 20 coins.**
   - The coins leave your balance at once and are **held by the bank** for this contract.
2. **Start (game):** a chat message says "Bram is ready. Stand where he should work and click
   **[Start here]**" (also `/npcba start`). The worker appears there, using the job's usual default area
   and storage. A worker with nowhere to deliver already sets down a chest. Every existing command still
   works on it (`/employees area`, `storage`, `filter`, `build`...).
3. **Work:** every few seconds the plugin reads the worker's counters and charges any increase against the
   held coins. The website shows a progress bar ("312 / 512 logs").
4. **End:** when the quota is used up, when you cancel (website or `/npcba cancel <name>`), or when you
   haven't been online for 7 days:
   - The worker finishes its current step, puts its backpack in its storage, and anything that doesn't
     fit goes to your **mailbox** (4.6).
   - **Unused coins are refunded.**
   - The worker walks off and disappears, and goes back on the roster.
5. **Top up:** add coins to a running contract from the website. Good for a builder whose build grew.

A worker may do slightly more than the quota before the next check notices. That extra is free.

### 4.5 Life on the work site
- **No food and no house.** The pantry and the homeless slowdown don't apply to workers.
- **Workday:** the existing schedule (work, evening, night).
- **Evening:** walks to the kingdom's hangout spot if one is within 150 blocks, which the existing
  hangouts code already checks. Otherwise it stays at camp.
- **Night:** sleeps on a **bedroll** at a free spot in its work area. The bedroll is a display entity
  that looks like a flat hay bale, not a real block, and the worker lies on it using the sleeping pose
  employees already use. It disappears in the morning. Because it isn't a block:
  - there's nothing to clean up after a crash
  - nobody can break it for free hay
  - it doesn't explode in the Nether
  - it gets around land claims
- **Visible marker:** workers' names show `[NPCBA]`.
- Rest when the server is empty, as now. Contracted workers' chunks stay loaded while players are on, as now.

### 4.6 The mailbox
`/npcba mailbox` is a list of items the plugin is holding for you: leftovers from finished contracts, and
everything returned when your NPCs moved over. Take things out whenever you like. Nothing is ever dropped
on the ground or deleted.

### 4.7 Workers never collect bank materials
Otherwise a worker could mine diamonds to pay for itself, and coins would come from free labour.
- **Miner:** diamond ore and ancient debris are taken out of every target list. It walks past them.
- **Quarry:** leaves those blocks in place and digs around them. You can mine them yourself.
- **Builder:** if one is in the way of a build, it's removed without dropping anything.
- No other job can get these items.

---

## 5. Residents

### 5.1 What they are
An Employee with a new job, **`RESIDENT`**, whose work is simply living. Everything that already exists
keeps working:
- name, skin and personality
- going home and sleeping in a bed
- hangout spots
- personality distractions such as smelling flowers or chatting

They don't trade, eat or work.

### 5.2 Getting residents
- **Existing NPCs** become residents automatically (section 7).
- **New ones:** shift-right-click a natural villager and choose **Invite to live here**. This replaces
  choosing a job. It costs:
  - **16 bread**, once
  - **an unclaimed bed** in a house in your kingdom, within 128 blocks of the Core. The NPC Homes catalog
    and "use a bed I built" already handle finding one.

  The villager turns into a resident with a random skin and name, which you can change, as hiring works
  today.
- **The 2 free settlers** a new kingdom gets become its first 2 residents.
- **Cap:** one per bed, **at most 10 per kingdom**.
- You need a kingdom to invite residents.
- **Ask to leave** turns a resident back into a villager, as firing does today.

### 5.3 Daily life
- **Day:** wanders near home, visits a hangout spot now and then, walks over to chat with another
  resident, and gets distracted by its personality.
- **Evening:** gathers at the kingdom's hangout spots.
- **Night:** sleeps in its own bed.

### 5.4 Talking to them
Right-click a resident (anyone can) to open a dialog, using the Paper dialog windows we already use:
- A header with name, trait and a lore line.
- Buttons:
  - **Any news?** gives a gossip line.
  - **Tell me about yourself** gives lore.
  - **Manage** (rename, skin, home, ask to leave) is shown only to the kingdom's rulers.
  - **Goodbye**.

**Lore**, rolled once and kept:
- where they grew up, from the biome of the villager's village ("Grew up in a desert village")
- what they used to do: the villager's profession, or for migrated NPCs their old job ("Spent two years
  felling trees for you. Doesn't miss it.")
- one quirk from a list

**Gossip** is built from things that really happened, filled into templates in `gossip.yml`. The plugin
ships with plenty, so nobody has to write any:
- **Your kingdom's contracted workers:** "Bram has cut 300 logs out east."
- **Other residents:** "Fern's off smelling flowers again."
- **Your kingdom's players:** last seen, recent deaths (a new death listener keeps the last 20 per kingdom
  in memory).
- **Other kingdoms, by name only:** founded, renamed, their resident count. Never coordinates.
- **World:** weather, full moon, raids.
- **The NPCBA:** "The guild has four workers free today."

Directions are only ever vague ("out east"), so gossip can't be used to find someone's base.

### 5.5 Server cost
- An idle resident costs much less than a working employee. The expensive parts today are area scans,
  builder path searches and chunks kept loaded, and residents do none of them.
- **Residents never keep chunks loaded.** When their chunk unloads they're held and come back when it
  loads, which is how unloaded employees already work.
- **Residents only think when a player is within 64 blocks.** Otherwise they stay put, or keep sleeping.
- At 10 kingdoms × 10 residents, almost none are thinking at any moment. Check with
  [spark](https://spark.lucko.me) when testing release 3.

---

## 6. The NPCBA website

Built into the plugin's existing web server (port 8101), with the same sign-in as `/map`: `/npcba` gives a
one-time link that opens a session. No new server and no new login.

| Page | Shows / does |
|---|---|
| **Account** | Balance, the weekly deposit bar, history |
| **Roster** | Every worker: skin head, name, personality, free or busy, and who has them |
| **Hire** | Job, then size, then live price, then worker, then **Pay**. Builders choose from your uploaded blueprints. |
| **My contracts** | Progress bar, coins used and left, **Top up**, **Cancel** |
| **My kingdom** | Your residents with their lore (release 4) |

**Security:**
- The site only **asks**. Each request runs on the game's main thread, which checks the balance, the
  2-contract limit and that the worker is free. This also stops two people taking the same worker at once.
- Requests that spend money need the session cookie (SameSite=Strict) **and** a custom header, which stops
  other websites from making requests on a player's behalf.
- Limit of one hire every 5 seconds per player.

---

## 7. Moving existing NPCs over (automatic, once)

On the first start of the new version, for each existing employee:
1. **All its items go to the owner's mailbox:** backpack, tools, armour, held item and food store as
   bread. Nothing goes on the ground.
2. It becomes a **resident** with the same name, skin, personality, bed or house, and kingdom. Its lore
   says what job it used to do.
3. Kingdoms already over 10 keep everyone, but can't invite more until they're under 10.
4. NPCs of players with no kingdom become residents that stay by their bed and join the kingdom when the
   owner founds or joins one.
5. Every player who had NPCs gets the 100-coin starter grant, plus a chat message on their next join
   explaining the change and linking to `/npcba`.

A flag in the data stops this from running twice.

---

## 8. Code changes

### Posterity NPCs: new
- `bank/Bank.java`: balances, deposit values, 7-day cap, history, admin commands.
  - Saved to `bank.yml` by writing a temporary file and renaming it, never written over in place.
  - Saved on every change, at most once a second, off the main thread.
- `bank/DepositMenu.java`, `bank/Mailbox.java`, `bank/NpcbaCommand.java` (`/npcba`: link, `deposit`,
  `pay`, `start`, `cancel`, `mailbox`, `admin`).
- `guild/Roster.java`: worker identities and daily resizing. Free workers live in `roster.yml`, not as
  Employees.
- `guild/Contract.java`, `guild/Contracts.java`: start, billing check every 5 s, end, refund, 7-day
  abandon rule. Charges go into `Ledger` as wages so the existing reports show them.
- `guild/Pricing.java`: the job, counter and rate table from the config.
- `job/ResidentJob.java`: day, evening and night life (built from `Distractions`, `Hangouts`, `HomeWork`).
- `job/Bedroll.java`: the display entity and sleeping pose at night.
- `resident/Talk.java`, `resident/Gossip.java`, `resident/Lore.java`, plus `gossip.yml` and `lore.yml`
  in resources.
- `Migration.java`: section 7.
- Web: an NPCBA page and `/api/npcba/{account,roster,quote,hire,contracts,topup,cancel}` in `WebServer`.

### Posterity NPCs: changed
- `Employee`: new fields: kind (resident or worker), contract id, lore lines.
- `JobType`: add `RESIDENT`, which can't be chosen as a job.
- `EmployeeManager`:
  - Replace both caps with "2 contracts per player" and "10 residents per kingdom".
  - Chunk tickets only for contracted workers.
  - "Fire" on a worker cancels its contract.
  - "Fire" on a resident becomes "ask to leave".
- `VillagerHiring`: shift-click offers **Invite to live here** instead of a job.
- `Worker`:
  - Skip the hunger and homeless checks for workers.
  - Residents only think with a player within 64 blocks.
  - The bedroll at night.
- `MinerJob`, `QuarryJob`, `BuilderJob`: section 4.7.
- `config.yml`:
  - Add `npcba:` and `residents:` sections (section 10).
  - Remove `max-employees-*`, `hiring:`, `food:` and `jobs.*.hire-items`.
- Commands: remove `/employees hire`, `pantry` and `away`. `/employees list` shows residents and workers
  separately.

### Posterity NPCs: removed
- `HireCost`, `HireDialog`, `HireMenu` (replaced by the invite dialog and the website), the `Food` upkeep
  and pantry, and away mode.

### Posterity Kingdoms
- Settlers become residents through `EmployeesBridge`.
- The kingdom menu shows **Residents n / 10** and an **NPCBA** button.
- Remove the `/kingdom money` admin stub. The Vault merchant market is left alone and stays off.

### Docs
- README: replace the hiring, food and limits sections.
- `server/TESTING.md`: add bank, contract, resident and migration checks.

---

## 9. Abuse checklist

| Abuse | Prevented by |
|---|---|
| Duplicating coins | Coins aren't items, so there's nothing to duplicate. |
| Duplicating diamonds, then depositing | Fix the known dupes first (release 1). The weekly cap limits what any dupe we miss can earn. |
| Workers mining diamonds to pay themselves | Workers never collect bank materials (4.7). |
| Creative-mode diamonds | Depositing is survival-only. |
| Hoarding workers | 2 per player. Contracts end after 7 days away. |
| Paying for work that never happens | Pay per unit. Unused coins are refunded. |
| Builder quote too high | You only pay for blocks placed. |
| Alt accounts | Each alt has to mine its own diamonds, so it's not free money. Alts can make the roster a little bigger, but never past 40. |
| Websites making requests for a signed-in player | SameSite cookie and a custom header. |
| Two players grabbing the same worker | Every hire is checked on the main thread. |
| Residents as a farm | They don't work, trade, breed or spawn golems. |
| Finding bases through gossip | Other kingdoms by name only. Directions are vague. |

---

## 10. Config defaults

These are good defaults. The admin never has to change them.

```yaml
npcba:
  values: {DIAMOND: 10, DIAMOND_BLOCK: 90, ANCIENT_DEBRIS: 15, NETHERITE_SCRAP: 15, NETHERITE_INGOT: 60, ECHO_SHARD: 15}
  weekly-deposit-cap: 1000
  starter-grant: 100
  max-contracts-per-player: 2
  min-contract: 20
  contract-sizes: [100, 250, 500]
  abandon-after-days: 7
  roster: {per-active-player: 2, min: 6, max: 40, active-days: 14}
  prices:                         # 1 coin buys `per` units
    lumberjack: {per: 2,   counts: [logs]}
    farmer:     {per: 4,   counts: [crops]}
    miner:      {per: 1,   counts: [ores]}
    quarry:     {per: 5,   counts: [mined]}
    builder:    {per: 10,  counts: [placed, repaired]}
    smelter:    {per: 32,  counts: [smelted]}
    rancher:    {per: 1,   counts: [bred, culled, sheared]}
    trader:     {per: 2,   counts: [trades]}
    courier:    {per: 128, counts: [moved]}
    guard:      {per-day: 10}
residents:
  max-per-kingdom: 10
  invite-cost: {BREAD: 16}
  bed-within-core: 128
  think-radius: 64
```

---

## 11. Build order

Each release can be played on its own.

1. **Release 1: fix what would break a currency.** All of these are in `posterity-issues.xlsx`; check
   which are still open first.
   - H01 (`/sort` undo duplicates items)
   - M19 (virtual chests crash dupe)
   - H02 (courier empties any chest)
   - H03 (land protection fails open)
   - H04 and L31 (firing loses items; migration uses the same path)
   - L28 (creative free hire)
   - H05, H06, M18 (web server; the bank will live there)
   - H07, M17 (kingdom hijack and caps)
   - L32 (ledger saved unsafely)

   *Until then:* lower `jobs.*.work-speed` to 0.4 in `config.yml` and `/employees reload`. No code needed.
2. **Release 2: the bank.** Balances, deposit, pay, starter grant, website Account page. Players can start
   saving coins before contracts exist.
3. **Release 3: residents, the guild and migration, together.** Shipping them together means there's
   never a stretch where existing NPCs are gone and there's no way to get workers. Run the smoke test and
   a spark profile with ~100 residents.
4. **Release 4: polish.** Resident friendships (who they spend time with), the My kingdom page, more gossip
   templates.
