package site.remotearc.employees.npcba;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.OfflinePlayer;
import org.bukkit.Registry;
import org.bukkit.World;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Player;
import org.bukkit.entity.Villager;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.MerchantRecipe;
import org.bukkit.inventory.meta.EnchantmentStorageMeta;
import site.remotearc.employees.ArcEmployees;
import site.remotearc.employees.Employee;
import site.remotearc.employees.EmployeeManager;
import site.remotearc.employees.Personality;
import site.remotearc.employees.Skin;
import site.remotearc.employees.gui.Describe;
import site.remotearc.employees.job.JobType;
import site.remotearc.employees.job.Stalls;
import site.remotearc.employees.storage.StorageTarget;
import site.remotearc.employees.util.Items;
import site.remotearc.employees.util.Msg;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import java.util.logging.Level;

/**
 * The NPCBA's workers' guild: a roster of named workers, each with one job,
 * hired out on prepaid contracts.
 *
 * The roster is twice the number of active players (on in the last 14
 * days), at least 10 and at most 40: one of every job, the rest shared out by
 * what players have asked for over the last 14 days. A worker that comes
 * back free while its job has more workers than it needs retrains into the
 * job that is shortest.
 *
 * A contract is paid up front, in coins taken from your inventory, and sized
 * in the job's own units (logs cut, crops harvested, ...). Every 5 seconds the
 * worker's counters are read and charged against what you paid. It ends when
 * the work is done, when you cancel, or when you've been away for 7 days:
 * what it carries goes to its storage (the rest to your mailbox) and the
 * coins it didn't use come back. No worker free for that job: you join its
 * queue (coins held) and get the next one; leaving the queue refunds you.
 */
public final class Guild {

    public enum State { QUEUED, READY, ACTIVE }

    /** One worker on the roster. Free workers don't exist in the world. */
    static final class Member {
        final String name;
        JobType job;
        Skin skin;
        Personality personality;
        /** Changes of job, newest last ("Was a miner until December 2026"). */
        final List<String> notes = new ArrayList<>();
        String contract;

        Member(String name, JobType job, Skin skin, Personality personality) {
            this.name = name;
            this.job = job;
            this.skin = skin;
            this.personality = personality;
        }
    }

    /** One contract, from paying to the end. */
    public static final class Contract {
        public final String id;
        public final UUID owner;
        public final JobType job;
        public State state = State.QUEUED;
        public String worker;
        public UUID employee;
        /** Coins paid in (held), top-ups included. */
        public int paid;
        /** The work bought, in the job's units. */
        public double units;
        /** The work done so far, in the job's units. */
        public double done;
        /** Coins charged for enchantment orders (traders). */
        public int extra;
        /** Ticks on duty (guards, and farmers and ranchers on a wage, are paid by the Minecraft day). */
        public long dutyTicks;
        /**
         * Paid a daily wage (farmers and ranchers hired since wages came in):
         * the units are Minecraft days on duty. False for contracts from before,
         * which keep being billed per crop or animal.
         */
        public boolean wage;
        /** "Small", "Exact amount", a blueprint's name. */
        public String label;
        public long created, started;
        /** Enchantment orders waiting: "mending 1", "fortune 3". */
        public final List<String> orders = new ArrayList<>();
        /** Miners: the ore kinds picked when hiring ("iron", "nether_gold"); empty = every ore. */
        public final List<String> ores = new ArrayList<>();

        Contract(String id, UUID owner, JobType job) {
            this.id = id;
            this.owner = owner;
            this.job = job;
        }

        /** The work done at the job's price, plus orders. */
        public double used(Guild g) {
            return done / g.rate(this) + extra;
        }

        /**
         * Coins used so far: the work at the job's price plus orders, never
         * more than paid, and once the worker has come out at least the
         * minimum (a call-out fee: starting and cancelling straight away isn't free).
         */
        public double charged(Guild g) {
            double floor = state == State.ACTIVE ? Math.min(paid, g.minCoins()) : 0;
            return Math.min(paid, Math.max(floor, used(g)));
        }
    }

    private static final long DAY = 24L * 3600 * 1000;
    private static final int RULE_RADIUS = 150;

    private final Npcba npcba;
    private final ArcEmployees plugin;
    private final File file;
    private final Random random = new Random();
    private final Map<String, Member> roster = new LinkedHashMap<>();
    private final Map<String, Contract> contracts = new LinkedHashMap<>();
    /** Demand over the last 14 days: {millis, job ordinal}, a contract started or a queue joined. */
    private final List<long[]> demand = new ArrayList<>();
    /** Each player's last hire (millis), for the one-every-5-seconds limit. */
    private final Map<UUID, Long> lastHire = new java.util.HashMap<>();
    private boolean dirty;
    private volatile boolean writing;
    private int activeCache = -1;
    private long activeAt;

    Guild(Npcba npcba) {
        this.npcba = npcba;
        this.plugin = npcba.plugin();
        this.file = new File(new File(plugin.getDataFolder(), "npcba"), "guild.yml");
        load();
    }

    // ── prices ────────────────────────────────────────────────────────────

    private static final Map<JobType, Double> DEFAULT_PRICE = new EnumMap<>(Map.of(
            JobType.LUMBERJACK, 64.0, JobType.FARMER, 40.0, JobType.MINER, 64.0, JobType.QUARRY, 256.0,
            JobType.BUILDER, 100.0, JobType.SMELTER, 320.0, JobType.RANCHER, 10.0, JobType.TRADER, 32.0,
            JobType.COURIER, 1280.0, JobType.BODYGUARD, 2.0));

    /** Ores worth more than the miner's price, by kind: how many of them one coin buys ({@code npcba.miner-ores}). */
    private static final Map<String, Double> DEFAULT_MINER_ORES = new LinkedHashMap<>();
    static {
        DEFAULT_MINER_ORES.put("iron", 32.0);
        DEFAULT_MINER_ORES.put("gold", 32.0);
        DEFAULT_MINER_ORES.put("emerald", 16.0);
    }

    /** Jobs paid a daily wage (coins per Minecraft day on duty) instead of by the piece. */
    public static boolean wageJob(JobType job) {
        return job == JobType.FARMER || job == JobType.RANCHER;
    }

    /** A wage job's coins per Minecraft day on duty ({@code npcba.daily-wage.<job>}, 1). */
    public double wagePerDay(JobType job) {
        double d = plugin.getConfig().getDouble("npcba.daily-wage." + job.key(), 1);
        return d > 0 ? d : 1;
    }

    /** The most days one wage contract can hold, top-ups included ({@code npcba.daily-max-days}, 14). */
    public int maxDays() {
        return Math.max(1, plugin.getConfig().getInt("npcba.daily-max-days", 14));
    }

    /** What a new contract for this job buys per coin: days for wage jobs, the job's work otherwise. */
    public double unitsPerCoin(JobType job) {
        return wageJob(job) ? 1.0 / wagePerDay(job) : pieceRate(job);
    }

