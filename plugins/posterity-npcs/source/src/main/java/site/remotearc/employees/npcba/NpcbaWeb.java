package site.remotearc.employees.npcba;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import site.remotearc.employees.job.JobType;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The NPCBA website's calls (/arc/api/npcba/...), answered on the main
 * thread (the web server makes sure of that). The page itself is
 * resources/web/npcba.html. Every change re-checks everything here: who you
 * are, that you're online (coins come from your inventory), the price.
 */
public final class NpcbaWeb {

    /** Thrown for a request that can't be done: shown to the player as is. */
    public static final class Refused extends RuntimeException {
        public Refused(String m) {
            super(m);
        }
    }

    private final Npcba npcba;
    /** Non-air block counts of blueprints (a builder card's most it can cost), filled in as they load. */
    private final Map<String, Integer> blueprintBlocks = new ConcurrentHashMap<>();
    private final java.util.Set<String> loading = ConcurrentHashMap.newKeySet();

    NpcbaWeb(Npcba npcba) {
        this.npcba = npcba;
    }

    public JsonElement handle(UUID me, String call, boolean post, Map<String, String> q, JsonObject body) {
        return switch (call) {
            case "me" -> me(me);
            case "jobs" -> jobs();
            case "roster" -> roster();
            case "hire" -> post ? hire(me, body) : null;
            case "cancel" -> post ? cancel(me, body) : null;
            case "topup" -> post ? topUp(me, body) : null;
            case "order" -> post ? order(me, body) : null;
            default -> null;
        };
    }

    private Player online(UUID me) {
        Player p = Bukkit.getPlayer(me);
        if (p == null) throw new Refused("Be in the game to do that: coins come from (and go to) your inventory.");
        return p;
    }

    private static String str(JsonObject o, String k) {
        if (o == null || !o.has(k) || o.get(k).isJsonNull()) throw new Refused("Missing " + k);
        return o.get(k).getAsString();
    }

    private static double num(JsonObject o, String k) {
        try {
            return Double.parseDouble(str(o, k));
        } catch (NumberFormatException ex) {
            throw new Refused("That isn't a number: " + k);
        }
    }

    // ── reading ───────────────────────────────────────────────────────────

    private JsonObject me(UUID me) {
        Bank b = npcba.bank();
        Guild g = npcba.guild();
        Player p = Bukkit.getPlayer(me);
        JsonObject o = new JsonObject();
        o.addProperty("name", Bukkit.getOfflinePlayer(me).getName());
        o.addProperty("online", p != null);
        if (p != null) o.addProperty("coins", Coins.count(p));
        o.addProperty("weeklyUsed", b.weeklyUsed(me));
        o.addProperty("weeklyLimit", b.weeklyLimit());
        o.addProperty("weeklyResets", b.weeklyResets(me));
        o.addProperty("mailbox", b.mailboxSize(me));
        o.addProperty("maxContracts", g.maxPerPlayer());
        JsonArray h = new JsonArray();
        List<String> hist = b.history(me);
        for (int i = hist.size() - 1; i >= 0; i--) {
            String[] parts = hist.get(i).split("\\|", 2);
            JsonObject e = new JsonObject();
            e.addProperty("at", Long.parseLong(parts[0]));
            e.addProperty("text", parts.length > 1 ? parts[1] : "");
            h.add(e);
        }
        o.add("history", h);
        JsonArray cs = new JsonArray();
        for (Guild.Contract c : g.contractsOf(me)) cs.add(contract(c));
        o.add("contracts", cs);
        return o;
    }

