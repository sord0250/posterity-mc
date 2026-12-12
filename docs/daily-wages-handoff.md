# Handoff: daily wages for farmers and ranchers

**Repo:** `sord0250/posterity-mc`, branch `claude/wizardly-cannon-rzyztz` (develop and push there; no PR unless asked).
**Plugin:** Posterity NPCs (`plugins/posterity-npcs/source`, jar `ArcEmployees`), package `site.remotearc.employees`.
**Background:** read `docs/npcba-proposal.md` (the NPCBA design) and the "The NPCBA" section of
`plugins/posterity-npcs/source/README.md`. Quests (proposal section 8) are out of scope.

## The change

Farmers and ranchers stop being paid per crop / per animal. They are paid a **daily wage**:
coins per **Minecraft day on duty**, exactly as the bodyguard already is. Every other job keeps
its per-unit price.

- Price: **3 coins per day** for each, configurable (`npcba.daily-wage.<job>`, see step 1).
- A day counts only while the worker is on duty: not paused, not resting (server empty), not
  knocked out. Same rule as the bodyguard.
- Prepaid as now. Top-ups add days. Cancel refunds unused days (rounded). The 7-days-offline
  ending stays.
- **14-day cap:** one contract can hold at most 14 days (initial payment plus top-ups). When it
  runs out the owner may hire again, but only if nobody is queued for that job.
- **Area cap:** a wage worker's work area can't be bigger than its job's default hiring area
  (`jobs.farmer.area-radius` / `jobs.rancher.area-radius`, i.e. the area it gets at `/npcba start`).
  Refuse bigger areas with a clear message.

## How billing works now (read these first)

All in `npcba/Guild.java`:

- `DEFAULT_PRICE` (~line 160): units per coin per job. Bodyguard is `1.0` (1 day per coin).
- `unitsPerCoin(job)` reads `npcba.prices.<job>` with that default.
- `unit(job)` (~line 172): the unit's name ("Minecraft days on duty" for the bodyguard).
- `counter(c, e)` (~line 189): work done so far; bodyguard is `c.dutyTicks / 24000.0`.
- `tick()` (~line 630, every 100 ticks): `if (c.job == JobType.BODYGUARD && !e.paused && !mgr.resting(e) && e.knockedOutUntil == 0) c.dutyTicks += 100;`
  then ends the contract when `done >= units` or `used >= paid`.
- `Contract.used()` / `charged()`: coins used, and the refund floor (`MIN_COINS = 2`).
- `topUp(...)`, `cancel(...)`, `end(...)`: refunds go to the mailbox via `Bank.mint(..., weekly=false)`.
- `dutyTicks` is saved as `duty-ticks` in `npcba/guild.yml` (load ~817, save ~863).

## What to change

1. **Guild.java**
   - Add `static boolean daily(JobType j)`: true for `BODYGUARD`, `FARMER`, `RANCHER`. Use it
     wherever the code checks `== JobType.BODYGUARD` for billing (the `tick()` line and `counter()`),
     so all three count `dutyTicks / 24000.0`.
   - Pricing: the config value stays "units per coin", so 3 coins a day is `1/3`. Simpler for
     admins: add `npcba.daily-wage.<job>` (coins per day; defaults farmer 3, rancher 3, bodyguard 1)
     and have `unitsPerCoin` return `1.0 / wage` for daily jobs. Keep reading an old
     `npcba.prices.bodyguard` if set.
   - `unit()`: farmer and rancher become "Minecraft days on duty".
   - 14-day cap: in `hire` and `topUp`, refuse when the contract's total days (`paid * unitsPerCoin`)
     would exceed `npcba.daily-max-days` (default 14). On a natural end of a daily contract, if the
     job has a queue, tell the owner they're back in line (normal `hire` already queues).
2. **Area cap.** Find every place that sets a worker's area: `EmployeeManager.setArea(...)`
   (~line 762), `EmployeesCommand.setArea(...)` (~line 1419), and the menus that call them (grep
   `setArea(`; `gui/OutOfBody` picks areas from above). For contract workers of daily jobs, refuse an
   area wider than `2 * area-radius + 1` on either side (from `Settings.job(t).areaRadius()`).
   Put the check in one helper on `EmployeeManager` (like the existing `foreignChest`) and call it
   from each path.
3. **Website** `resources/web/npcba.html` and `npcba/NpcbaWeb.java`: job cards for daily jobs show
   "3 coins / day" and the size buttons as days (Small/Medium/Large = 3/7/14 days instead of
   10/25/50 coins); the Exact amount box takes days. `jobs` already sends `unit` and `unitsPerCoin`;
   add a `daily: true` flag and the max days. Contract rows show "days left".
4. **Chat:** `npcba/NpcbaCommand.java` `hire` sizes for daily jobs mean days (`small|medium|large|<days>`);
   `Guild.describe(c)` shows days used / days paid. `EmployeesCommand.jobs()`/`jobHelp` print the
   price from `Guild`, so check their wording.
5. **Config and docs:** `resources/config.yml` (`npcba:` section: `daily-wage`, `daily-max-days`, and
   remove farmer/rancher from `prices`), `ArcEmployees.migrateConfig()` (drop
   `npcba.prices.farmer`/`rancher`), the root `README.md` price table, the plugin README's NPCBA
   section, `docs/npcba-proposal.md` prices, and `server/TESTING.md` section 4 (add: hire a farmer for
   3 days, check `/npcba contracts` counts days, a 15th day is refused, an oversized area is refused).

## Check before you finish

- Java 25 is needed (`java -version`). Compile: `mvn -B -q package` in `plugins/posterity-npcs/source`.
- Run `server/smoke-test.sh` (see `CLAUDE.md`); it must pass.
- Contracts saved before the change (farmer/rancher priced per crop) must still load and finish:
  either keep billing them the old way (store a `daily` flag on the contract when hired) or refund
  and end them once with a mailbox notice. Pick one and say which.
- Tell the user which `server/TESTING.md` steps to try in game.