    /** What this contract buys per coin (contracts from before wages keep the piece rate). */
    public double rate(Contract c) {
        return c.wage ? 1.0 / wagePerDay(c.job) : pieceRate(c.job);
    }

    /** How much of the job's work one coin buys, paid by the piece. */
    private double pieceRate(JobType job) {
        double d = plugin.getConfig().getDouble("npcba.prices." + job.key(), DEFAULT_PRICE.getOrDefault(job, 10.0));
        return d > 0 ? d : DEFAULT_PRICE.getOrDefault(job, 10.0);
    }

    /** An ore's kind for {@code npcba.miner-ores}: "iron" for iron and deepslate iron ore, "nether_gold"... */
    static String oreKind(org.bukkit.Material ore) {
        String n = ore.name().toLowerCase(Locale.ROOT);
        if (n.startsWith("deepslate_")) n = n.substring("deepslate_".length());
        return n.endsWith("_ore") ? n.substring(0, n.length() - "_ore".length()) : n;
    }

    /** Ore blocks of this kind one coin buys from a miner: its own price if it has one, the miner's otherwise. */
    private double orePerCoin(String kind) {
        double base = pieceRate(JobType.MINER);
        ConfigurationSection s = plugin.getConfig().getConfigurationSection("npcba.miner-ores");
        double d = s != null ? s.getDouble(kind, 0) : DEFAULT_MINER_ORES.getOrDefault(kind, 0.0);
        return d > 0 ? d : base;
    }

    /**
     * How many of the miner's ores this ore counts as: 1 for coal or copper, 2 for
     * iron when iron is 32 a coin against the miner's 64. So a contract's ores
     * are counted at the miner's price, whatever the mix.
     */
    public double oreWeight(org.bukkit.Material ore) {
        return oreWeight(oreKind(ore));
    }

    /** How many of the miner's ores one ore of this kind counts as (iron: 2 when iron is 32 a coin against the miner's 64). */
    public double oreWeight(String kind) {
        return pieceRate(JobType.MINER) / orePerCoin(kind);
    }

    /** What every one of these kinds counts as, if they all count the same (iron and gold: 2); 0 if they differ or none is named. */
    public double oreWeight(Collection<String> kinds) {
        double w = 0;
        for (String k : kinds) {
            double x = oreWeight(k);
            if (w == 0) w = x;
            else if (Math.abs(w - x) > 1e-9) return 0;
        }
        return w;
    }

    /**
     * What a contract's counts are divided by to show them in ore blocks: a
     * miner hired for iron alone counts 2 for each block, so its 64 is shown
     * as 32 iron ore. 1 for other jobs, and for a mix of ores that count differently.
     */
    public double shownScale(Contract c) {
        if (c.job != JobType.MINER || c.wage) return 1;
        double w = oreWeight(c.ores);
        return w > 0 ? w : 1;
    }

    /** A count of this contract's work as the player sees it (see {@link #shownScale}). */
    public double shown(Contract c, double v) {
        return v / shownScale(c);
    }

    /** What this contract is shown in: "iron ore mined", or for a mix "ores mined (iron and gold count as 2)". */
    public String unitShown(Contract c) {
        if (c.job != JobType.MINER || c.wage) return unit(c);
        if (!c.ores.isEmpty() && oreWeight(c.ores) > 0) return oresText(c.ores) + " ore mined";
        String note = weightNote(c.ores);
        return unit(c) + (note.isEmpty() ? "" : " (" + note + ")");
    }

    /** "iron and gold count as 2, emerald as 4" for the kinds (every one for none) that don't count as 1; "" if they all do. */
    public String weightNote(Collection<String> kinds) {
        Map<Double, List<String>> byWeight = new LinkedHashMap<>();
        for (String k : ORE_KINDS) {
            if (!kinds.isEmpty() && !kinds.contains(k)) continue;
            double w = oreWeight(k);
            if (Math.abs(w - 1) > 1e-9) byWeight.computeIfAbsent(w, x -> new ArrayList<>()).add(k.replace('_', ' '));
        }
        List<String> parts = new ArrayList<>();
        byWeight.forEach((w, ks) -> parts.add(String.join(" and ", ks) + (!parts.isEmpty() ? " as " : ks.size() == 1 ? " counts as " : " count as ") + fmt(w)));
        return String.join(", ", parts);
    }

    /** The ore kinds a miner can be hired for, in this order: every ore but diamonds and debris (those stay for players). */
    public static final List<String> ORE_KINDS = List.of("coal", "copper", "iron", "gold", "redstone", "lapis", "emerald",
            "nether_quartz", "nether_gold");

    /** "iron" -> "Iron", "nether_quartz" -> "Nether quartz". */
    public static String oreName(String kind) {
        String n = kind.replace('_', ' ');
        return Character.toUpperCase(n.charAt(0)) + n.substring(1);
    }

    /** Ore blocks of one kind a coin buys from a miner, for the hiring page. */
    public double orePrice(String kind) {
        return orePerCoin(kind);
    }

    /** The ore blocks for these kinds (stone and deepslate ones both); every ore a miner may mine for none. */
    public static Set<org.bukkit.Material> oreBlocks(Collection<String> kinds) {
        Set<org.bukkit.Material> out = java.util.EnumSet.noneOf(org.bukkit.Material.class);
        for (org.bukkit.Material m : site.remotearc.employees.util.MaterialList.ORES) {
            String k = oreKind(m);
            if (ORE_KINDS.contains(k) && (kinds.isEmpty() || kinds.contains(k))) out.add(m);
        }
        return out;
    }

    /** Ore kinds from what a player typed or ticked ("Iron", "deepslate_iron_ore", "quartz"); null if one isn't an ore a miner mines. */
    public static List<String> parseOres(Collection<String> typed) {
        List<String> out = new ArrayList<>();
        for (String t : typed) {
            if (t == null || t.isBlank()) continue;
            String k = t.toLowerCase(Locale.ROOT).trim().replace(' ', '_');
            if (k.equals("all") || k.equals("ores") || k.equals("all_ores")) return new ArrayList<>();
            if (k.startsWith("deepslate_")) k = k.substring("deepslate_".length());
            if (k.endsWith("_ore")) k = k.substring(0, k.length() - "_ore".length());
            if (k.equals("quartz")) k = "nether_quartz";
            if (k.equals("lapis_lazuli")) k = "lapis";
            if (!ORE_KINDS.contains(k)) return null;
            if (!out.contains(k)) out.add(k);
        }
        if (out.size() == ORE_KINDS.size()) out.clear();   // every one: the same as all
        return out;
    }

    /** "iron and gold", or "every ore" for an empty list. */
    public static String oresText(List<String> kinds) {
        if (kinds.isEmpty()) return "every ore (but diamonds and debris)";
        List<String> names = new ArrayList<>();
        for (String k : kinds) names.add(k.replace('_', ' '));
        if (names.size() == 1) return names.get(0);
        return String.join(", ", names.subList(0, names.size() - 1)) + " and " + names.get(names.size() - 1);
    }