    private JsonObject contract(Guild.Contract c) {
        Guild g = npcba.guild();
        JsonObject o = new JsonObject();
        o.addProperty("id", c.id);
        o.addProperty("job", c.job.key());
        o.addProperty("jobName", c.job.display());
        o.addProperty("unit", g.unitShown(c));
        o.addProperty("unitsPerCoin", g.shown(c, g.rate(c)));
        o.addProperty("state", c.state.name().toLowerCase(Locale.ROOT));
        if (c.worker != null) o.addProperty("worker", c.worker);
        o.addProperty("paid", c.paid);
        o.addProperty("units", g.shown(c, c.units));
        o.addProperty("done", g.shown(c, Math.min(c.done, c.units)));
        o.addProperty("charged", Math.round(c.charged(g) * 10) / 10.0);
        o.addProperty("label", c.label);
        o.addProperty("queuePosition", g.queuePosition(c));
        JsonArray orders = new JsonArray();
        c.orders.forEach(orders::add);
        o.add("orders", orders);
        if (c.job == JobType.MINER) o.addProperty("ores", Guild.oresText(c.ores));
        if (c.job == JobType.TRADER && c.state == Guild.State.ACTIVE) {
            var e = npcba.plugin().manager().byId(c.employee);
            JsonArray stalls = new JsonArray();
            if (e != null) {
                for (int i = 0; i < e.stalls.size(); i++) {
                    JsonObject st = new JsonObject();
                    st.addProperty("n", i + 1);
                    st.addProperty("text", g.stallText(e, i));
                    String why = g.stallProblem(e, i);
                    if (why != null) st.addProperty("why", why);
                    stalls.add(st);
                }
            }
            o.add("stalls", stalls);
        }
        return o;
    }

    private JsonObject jobs() {
        Guild g = npcba.guild();
        JsonObject o = new JsonObject();
        JsonArray arr = new JsonArray();
        for (JobType j : JobType.WORK) {
            JsonObject e = new JsonObject();
            e.addProperty("key", j.key());
            e.addProperty("name", j.display());
            e.addProperty("description", j.description());
            e.addProperty("unit", Guild.unit(j));
            e.addProperty("unitsPerCoin", g.unitsPerCoin(j));
            e.addProperty("note", g.priceNote(j));
            if (Guild.wageJob(j)) {
                e.addProperty("daily", true);
                e.addProperty("wage", g.wagePerDay(j));
            }
            if (j == JobType.MINER) {
                JsonArray ores = new JsonArray();
                for (String k : Guild.ORE_KINDS) {
                    JsonObject ore = new JsonObject();
                    ore.addProperty("key", k);
                    ore.addProperty("name", Guild.oreName(k));
                    ore.addProperty("perCoin", g.orePrice(k));
                    ores.add(ore);
                }
                e.add("ores", ores);
            }
            e.addProperty("free", g.freeCount(j));
            e.addProperty("queue", g.queueLength(j));
            arr.add(e);
        }
        o.add("jobs", arr);
        JsonArray sizes = new JsonArray();
        for (String[] s : new String[][]{{"Small", "10"}, {"Medium", "25"}, {"Large", "50"}}) {
            JsonObject e = new JsonObject();
            e.addProperty("label", s[0]);
            e.addProperty("coins", Integer.parseInt(s[1]));
            sizes.add(e);
        }
        o.add("sizes", sizes);
        JsonArray days = new JsonArray();   // wage jobs (farmer, rancher): sizes in days
        for (Object[] s : new Object[][]{{"Small", 3}, {"Medium", 7}, {"Large", g.maxDays()}}) {
            JsonObject e = new JsonObject();
            e.addProperty("label", (String) s[0]);
            e.addProperty("days", Math.min((Integer) s[1], g.maxDays()));
            days.add(e);
        }
        o.add("daySizes", days);
        o.addProperty("maxDays", g.maxDays());
        o.addProperty("minCoins", g.minCoins());
        JsonArray bps = new JsonArray();
        for (String name : npcba.plugin().blueprints().list()) {
            Integer blocks = blueprintBlocks.get(name);
            if (blocks == null) {
                load(name);
                continue;
            }
            if (blocks <= 0) continue;
            JsonObject e = new JsonObject();
            e.addProperty("name", name);
            e.addProperty("blocks", blocks);
            e.addProperty("coins", g.priceOf(JobType.BUILDER, blocks));
            bps.add(e);
            if (bps.size() >= 40) break;
        }
        o.add("blueprints", bps);
        return o;
    }

    private void load(String name) {
        if (!loading.add(name)) return;
        try {
            npcba.plugin().blueprints().load(name).whenComplete((bp, err) -> {
                blueprintBlocks.put(name, err != null || bp == null ? -1 : bp.solidCount());
                loading.remove(name);
            });
        } catch (RuntimeException ex) {
            blueprintBlocks.put(name, -1);
            loading.remove(name);
        }
    }

