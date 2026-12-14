# Proposal: the NPCBA, citizens and NPC contracts

**Goal:** a system that is simple for players, hard to abuse, and needs no upkeep from the admin.

**The problem it fixes:** NPCs are close to free forever. A hire costs some tools and 16 bread once, and
upkeep is about one bread a day, which a farmer NPC can grow itself. A lumberjack chops at player
speed all day, so one lumberjack filled a chest with logs in two days.

**The fix in one paragraph:** existing NPCs become **citizens**. They live in your kingdom, keep their
names, skins and beds, and talk to you, but they don't work. Work is done by **workers** contracted from
the **NPC Banking Association (NPCBA)**, a guild with a website. You pay with **NPCBA coins**, a real item
the bank makes, and the bank only makes them in exchange for materials that can't be farmed. Every log,
ore or block placed costs coins, priced at about the playing time the work would have taken you.
Workers take the boring work off your hands, but they never make the game easier than playing it.

---

## 1. What a player needs to know

1. Hand **diamonds, netherite or echo shards** to the bank with `/npcba deposit` and get **coins**: a real
   item. **1 coin = 1 diamond.**
2. `/npcba` gives you a link to the **NPCBA website**. Pick a job and how much work you want. The site
   takes the coins **from your inventory**, so you need to be online with the coins on you.
3. Back in the game, click **[Start here]** where you want them to work. They arrive, work through the
   contract, then hand over their backpack and leave. If you cancel, you get back the coins that weren't
   used.
4. You can have **2 workers** at a time.
5. Your kingdom can have up to **10 citizens**. Shift-right-click a villager and offer it a bed and some
   bread to move in. Right-click a citizen to talk to it.

That's the whole system.

---

## 2. Decisions

| Question | Decision | Why |
|---|---|---|
| Physical coins or bank balance? | **Physical coins.** The website reads and takes them from your inventory while you're online. | They feel real: you can carry them, store them, hand them to a friend or lose them. The website still works. |
| How much is a coin worth? | **1 coin = 1 diamond** | Easy to remember. Keeps the amounts small: a large build is about 2 stacks of coins, not 20. |
| What the bank buys | **Diamonds, ancient debris, netherite scrap and ingots, echo shards** | None of these can be farmed, and our workers are never allowed to collect them (see 4.7). |
| Fixed or market prices? | **Fixed.** | Nothing for the admin to tune, and no outside price feed that can break. |
| How prices are set | **About the same playing time as doing the work yourself** | Workers never make the game easier than playing it. |
| Limit on new coins | **100 coins a week per player** from deposits and quests together | A safety limit on what a dupe bug or an unforeseen trick could earn. |
| Rent by time or pay per job? | **Per unit of work** (per log, ore, block placed...), prepaid | Pay grows with output, which is exactly what was broken. A builder's price follows the size of the build. |
| Do workers have set jobs? | **Yes.** Each worker has one trade. **The mix of jobs follows what players hire most.** | It feels like a real guild. If everyone wants lumberjacks, there are more lumberjacks. |
| How workers end | Quota reached, cancelled, or renter away 7 days | Ends on its own and refunds itself. Nobody has to clean up. |
| Worker food and houses | **None.** Workers sleep on a bedroll at their work site. | Bread upkeep cost almost nothing. Wages replace it. |
| What a citizen is | **The same player-shaped NPC as today**, with no job | Keeps skins and names. Reuses the existing code for homes, sleep, hangouts and personalities. Avoids vanilla villager side effects (breeding, iron golems, raids). |
| Citizen cap | **1 per bed, at most 10 per kingdom** | Easy to understand, and caps server load. |
| Citizen menu | **Only the essential buttons** | Nobody should have to learn a menu to talk to a citizen. |
| Do citizens trade or eat? | **No and no.** One-time bread to move in. | They just live there. Nothing to farm from them, nothing to maintain. |
| Guild size | **2 × active players**, at least 10, at most 40 | Everyone can get their 2. The 40 cap protects the server. |
| Workers working while nobody is online | **No.** "Away mode" is removed. | Saves the server's resources and is one less setting to explain. |
| Working near other kingdoms | **Not allowed** within 150 blocks of another kingdom's Core | Stops anyone hiring a quarry to dig through a neighbour's base. |

---

## 3. The bank and coins

### 3.1 The coin
- **What it looks like:** a **gold-tinted nether star** called **NPCBA Coin**, with the lore line
  *"Minted by the NPCBA"*, in stacks of 64. Underneath it's a nether star item.