    /** Other prices within the job, for the hiring menus: "iron and gold: 32, emerald: 16", or "". */
    public String priceNote(JobType job) {
        if (job != JobType.MINER) return "";
        ConfigurationSection s = plugin.getConfig().getConfigurationSection("npcba.miner-ores");
        Map<String, Double> per = new LinkedHashMap<>();
        if (s == null) per.putAll(DEFAULT_MINER_ORES);
        else for (String k : s.getKeys(false)) if (s.getDouble(k, 0) > 0) per.put(k.toLowerCase(Locale.ROOT), s.getDouble(k));
        double base = pieceRate(JobType.MINER);
        Map<Double, List<String>> byPrice = new LinkedHashMap<>();
        per.forEach((k, v) -> { if (Math.abs(v - base) > 1e-9) byPrice.computeIfAbsent(v, x -> new ArrayList<>()).add(k.replace('_', ' ')); });
        List<String> parts = new ArrayList<>();
        byPrice.forEach((v, kinds) -> parts.add(String.join(" and ", kinds) + ": " + fmt(v)));
        return String.join(", ", parts);
    }

    /** The smallest contract, in coins, and the least a contract costs once its worker has come out ({@code npcba.min-contract}, 1). */
    public int minCoins() {
        return Math.max(1, plugin.getConfig().getInt("npcba.min-contract", 1));
    }

    /** "1 coin", "1.5 coins". */
    public static String coinsText(double coins) {
        return fmt(coins) + (Math.abs(coins - 1) < 1e-9 ? " coin" : " coins");
    }

    /** What a new contract for this job is counted in: "logs cut", "Minecraft days on duty". */
    public static String unit(JobType job) {
        return wageJob(job) ? DAYS : pieceUnit(job);
    }

    /** What this contract is counted in. */
    public static String unit(Contract c) {
        return c.wage ? DAYS : pieceUnit(c.job);
    }

    private static final String DAYS = "Minecraft days on duty";

    private static String pieceUnit(JobType job) {
        return switch (job) {
            case LUMBERJACK -> "logs cut";
            case FARMER -> "crops harvested";
            case MINER -> "ores mined";
            case QUARRY -> "blocks dug";
            case BUILDER -> "blocks placed or repaired";
            case SMELTER -> "items smelted";
            case RANCHER -> "animals bred, culled or sheared";
            case TRADER -> "trades made";
            case COURIER -> "items moved";
            case BODYGUARD -> DAYS;
            case CITIZEN -> "nothing";
        };
    }

    /** The job's work so far, read from its counters (guards and wage contracts: days on duty). */
    double counter(Contract c, Employee e) {
        if (c.wage) return c.dutyTicks / 24000.0;
        Employee.Stats s = e.stats;
        return switch (c.job) {
            case LUMBERJACK -> s.logsCut;
            case FARMER -> s.cropsHarvested;
            case MINER -> s.oreValue;
            case QUARRY -> s.blocksMined;
            case BUILDER -> s.blocksPlaced + s.blocksRepaired;
            case SMELTER -> s.itemsSmelted;
            case RANCHER -> s.animalsBred + s.animalsCulled + s.sheepSheared;
            case TRADER -> s.tradesMade;
            case COURIER -> s.itemsMoved;
            case BODYGUARD -> c.dutyTicks / 24000.0;
            case CITIZEN -> 0;
        };
    }

    /** Coins for {@code units} of work (rounded up), at least the minimum. */
    public int priceOf(JobType job, double units) {
        return Math.max(minCoins(), (int) Math.ceil(units / unitsPerCoin(job) - 1e-9));
    }

    // ── the roster ────────────────────────────────────────────────────────

    /** Players on in the last 14 days (cached for an hour). */
    public int activePlayers() {
        long now = System.currentTimeMillis();
        if (activeCache >= 0 && now - activeAt < 3600_000) return Math.max(activeCache, Bukkit.getOnlinePlayers().size());
        Set<UUID> seen = new HashSet<>();
        for (Player p : Bukkit.getOnlinePlayers()) seen.add(p.getUniqueId());
        for (OfflinePlayer op : Bukkit.getOfflinePlayers()) {
            if (now - op.getLastSeen() <= 14 * DAY) seen.add(op.getUniqueId());
        }
        activeCache = seen.size();
        activeAt = now;
        return activeCache;
    }

    /** 2 per active player, 10 to 40. */
    public int targetSize() {
        int min = plugin.getConfig().getInt("npcba.roster.min", 10), max = plugin.getConfig().getInt("npcba.roster.max", 40);
        int per = plugin.getConfig().getInt("npcba.roster.per-active-player", 2);
        return Math.max(Math.max(min, JobType.WORK.size()), Math.min(max, per * activePlayers()));
    }

    /** How many workers each job should have: one each, the rest by demand over the last 14 days. */
    public Map<JobType, Integer> targets() {
        Map<JobType, Integer> t = new EnumMap<>(JobType.class);
        for (JobType j : JobType.WORK) t.put(j, 1);
        int rest = targetSize() - JobType.WORK.size();
        if (rest <= 0) return t;
        long since = System.currentTimeMillis() - 14 * DAY;
        demand.removeIf(d -> d[0] < since);
        Map<JobType, Integer> asked = new EnumMap<>(JobType.class);
        for (long[] d : demand) {
            JobType j = JobType.values()[(int) d[1]];
            if (j.isWork()) asked.merge(j, 1, Integer::sum);
        }
        int total = asked.values().stream().mapToInt(Integer::intValue).sum();
        if (total == 0) {
            // Nobody's asked for anything yet: share them round the jobs evenly.
            for (int i = 0; i < rest; i++) t.merge(JobType.WORK.get(i % JobType.WORK.size()), 1, Integer::sum);
            return t;
        }
        // Largest remainder: each job's share of the rest, whole workers first, then the biggest fractions.
        Map<JobType, Double> frac = new EnumMap<>(JobType.class);
        int given = 0;
        for (JobType j : JobType.WORK) {
            double share = rest * asked.getOrDefault(j, 0) / (double) total;
            int whole = (int) Math.floor(share);
            t.merge(j, whole, Integer::sum);
            given += whole;
            frac.put(j, share - whole);
        }
        List<JobType> order = new ArrayList<>(JobType.WORK);
        order.sort((a, b) -> Double.compare(frac.get(b), frac.get(a)));
        for (int i = 0; given < rest; i++, given++) t.merge(order.get(i % order.size()), 1, Integer::sum);
        return t;
    }

    private Map<JobType, Integer> counts() {
        Map<JobType, Integer> c = new EnumMap<>(JobType.class);
        for (JobType j : JobType.WORK) c.put(j, 0);
        for (Member m : roster.values()) c.merge(m.job, 1, Integer::sum);
        return c;
    }

