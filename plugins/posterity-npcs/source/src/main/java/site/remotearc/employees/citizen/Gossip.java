package site.remotearc.employees.citizen;

import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import site.remotearc.employees.ArcEmployees;
import site.remotearc.employees.Employee;
import site.remotearc.employees.job.JobType;
import site.remotearc.employees.npcba.Guild;
import site.remotearc.employees.util.KingdomBridge;

import java.io.File;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.function.Supplier;
import java.util.logging.Level;

/**
 * What citizens talk about: real things that happened, said through the
 * templates in gossip.yml. Players of the kingdom (when they were last about,
 * how they died), the NPCBA workers there and what they've done, the other
 * citizens, other kingdoms (by name, and only a vague direction), the
 * weather, the moon, raids, and the NPCBA.
 *
 * Each kingdom keeps its last 20 bits of news; news for everyone (a worker
 * retraining) is kept the same way.
 */
public final class Gossip implements Listener {

    private static final int KEEP = 20;
    private static final String EVERYONE = "";

    /** One bit of news. kind: seen, died or news. */
    record News(String kind, String player, String text, long at) {}

    private final ArcEmployees plugin;
    private final File file;
    private final Map<String, LinkedList<News>> news = new HashMap<>();
    private YamlConfiguration templates;
    private final Random random = new Random();
    private boolean dirty;

    Gossip(ArcEmployees plugin) {
        this.plugin = plugin;
        this.file = new File(new File(plugin.getDataFolder(), "citizens"), "news.yml");
        reload();
        load();
    }

    /** Reads gossip.yml (the data folder's copy, written out the first time). */
    public void reload() {
        File f = new File(plugin.getDataFolder(), "gossip.yml");
        if (!f.isFile()) plugin.saveResource("gossip.yml", false);
        templates = YamlConfiguration.loadConfiguration(f);
        var in = plugin.getResource("gossip.yml");
        if (in != null) templates.setDefaults(YamlConfiguration.loadConfiguration(new InputStreamReader(in, StandardCharsets.UTF_8)));
    }

    // ── news ──────────────────────────────────────────────────────────────

    /** Some news for a kingdom's citizens to pass on (null: for every kingdom's). */
    public void add(String kingdom, String text) {
        put(kingdom, new News("news", null, text, System.currentTimeMillis()));
    }