- **The tint comes from a tiny resource pack that the plugin builds and serves itself** (3.2). Natural
  nether stars look exactly as they do now.
- **Players who turn the pack off** see an ordinary nether star with the coin's name and lore. It still
  works as a coin.
- **Telling coins and real stars apart:**
  - Survival players can rename an item in an anvil but can't add lore, so the lore line marks a real
    coin.
  - The bank goes by a hidden tag that survival players can't add, so a real nether star renamed "NPCBA
    Coin" is never accepted.
  - A real nether star is never treated as a coin, and the bank won't take one as a deposit.
- **It can't be used as anything but money.** The plugin blocks it from:
  - crafting, so no beacon made from coins
  - anvils and smithing tables
  - villager trading
  - being picked up by mobs
  - Nether stars have no other uses, so this list is shorter than it would be for a gold item.
- **Like every nether star it survives explosions.** It still burns in lava.
- **It's an ordinary item otherwise.** It goes in chests and ender chests, through hoppers and in
  shulker boxes. You can drop it, give it away or trade it. It's dropped when you die and burns in lava,
  like any item.
  - With no land claims on the server, coins in an ordinary chest can be stolen. The **ender chest** is
    the safe place for them.

### 3.2 The resource pack (tints the coin only)
- **What's in it:** one file, `assets/minecraft/items/nether_star.json`, and no images at all. It tells the
  game:

  > A nether star whose custom model data says `npcba_coin` is drawn with a gold tint. Every other nether
  > star is drawn as normal.

  The tint is applied in the game, over the vanilla nether star picture, so there's no texture to draw or
  keep up to date.
- **The coin item** is a nether star carrying the string `npcba_coin` in its custom model data. Natural
  nether stars never have that, so they're untouched.
- **Delivery:**
  - The plugin builds the pack when the server starts and serves it from its existing web server
    (port 8101).
  - It offers the pack to each player when they join, using Paper's resource-pack prompt.
  - It's **optional**, so nobody is kicked for declining it.
  - The admin sets up nothing: no hosting, no `server.properties` changes.
- **After a Minecraft update:**
  - The pack declares a wide range of supported versions.
  - If a future version changes the pack format, players get a "made for an older version" notice and the
    pack still loads. Fixing that is a one-number change in the plugin.
  - At worst, the coin is shown as a plain nether star until then.

### 3.3 What the bank pays

| Item | Coins |
|---|---|
| Diamond | 1 |
| Block of diamond | 9 |
| Ancient debris | 2 |
| Netherite scrap | 2 |
| Netherite ingot | 8 |
| Echo shard | 2 |

**Every price is measured in a player's time,** using a player with good gear. **A Fortune III pickaxe
gets about 50 diamonds an hour** (somewhere between 40 and 60), **so 1 coin = 1 diamond ≈ 72 seconds of
play.**
- **Ancient debris:** about 30 an hour with bed mining, and Fortune doesn't help, so about 2 diamonds'
  worth of time.
- **Netherite scrap:** the same as the debris it smelts from.
- **Netherite ingot:** 4 scrap. The gold in it isn't paid for, because gold is farmable.
- **Echo shards:** about 25 an hour from ancient city chests, so about 2 diamonds' worth.

A player without Fortune finds about 20 diamonds an hour, so contracts cost them about 2.5 times as much
playing time. That's fine: workers get cheaper as you progress.

Why these items and nothing else:
- **Quartz**: piglins give it in exchange for gold, and gold farms are easy.
- **Emeralds**: villager trading makes them without limit.
- **Iron, gold, copper, redstone, lapis, amethyst**: all have mob or villager farms.
- **Diamonds, ancient debris and echo shards** come only from mining or one-time loot chests. Each is
  real time spent playing.

### 3.4 Weekly limit on new coins

> **Changed after launch:** the limit is now **500** coins a week (`npcba.weekly-limit`), and contract
> prices were cut (see 4.3).
- Each player can receive up to **100 new coins a week**, from deposits and quests combined, counted
  over the last 7 days rather than resetting on a fixed day. That's about 2 hours of Fortune mining.
- Prices already cost about the time the work would have taken you (4.3), so the limit isn't what keeps
  contracts fair. It's a safety limit: it caps what a dupe bug or an unforeseen trick could earn.
- Past the limit the deposit window refuses the items and says when there's room again. Players keep
  their diamonds for next week.
- The deposit window and the website show it as a bar: "32 / 100 this week".
- Coins changing hands between players don't count. Only new coins from the bank do.

