package site.remotearc.employees.npcba;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import site.remotearc.employees.ArcEmployees;
import site.remotearc.employees.util.Items;
import site.remotearc.employees.util.Msg;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.logging.Level;

/**
 * The NPCBA's books: how many coins it has minted and taken back (the dupe
 * alarm compares the two), each player's mints over the last week (the
 * weekly limit), their history, starter coins, and their mailbox: where
 * refunds and a worker's leftovers go when they can't go into the player's
 * inventory.
 *
 * Coins are physical items; the bank never holds a balance. "Minted" counts
 * every coin it has ever put into the world (deposits, starter coins,
 * refunds, admin gifts); "spent" every coin it has taken back out (contracts,
 * enchantment orders, admin takes). If more come back than ever went out,
 * someone has copied coins.
 */
public final class Bank {

    /** What one of each material is worth, in coins. */
    public static final Map<Material, Integer> VALUES = new EnumMap<>(Map.of(
            Material.DIAMOND, 1,
            Material.DIAMOND_BLOCK, 9,
            Material.ANCIENT_DEBRIS, 2,
            Material.NETHERITE_SCRAP, 2,
            Material.NETHERITE_INGOT, 8,
            Material.ECHO_SHARD, 2));

    private static final long WEEK = 7L * 24 * 3600 * 1000;
    private static final int HISTORY = 40;

    private final ArcEmployees plugin;
    private final File file;
    private long minted, spent;
    private boolean migrated;
    private final Map<UUID, Account> accounts = new HashMap<>();
    private boolean dirty;
    private volatile boolean writing;

    /** One player's dealings with the bank. */
    static final class Account {
        boolean starter;
        /** "millis:amount" for every coin minted that counts against the weekly limit. */
        final List<long[]> mints = new ArrayList<>();
        /** "millis|text", newest last. */
        final List<String> history = new ArrayList<>();
        final List<ItemStack> mailbox = new ArrayList<>();
        /** Shown (and cleared) the next time they join. */
        final List<String> notices = new ArrayList<>();
    }

    Bank(ArcEmployees plugin) {
        this.plugin = plugin;
        this.file = new File(new File(plugin.getDataFolder(), "npcba"), "bank.yml");
        load();
    }

    // ── settings ──────────────────────────────────────────────────────────

    int weeklyLimit() {
        return Math.max(0, plugin.getConfig().getInt("npcba.weekly-limit", 100));
    }

    int starterCoins() {
        return Math.max(0, plugin.getConfig().getInt("npcba.starter-coins", 10));
    }

    // ── accounts ──────────────────────────────────────────────────────────

    Account account(UUID id) {
        return accounts.computeIfAbsent(id, k -> new Account());
    }

    /** Coins minted for this player in the last 7 days that count against the weekly limit. */
    public int weeklyUsed(UUID id) {
        Account a = accounts.get(id);
        if (a == null) return 0;
        long since = System.currentTimeMillis() - WEEK;
        a.mints.removeIf(m -> m[0] < since);
        int n = 0;
        for (long[] m : a.mints) n += (int) m[1];
        return n;
    }

    public int weeklyLeft(UUID id) {
        return Math.max(0, weeklyLimit() - weeklyUsed(id));
    }

    /** When the oldest mint in the window drops out (and some room comes back), or 0. */
    public long weeklyResets(UUID id) {
        Account a = accounts.get(id);
        if (a == null || a.mints.isEmpty()) return 0;
        long oldest = Long.MAX_VALUE;
        for (long[] m : a.mints) oldest = Math.min(oldest, m[0]);
        return oldest + WEEK;
    }

    public List<String> history(UUID id) {
        Account a = accounts.get(id);
        return a == null ? List.of() : List.copyOf(a.history);
    }

    void note(UUID id, String text) {
        Account a = account(id);
        a.history.add(System.currentTimeMillis() + "|" + text);
        while (a.history.size() > HISTORY) a.history.remove(0);
        dirty = true;
    }