    /** The job furthest under its target, or null if none is under. */
    private JobType shortest(Map<JobType, Integer> targets, Map<JobType, Integer> counts) {
        JobType best = null;
        int gap = 0;
        for (JobType j : JobType.WORK) {
            int g = targets.get(j) - counts.getOrDefault(j, 0);
            if (g > gap) {
                gap = g;
                best = j;
            }
        }
        return best;
    }

    /** Grows or shrinks the roster to its size (only free workers leave), then hands queued contracts to free workers. */
    void balance() {
        Map<JobType, Integer> targets = targets();
        int size = targetSize();
        while (roster.size() < size) {
            Map<JobType, Integer> counts = counts();
            JobType j = shortest(targets, counts);
            if (j == null) j = JobType.WORK.get(random.nextInt(JobType.WORK.size()));
            Member m = new Member(newName(), j, Skin.random(random), Personality.random(random));
            roster.put(m.name.toLowerCase(Locale.ROOT), m);
            dirty = true;
        }
        while (roster.size() > size) {
            Map<JobType, Integer> counts = counts();
            Member leave = null;
            int over = 0;
            for (Member m : roster.values()) {
                if (m.contract != null) continue;
                int o = counts.get(m.job) - targets.get(m.job);
                if (counts.get(m.job) > 1 && o > over) {
                    over = o;
                    leave = m;
                }
            }
            if (leave == null) break;
            roster.remove(leave.name.toLowerCase(Locale.ROOT));
            npcba.gossip(null, leave.name + " left the NPCBA guild to see the world.");
            dirty = true;
        }
        for (Member m : roster.values()) if (m.contract == null) retrainIfSpare(m, targets);
        for (Member m : new ArrayList<>(roster.values())) if (m.contract == null) assignNext(m);
    }

    private String newName() {
        List<String> pool = new ArrayList<>(plugin.settings().names);
        pool.addAll(List.of("Alder", "Briar", "Corin", "Dell", "Elm", "Fennel", "Garnet", "Hollis", "Iris", "Jasper", "Kestrel", "Linden",
                "Marlo", "Nell", "Orrin", "Pell", "Quill", "Rowan", "Sorrel", "Tamsin", "Umber", "Vale", "Wren", "Yarrow", "Zephyr",
                "Ash", "Birch", "Clover", "Dusk", "Ember", "Flint", "Gale", "Heath", "Ivy", "Juniper", "Knox", "Lark", "Moss", "Nettle"));
        Collections.shuffle(pool, random);
        // Not a name a citizen (or anyone's NPC) already has, so "Ned" in chat is never two people.
        java.util.Set<String> taken = new java.util.HashSet<>();
        for (var e : plugin.manager().all()) taken.add(e.name.toLowerCase(Locale.ROOT));
        for (String n : pool) {
            String k = n.toLowerCase(Locale.ROOT);
            if (EmployeeManager.NAME.matcher(n).matches() && !roster.containsKey(k) && !taken.contains(k)) return n;
        }
        for (int i = 1; ; i++) if (!roster.containsKey(("worker" + i))) return "Worker" + i;
    }

    /** Back from a contract while its job has more workers than it needs: it learns the shortest job. */
    private void retrainIfSpare(Member m, Map<JobType, Integer> targets) {
        Map<JobType, Integer> counts = counts();
        if (counts.get(m.job) <= targets.get(m.job)) return;
        if (hasQueue(m.job)) return;   // people are waiting for this job: stays
        JobType to = shortest(targets, counts);
        if (to == null || to == m.job) return;
        String was = m.job.display().toLowerCase(Locale.ROOT);
        m.notes.add("Was a " + was + " until " + java.time.LocalDate.now().getMonth().getDisplayName(java.time.format.TextStyle.FULL, Locale.ENGLISH)
                + " " + java.time.LocalDate.now().getYear() + ", then retrained as a " + to.display().toLowerCase(Locale.ROOT) + ".");
        while (m.notes.size() > 3) m.notes.remove(0);
        npcba.gossip(null, m.name + " from the NPCBA just retrained from " + was + " to " + to.display().toLowerCase(Locale.ROOT) + ".");
        m.job = to;
        dirty = true;
    }

    public Member member(String name) {
        return name == null ? null : roster.get(name.toLowerCase(Locale.ROOT));
    }

    public List<Member> roster() {
        return List.copyOf(roster.values());
    }

    public String memberName(Member m) {
        return m.name;
    }

    public JobType memberJob(Member m) {
        return m.job;
    }

    public String memberContract(Member m) {
        return m.contract;
    }

    public List<String> memberNotes(Member m) {
        return List.copyOf(m.notes);
    }

    public Personality memberTrait(Member m) {
        return m.personality;
    }

    private Member freeWorker(JobType job) {
        for (Member m : roster.values()) if (m.job == job && m.contract == null) return m;
        return null;
    }

    public int freeCount(JobType job) {
        int n = 0;
        for (Member m : roster.values()) if (m.job == job && m.contract == null) n++;
        return n;
    }

    private boolean hasQueue(JobType job) {
        for (Contract c : contracts.values()) if (c.job == job && c.state == State.QUEUED) return true;
        return false;
    }

    public int queueLength(JobType job) {
        int n = 0;
        for (Contract c : contracts.values()) if (c.job == job && c.state == State.QUEUED) n++;
        return n;
    }

    /** Where this contract stands in its job's queue (1 = next), or 0. */
    public int queuePosition(Contract c) {
        if (c.state != State.QUEUED) return 0;
        int n = 0;
        for (Contract o : contracts.values()) {
            if (o.job == c.job && o.state == State.QUEUED) n++;
            if (o == c) return n;
        }
        return 0;
    }

    /** Gives a free worker the oldest queued contract for its job, if there is one. */
    private void assignNext(Member m) {
        if (m.contract != null) return;
        for (Contract c : contracts.values()) {
            if (c.state == State.QUEUED && c.job == m.job) {
                assign(c, m);
                return;
            }
        }
    }

    private void assign(Contract c, Member m) {
        c.worker = m.name;
        c.state = State.READY;
        m.contract = c.id;
        dirty = true;
        npcba.bank().notice(c.owner, "<gold>" + m.name + " the " + c.job.display().toLowerCase(Locale.ROOT) + " is ready to work for you.</gold> "
                + "<gray>Stand where they should work, then <click:run_command:/npcba start " + m.name + "><green>[Start here]</green></click>"
                + " <gray>(or /npcba start " + m.name + ")");
    }

    // ── contracts ─────────────────────────────────────────────────────────

    public List<Contract> contractsOf(UUID owner) {
        List<Contract> out = new ArrayList<>();
        for (Contract c : contracts.values()) if (c.owner.equals(owner)) out.add(c);
        return out;
    }

    public Contract contract(String id) {
        return id == null ? null : contracts.get(id);
    }