### 3.5 Depositing
- `/npcba deposit` opens a 3-row window anywhere. Put items in and the bottom row shows what you'll get.
  **Confirm** takes them and gives you coins, **Cancel** or closing the window gives them back.
- Items that aren't bank materials, or that have been renamed, go straight back.
- If your inventory is full, the coins go to your mailbox (4.6).
- **Survival only.** The window refuses players in creative or spectator mode, so nobody can turn
  creative diamonds into coins.

### 3.6 Paying
- **On the website:** the site shows "Coins on you: 37". When you pay, the server takes the coins from
  your **inventory** and holds them for the contract.
  - You must be online. Coins in chests, ender chests or shulker boxes don't count. Take them out first.
  - If you're offline, the site says "Join the server with your coins to pay."
- **Refunds** come back as coins: into your inventory if you're online and have room, otherwise into your
  mailbox.
- **Between players:** hand coins over, drop them, or trade them. No command is needed.

### 3.7 Other money rules
- **Starter coins:** every player gets **10 coins** once, the first time they use `/npcba`. That pays for
  a first small contract.
- **Dupe alarm:** the bank counts every coin it makes and every coin spent on contracts. If more coins
  are ever spent than were made, someone has duplicated coins. Admins are told when they join and it's
  logged. Nothing is needed from the admin until that happens.
- `/npcba admin give|take <player> <amount>` is for fixing mistakes only. The system never needs it.

---

## 4. Guild workers and contracts

### 4.1 The roster
- The NPCBA keeps a **roster of named workers**. Each has a name, a skin, a personality and **one job**:
  "Bram, lumberjack". Each works for one player at a time, so players get to know them.
- **Roster size = 2 × active players, at least 10, at most 40.** A player is active if they joined in
  the last 14 days, which the server already tracks.
- Free workers **don't exist in the world**, so they cost the server nothing.

### 4.2 The job mix follows demand
- **Every job always has at least 1 worker.** The rest are split by **demand**: how many contracts for
  that job were started, or wait-listed, in the last 14 days.
  - Example: 20 workers, with lumberjacks wanted three times as often as smelters, could give
    6 lumberjacks and 2 smelters.
- **Workers retrain, they don't disappear.** When a worker comes back free and its job has more workers
  than it needs, it switches to the job that's most short. It keeps its name, skin and personality.
  - Its lore notes the change ("Used to work the furnaces; took up the axe last spring"), and citizens
    gossip about it.
- **Only free workers retrain.** Nobody's contract is interrupted.
- **Waiting list:** when every worker for a job is busy, you can join that job's queue.
  - You pay when you join, and the coins are held.
  - The next free worker of that job, or one that retrains into it, is assigned to the first person in
    the queue, who is told in chat.
  - Leaving the queue refunds the coins.
  - Joining a queue also counts as demand, so busy jobs grow.

### 4.3 Prices

> **Changed after launch (December 2026): prices were cut.** Charging the full time the work would
> take you made hiring cost as much as doing it yourself, and players found that too steep. Per coin
> now: lumberjack **64 logs**; miner **64 ore blocks** of coal, copper, redstone, lapis or quartz, **32**
> of iron or gold, **16** of emerald (`npcba.miner-ores`); quarry **256 blocks**; builder 100 blocks
> (unchanged); smelter 320 items (unchanged); trader **32 trades**; courier 1,280 items (unchanged);
> guard **2 Minecraft days**; farmer and rancher **1 coin a day**; enchantment orders **1 / 2 / 3**.
> The weekly limit went from 100 to **500** coins (3.4). The reasoning below is the original one.
Each job is charged by a counter the plugin already keeps (`Employee.Stats`).

| Job | 1 coin buys | Counted from |
|---|---|---|
| Lumberjack | 20 logs | `logsCut` |
| Farmer | **daily wage:** 1/3 of a Minecraft day on duty (3 coins a day, at most 14 days a contract; see below) | time on duty |
| Miner | 10 ores | `oresMined` |
| Quarry | 50 blocks dug | `blocksMined` |
| Builder | 100 blocks placed or repaired | `blocksPlaced` + `blocksRepaired` |
| Smelter | 320 items smelted | `itemsSmelted` |
| Rancher | **daily wage:** as the farmer | time on duty |
| Trader | 20 trades, or an enchantment order (4.8) | `tradesMade` |
| Courier | 1,280 items moved | `itemsMoved` |
| Guard / Bodyguard | 1 Minecraft day on duty | time spawned and not resting |