    /** Shows the player a message the next time they're online (now, if they are). */
    public void notice(UUID id, String mini) {
        Player p = Bukkit.getPlayer(id);
        if (p != null) {
            Msg.send(p, mini);
            return;
        }
        account(id).notices.add(mini);
        dirty = true;
    }

    // ── minting and spending ──────────────────────────────────────────────

    /**
     * Puts {@code n} new coins in the world for this player: into their
     * inventory if they're online and have room, the rest to their mailbox.
     * {@code weekly}: counts against their weekly limit (deposits and, one
     * day, quest rewards; not refunds or starter coins).
     */
    public void mint(UUID id, int n, String why, boolean weekly) {
        if (n <= 0) return;
        minted += n;
        if (weekly) account(id).mints.add(new long[]{System.currentTimeMillis(), n});
        note(id, "+" + Coins.text(n) + ": " + why);
        deliver(id, Coins.make(n));
        dirty = true;
    }

    /** Counts coins minted straight into a mailbox (migration): the books only, the coins are already there. */
    void recordMint(UUID id, int n, String why) {
        minted += n;
        note(id, "+" + Coins.text(n) + ": " + why);
        dirty = true;
    }

    /** Coins taken back by the bank (paid for a contract, an order, an admin's take). */
    public void spent(UUID id, int n, String why) {
        if (n <= 0) return;
        spent += n;
        note(id, "-" + Coins.text(n) + ": " + why);
        dirty = true;
        checkAlarm();
    }

    /** Items for a player: their inventory if they're online, their mailbox for whatever doesn't fit. */
    public void deliver(UUID id, List<ItemStack> items) {
        if (items.isEmpty()) return;
        Player p = Bukkit.getPlayer(id);
        List<ItemStack> left = p != null ? Items.add(p.getInventory(), items) : items;
        if (!left.isEmpty()) {
            Account a = account(id);
            for (ItemStack s : left) if (s != null && !s.getType().isAir()) a.mailbox.add(s.clone());
            if (p != null) Msg.send(p, "<yellow>Your inventory is full: the rest went to your mailbox.</yellow> <gray>/npcba mailbox");
            dirty = true;
        }
    }

    /** Straight into the mailbox (a worker's leftovers, migration). */
    public void mail(UUID id, List<ItemStack> items) {
        Account a = account(id);
        for (ItemStack s : items) if (s != null && !s.getType().isAir()) a.mailbox.add(s.clone());
        dirty = true;
    }

    List<ItemStack> mailbox(UUID id) {
        return account(id).mailbox;
    }

    public int mailboxSize(UUID id) {
        Account a = accounts.get(id);
        return a == null ? 0 : a.mailbox.size();
    }

    void mailboxChanged() {
        dirty = true;
    }

    public long minted() {
        return minted;
    }

    public long spent() {
        return spent;
    }

    /** True once more coins came back to the bank than it ever minted: there are copied coins about. */
    public boolean alarm() {
        return spent > minted;
    }

    private boolean alarmLogged;

    private void checkAlarm() {
        if (!alarm() || alarmLogged) return;
        alarmLogged = true;
        String m = "NPCBA dupe alarm: " + spent + " coins have come back to the bank, but only " + minted
                + " were ever minted. Someone has copied coins.";
        plugin.getLogger().warning(m);
        for (Player p : Bukkit.getOnlinePlayers()) if (p.hasPermission("employees.admin")) Msg.send(p, "<red>" + m);
    }

    // ── joining ───────────────────────────────────────────────────────────

