# Testing Posterity on your own computer

A walk through every feature on the local creative test server, NPC jobs included. Tick things
off as you go. Each section says what to set up, what to do, and what you should see.

`/emp` is short for `/employees`. `<name>` means an NPC's name (shown over its head).

---

## 0. Get it running

**The server**

1. Install **Java 25**: [Temurin 25](https://adoptium.net/temurin/releases/?version=25)
   (on Windows pick the `.msi`, and tick "Set JAVA_HOME" if it asks).
2. Unzip `posterity-test-server-26.3.zip` anywhere, such as your Desktop.
3. Open the `posterity-test` folder and start the server:
   - **Windows:** double-click `start.bat`
   - **macOS:** double-click `start.command`. If macOS blocks it, right-click > Open.
   - **Linux:** run `./start.sh` in a terminal
4. The first time, it asks you to accept Mojang's EULA. Type `y`.
5. Wait for `Done (…)! For help, type "help"`. Leave this window open: it's the **server console**.
   Type commands there without the `/`. Type `stop` to shut down safely (don't just close the window).

**The game: which version to open**

The server is **Minecraft 26.3**. Joining needs exactly 26.3.

- **Plain Minecraft (no voice chat):** in the Minecraft Launcher, *Latest release* is 26.3 today.
  But 26.4 is close (its release candidate is out), and once it's released *Latest release* moves
  to it and you won't be able to join. So make a fixed one: **Installations > New installation >
  Version: release 26.3**, and play with that.
- **With voice chat (needed for section 9):** use **Fabric**.
  1. Run the [Fabric installer](https://fabricmc.net/use/installer/) and choose Minecraft **26.3**.
  2. Download **Simple Voice Chat for Fabric 26.3** from
     [Modrinth](https://modrinth.com/plugin/simple-voice-chat/versions?l=fabric&g=26.3).
     Fabric API isn't required for it.
  3. Put the `.jar` in your `.minecraft/mods` folder and start the *fabric-loader-26.3* installation.

  You can test everything except voice chat on plain Minecraft, and then switch to Fabric for section 9.

**Join:** Multiplayer > Direct Connection > `localhost`.

---

## 1. Ops, and why it matters

**Ops can hand out coins and skip the deposit's survival-only rule.** So:

- [ ] In the server console: `op <your name>`. Use this for admin commands.
- [ ] Deposits only work in **survival** (`/gamemode survival`); everything else works in creative.

Handy console commands (no `/` there):

```
time set day
weather clear
gamerule doDaylightCycle false
```

The last one freezes the time. NPCs only work from 6:00 to 18:00 on the game clock and sleep at
night, so freezing it at day keeps them working while you test.

The test server lets you invite villagers from **spawn eggs** as citizens, which the real server
doesn't. Get *Villager Spawn Egg* from the creative inventory. Spawn adults and wait until they're grown.

---

## 2. Kingdoms

- [ ] `/kingdom claim Testland`: the block you stand on becomes the **Core**, and **2 citizens** (settlers)
      move in next to you.
- [ ] `/kingdom info`: shows owner, rulers, Core location, **Citizens 2/10** and an **NPCBA** button.
- [ ] `/kingdom money` is gone (unknown subcommand).
- [ ] `/kingdom list` (or **All kingdoms** in `/kingdom`): every kingdom nearest first; click one for its rulers,
      Core, distance and direction, and **Guide me there**.
- [ ] A second Core within 300 blocks of another kingdom's is refused (admins/ops are exempt, so test it
      without op, or trust the message).
- [ ] Hold a banner (make a patterned one on a loom), then `/kingdom flag set`, then `/kingdom flag buy`
      with 3 emeralds in your inventory: you get a copy of the flag.
- [ ] **Shared kingdom** (needs a second account, such as a friend joining `localhost` on your LAN with
      your IP instead): `/kingdom addruler <friend>`. They see it in `/kingdom info`, and `/kingdom leave`
      takes them out again.
- [ ] Leave `/kingdom delete` for the very end.

---

## 3. Citizens

- [ ] **Talk:** right-click a settler. A window titled *Name · Trait* shows one line of its lore and one
      line of gossip, with **[More news]** (another line) and **[Bye]**. You rule the kingdom, so there's
      also **[Manage]**: Rename, Change skin, Move to another bed, Ask to leave, Back.
- [ ] **Bed:** build a bed with a roof over it near the Core. Manage → **Move to another bed**, click the
      bed. At night (`time set 18000`) the citizen walks there and sleeps.
- [ ] **Invite:** spawn a villager, hold **16 bread**, and shift-right-click it. A window asks you to
      invite it; pick a free roofed bed within 128 blocks of the Core. The bread is taken and the
      villager becomes a citizen (same spot, a skin, its old profession in its lore).
      Without the bread or a free bed it says what's missing.
- [ ] **Cap:** the kingdom holds 10 citizens. (`/emp config citizens.max-per-kingdom 3` to check the
      refusal quickly, then set it back to 10.)
- [ ] **Gossip:** die (`/kill`) or have someone log off, then talk to a citizen: the news mentions it.
- [ ] **Ask to leave:** Manage → Ask to leave → confirm. It turns back into a villager.
- [ ] **Asleep when far away:** fly 100+ blocks away; citizens stop moving until you come back within 64.
- [ ] **Out of your way while you build:** stand among citizens and place or break a few blocks. Any
      citizen within 6 blocks walks off to about 10+ blocks away and stays there (*Keeping out of
      (your name)'s way* over its head), and none comes over to chat. 45 s after your last block they go
      back to normal. (Off: `/emp config citizens.keep-clear-of-builders false`.)
- [ ] **Give me some room:** talk to a citizen and click **[Give me some room]**. Every citizen within
      48 blocks steps away and keeps 10+ blocks off for 10 minutes, even when you're not building. Talk
      to one again: the button is now **[Come round again]**, which calls it off (so does
      `/emp room off`; `/emp room` turns it on from chat). A sleeping citizen stays in bed.
- [ ] **Chats don't trail you:** when a citizen comes over to chat and you walk off more than 6 blocks,
      it lets you go instead of following.

---

## 4. The NPCBA

- [ ] **Starter coins:** on your first join you got **10 NPCBA Coins** (gold nether stars, if you
      accepted the resource pack; plain nether stars named *NPCBA Coin* if you didn't). `/npcba` shows
      your coins, contracts, mailbox and a link to the website.
- [ ] **The resource pack:** on join you're offered it (you can say no). With it, a coin is gold and a
      normal nether star still looks normal.
- [ ] **Stacks to 64**, and a coin can't be used in a crafting table, anvil, smithing table or
      grindstone, sold to a villager, or picked up by a zombie (drop one near a zombie).
- [ ] **Deposit** (in survival): `/npcba deposit`, put diamonds in. The middle shows what they're worth;
      **Confirm** gives coins, **Cancel** (or closing) gives the diamonds back. A renamed diamond is
      refused. Try putting in more than 500 diamonds' worth: refused (weekly limit).
- [ ] **Admin:** `/npcba admin give <you> 50`, `/npcba admin take <you> 5`, `/npcba admin info` (coins
      minted vs spent).
- [ ] **Roster:** `/npcba roster`: 10 named workers, at least one per job.
- [ ] **Hire:** `/npcba hire lumberjack small` (10 coins). You get **[Start here]** in chat: stand by
      some trees and click it. The worker walks over, labelled **[NPCBA] Name · Lumberjack**.
- [ ] **The website:** click the link in `/npcba`. Tabs: **Hire** (job cards with Small / Medium / Large
      and an **Exact amount** box that shows what you'd get), **My contracts**, **Roster**, **Me**. Hire
      a farmer from there and check your coins went down in game.
- [ ] **2 contracts max:** a third hire is refused.
- [ ] **Queue:** the roster has one courier to begin with. Hire a courier, then hire another (cancel
      something first, or use a second account): the second is told its place in the queue, and gets
      **[Start here]** when the first contract ends.
- [ ] **Billing:** `/npcba contracts` shows coins used going up as it works (every 5 s).
- [ ] **Cancel:** `/npcba cancel <worker>` (or End contract on its card): it leaves, its backpack goes to
      your storage chest, and unused coins come back to `/npcba mailbox`.
- [ ] **Top up:** `/npcba topup <worker> 5` adds 5 coins to a running contract.
- [ ] **Daily wage (farmer, rancher):** the Hire page shows "1 coin a day" and Small / Medium / Large as
      3 / 7 / 14 days. `/npcba hire farmer 3` costs 3 coins; `/npcba contracts` counts *Minecraft days on
      duty*, which stop while it's paused, nobody's online, or it's stuck (take its seeds away: the
      count stops while it says *Out of seeds*). `/npcba hire farmer 15` is refused, and so is a
      top-up past 14 days. A farmer on a wage can farm up to **48 × 48**: `/emp area <farmer> radius 23`
      works (47 × 47), radius 24 is refused, and its Work area menu offers 9, 17, 33 and 47 square.
      A rancher on a wage still keeps 17 × 17: `/emp area <rancher> radius 12` is refused, radius 8 is fine.
- [ ] **Enchantment order:** hire a trader, set up 3 stalls with lecterns (stall 1's librarian traded with
      once, stall 2's never traded, stall 3 an armorer's), and put emeralds and a book in its backpack.
      On the website, *My contracts* → the trader's card has a **Which stall?** list: stalls 1 and 3 are
      greyed out (traded with / not a librarian). Pick stall 2, order Unbreaking 3: a popup says only
      stall 2's villager gets rerolled. It rerolls **only that villager** until it sells Unbreaking III,
      buys it, and charges 3 coins (nothing if it never turns up). Stalls 1 and 3 keep their trades.
      In chat: `/npcba enchant <trader> unbreaking 3` asks which stall; `/npcba enchant <trader>
      unbreaking 3 1` is refused (traded with); `... 3 2` works. Curses are refused.
- [ ] **Stalls side by side:** with two stalls right next to each other, empty one of them: the trader
      fetches a villager for the empty one (it no longer mistakes its neighbour for it), and a reroll
      on one never changes the other.
- [ ] **Other kingdoms:** a worker started within 150 blocks of *another* kingdom's Core is refused.
- [ ] **Bank ores are off limits:** a miner skips diamond ore and ancient debris.
- [ ] **Miner prices by ore:** the Hire page shows the miner as "1 coin = 64 ores mined" with "iron and
      gold: 32, emerald: 16" under it. Hire a small miner where there's iron: `/npcba contracts` goes up
      by 2 for each iron ore and by 1 for coal or copper.
- [ ] **Pick the miner's ores:** on the website, click Miner: a **Which ores should they mine?** box
      with one button per ore (and **Tick all**). The hire buttons say *Pick ores first* until you tick
      one. Tick Iron and Coal: the cards say "320 to 640 ore blocks, by the mix". Hire, start it: chat
      says *They look for coal and iron*, and it mines only those (its Filter in its menu shows them).
      In chat: `/npcba hire miner small iron gold` (no ores named = every ore).

## 5. Every NPC: the basics

Pick any NPCBA worker and check the things all of them share:

- [ ] **Menu:** right-click it. `/emp` lists all of yours; `/emp info <name>` shows details.
- [ ] **Where its work goes:** by default it keeps everything in its **backpack**. Put a chest
      down, look at it, and run `/emp storage <name> chest`. It walks its harvest to that chest.
- [ ] **Working day:** `time set 13000` (evening): it relaxes, or walks to a hangout spot within 150
      blocks. `time set 18000` (night): it lays down a hay bedroll where it works and sleeps on it. `time set 1000`: back to work.
- [ ] **Personality:** its trait is in its menu (e.g. *Loves to swim*). Every ~8 minutes it drops work for a
      minute or two to do its thing.
- [ ] **Work area:** `/emp area <name> show` outlines it in particles. Change it with the WorldEdit wand:
      `//wand`, left-click and right-click two corners, then `/emp area <name> worldedit`.
- [ ] **No-work zone:** select a spot with the wand, `/emp zone <name> add`. It leaves that spot alone.
- [ ] **Pause / resume / move / rename / skin:** `/emp pause <name>`, `/emp resume <name>`,
      `/emp move <name>` (it and its work area move to where you stand), `/emp rename <name> Bob`,
      `/emp skin <name> <any player name>`.
- [ ] **Rests when nobody's online:** log off and back on: while you were away it showed *Resting*.
- [ ] **End contract:** `/emp fire <name>` ends a worker's contract (refund to the mailbox).
- [ ] **Hangout spots:** `/emp hangouts add plaza` and follow the prompts to pick the area: citizens and
      off-duty workers go there in the evening.

---

## 6. The 10 jobs

Hire two at a time (`/npcba hire <job> small`, then **[Start here]** in the right spot), and give
each a storage chest (`/emp storage <name> chest`). `/npcba admin give <you> 200` for enough coins;
cancel a contract to free a slot for the next job.

### Lumberjack
- **Set up:** a grove of grown trees (bone meal saplings), on grass. Start it in the middle. Its area
  is 8 blocks around where it started.
- **See:** it fells each tree log by log, clears that tree's leaves, replants the sapling, and brings
  logs, saplings, apples and sticks to its chest. With open grass and spare saplings it plants new rows.
- [ ] Trees felled and replanted  - [ ] Logs delivered  - [ ] A log *house* nearby isn't touched

### Farmer
- **Set up:** a field of farmland with crops (wheat, carrots, potatoes, beetroot), grown with bone meal,
  plus water. Try sugar cane and a pumpkin or melon stem too.
- **See:** it harvests only ripe crops and replants them. It cuts sugar cane down to the bottom block.
- [ ] Ripe crops harvested and replanted  - [ ] Unripe left alone  - [ ] Harvest delivered

### Miner
- **Set up:** start it near a cave or ravine with visible ores. Its area is 49 × 49 around where it
  started, from bedrock up.
- **See:** "Surveying the area for ores…", then it walks or tunnels to ores and mines whole veins. It
  pillars and bridges with stone and leaves ores touching lava alone.
- [ ] Ores mined and delivered  - [ ] `/emp filter <name> add diamond_ore` changes what it looks for
- [ ] Roaming is **on** for a new miner (its menu shows *Roaming: on*): once its area is mined out, it
      moves on (`/emp roam <name> back` calls it back, `/emp roam <name> off` keeps it in place).
      It also moves on when the only ores left are ones it couldn't reach (it used to stay put for good).
- [ ] **Can't reach an ore:** put an ore it can see behind water or obsidian. Over its head it says
      *No way to the iron ore it found (water, lava, blocks it won't dig, or past its area's edge); tries
      each 3 times, a minute apart, then skips it*, and after 3 tries it stops trying that one.

### Quarry miner
- **Set up:** flat ground away from your builds. Its area is a 9 × 9 square around where it started.
- **See:** it digs the square down layer by layer and leaves a spiral staircase along the wall. It plugs
  water and lava with stone.
- [ ] Digging layer by layer  - [ ] `/emp filter <name> add cobblestone`: it throws cobblestone away instead of keeping it
- [ ] `/emp area <name> bedrock`: digs all the way down

### Builder
- **Set up:** a supply chest full of the materials (in creative, fill a few chests with the blocks the
  build needs): `/emp supply <name> add chest` while looking at it.
- **Upload a blueprint:** `/emp blueprints upload` gives a link. Click it (opens
  `http://localhost:8101/...`), drop a `.schem` file on the page, and it shows up in game. Free
  schematics are on [Planet Minecraft](https://www.planetminecraft.com/projects/tag/schematic/) or
  you can save your own (below).
- **Your own vs. shared blueprints:** as a non-op player, `/emp blueprints upload` and drop a file:
  it shows in your Build menu's blueprint list (green, "Yours") and `/emp blueprints`, but not for
  another player. `/emp blueprints upload global` is refused for them; an op's goes to everyone.
  `/emp blueprints remove <name>` deletes one of yours.
- **Build it:** `/emp build <name> <blueprint>`. A preview appears; use rotate / flip / move, check
  `/emp build <name> materials`, then **Start**.
- [ ] Upload page works  - [ ] It builds bottom-up from the supply chest  - [ ] Missing materials are reported
- [ ] **Save your own:** select something with the wand, `/emp blueprints save mything`, then give it to the builder
- [ ] **Plan mode:** `/emp plan <name>`, use `//set stone` etc.: only ghost blocks appear. Then `/emp plan done`
      and the builder builds it.
- [ ] **3D planner:** `/map` gives a link that opens the planner in your browser. Place a few blocks,
      **Send to <builder>**, and it builds them.
- [ ] `/emp repair <name> on`: break a block of the finished build and it puts it back.
- [ ] **Contents and redstone:** save a small build with WorldEdit (`//copy`, `//schem save test`) that has a
      chest with a few items, a dispenser with arrows, a sign with text and a torch-and-repeater clock. Put the
      blocks and the items in the supply chest and have a builder build it. The items show in
      `/emp build <name> materials`; when it's finished the chest and dispenser hold them, the sign reads the
      same, and the clock is ticking.

### Smelter / cook
- **Set up:** 2–3 furnaces (and/or a smoker and blast furnace) within 4 blocks of where it starts,
  and a supply chest with raw iron, raw beef and coal.
- **See:** it loads ores into the blast furnace and meat into the smoker, adds just enough coal, takes the
  results out and delivers them.
- [ ] Furnaces loaded and emptied  - [ ] Results in its chest  - [ ] `/emp filter <name> add …` changes what it smelts

### Rancher
- **Set up:** a fenced pen with a gate and a few cows, sheep and chickens. Start it inside. Give it a supply
  chest with wheat and seeds, plus some empty buckets.
- **See:** it breeds each kind up to the herd size, culls the oldest above it, shears sheep, milks cows into
  buckets, and collects eggs, wool and meat. It opens and closes the gate behind itself.
- [ ] Breeding  - [ ] `/emp herd <name> 4`: it culls down to 4  - [ ] Wool, milk and eggs delivered
- [ ] **Herd size from its menu:** right-click it → More settings: **Herd size: 10 (type)** asks you to type
      a number in chat (type 30: it's 30 now), and **Herd -5 / Herd +5** change it in fives.
- [ ] Name-tagged and baby animals are never touched

### Guard
One job with two modes: **follows you** (bodyguard) or **stays at its post** (guard). Difficulty is
*normal*, so monsters spawn at night or in the dark. Mobs ignore you in creative but fight the guard.

- [ ] **Bodyguard:** `/emp follow <name>`. It follows a few blocks behind and catches up if you fly or
      teleport. Spawn zombies (spawn eggs): it fights them and picks up the drops.
- [ ] **Guard post:** `/emp stay <name>`. It patrols its area (16 blocks) and fights mobs that come near.
- [ ] **Armour:** put iron armour in its backpack (its menu): it wears it.
- [ ] **Bow:** give it a bow and arrows: it shoots mobs more than 4 blocks away.
- [ ] **Knocked out, not killed:** let a lot of zombies beat it. It lies down for 60 s and gets up healed.
- [ ] **Creepers never explode** on it.
- [ ] Torches in its backpack: it lights up dark spots.

### Villager trader
- **Set up:** a few villagers with jobs (put workstations next to them, e.g. a lectern or fletching table),
  inside the trader's area (8 blocks). Fill its supply with what the trades take (e.g. sticks for a fletcher).
- **See:** `/emp trades <name>`: pick a villager and one of its trades. It walks over and trades whenever
  that villager has stock, and delivers the emeralds or items.
- [ ] Trades made  - [ ] **Crafting:** take the sticks away but leave logs: it crafts planks into sticks itself
- [ ] `/trades <item>` finds villagers selling something

### Courier
- **Set up:** two chests a few blocks apart (or further: up to 64 blocks it walks). Put items in the first.
- **Route:** `/emp route <name> add click click`, then click the first chest, then the second.
- **See:** it picks up a load, walks it over and unloads.
- [ ] Items carried  - [ ] `/emp route <name> add click click oak_log keep 16`: only logs, leaving 16 behind
- [ ] Chain it: lumberjack chest → smelter's supply chest

---

## 7. More NPC features

- [ ] `/emp report`: what your NPCs did while you were away (also shown when you log back in after 30+ min).
- [ ] `/emp board status`: a live status board in the world. `/emp board remove` takes it down.
- [ ] `/emp trust <friend>` lets a friend manage your NPCs (needs the second account).
- [ ] `/sort`: tidies the chests around you by category.
- [ ] `/guide <x> <z>` (or an NPC's name): a trail of particles leads you there on foot.
- [ ] `/emp market`: says the market is off (expected: no economy on this server).

---

## 8. WorldEdit

- [ ] `//wand` then select two corners, `//set stone`, `//undo`: WorldEdit itself works.

---

## 8b. BetterMending

- [ ] Get a damaged pickaxe with **Mending** and some XP (`/xp add @s 5 levels`). Sneak and right-click
      the air with it: it repairs, your XP goes down, green particles and a sound.
- [ ] `/btm toggle` turns it off for you (sneak + right-click does nothing), `/btm toggle` again turns it back on.

---

## 8c. Shulker boxes (ShulkerPlus and SmartShulkers)

- [ ] **Open from your hand:** hold a shulker box with things in it, sneak and right-click the air. It opens
      without placing it. Move things in and out, close it, place it: what you changed is in it.
- [ ] **Smart Shulker:** put a shulker box and a **book** in a crafting grid: you get a *SmartShulker*.
      With cobblestone on your cursor, left-click the Smart Shulker in your inventory: its lore lists
      Cobblestone. Drop some cobblestone and walk over it: it goes into the box ("Picked up ..." over the hotbar).
- [ ] **Garbage Shulker:** shulker box + **lava bucket**. Left-click it with dirt on the cursor, then walk over
      dirt: the dirt disappears.
- [ ] **No Sell Shulker:** shulker box + emerald makes nothing (it needs an economy plugin we don't have).
- [ ] **Nothing lost while it's open:** open the Smart Shulker from your hand (sneak + right-click the air)
      and walk over cobblestone: you **don't** pick it up and it says "Close your Smart Shulker to pick items up".
      Close it and walk over again: now it goes into the box.
- [ ] **No clash with BetterMending:** Smart Shulker in your off hand, damaged Mending pickaxe in your main
      hand, sneak and right-click the air: the pickaxe repairs and the Smart Shulker's filter doesn't change.
- [ ] Messages from ShulkerPlus are in English (e.g. try opening a stack of 2 shulker boxes on Purpur; on
      Paper, open one while another is already open).

---

## 9. Voice chat (Fabric + the mod, see section 0)

- [ ] Join, press **V**: the voice chat menu opens and shows it's connected.
- [ ] With a second player: you hear each other, louder when close and fading with distance.

---

## 10. Performance

Do this with all your NPCs working at once:

- [ ] `/spark tps`: TPS should stay at **20**, and the "95%ile" tick time under **50 ms**.
- [ ] `/spark profiler start`, wait 2 minutes, then `/spark profiler stop`. It gives a link that shows
      what's using the time. Look for `ArcEmployees` near the top.
- [ ] **Chunk pre-generation:** `/chunky radius 300` then `/chunky start`. Progress shows in chat;
      `/chunky cancel` stops it.

---

## 11. Saving and restarting

- [ ] Type `stop` in the server console. It saves and closes.
- [ ] Start it again and join: your **kingdom**, its **citizens** (beds, lore), your **coins**,
      **contracts** and **mailbox**, every worker (area, storage, routes) and the world are all still there. (This checks the kingdom-saving fix.)
- [ ] Finally: `/kingdom delete Testland`.

---

## 12. The move from the old employees (do this once, on a copy of the real world)

Only needed before deploying to a server that already has employees. Copy the production `world*`
folders and `plugins/ArcEmployees/` and `plugins/PosterityKingdoms/` into your test server, then start
it with the new jars.

- [ ] The console says `NPCBA: n employee(s) of m owner(s) became citizens` and then
      `NPCBA: moved n new citizen(s) home.`
- [ ] Each owner's mailbox (`/npcba` → Mailbox) holds their workers' tools, backpacks and food, plus 10 coins.
      A lot of items is fine: the mailbox pages 45 at a time.
- [ ] A worker that was down a mine or out on a far field is now at its bed (or next to the kingdom's Core
      if it had none) and stays there.
- [ ] A kingdom's unhired settlers became citizens (the founder gets a notice asking to give them a bed).
- [ ] Restart: nothing is migrated twice, and nobody gets another 10 coins.

---

## If something goes wrong

- The server console shows errors in red. Copy the lines around one, or the file
  `logs/latest.log`, and send it over.
- `/emp debug <name>` logs what an NPC is trying to do and why it fails to the console.
- `/emp reload` reloads the NPC plugin's config after editing `plugins/ArcEmployees/config.yml`.