**Farmers and ranchers are paid a daily wage** (changed after the first version). Their output is set
by crop growth and breeding cooldowns, not by how hard they work, so they're paid for their time: 3 coins
per Minecraft day on duty (about what a typical farm earned per crop before), hired by the day, at most
14 days per contract. Their work area is capped at the size they're hired with, so a wage can't buy a
huge field.

**How these were set: a contract costs about the same playing time as doing the work yourself.** That's
mining time, at 1 coin ≈ 72 seconds, compared with the time the work would take a player with good tools:

| Work | A player with good tools does about | Per coin (72 s) |
|---|---|---|
| Chopping (Efficiency axe, tree farm) | 1,000 logs/hour | 20 logs |
| Harvesting and replanting | 2,000 crops/hour | 40 crops |
| Caving for ores | 500 ore blocks/hour | 10 ores |
| Digging stone (Efficiency V) | 2,500 blocks/hour | 50 blocks |
| Placing blocks from a schematic | 2,400 blocks/hour | 50 at cost, **100 after the builder discount** |
| Loading and emptying furnaces | a few seconds a stack | about 320 items |
| Breeding, culling or shearing | ~7 s an animal | 10 animals |

**Why a worker is still worth hiring at roughly the same cost:**
- You swap boring work (chopping, digging stone) for the more fun kind (mining diamonds, exploring).
- The work happens while you're doing something else, and two workers can run at once.

**The builder is half price** because its output can't flood the economy. It only places blocks you
already gathered, so collecting the materials, which is most of a build, is still yours to do.

**What things cost:**

| | Today | With the NPCBA |
|---|---|---|
| A stack of logs | almost nothing | **3.2 coins (about 3 diamonds)** |
| 512 logs | almost nothing | **26 coins** (about 30 min of Fortune mining for 30 min of chopping) |
| A 12,000-block build | almost nothing | **120 coins** (about 2.4 h of mining for 5 h of placing) |
| A 9×9 quarry hole, 32 deep (2,592 blocks) | almost nothing | **52 coins** |
| Most logs a player can buy in a week | ~12,000 (a double chest every two days) | **~2,000 (about 31 stacks)** |

### 4.4 Hiring on the website
1. **Pick a job.** Each job shows how many of its workers are free ("Lumberjacks: 2 of 6 free").
2. **Pick how much work.** Four equal-sized cards in one row. Every card shows **both** the coins **and**
   what you get for that job:

   ```
   ┌──────────────┐ ┌──────────────┐ ┌──────────────┐ ┌──────────────────┐
   │ Small        │ │ Medium       │ │ Large        │ │ Exact amount     │
   │ 10 coins     │ │ 25 coins     │ │ 50 coins     │ │ [  750 ] logs    │
   │ 200 logs     │ │ 500 logs     │ │ 1,000 logs   │ │ = 38 coins       │
   └──────────────┘ └──────────────┘ └──────────────┘ └──────────────────┘
   ```

   - The **Exact amount** card looks the same as the others. The number box sits right on the card, and
     the price under it updates as you type, rounded up to whole coins.
   - Units change with the job: logs, crops, ores, blocks, items, trades, days.
   - **Builders** get one card per uploaded blueprint instead ("Tower: 4,210 blocks, up to 43 coins").
     You pay only for blocks actually placed, and any block already in place is refunded at the end.
   - The **minimum contract is 2 coins.** (Now 1, `npcba.min-contract`, since prices were cut.)
3. **Pick a worker** of that job, or take the first free one. If none are free, the button says **Join
   the queue**.
4. **Pay.** The coins are taken from your inventory and **held by the bank** for this contract.

### 4.5 A contract from start to finish
1. **Start (game):** a chat message says "Bram is ready. Stand where he should work and click
   **[Start here]**" (also `/npcba start`). The worker appears there, using the job's usual default area
   and storage. A worker with nowhere to deliver already sets down a chest. Every existing command still
   works on it (`/employees area`, `storage`, `filter`, `build`...).
2. **Work:** every few seconds the plugin reads the worker's counters and charges any increase against
   the held coins. The website shows a progress bar ("312 / 500 logs").
3. **End:** when the quota is used up, when you cancel (website or `/npcba cancel <name>`), or when you
   haven't been online for 7 days:
   - The worker finishes its current step, puts its backpack in its storage, and anything that doesn't
     fit goes to your **mailbox** (4.6).
   - **Unused coins are refunded**, rounded to the nearest coin.
   - The worker walks off and disappears, and goes back on the roster.