    public Collection<Contract> allContracts() {
        return Collections.unmodifiableCollection(contracts.values());
    }

    /** The contract an employee is working, or null. */
    public Contract contractOf(Employee e) {
        return e.contract == null ? null : contracts.get(e.contract);
    }

    /** A player's contract by its worker's name (or the only one they have, for null). */
    public Contract find(UUID owner, String worker) {
        List<Contract> mine = contractsOf(owner);
        if (worker == null) return mine.size() == 1 ? mine.get(0) : null;
        for (Contract c : mine) if (c.worker != null && c.worker.equalsIgnoreCase(worker)) return c;
        for (Contract c : mine) if (c.id.equalsIgnoreCase(worker)) return c;
        return null;
    }

    public int maxPerPlayer() {
        return Math.max(1, plugin.getConfig().getInt("npcba.contracts-per-player", 2));
    }

    /**
     * Hires a worker: takes the coins from the player's inventory and starts a
     * contract for {@code units} of the job's work (queued if nobody's free).
     * Returns null on success, or why not.
     */
    public String hire(Player p, JobType job, double units, String label) {
        return hire(p, job, units, label, List.of());
    }

    /** As above; {@code ores}: for a miner, the ore kinds it looks for (see {@link #ORE_KINDS}; empty = every ore). */
    public String hire(Player p, JobType job, double units, String label, List<String> ores) {
        if (job == null || !job.isWork()) return "That isn't a job the NPCBA hires out.";
        if (ores == null) return "Pick ores from: " + String.join(", ", ORE_KINDS) + ".";
        if (units <= 0 || Double.isNaN(units) || units > 1_000_000) return "Pick an amount of work.";
        long now = System.currentTimeMillis();
        Long last = lastHire.get(p.getUniqueId());
        if (last != null && now - last < 5000) return "One hire every 5 seconds, please.";
        if (contractsOf(p.getUniqueId()).size() >= maxPerPlayer()) {
            return "You already have " + maxPerPlayer() + " contracts (queued ones count). Wait for one to finish, or cancel one.";
        }
        if (p.getGameMode() != org.bukkit.GameMode.SURVIVAL && !p.hasPermission("employees.admin")) {
            return "Hiring takes coins from your inventory in survival mode.";
        }
        if (wageJob(job) && units > maxDays() + 1e-9) {
            return "A " + job.display().toLowerCase(Locale.ROOT) + " can be hired for at most " + maxDays() + " days at a time.";
        }
        int coins = priceOf(job, units);
        if (!Coins.take(p, coins)) {
            return "That costs " + Coins.text(coins) + " and you're carrying " + Coins.count(p) + ". Coins come from your inventory"
                    + " (not chests): deposit diamonds with /npcba deposit.";
        }
        lastHire.put(p.getUniqueId(), now);
        npcba.bank().spent(p.getUniqueId(), coins, "hired a " + job.display().toLowerCase(Locale.ROOT) + " (" + label + ")");
        Contract c = new Contract(UUID.randomUUID().toString().substring(0, 8), p.getUniqueId(), job);
        c.paid = coins;
        c.wage = wageJob(job);
        c.units = c.wage ? coins / wagePerDay(job) : units;   // whole coins buy a little more than asked, never less
        c.label = label;
        c.created = now;
        if (job == JobType.MINER) c.ores.addAll(ores);
        contracts.put(c.id, c);
        demand.add(new long[]{now, job.ordinal()});
        dirty = true;
        Member m = freeWorker(job);
        if (m != null) assign(c, m);
        else {
            Msg.send(p, "<gold>Paid " + Coins.text(coins) + ".</gold> <gray>Every " + job.display().toLowerCase(Locale.ROOT)
                    + " is busy: you're number <white>" + queuePosition(c) + "</white> in the queue. You'll hear when one is free;"
                    + " leaving the queue gives the coins back.");
        }
        plugin.getLogger().info(p.getName() + " paid " + coins + " coins for a " + job.key() + " contract (" + label + ", " + fmt(shown(c, c.units)) + " " + unitShown(c)
                + (job == JobType.MINER ? ", " + oresText(c.ores) : "") + ").");
        return null;
    }

    /** Puts a READY contract's worker to work where the player stands. Null on success, or why not. */
    public String start(Player p, String worker) {
        Contract c = null;
        for (Contract o : contractsOf(p.getUniqueId())) {
            if (o.state != State.READY) continue;
            if (worker == null || worker.equalsIgnoreCase(o.worker)) {
                c = o;
                break;
            }
        }
        if (c == null) {
            return worker == null ? "None of your workers is waiting to start. (/npcba contracts)" : worker + " isn't waiting to start for you.";
        }
        Location at = p.getLocation();
        String near = foreignCore(p.getUniqueId(), at);
        if (near != null) return "That's within " + RULE_RADIUS + " blocks of " + near + "'s Core: NPCBA workers don't work near other kingdoms.";
        Member m = member(c.worker);
        EmployeeManager mgr = plugin.manager();
        String name = c.worker;
        for (int n = 2; mgr.nameTaken(p.getUniqueId(), name); n++) name = c.worker + n;
        Employee e = mgr.hire(p.getUniqueId(), c.job, name, at);
        e.contract = c.id;
        if (c.job == JobType.MINER && !c.ores.isEmpty()) {
            e.filter.clear();
            e.filter.addAll(oreBlocks(c.ores));
        }
        if (m != null) {
            e.skin = m.skin;
            e.personality = m.personality;
        }
        mgr.applySkin(e);
        mgr.updateLabel(e);
        c.employee = e.id;
        c.state = State.ACTIVE;
        c.started = System.currentTimeMillis();
        mgr.save();
        dirty = true;
        Msg.send(p, "<gold>" + e.name + " the " + c.job.display().toLowerCase(Locale.ROOT) + " is here.</gold> <gray>They work the area round this spot."
                + " Right-click them to change their work area or where they deliver. The contract ends after <white>" + fmt(shown(c, c.units)) + " "
                + unitShown(c) + "</white>; unused coins come back."
                + (c.job == JobType.MINER ? " They look for <white>" + oresText(c.ores) + "</white> (change it in their menu: Filter)." : ""));
        return null;
    }

    /** The name of another kingdom whose Core is within 150 blocks of this spot, or null. */
    public String foreignCore(UUID player, Location at) {
        if (at == null || at.getWorld() == null) return null;
        String own = plugin.kingdomBridge().kingdomOf(player);
        return plugin.kingdomBridge().foreignCoreNear(own, at.getWorld().getName(), at.getX(), at.getZ(), RULE_RADIUS);
    }

