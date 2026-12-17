# Ideas for later

Ideas we've talked through but haven't built yet. Each one says what it is, how it would fit the
code as it is today, and anything to watch out for.

---

## Citizen schedules (duties)

**What:** a ruler gives a citizen a daily schedule: where to be, when, and what to do there. For example:
"09:00–17:00 at the market stall, standing" or "13:00–17:00 on the throne, sitting, holding court".
Citizens still don't *work*: they stand, sit, pace or greet people, but never break, place or pick up anything.
No AI is needed.

**How a ruler sets it up:** Manage → Schedule → Add. Stand on the spot (or click the block), then pick:
- **Hours:** on the Minecraft clock, e.g. 9:00–17:00.
- **Pose:** stand, sit, pace nearby, greet passers-by, or hold court.
- **Days:** every day, or only some (if we add a day count).

A duty takes over from the usual pottering about during its hours. Outside them the day runs as it does
now: evening at hangout spots, night in bed. The status line shows it ("☕ Minding the market stall").

**How it fits the code:**
- `Schedule.java` already works out work, evening and night from the Minecraft clock. A duty adds its own window.
- `CitizenJob.next()` checks for a duty that's due before `relax()`.
- Going to a spot and staying there is what `Distractions.Hangout` already does. Sitting is the existing
  `pose()`, plus a block to sit on.

**Unloaded citizens (keep it this way):** citizens only think while a player is within the think radius
(64 blocks, `EmployeeManager.wakeCitizens()`), their bodies are never saved with the chunk, and they never
load chunks. The catch: the radius is measured from where the citizen *last was*. A citizen who went quiet
at home at 8:00 wouldn't wake for a player standing at the market at 10:00, so the stall would be empty.

The fix: while nobody is near, the citizen's **saved position** follows its schedule. When a duty starts,
its location is just changed in the data (as `manager().teleport()` already does: no chunk load, no
entity). A player arriving at the market later finds it already there.

| Where the player is | What happens |
|---|---|
| Near the citizen | It's awake and walks to its duty spot on time, as it walks home now. |
| Near the duty spot only | It's moved there quietly a minute or two before the duty starts, so it's already in place when the player looks. |
| Near neither | Its position is just updated in the background. |

Do the same for evenings (hangout spot) and nights (its bed), so nobody finds a citizen frozen at the
market at midnight because no player was about at 17:00. It's a check every few seconds over at most
10 citizens per kingdom.

What it can't do: play out what happened while no one was watching. Visitors bringing complaints to a
ruler's throne only happen while a player is nearby. When nobody is there, the citizen is simply listed
as on the throne.

**Holding court:** while a citizen holds court, other citizens of the kingdom now and then walk up, wait
their turn, have a short chat (`Distractions.Chat`) and leave. What they complain about comes from real
kingdom events that `citizen/Gossip.java` already tracks (a raid, someone without a bed, a worker who
died, the weather), said through templates the way `gossip.yml` works now.

**Suggested order:** the schedule editor in the Manage menu, then the background moves, then holding court.

**Optional AI later (off by default):**
- **Plain-English instructions:** "stand at the market from 9 to 5" turned into the same structured duty
  the menu makes. The AI can only fill in that form, so it can't make a citizen do anything the menus can't.
- **Livelier dialogue** for complaints and replies.

Rough cost at the end of 2026 (Anthropic API):
- **Turning an instruction into a duty:** ~1,500 tokens in, 150 out. About $0.0002 on Claude Haiku 5.5,
  about $0.01 on Claude Opus 5.5.
- **Dialogue on a busy server** (~1,200 lines a day): about $5 a month on Haiku, about $200 a month on Opus.

Make the calls in the background, set a daily spending cap, and fall back to the templates when there's
no key, the API is down or the cap is reached.