    private void put(String kingdom, News n) {
        String k = kingdom == null ? EVERYONE : kingdom.toLowerCase(Locale.ROOT);
        LinkedList<News> list = news.computeIfAbsent(k, x -> new LinkedList<>());
        if (n.player() != null && n.kind().equals("seen")) list.removeIf(o -> o.kind().equals("seen") && n.player().equals(o.player()));
        list.addLast(n);
        while (list.size() > KEEP) list.removeFirst();
        dirty = true;
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onQuit(PlayerQuitEvent ev) {
        String k = plugin.kingdomBridge().kingdomOf(ev.getPlayer().getUniqueId());
        if (k != null) put(k, new News("seen", ev.getPlayer().getName(), null, System.currentTimeMillis()));
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onDeath(PlayerDeathEvent ev) {
        Player p = ev.getPlayer();
        String k = plugin.kingdomBridge().kingdomOf(p.getUniqueId());
        if (k == null) return;
        String how = ev.deathMessage() == null ? "died" : PlainTextComponentSerializer.plainText().serialize(ev.deathMessage());
        if (how.startsWith(p.getName() + " ")) how = how.substring(p.getName().length() + 1);
        put(k, new News("died", p.getName(), how, System.currentTimeMillis()));
    }

    // ── a line to say ─────────────────────────────────────────────────────

    /** Something fresh for this citizen to say (not {@code last} if it can help it). */
    public String line(Employee c, String last) {
        List<Supplier<String>> kinds = new ArrayList<>(List.of(
                () -> fromNews(c), () -> fromNews(c), () -> worker(c), () -> citizen(c), () -> kingdom(c), () -> weather(c),
                () -> npcba(), () -> fromNews(c)));
        for (int tries = 0; tries < 12; tries++) {
            String s = kinds.get(random.nextInt(kinds.size())).get();
            if (s != null && !s.equals(last)) return s;
        }
        return pick("small-talk", Map.of());
    }

    private String fromNews(Employee c) {
        List<News> pool = new ArrayList<>(news.getOrDefault(EVERYONE, new LinkedList<>()));
        String k = plugin.kingdomBridge().kingdomOf(c.owner);
        if (k != null) pool.addAll(news.getOrDefault(k.toLowerCase(Locale.ROOT), new LinkedList<>()));
        if (pool.isEmpty()) return null;
        News n = pool.get(random.nextInt(pool.size()));
        String when = ago(n.at());
        return switch (n.kind()) {
            case "seen" -> {
                if (plugin.getServer().getPlayerExact(n.player()) != null) yield null;   // they're on now
                yield pick("player-seen", Map.of("player", n.player(), "when", when));
            }
            case "died" -> pick("player-died", Map.of("player", n.player(), "how", n.text(), "how_cap", cap(n.text()), "when", when));
            default -> pick("news", Map.of("text", n.text()));
        };
    }

    private String worker(Employee c) {
        if (plugin.npcba() == null) return null;
        String k = plugin.kingdomBridge().kingdomOf(c.owner);
        if (k == null) return null;
        Guild g = plugin.npcba().guild();
        List<Guild.Contract> here = new ArrayList<>();
        for (Guild.Contract ct : g.allContracts()) {
            if (ct.state == Guild.State.ACTIVE && ct.done >= 1 && k.equalsIgnoreCase(plugin.kingdomBridge().kingdomOf(ct.owner))) here.add(ct);
        }
        if (here.isEmpty()) return null;
        Guild.Contract ct = here.get(random.nextInt(here.size()));
        String owner = plugin.getServer().getOfflinePlayer(ct.owner).getName();
        return pick("worker", Map.of("worker", ct.worker, "job", ct.job.display().toLowerCase(Locale.ROOT), "done", Guild.fmt(Math.floor(g.shown(ct, ct.done))),
                "unit", g.unitShown(ct), "owner", owner == null ? "someone" : owner));
    }

    private String citizen(Employee c) {
        String k = plugin.kingdomBridge().kingdomOf(c.owner);
        List<Employee> others = new ArrayList<>();
        for (Employee o : plugin.manager().all()) {
            if (o == c || o.job != JobType.CITIZEN || o.personality == null) continue;
            String ok = plugin.kingdomBridge().kingdomOf(o.owner);
            if (k == null ? o.owner.equals(c.owner) : k.equalsIgnoreCase(ok)) others.add(o);
        }
        if (others.isEmpty()) return null;
        Employee o = others.get(random.nextInt(others.size()));
        return pick("citizen", Map.of("citizen", o.name, "does", o.personality.does, "does_cap", cap(o.personality.does)));
    }

    private String kingdom(Employee c) {
        String own = plugin.kingdomBridge().kingdomOf(c.owner);
        List<KingdomBridge.Core> others = new ArrayList<>();
        for (KingdomBridge.Core k : plugin.kingdomBridge().cores()) if (own == null || !k.kingdom().equalsIgnoreCase(own)) others.add(k);
        if (others.isEmpty()) return null;
        KingdomBridge.Core k = others.get(random.nextInt(others.size()));
        Location at = c.location;
        String dir = at == null || at.getWorld() == null || !at.getWorld().getName().equals(k.world()) ? "far away"
                : "to the " + direction(k.x() - at.getX(), k.z() - at.getZ());
        return pick("kingdom", Map.of("kingdom", k.kingdom(), "direction", dir));
    }

    /** "north", "south-east": never coordinates. */
    static String direction(double dx, double dz) {
        double a = Math.toDegrees(Math.atan2(dx, -dz));   // 0 = north (−z), 90 = east (+x)
        if (a < 0) a += 360;
        String[] names = {"north", "north-east", "east", "south-east", "south", "south-west", "west", "north-west"};
        return names[(int) Math.round(a / 45) % 8];
    }

    private String weather(Employee c) {
        World w = c.location == null ? null : c.location.getWorld();
        if (w == null || w.getEnvironment() != World.Environment.NORMAL) return null;
        if (!w.getRaids().isEmpty()) {
            for (var r : w.getRaids()) {
                if (r.getLocation().distanceSquared(c.location) < 200 * 200) return pick("raid", Map.of());
            }
        }
        if (w.isThundering()) return pick("thunder", Map.of());
        if (w.hasStorm()) return pick("rain", Map.of());
        long day = w.getFullTime() / 24000 % 8;
        if (day == 0 && random.nextBoolean()) return pick("full-moon", Map.of());
        if (day == 4 && random.nextBoolean()) return pick("new-moon", Map.of());
        return pick("clear", Map.of());
    }

    private String npcba() {
        if (plugin.npcba() == null) return null;
        Guild g = plugin.npcba().guild();
        Map<JobType, Integer> t = g.targets();
        JobType busy = null;
        JobType shortJob = null;
        for (JobType j : JobType.WORK) {
            if (busy == null || t.get(j) > t.get(busy)) busy = j;
            if (g.freeCount(j) == 0 && (shortJob == null || random.nextBoolean())) shortJob = j;
        }
        List<String> lines = new ArrayList<>(templates.getStringList("npcba"));
        if (shortJob == null) lines.removeIf(l -> l.contains("{short}"));
        if (lines.isEmpty()) return null;
        String l = lines.get(random.nextInt(lines.size()));
        return fill(l, Map.of("roster", String.valueOf(g.roster().size()), "busy", busy == null ? "worker" : busy.display().toLowerCase(Locale.ROOT),
                "short", shortJob == null ? "worker" : shortJob.display().toLowerCase(Locale.ROOT)));
    }

    private String pick(String kind, Map<String, String> with) {
        List<String> lines = templates.getStringList(kind);
        if (lines.isEmpty()) return null;
        return fill(lines.get(random.nextInt(lines.size())), with);
    }

    private static String fill(String line, Map<String, String> with) {
        for (Map.Entry<String, String> e : with.entrySet()) line = line.replace("{" + e.getKey() + "}", e.getValue() == null ? "" : e.getValue());
        return line;
    }

    private static String cap(String s) {
        return s == null || s.isEmpty() ? "" : Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }

    /** "earlier today", "yesterday", "3 days ago". */
    static String ago(long at) {
        long h = (System.currentTimeMillis() - at) / 3_600_000;
        if (h < 1) return "just now";
        if (h < 20) return "earlier today";
        long d = Math.max(1, Math.round(h / 24.0));
        return d == 1 ? "yesterday" : d + " days ago";
    }

    // ── saving ────────────────────────────────────────────────────────────

    private void load() {
        if (!file.isFile()) return;
        YamlConfiguration y = YamlConfiguration.loadConfiguration(file);
        for (String k : y.getKeys(false)) {
            LinkedList<News> list = new LinkedList<>();
            for (Map<?, ?> m : y.getMapList(k)) {
                try {
                    list.add(new News(String.valueOf(m.get("kind")), m.get("player") == null ? null : String.valueOf(m.get("player")),
                            m.get("text") == null ? null : String.valueOf(m.get("text")), Long.parseLong(String.valueOf(m.get("at")))));
                } catch (RuntimeException ignored) {
                    // skip a damaged entry
                }
            }
            news.put(k.equals("_everyone") ? EVERYONE : k, list);
        }
    }

    void save() {
        if (!dirty) return;
        YamlConfiguration y = new YamlConfiguration();
        for (Map.Entry<String, LinkedList<News>> e : news.entrySet()) {
            List<Map<String, Object>> out = new ArrayList<>();
            for (News n : e.getValue()) {
                Map<String, Object> m = new HashMap<>();
                m.put("kind", n.kind());
                if (n.player() != null) m.put("player", n.player());
                if (n.text() != null) m.put("text", n.text());
                m.put("at", n.at());
                out.add(m);
            }
            y.set(e.getKey().isEmpty() ? "_everyone" : e.getKey(), out);
        }
        try {
            file.getParentFile().mkdirs();
            y.save(file);
            dirty = false;
        } catch (IOException ex) {
            plugin.getLogger().log(Level.WARNING, "Could not save citizens/news.yml", ex);
        }
    }
}