4. **Top up:** add coins to a running contract from the website. Good for a builder whose build grew.

A worker may do slightly more than the quota before the next check notices. That extra is free.

### 4.6 The mailbox
`/npcba mailbox` opens a window of items the plugin is holding for you:
- what a finished contract couldn't fit into storage
- refunds while you were offline or had a full inventory
- **everything your NPCs were carrying when this update arrives** (section 7)

Take things out whenever you like. Nothing is ever dropped on the ground or deleted.

### 4.7 What workers never touch
Otherwise a worker could earn coins for its own contract, and coins would come from free labour.
- **Bank materials:**
  - **Miner:** diamond ore and ancient debris are taken out of every target list. It walks past them.
  - **Quarry:** leaves those blocks in place and digs around them. You can mine them yourself.
  - **Builder:** if one is in the way of a build, it's removed without dropping anything.
  - No other job can get these items.
- **Coins:** no worker picks up a coin item, for example a guard collecting mob drops near where a
  player died.
- **Other kingdoms:** a work area or courier route can't come within 150 blocks of another kingdom's Core
  (half the 300-block minimum distance between kingdoms).

### 4.8 The trader
The trader has two kinds of contract.

**Trade runs:** it works your trading hall and makes the trades you pick, using your goods. It costs
1 coin per 20 trades, as in 4.3.

**Enchantment orders:** "get me Mending".
- You pick an enchantment and level from the list librarians can sell.
- The worker re-rolls a librarian in its work area the vanilla way: it breaks and replaces the lectern
  until that trade appears, then buys it with **your** emeralds and book.
- Only a librarian nobody has traded with can be re-rolled, the same rule as for a player. If the
  librarian can't be re-rolled, the order stops and you're told why.
- **Price by how desirable the enchantment is.** Paid only when it succeeds, and cancelling refunds
  everything.

| Tier | Coins | Examples |
|---|---|---|
| Basic | 1 | Any enchantment below its top level |
| Top level | 2 (was 3) | Top level of everyday enchantments: Power V, Protection IV, Sharpness V, Feather Falling IV |
| Prized | 3 (was 5) | Mending, Silk Touch, Fortune III, Looting III, Unbreaking III, Efficiency V |

The prices follow the same rule as everything else: re-rolling for a specific top-level book takes a
player roughly 3 to 6 minutes. So the worker does it no faster than you could. It just saves you the
clicking. Curses can't be ordered, and the tier lists are in the config.

### 4.9 Life on the work site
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
- **Visible marker:** workers' names show `[NPCBA]` and their job.
- **Their menu:** the existing employee menu, without food, pantry, home and away.
- Rest when the server is empty, as now. Contracted workers' chunks stay loaded while players are on, as now.

---

## 5. Citizens

### 5.1 What they are
An Employee with a new job, **`CITIZEN`**, whose work is simply living. Everything that already exists
keeps working:
- name, skin and personality
- going home and sleeping in a bed
- hangout spots
- personality distractions such as smelling flowers or chatting

They don't trade, eat or work.

### 5.2 Getting citizens
- **Existing NPCs** become citizens automatically (section 7).
- **New ones:** shift-right-click a natural villager and choose **Invite to live here**. This replaces
  choosing a job. It costs:
  - **16 bread**, once
  - **an unclaimed bed** in a house in your kingdom, within 128 blocks of the Core. The NPC Homes catalog
    and "use a bed I built" already handle finding one.

  The villager turns into a citizen with a random skin and name, which you can change, as hiring works
  today.
- **The 2 free settlers** a new kingdom gets become its first 2 citizens.
- **Cap:** one per bed, **at most 10 per kingdom**.
- You need a kingdom to invite citizens.

### 5.3 Daily life
- **Day:** wanders near home, visits a hangout spot now and then, walks over to chat with another
  citizen, and gets distracted by its personality.
- **Evening:** gathers at the kingdom's hangout spots.
- **Night:** sleeps in its own bed.

### 5.4 Talking to them: essential buttons only
Right-click a citizen. **Anyone** sees one small dialog:

```
  Mabel · Flower sniffer
  "Grew up in a desert village. Can't walk past a poppy."
  "Bram's cut three hundred logs out east this week."

        [ More news ]      [ Bye ]
```

- The top line is the citizen's lore. The second is fresh gossip each time.
- **That's all a visitor sees:** two buttons.
- **Its kingdom's rulers** see one more button, **[ Manage ]**, which opens:

  ```
  [ Rename ]  [ Change skin ]  [ Move to another bed ]  [ Ask to leave ]  [ Back ]
  ```

  **Ask to leave** asks for confirmation, then turns the citizen back into a villager.