    /** Starter coins (once), notices that waited for them, mail waiting, and the dupe alarm for admins. */
    void joined(Player p) {
        Account a = account(p.getUniqueId());
        if (!a.starter) {
            a.starter = true;
            int n = starterCoins();
            if (n > 0) {
                mint(p.getUniqueId(), n, "welcome gift", false);
                Msg.send(p, "<gold>The NPCBA gave you " + Coins.text(n) + " to start with.</gold> <gray>Type <white>/npcba</white> to hire a worker.");
            }
            dirty = true;
        }
        if (!a.notices.isEmpty()) {
            for (String n : a.notices) Msg.send(p, n);
            a.notices.clear();
            dirty = true;
        }
        if (!a.mailbox.isEmpty()) {
            Msg.send(p, "<gold>You have " + a.mailbox.size() + " item stack" + (a.mailbox.size() == 1 ? "" : "s") + " in your NPCBA mailbox.</gold>"
                    + " <gray><click:run_command:/npcba mailbox><white>[Open it]</white></click> or /npcba mailbox");
        }
        if (alarm() && p.hasPermission("employees.admin")) {
            Msg.send(p, "<red>NPCBA dupe alarm: " + spent + " coins have come back to the bank but only " + minted
                    + " were ever minted. Someone has copied coins (see the server log).");
        }
    }

    boolean starterGiven(UUID id) {
        Account a = accounts.get(id);
        return a != null && a.starter;
    }

    void markStarter(UUID id) {
        account(id).starter = true;
        dirty = true;
    }

    public boolean migrated() {
        return migrated;
    }

    void setMigrated() {
        migrated = true;
        dirty = true;
        save();
    }

    // ── saving ────────────────────────────────────────────────────────────

    private void load() {
        if (!file.isFile()) return;
        YamlConfiguration y = YamlConfiguration.loadConfiguration(file);
        minted = y.getLong("minted");
        spent = y.getLong("spent");
        migrated = y.getBoolean("migrated");
        ConfigurationSection ps = y.getConfigurationSection("players");
        if (ps == null) return;
        for (String k : ps.getKeys(false)) {
            UUID id;
            try {
                id = UUID.fromString(k);
            } catch (IllegalArgumentException ex) {
                continue;
            }
            ConfigurationSection s = ps.getConfigurationSection(k);
            if (s == null) continue;
            Account a = account(id);
            a.starter = s.getBoolean("starter");
            for (String m : s.getStringList("mints")) {
                String[] p = m.split(":");
                try {
                    a.mints.add(new long[]{Long.parseLong(p[0]), Long.parseLong(p[1])});
                } catch (RuntimeException ignored) {
                    // a damaged line: skip it
                }
            }
            a.history.addAll(s.getStringList("history"));
            a.notices.addAll(s.getStringList("notices"));
            List<?> mail = s.getList("mailbox");
            if (mail != null) for (Object o : mail) if (o instanceof ItemStack it) a.mailbox.add(it);
        }
    }

    private String snapshot() {
        YamlConfiguration y = new YamlConfiguration();
        y.set("minted", minted);
        y.set("spent", spent);
        y.set("migrated", migrated);
        for (Map.Entry<UUID, Account> en : accounts.entrySet()) {
            Account a = en.getValue();
            String k = "players." + en.getKey();
            y.set(k + ".starter", a.starter);
            List<String> mints = new ArrayList<>();
            for (long[] m : a.mints) mints.add(m[0] + ":" + m[1]);
            if (!mints.isEmpty()) y.set(k + ".mints", mints);
            if (!a.history.isEmpty()) y.set(k + ".history", a.history);
            if (!a.notices.isEmpty()) y.set(k + ".notices", a.notices);
            if (!a.mailbox.isEmpty()) y.set(k + ".mailbox", new ArrayList<>(a.mailbox));
        }
        return y.saveToString();
    }

    /** Written now, on this thread (shutdown, after migration). */
    void save() {
        write(snapshot());
        dirty = false;
    }

    /** Every few seconds: if anything changed, snapshot here and write off the main thread. */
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

    private synchronized void write(String text) {
        try {
            file.getParentFile().mkdirs();
            File tmp = new File(file.getParentFile(), file.getName() + ".tmp");
            Files.writeString(tmp.toPath(), text, StandardCharsets.UTF_8);
            Files.move(tmp.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (IOException ex) {
            plugin.getLogger().log(Level.SEVERE, "Could not save npcba/bank.yml", ex);
        }
    }
}
