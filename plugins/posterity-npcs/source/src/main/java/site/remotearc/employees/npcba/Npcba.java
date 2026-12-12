package site.remotearc.employees.npcba;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.scheduler.BukkitTask;
import site.remotearc.employees.ArcEmployees;
import site.remotearc.employees.Employee;

import java.util.ArrayList;
import java.util.List;

/**
 * The NPC Banking Association: coins, the bank, the workers' guild and its
 * website. Everything NPCBA hangs off this.
 */
public final class Npcba implements Listener {

    private final ArcEmployees plugin;
    private final Bank bank;
    private final Guild guild;
    private final BankWindows windows;
    private final NpcbaWeb web;
    private CoinPack pack;
    private final List<BukkitTask> tasks = new ArrayList<>();

    public Npcba(ArcEmployees plugin) {
        this.plugin = plugin;
        Coins.init(plugin);
        this.bank = new Bank(plugin);
        this.guild = new Guild(this);
        this.windows = new BankWindows(this);
        this.web = new NpcbaWeb(this);
        try {
            this.pack = new CoinPack(plugin);
        } catch (RuntimeException ex) {
            plugin.getLogger().warning("Couldn't build the coin resource pack: " + ex);
        }
    }

    public ArcEmployees plugin() {
        return plugin;
    }

    public Bank bank() {
        return bank;
    }

    public Guild guild() {
        return guild;
    }

    public NpcbaWeb web() {
        return web;
    }

    BankWindows windows() {
        return windows;
    }

    /** The coin pack's bytes, for the web server, or null. */
    public byte[] packBytes() {
        return pack == null ? null : pack.bytes();
    }

    public void start() {
        Bukkit.getPluginManager().registerEvents(this, plugin);
        Bukkit.getPluginManager().registerEvents(new CoinGuard(), plugin);
        Bukkit.getPluginManager().registerEvents(windows, plugin);
        // Employees that say they're on a contract the guild doesn't know (a lost guild.yml): they leave.
        for (Employee e : List.copyOf(plugin.manager().all())) {
            if (e.contract != null && guild.contract(e.contract) == null) {
                plugin.getLogger().warning(e.name + " was on an NPCBA contract that no longer exists; sending them home.");
                bank.mail(e.owner, plugin.manager().dismiss(e));
            }
        }
        guild.balance();
        tasks.add(Bukkit.getScheduler().runTaskTimer(plugin, guild::tick, 100L, 100L));
        tasks.add(Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            bank.saveSoon();
            guild.saveSoon();
        }, 200L, 200L));
    }

    public void stop() {
        tasks.forEach(BukkitTask::cancel);
        tasks.clear();
        windows.closeAll();
        bank.save();
        guild.save();
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent ev) {
        Player p = ev.getPlayer();
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (!p.isOnline()) return;
            bank.joined(p);
            if (pack != null && plugin.getConfig().getBoolean("npcba.offer-resource-pack", true)) pack.offer(p);
        }, 40L);
    }

    /** Something for the citizens to talk about; {@code kingdom} null for news everyone hears. */
    void gossip(String kingdom, String text) {
        if (plugin.citizens() != null) plugin.citizens().gossip().add(kingdom, text);
    }

    /** Whether a stall's wanted trade is an NPCBA enchantment order (bought and charged by the guild). */
    public boolean isOrder(Employee e, String want) {
        Guild.Contract c = guild.contractOf(e);
        return c != null && c.orders.contains(want);
    }

    /** Called by a trader when a rerolled librarian offers what a stall wants (see Guild.orderFound). */
    public boolean orderFound(Employee e, Employee.Stall st, org.bukkit.entity.Villager v) {
        return guild.orderFound(e, st, v);
    }

    /** Opens the deposit window. */
    public void openDeposit(Player p) {
        windows.openDeposit(p);
    }

    public void openMailbox(Player p) {
        windows.openMailbox(p);
    }

    /** For the migration: an owner's NPCs' things and their starter coins go to the mailbox. */
    public void migrationMail(java.util.UUID owner, List<org.bukkit.inventory.ItemStack> items, boolean starter) {
        bank.mail(owner, items);
        if (starter && !bank.starterGiven(owner)) {
            bank.markStarter(owner);
            int n = bank.starterCoins();
            if (n > 0) {
                // Minted straight into the mailbox.
                bank.mail(owner, Coins.make(n));
                bank.recordMint(owner, n, "welcome gift (the NPCBA took over the NPCs)");
            }
        }
    }

    public void migrationDone() {
        bank.setMigrated();
    }

    public boolean migrated() {
        return bank.migrated();
    }
}