- There are no stats, no job buttons and no other menus. Citizens don't use the old employee menu.
- When quests arrive (section 8) the main dialog gets a third button, **[ Any work? ]**, and nothing else.

**Lore**, rolled once and kept:
- where they grew up, from the biome of the villager's village ("Grew up in a desert village")
- what they used to do: the villager's profession, or for migrated NPCs their old job ("Spent two years
  felling trees for you. Doesn't miss it.")
- one quirk from a list

**Gossip** is built from things that really happened, filled into templates in `gossip.yml`. The plugin
ships with plenty, so nobody has to write any:
- **Your kingdom's contracted workers:** "Bram has cut 300 logs out east."
- **Other citizens:** "Fern's off smelling flowers again."
- **Your kingdom's players:** last seen, recent deaths (a new death listener keeps the last 20 per kingdom
  in memory).
- **Other kingdoms, by name only:** founded, renamed, their citizen count. Never coordinates.
- **World:** weather, full moon, raids.
- **The NPCBA:** "The guild is short of lumberjacks." "Old Gus took up smelting."

Directions are only ever vague ("out east"), so gossip can't be used to find someone's base.

### 5.5 Server cost
- An idle citizen costs much less than a working employee. The expensive parts today are area scans,
  builder path searches and chunks kept loaded, and citizens do none of them.
- **Citizens never keep chunks loaded.** When their chunk unloads they're held and come back when it
  loads, which is how unloaded employees already work.