    /** Adds coins to a contract (more work). Null on success, or why not. */
    public String topUp(Player p, Contract c, int coins) {
        if (c == null || !c.owner.equals(p.getUniqueId())) return "That isn't your contract.";
        if (coins < 1 || coins > 10_000) return "Top up by at least 1 coin.";
        if (c.wage && c.units + coins * rate(c) > maxDays() + 1e-9) {
            int room = (int) Math.floor((maxDays() - c.units) * wagePerDay(c.job) + 1e-9);
            return "A contract holds at most " + maxDays() + " days" + (room > 0 ? ": top up by " + Coins.text(room) + " or less." : ", and this one is full.")
                    + " When it runs out, hire them again.";
        }
        if (!Coins.take(p, coins)) return "You're carrying " + Coins.count(p) + " coins, not " + coins + ".";
        npcba.bank().spent(p.getUniqueId(), coins, "topped up " + (c.worker == null ? c.job.display() : c.worker) + "'s contract");
        c.paid += coins;
        c.units += coins * rate(c);
        dirty = true;
        return null;
    }

    /** Cancels: the work so far is paid for, the rest refunded. */
    public void cancel(Contract c, String by) {
        end(c, "cancelled" + (by == null ? "" : " by " + by));
    }

    /** Ends a contract: the worker leaves (its things to storage, the rest to the mailbox) and unused coins come back. */
    public void end(Contract c, String why) {
        if (!contracts.containsKey(c.id)) return;
        Employee e = c.employee == null ? null : plugin.manager().byId(c.employee);
        if (e != null) {
            c.done = Math.max(c.done, counter(c, e));
            List<ItemStack> things = plugin.manager().dismiss(e);
            List<ItemStack> left = toStorage(e, things);
            if (!left.isEmpty()) {
                npcba.bank().mail(c.owner, left);
                npcba.bank().notice(c.owner, "<yellow>" + e.name + " left " + left.size() + " stack" + (left.size() == 1 ? "" : "s")
                        + " that didn't fit in their storage in your mailbox.</yellow> <gray>/npcba mailbox");
            }
        }
        int refund = (int) Math.round(c.paid - c.charged(this));
        if (refund > 0) npcba.bank().mint(c.owner, refund, "refund: " + (c.worker == null ? c.job.display() : c.worker) + "'s contract " + why, false);
        String who = c.worker == null ? "Your " + c.job.display().toLowerCase(Locale.ROOT) + " contract" : c.worker + "'s contract";
        npcba.bank().notice(c.owner, "<gold>" + who + " ended (" + why + ").</gold> <gray>" + fmt(shown(c, c.done)) + " " + unitShown(c)
                + (refund > 0 ? "; " + Coins.text(refund) + " came back to you." : ".")
                + (c.wage && why.equals("the work is done") ? " Want them back? <white><click:run_command:/npcba hire " + c.job.key()
                + " small>[Hire a " + c.job.display().toLowerCase(Locale.ROOT) + " again]</click></white>" : ""));
        contracts.remove(c.id);
        Member m = member(c.worker);
        if (m != null && c.id.equals(m.contract)) {
            m.contract = null;
            if (e != null) npcba.gossip(plugin.kingdomBridge().kingdomOf(c.owner), m.name + " finished up for " + ownerName(c.owner) + ": "
                    + fmt(shown(c, c.done)) + " " + unitShown(c) + ".");
            retrainIfSpare(m, targets());
            assignNext(m);
        }
        dirty = true;
        plugin.getLogger().info("NPCBA contract " + c.id + " (" + c.job.key() + " for " + ownerName(c.owner) + ") ended: " + why + "; refunded " + refund + ".");
    }

    private static String ownerName(UUID id) {
        String n = Bukkit.getOfflinePlayer(id).getName();
        return n == null ? "someone" : n;
    }

    /** Puts a leaving worker's things in its storage; returns what didn't fit. */
    private List<ItemStack> toStorage(Employee e, List<ItemStack> items) {
        if (items.isEmpty()) return items;
        List<ItemStack> left = items;
        try {
            if (e.storage.kind() == StorageTarget.Kind.VIRTUAL && plugin.vchests().available()) {
                left = plugin.vchests().deposit(e.owner, e.storage.chestNumber(), left);
            } else if (e.storage.kind() == StorageTarget.Kind.CHEST) {
                var w = Bukkit.getWorld(e.storage.world());
                if (w != null && w.isChunkLoaded(e.storage.pos().x() >> 4, e.storage.pos().z() >> 4)) {
                    var cont = e.storage.container();
                    if (cont != null) left = Items.add(cont.getInventory(), left);
                }
            }
        } catch (RuntimeException ex) {
            plugin.getLogger().log(Level.WARNING, "Couldn't put " + e.name + "'s things in storage", ex);
        }
        return left;
    }

    /** Every 5 seconds: reads each worker's counters and charges, and ends contracts that are done or abandoned. */
    void tick() {
        EmployeeManager mgr = plugin.manager();
        long now = System.currentTimeMillis();
        int offlineDays = plugin.getConfig().getInt("npcba.end-after-offline-days", 7);
        for (Contract c : new ArrayList<>(contracts.values())) {
            OfflinePlayer owner = Bukkit.getOfflinePlayer(c.owner);
            boolean gone = !owner.isOnline() && owner.getLastSeen() > 0 && now - owner.getLastSeen() > offlineDays * DAY;
            if (gone) {
                end(c, "you were away for " + offlineDays + " days");
                continue;
            }
            if (c.state != State.ACTIVE) continue;
            Employee e = mgr.byId(c.employee);
            if (e == null) {
                end(c, "the worker was lost");
                continue;
            }
            if ((c.wage || c.job == JobType.BODYGUARD) && !e.paused && !mgr.resting(e) && e.knockedOutUntil == 0
                    && !(c.wage && e.worker != null && e.worker.stalled())) c.dutyTicks += 100;   // a wage isn't charged while it's stuck waiting on you
            double done = counter(c, e);
            if (done != c.done) {
                c.done = done;
                dirty = true;
            }
            if (c.done >= c.units - 1e-9 || c.used(this) >= c.paid - 1e-9) end(c, "the work is done");
        }
        if (now - lastBalance > 3600_000) {
            lastBalance = now;
            balance();
        }
    }

    private long lastBalance;

    // ── trader enchantment orders ─────────────────────────────────────────

    private static final Set<String> PRIZED = Set.of("mending 1", "silk_touch 1", "fortune 3", "looting 3", "unbreaking 3", "efficiency 5");

    /** 1 coin, 2 for the top level, 3 for the prized ones. */
    public static int tier(Enchantment en, int level) {
        String key = en.getKey().getKey() + " " + level;
        if (PRIZED.contains(key)) return 3;
        return level >= en.getMaxLevel() ? 2 : 1;
    }

    public static Enchantment enchantment(String key) {
        if (key == null) return null;
        NamespacedKey k = NamespacedKey.fromString(key.toLowerCase(Locale.ROOT).trim().replace(' ', '_'));
        return k == null ? null : Registry.ENCHANTMENT.get(k);
    }

    /** Orders a book with no stall named: the trader's only stall, or none (it asks which). */
    public String order(Player p, Contract c, String enchant, int level) {
        return order(p, c, enchant, level, 0);
    }