    private JsonObject roster() {
        Guild g = npcba.guild();
        JsonObject o = new JsonObject();
        o.addProperty("size", g.roster().size());
        o.addProperty("target", g.targetSize());
        o.addProperty("activePlayers", g.activePlayers());
        JsonArray arr = new JsonArray();
        for (Guild.Member m : g.roster()) {
            JsonObject e = new JsonObject();
            e.addProperty("name", g.memberName(m));
            e.addProperty("job", g.memberJob(m).display());
            e.addProperty("trait", g.memberTrait(m).display);
            Guild.Contract c = g.contract(g.memberContract(m));
            if (c == null) e.addProperty("status", "Free");
            else {
                String owner = Bukkit.getOfflinePlayer(c.owner).getName();
                e.addProperty("status", (c.state == Guild.State.ACTIVE ? "Working for " : "Hired by ") + (owner == null ? "someone" : owner));
            }
            JsonArray notes = new JsonArray();
            g.memberNotes(m).forEach(notes::add);
            e.add("notes", notes);
            arr.add(e);
        }
        o.add("workers", arr);
        JsonObject mix = new JsonObject();
        g.targets().forEach((j, n) -> mix.addProperty(j.display(), n));
        o.add("targets", mix);
        return o;
    }

    // ── changing ──────────────────────────────────────────────────────────

    private JsonObject hire(UUID me, JsonObject body) {
        Player p = online(me);
        JobType job = JobType.parse(str(body, "job"));
        if (job == null || !job.isWork()) throw new Refused("No such job.");
        Guild g = npcba.guild();
        String label = body.has("label") ? body.get("label").getAsString() : "Exact amount";
        if (label.length() > 40) label = label.substring(0, 40);
        double units;
        if (body.has("blueprint")) {
            Integer blocks = blueprintBlocks.get(str(body, "blueprint"));
            if (job != JobType.BUILDER || blocks == null || blocks <= 0) throw new Refused("That blueprint isn't ready yet.");
            units = blocks;
            label = "Blueprint " + str(body, "blueprint");
        } else if (body.has("units")) {
            units = Math.ceil(num(body, "units"));
        } else {
            units = Math.round(num(body, "coins")) * g.unitsPerCoin(job);
        }
        if (units <= 0) throw new Refused("Pick an amount of work.");
        List<String> ores = List.of();
        if (job == JobType.MINER) {
            if (!body.has("ores") || !body.get("ores").isJsonArray() || body.getAsJsonArray("ores").isEmpty()) {
                throw new Refused("Pick which ores the miner should look for.");
            }
            List<String> typed = new java.util.ArrayList<>();
            for (JsonElement el : body.getAsJsonArray("ores")) typed.add(el.isJsonNull() ? "" : el.getAsString());
            ores = Guild.parseOres(typed);
            if (ores == null) throw new Refused("A miner looks for: " + String.join(", ", Guild.ORE_KINDS) + ".");
        }
        // A miner's exact amount is typed in the picked ores' own blocks when they all count the same (32 iron is 64 of the miner's ores).
        if (job == JobType.MINER && body.has("units") && g.oreWeight(ores) > 0) units *= g.oreWeight(ores);
        String why = g.hire(p, job, units, label, ores);
        if (why != null) throw new Refused(why);
        return me(me);
    }

    private Guild.Contract mine(UUID me, JsonObject body) {
        Guild.Contract c = npcba.guild().contract(str(body, "id"));
        if (c == null || !c.owner.equals(me)) throw new Refused("That contract isn't yours (or has ended).");
        return c;
    }

    private JsonObject cancel(UUID me, JsonObject body) {
        Guild.Contract c = mine(me, body);
        npcba.guild().cancel(c, null);
        return me(me);
    }

    private JsonObject topUp(UUID me, JsonObject body) {
        Player p = online(me);
        String why = npcba.guild().topUp(p, mine(me, body), (int) Math.round(num(body, "coins")));
        if (why != null) throw new Refused(why);
        return me(me);
    }

    private JsonObject order(UUID me, JsonObject body) {
        Player p = online(me);
        int stall = body.has("stall") ? (int) num(body, "stall") : 0;
        if (stall < 1) throw new Refused("Pick which stall's librarian to reroll.");
        String why = npcba.guild().order(p, mine(me, body), str(body, "enchant"), (int) num(body, "level"), stall);
        if (why != null) throw new Refused(why);
        return me(me);
    }
}