- **Citizens only think when a player is within 64 blocks.** Otherwise they stay put, or keep sleeping.
- At 10 kingdoms × 10 citizens, almost none are thinking at any moment. Check with
  [spark](https://spark.lucko.me) when testing release 2.

---

## 6. The NPCBA website

Built into the plugin's existing web server (port 8101), with the same sign-in as `/map`: `/npcba` gives a
one-time link that opens a session. No new server and no new login.

| Page | Shows / does |
|---|---|
| **Hire** | Jobs with how many are free, then the four size cards, then worker, then **Pay** or **Join the queue** (4.4) |
| **My contracts** | Progress bar, coins used and left, **Top up**, **Cancel**, your place in any queue |
| **Roster** | Every worker: skin head, name, job, personality, free or busy |
| **Me** | Coins on you right now, the weekly bar, your history |
| **My kingdom** | Your citizens with their lore (release 3) |

**Security:**
- The site only **asks**. Each request runs on the game's main thread, which counts the coins in your
  inventory at that moment, checks the 2-contract limit and that the worker is free, and only then takes
  the coins. This also stops two people taking the same worker at once.
- Requests that spend coins need the session cookie (SameSite=Strict) **and** a custom header, which
  stops other websites from making requests on a player's behalf.
- Limit of one hire every 5 seconds per player.

---

## 7. Moving existing NPCs over (automatic, once)

On the first start of the new version, for each existing employee:
1. **Everything it was carrying goes to the owner's mailbox:** backpack, tools, armour, held item, and
   its food store as bread. Nothing goes on the ground.
   - **Chests stay as they are:** storage chests, chests NPCs set down and virtual chests. They're
     already the player's.
2. It becomes a **citizen** with the same name, skin, personality, bed or house, and kingdom. Its lore
   says what job it used to do.
3. Kingdoms already over 10 keep everyone, but can't invite more until they're under 10.
4. NPCs of players with no kingdom become citizens that stay by their bed and join the kingdom when the
   owner founds or joins one.
5. Every player who had NPCs gets the 10 starter coins in their mailbox, plus a chat message on their
   next join explaining the change and pointing to `/npcba`.

A flag in the data stops this from running twice.

---

## 8. Later: quests from citizens

Citizens give **quests that pay coins**. This is a second way to earn coins besides depositing, and a
reason to visit other kingdoms.

- **Where:** **[ Any work? ]** in a citizen's dialog. Any citizen offers quests, in your kingdom or in
  anyone else's.
- **Types:**
  - **Fetch:** "Bring me 32 cooked salmon."
  - **Hunt:** "Clear out 10 zombies at night."
  - **Explore:** "Find a cherry grove and tell me about it." You visit the biome, then come back.
  - **Deliver:** "Take this letter to Fern in Oakhold." This sends players to other kingdoms.
- **Rewards** are coins, priced by the same time rule as everything else, and they count toward the
  100-a-week limit.
  - **Fetch rewards are a little below what a worker would charge to produce the items.** That way
    hiring a worker to fill quests never makes a profit.
  - Quests never ask for bank materials or coins.
- **Quests from another kingdom's citizens pay 25% more**, so visiting is worth it.
- **Limits:** each player holds at most 3 quests at once, and each citizen offers 1 new quest a day.
- **Later still:** a quest board where *players* post quests and put up coins as the reward. With
  physical coins, players can already pay each other, so this can wait.

---

## 9. Code changes

### Posterity NPCs: new
- `bank/Coins.java`: makes coins (a nether star with the hidden tag, `npcba_coin` custom model data, name
  and lore), recognises them, counts and takes them from inventories, and the dupe alarm.
- `bank/CoinGuard.java`: blocks coins from crafting (the beacon), anvils, smithing, trading and being
  picked up by mobs or workers.
- `bank/CoinPack.java`: builds the one-file resource pack, serves it from the web server, and offers it
  to players when they join (optional).
- `bank/Bank.java`: deposit values, the 7-day limit, history, admin commands.
  - Saved to `bank.yml` by writing a temporary file and renaming it, never written over in place.
- `bank/DepositMenu.java`, `bank/Mailbox.java`, `bank/NpcbaCommand.java` (`/npcba`: link, `deposit`,
  `start`, `cancel`, `mailbox`, `admin`).
- `guild/Roster.java`: workers with their jobs, daily resizing, demand counting, retraining.
  - Free workers live in `roster.yml`, not as Employees.
- `guild/Queue.java`: the waiting list per job.
- `guild/Contract.java`, `guild/Contracts.java`: start, billing check every 5 s, end, refund, 7-day
  abandon rule. Charges go into `Ledger` as wages so the existing reports show them.
- `guild/Pricing.java`: rates, size cards and enchantment tiers from the config.
- `job/EnchantOrder.java`: the trader's lectern re-roll and buy.
- `job/CitizenJob.java`: day, evening and night life (built from `Distractions`, `Hangouts`, `HomeWork`).
- `job/Bedroll.java`: the display entity and sleeping pose at night.
- `citizen/Talk.java` (the two small dialogs), `citizen/Gossip.java`, `citizen/Lore.java`, plus
  `gossip.yml` and `lore.yml` in resources.
- `Migration.java`: section 7.
- Web: an NPCBA page and `/api/npcba/{me,roster,quote,hire,queue,contracts,topup,cancel}` in `WebServer`.

### Posterity NPCs: changed
- `Employee`: new fields: kind (citizen or worker), contract id, lore lines.
- `JobType`: add `CITIZEN`, which can't be chosen as a job.
- `EmployeeManager`:
  - Replace both caps with "2 contracts per player" and "10 citizens per kingdom".
  - Chunk tickets only for contracted workers.
  - "Fire" on a worker cancels its contract.
- `VillagerHiring`: shift-click offers **Invite to live here** instead of a job.
- `Worker`:
  - Skip the hunger and homeless checks for workers.
  - Citizens only think with a player within 64 blocks.
  - The bedroll at night.
  - Never pick up coins.
- `MinerJob`, `QuarryJob`, `BuilderJob`: skip bank materials (4.7).
- Area and route setting: refuse anything within 150 blocks of another kingdom's Core.
- `TraderJob`: enchantment orders.
- `EmployeeMenu`: workers lose food, pantry, home and away. Citizens don't use it.
- `config.yml`:
  - Add `npcba:` and `citizens:` sections (section 11).
  - Remove `max-employees-*`, `hiring:`, `food:` and `jobs.*.hire-items`.
- Commands: remove `/employees hire`, `pantry` and `away`. `/employees list` shows citizens and workers
  separately.

### Posterity NPCs: removed
- `HireCost`, `HireDialog`, `HireMenu` (replaced by the invite dialog and the website), the `Food` upkeep
  and pantry, and away mode.
  - Removing `HireCost` also removes its free hiring for creative-mode players.

### Posterity Kingdoms
- Settlers become citizens through `EmployeesBridge`.
- The kingdom menu shows **Citizens n / 10** and an **NPCBA** button.
- Remove the `/kingdom money` admin stub. The Vault merchant market is left alone and stays off.

### Docs
- README: replace the hiring, food and limits sections.
- `server/TESTING.md`: add coin, deposit, contract, queue, enchantment order, citizen and migration
  checks.

---

## 10. Abuse checklist

| Abuse | Prevented by |
|---|---|
| Duplicating coins with an item dupe bug | The known dupe bugs are fixed. The dupe alarm notices when more coins are spent than were made. |
| Counterfeit coins | The hidden tag can't be added in survival. A renamed item has no coin lore and no tag. |
| Creative-mode copies | Creative players can copy any item, coins included, so the live server must not give creative to non-admins. Depositing is survival-only. |
| Crafting coins into a beacon | Blocked by `CoinGuard`. |
| A renamed real nether star passed off as a coin | It has no lore line, and the bank checks the hidden tag. |
| Workers earning their own coins | They never collect bank materials or coins (4.7). |
| Hiring a worker to dig a neighbour's base | Work areas can't come within 150 blocks of another kingdom's Core. |
| Hoarding workers | 2 per player. Contracts end after 7 days away. |
| Paying for work that never happens | Pay per unit. Unused coins are refunded. |
| Builder quote too high | You only pay for blocks placed. |
| Filling quests with hired workers for profit | Fetch rewards are below the worker's price. |
| Alt accounts | Each alt has to mine its own diamonds. Alts can make the roster a little bigger, but never past 40. |
| Websites making requests for a signed-in player | SameSite cookie and a custom header. |
| Two players grabbing the same worker | Every hire is checked on the main thread. |
| Citizens as a farm | They don't work, trade, breed or spawn golems. |
| Finding bases through gossip | Other kingdoms by name only. Directions are vague. |
| Theft of coins from chests | Part of the game. The ender chest is safe. |

---

## 11. Config defaults

These are good defaults. The admin never has to change them.

```yaml
npcba:
  values: {DIAMOND: 1, DIAMOND_BLOCK: 9, ANCIENT_DEBRIS: 2, NETHERITE_SCRAP: 2, NETHERITE_INGOT: 8, ECHO_SHARD: 2}
  weekly-new-coins: 500            # deposits + quests (was 100)
  starter-coins: 10
  max-contracts-per-player: 2
  min-contract: 1                  # was 2
  size-cards: [10, 25, 50]         # Small, Medium, Large (coins)
  abandon-after-days: 7
  keep-away-from-other-cores: 150
  roster: {per-active-player: 2, min: 10, max: 40, active-days: 14, demand-days: 14}
  prices:                          # 1 coin buys `per` units
    lumberjack: {per: 64,   counts: [logs]}
    farmer:     {wage-per-day: 1}  # daily wage (was per crop)
    miner:      {per: 64,   counts: [ores], iron: 32, gold: 32, emerald: 16}
    quarry:     {per: 256,  counts: [mined]}
    builder:    {per: 100,  counts: [placed, repaired]}
    smelter:    {per: 320,  counts: [smelted]}
    rancher:    {wage-per-day: 1}  # daily wage (was per animal)
    trader:     {per: 32,   counts: [trades]}
    courier:    {per: 1280, counts: [moved]}
    guard:      {per-day: 2}
  enchant-orders:
    basic: 1                       # below top level
    top: 2
    prized: {price: 3, list: [mending, silk_touch, fortune:3, looting:3, unbreaking:3, efficiency:5]}
citizens:
  max-per-kingdom: 10
  invite-cost: {BREAD: 16}
  bed-within-core: 128
  think-radius: 64
```

---

## 12. Build order

Each release can be played on its own.

1. **Release 1: coins and the bank.** The coin item, its guards and the tint pack, deposit, mailbox, starter coins, the
   dupe alarm, the website's Me page. Players can start saving coins before contracts exist.
2. **Release 2: citizens, the guild and migration, together.** Shipping them together means there's
   never a stretch where existing NPCs are gone and there's no way to get workers. Includes the job mix,
   the queue and the 150-block rule. Run the smoke test and a spark profile with ~100 citizens.
3. **Release 3: polish.** Enchantment orders, citizen friendships (who they spend time with), the My
   kingdom page, more gossip templates.
4. **Release 4: quests** (section 8).

**Already done:** the issues that would have broken a currency are fixed. A spot-check confirmed:
- H01: `/sort` copies items before undo.
- H02: courier chests and supply chests need access, and raw coordinates are admin-only.
- H04: firing returns armour.
- H05: the map only shows areas near your own things.
- H06: blueprint uploads have size limits once unpacked.
- H07: co-rulers must accept an invite.
- M17: the kingdom cap is looked up live.
- L32: the ledger is saved safely.

The free creative hire (L28) goes away with the hiring code.