    /**
     * Why an NPCBA book order can't go on this stall (0-based), or null if it
     * can. It has to be a librarian's (lectern) stall with no order yet, and
     * its villager, if it has one, must never have been traded with: that's
     * the only kind the game lets anyone reroll, and the one that gets rerolled.
     */
    public String stallProblem(Employee e, int i) {
        if (i < 0 || i >= e.stalls.size()) return "There's no stall " + (i + 1) + ".";
        Employee.Stall st = e.stalls.get(i);
        World w = stallWorld(e);
        if (w == null || !w.isChunkLoaded(st.stand.x() >> 4, st.stand.z() >> 4)) return "Stall " + (i + 1) + " isn't loaded right now.";
        if (st.want != null) return "Stall " + (i + 1) + " is already looking for " + st.want + ".";
        if (Stalls.profession(w, st) != Villager.Profession.LIBRARIAN) return "Stall " + (i + 1) + " isn't a librarian's stall (a lectern).";
        Villager v = Stalls.inStallPublic(w, st);
        if (v != null && v.getVillagerExperience() > 0) return "Stall " + (i + 1) + "'s villager has been traded with, so its trades are locked.";
        return null;
    }

    /** The world a trader's stalls are in: where it is. */
    private static World stallWorld(Employee e) {
        return e.location != null ? e.location.getWorld() : e.home != null ? e.home.getWorld() : null;
    }

    /** "Stall 2: librarian, never traded (gets rerolled)" for the website's stall picker. */
    public String stallText(Employee e, int i) {
        Employee.Stall st = e.stalls.get(i);
        World w = stallWorld(e);
        if (w == null || !w.isChunkLoaded(st.stand.x() >> 4, st.stand.z() >> 4)) return "Stall " + (i + 1) + ": not loaded";
        Villager.Profession job = Stalls.profession(w, st);
        Villager v = Stalls.inStallPublic(w, st);
        String who = v == null ? "empty (a villager gets brought in)" : v.getVillagerExperience() > 0 ? "traded with (locked)"
                : "never traded (its trades get rerolled)";
        return "Stall " + (i + 1) + ": " + (job == null ? "no job" : job.getKey().getKey()) + ", " + who
                + (st.want != null ? ", looking for " + st.want : "");
    }

    /**
     * Orders a book from a trader on contract: it rerolls the librarian in the
     * stall you pick (1 = the first; 0 = not given) until it sells it. Only that
     * stall's villager is ever rerolled. Null on success, or why not.
     */
    public String order(Player p, Contract c, String enchant, int level, int stall) {
        if (c == null || !c.owner.equals(p.getUniqueId())) return "That isn't your contract.";
        if (c.job != JobType.TRADER || c.state != State.ACTIVE) return "Only a trader at work can take enchantment orders.";
        Enchantment en = enchantment(enchant);
        if (en == null) return "No such enchantment: " + enchant;
        if (en.isCursed()) return "Curses can't be ordered.";
        if (level < 1 || level > en.getMaxLevel()) return en.getKey().getKey() + " goes from 1 to " + en.getMaxLevel() + ".";
        int cost = tier(en, level);
        double left = c.paid - c.charged(this);
        if (left < cost) return "That order costs " + Coins.text(cost) + " and the contract has " + fmt(left) + " left: top it up first.";
        Employee e = plugin.manager().byId(c.employee);
        if (e == null) return "The trader isn't here.";
        if (e.stalls.isEmpty()) return e.name + " has no stalls yet: set one up in their menu (Trading hall).";
        if (stall <= 0) {
            if (e.stalls.size() > 1) {
                List<String> ok = new ArrayList<>();
                for (int i = 0; i < e.stalls.size(); i++) if (stallProblem(e, i) == null) ok.add(String.valueOf(i + 1));
                return "Which stall should " + e.name + " reroll? " + (ok.isEmpty() ? "None can take an order right now (a librarian's stall"
                        + " with no order, its villager never traded with)." : "Stall " + String.join(" or ", ok) + ".");
            }
            stall = 1;
        }
        String why = stallProblem(e, stall - 1);
        if (why != null) return why;
        String want = en.getKey().getKey() + " " + level;
        Employee.Stall st = e.stalls.get(stall - 1);
        st.want = want;
        c.orders.add(want);
        plugin.manager().markDirty();
        dirty = true;
        if (e.worker != null) e.worker.interrupt();
        plugin.getLogger().info(p.getName() + " ordered " + want + " from " + e.name + ", stall " + stall + ".");
        return null;
    }

    /**
     * Called by the trader when a rerolled librarian offers what a stall
     * wants. On contract: it buys the book with the emeralds and book in its
     * backpack, and the order is charged. True: handled (the stall's order is
     * done); false: not ready yet (keeps the order, asks the owner once).
     */
    public boolean orderFound(Employee e, Employee.Stall st, Villager v) {
        Contract c = contractOf(e);
        if (c == null || st.want == null || !c.orders.contains(st.want)) return true;   // not an NPCBA order: as before
        String[] w = st.want.split(" ");
        Enchantment en = enchantment(w[0]);
        int level = w.length > 1 ? Integer.parseInt(w[1]) : 1;
        if (en == null) return true;
        List<MerchantRecipe> recipes = new ArrayList<>(v.getRecipes());
        for (int i = 0; i < recipes.size(); i++) {
            MerchantRecipe r = recipes.get(i);
            if (!(r.getResult().getItemMeta() instanceof EnchantmentStorageMeta book) || book.getStoredEnchantLevel(en) < level) continue;
            if (r.getUses() >= r.getMaxUses()) return false;
            List<ItemStack> cost = new ArrayList<>();
            for (ItemStack ing : r.getIngredients()) if (ing != null && !ing.getType().isAir()) cost.add(ing);
            for (ItemStack ing : cost) {
                if (Items.count(e.backpack, ing.getType()) < ing.getAmount()) {
                    if (System.currentTimeMillis() - lastAsked.getOrDefault(e.id, 0L) > 600_000) {
                        lastAsked.put(e.id, System.currentTimeMillis());
                        plugin.manager().notifyOwner(e, "<yellow>" + e.name + " found " + st.want + " for you, but needs "
                                + describe(cost) + " in their backpack to buy it.", true);
                    }
                    return false;
                }
            }
            for (ItemStack ing : cost) Items.take(e.backpack, ing.getType(), ing.getAmount());
            r.setUses(r.getUses() + 1);
            v.setRecipe(i, r);
            v.setVillagerExperience(v.getVillagerExperience() + Math.max(1, r.getVillagerExperience()));   // locks the offer in
            e.worker.stash(List.of(r.getResult().clone()));
            int charge = (int) Math.min(tier(en, level), Math.max(0, Math.floor(c.paid - c.charged(this))));
            c.extra += charge;
            c.orders.remove(st.want);
            dirty = true;
            plugin.manager().notifyOwner(e, "<green>" + e.name + " bought you a " + st.want + " book (" + Coins.text(charge)
                    + " from the contract). It's on its way to their storage.", true);
            return true;
        }
        return false;
    }

    private final Map<UUID, Long> lastAsked = new java.util.HashMap<>();

    private static String describe(List<ItemStack> items) {
        List<String> out = new ArrayList<>();
        for (ItemStack s : items) out.add(s.getAmount() + " " + Items.name(s.getType()));
        return String.join(" and ", out);
    }

    // ── text ──────────────────────────────────────────────────────────────

    public static String fmt(double d) {
        return d == Math.rint(d) ? String.valueOf((long) d) : String.format(Locale.ROOT, "%.1f", d);
    }

    /** "Fern the lumberjack: 120 of 200 logs cut, 6 of 10 coins used" for chat. */
    public String describe(Contract c) {
        String who = c.worker == null ? "A " + c.job.display().toLowerCase(Locale.ROOT) : Describe.esc(c.worker) + " the " + c.job.display().toLowerCase(Locale.ROOT);
        return switch (c.state) {
            case QUEUED -> who + ": queued, number " + queuePosition(c) + " (" + Coins.text(c.paid) + " held)"
                    + (c.job == JobType.MINER && !c.ores.isEmpty() ? ", for " + oresText(c.ores) : "");
            case READY -> who + ": waiting for you to start them (/npcba start " + c.worker + ")";
            case ACTIVE -> who + ": " + fmt(shown(c, Math.min(c.done, c.units))) + " of " + fmt(shown(c, c.units)) + " " + unitShown(c) + ", "
                    + fmt(c.charged(this)) + " of " + c.paid + " coins used";
        };
    }

    // ── saving ────────────────────────────────────────────────────────────

    private void load() {
        if (!file.isFile()) return;
        YamlConfiguration y = YamlConfiguration.loadConfiguration(file);
        ConfigurationSection r = y.getConfigurationSection("roster");
        if (r != null) {
            for (String k : r.getKeys(false)) {
                ConfigurationSection s = r.getConfigurationSection(k);
                JobType j = s == null ? null : JobType.parse(s.getString("job", ""));
                if (j == null || !j.isWork()) continue;
                Member m = new Member(s.getString("name", k), j, Skin.load(s.getConfigurationSection("skin"), random),
                        Personality.parse(s.getString("personality")));
                if (m.personality == null) m.personality = Personality.random(random);
                m.notes.addAll(s.getStringList("notes"));
                m.contract = s.getString("contract");
                roster.put(m.name.toLowerCase(Locale.ROOT), m);
            }
        }
        ConfigurationSection cs = y.getConfigurationSection("contracts");
        if (cs != null) {
            for (String id : cs.getKeys(false)) {
                ConfigurationSection s = cs.getConfigurationSection(id);
                if (s == null) continue;
                try {
                    Contract c = new Contract(id, UUID.fromString(s.getString("owner")), JobType.valueOf(s.getString("job")));
                    c.state = State.valueOf(s.getString("state", "QUEUED"));
                    c.worker = s.getString("worker");
                    String emp = s.getString("employee");
                    c.employee = emp == null ? null : UUID.fromString(emp);
                    c.paid = s.getInt("paid");
                    c.units = s.getDouble("units");
                    c.done = s.getDouble("done");
                    c.extra = s.getInt("extra");
                    c.dutyTicks = s.getLong("duty-ticks");
                    c.wage = s.getBoolean("wage");
                    c.label = s.getString("label", "");
                    c.created = s.getLong("created");
                    c.started = s.getLong("started");
                    c.orders.addAll(s.getStringList("orders"));
                    c.ores.addAll(s.getStringList("ores"));
                    contracts.put(id, c);
                } catch (RuntimeException ex) {
                    plugin.getLogger().warning("Skipping a damaged NPCBA contract " + id + ": " + ex);
                }
            }
        }
        for (String d : y.getStringList("demand")) {
            String[] p = d.split(":");
            try {
                JobType j = JobType.valueOf(p[1]);
                demand.add(new long[]{Long.parseLong(p[0]), j.ordinal()});
            } catch (RuntimeException ignored) {
                // skip
            }
        }
        // A worker whose contract is gone is free again.
        for (Member m : roster.values()) if (m.contract != null && !contracts.containsKey(m.contract)) m.contract = null;
    }

    private String snapshot() {
        YamlConfiguration y = new YamlConfiguration();
        for (Member m : roster.values()) {
            String k = "roster." + m.name.toLowerCase(Locale.ROOT);
            y.set(k + ".name", m.name);
            y.set(k + ".job", m.job.name());
            m.skin.save(y.createSection(k + ".skin"));
            y.set(k + ".personality", m.personality.name());
            if (!m.notes.isEmpty()) y.set(k + ".notes", m.notes);
            if (m.contract != null) y.set(k + ".contract", m.contract);
        }
        for (Contract c : contracts.values()) {
            String k = "contracts." + c.id;
            y.set(k + ".owner", c.owner.toString());
            y.set(k + ".job", c.job.name());
            y.set(k + ".state", c.state.name());
            if (c.worker != null) y.set(k + ".worker", c.worker);
            if (c.employee != null) y.set(k + ".employee", c.employee.toString());
            y.set(k + ".paid", c.paid);
            y.set(k + ".units", c.units);
            y.set(k + ".done", c.done);
            if (c.extra > 0) y.set(k + ".extra", c.extra);
            if (c.dutyTicks > 0) y.set(k + ".duty-ticks", c.dutyTicks);
            if (c.wage) y.set(k + ".wage", true);
            y.set(k + ".label", c.label);
            y.set(k + ".created", c.created);
            if (c.started > 0) y.set(k + ".started", c.started);
            if (!c.orders.isEmpty()) y.set(k + ".orders", c.orders);
            if (!c.ores.isEmpty()) y.set(k + ".ores", c.ores);
        }
        List<String> d = new ArrayList<>();
        for (long[] x : demand) d.add(x[0] + ":" + JobType.values()[(int) x[1]].name());
        y.set("demand", d);
        return y.saveToString();
    }

    void save() {
        write(snapshot());
        dirty = false;
    }

    void saveSoon() {
        if (!dirty || writing) return;
        dirty = false;
        writing = true;
        String snap = snapshot();
        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            try {
                write(snap);
            } finally {
                writing = false;
            }
        });
    }

    void markDirty() {
        dirty = true;
    }

    private synchronized void write(String text) {
        try {
            file.getParentFile().mkdirs();
            File tmp = new File(file.getParentFile(), file.getName() + ".tmp");
            Files.writeString(tmp.toPath(), text, StandardCharsets.UTF_8);
            Files.move(tmp.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (IOException ex) {
            plugin.getLogger().log(Level.SEVERE, "Could not save npcba/guild.yml", ex);
        }
    }
}
