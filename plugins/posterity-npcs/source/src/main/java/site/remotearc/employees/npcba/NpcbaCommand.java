package site.remotearc.employees.npcba;

import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;
import site.remotearc.employees.gui.Describe;
import site.remotearc.employees.job.JobType;
import site.remotearc.employees.util.Msg;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * /npcba: a link to the NPCBA's website, and the few things done in the game:
 * deposit, mailbox, start (put a hired worker to work where you stand),
 * cancel, and the admin's give and take. Hiring is on the website; /npcba hire
 * does the same from chat.
 */
public final class NpcbaCommand implements TabExecutor {

    private final Npcba npcba;

    public NpcbaCommand(Npcba npcba) {
        this.npcba = npcba;
    }

    private static final Map<String, Integer> SIZES = Map.of("small", 10, "medium", 25, "large", 50);

    @Override
    public boolean onCommand(@NotNull CommandSender s, @NotNull Command cmd, @NotNull String label, String @NotNull [] a) {
        String sub = a.length == 0 ? "" : a[0].toLowerCase(Locale.ROOT);
        if (sub.equals("admin")) {
            admin(s, a);
            return true;
        }
        if (sub.equals("roster")) {
            roster(s);
            return true;
        }
        if (!(s instanceof Player p)) {
            Msg.send(s, "<gray>/npcba roster · /npcba admin give|take <player> <coins> · /npcba admin info");
            return true;
        }
        Guild g = npcba.guild();
        switch (sub) {
            case "" -> overview(p);
            case "deposit", "bank" -> npcba.openDeposit(p);
            case "mailbox", "mail" -> npcba.openMailbox(p);
            case "start" -> {
                String why = g.start(p, a.length > 1 ? a[1] : null);
                if (why != null) Msg.error(p, why);
            }
            case "cancel", "leave" -> {
                Guild.Contract c = g.find(p.getUniqueId(), a.length > 1 ? a[1] : null);
                if (c == null) {
                    Msg.error(p, a.length > 1 ? "You have no contract with " + Describe.esc(a[1]) + "." : "Which one? /npcba cancel <worker>  (/npcba contracts)");
                    return true;
                }
                g.cancel(c, null);
            }
            case "contracts", "list" -> {
                List<Guild.Contract> mine = g.contractsOf(p.getUniqueId());
                if (mine.isEmpty()) Msg.send(p, "<gray>No NPCBA contracts. Hire a worker on the website: /npcba");
                for (Guild.Contract c : mine) Msg.send(p, "<gold>• </gold><white>" + g.describe(c));
            }
            case "hire" -> hire(p, a);
            case "topup", "top-up" -> {
                if (a.length < 3) {
                    Msg.error(p, "/npcba topup <worker> <coins>");
                    return true;
                }
                Guild.Contract c = g.find(p.getUniqueId(), a[1]);
                String why = g.topUp(p, c, parse(a[2]));
                if (why != null) Msg.error(p, why);
                else Msg.send(p, "<green>Topped up: " + g.describe(c));
            }
            case "enchant", "order" -> {
                if (a.length < 3) {
                    Msg.error(p, "/npcba enchant <trader> <enchantment> [level] [stall]   e.g. /npcba enchant Fern mending 1 2");
                    return true;
                }
                Guild.Contract c = g.find(p.getUniqueId(), a[1]);
                int level = a.length > 3 ? parse(a[3]) : 1;
                int stall = a.length > 4 ? parse(a[4]) : 0;
                if (a.length > 4 && stall < 1) {
                    Msg.error(p, "The stall is a number: /npcba enchant <trader> <enchantment> <level> <stall>");
                    return true;
                }
                String why = g.order(p, c, a[2], level, stall);
                if (why != null) Msg.error(p, why);
                else {
                    Enchantment en = Guild.enchantment(a[2]);
                    Msg.send(p, "<green>Ordered " + a[2] + " " + level + " (" + Coins.text(Guild.tier(en, level)) + " when it's bought)."
                            + " Only the villager in that stall gets rerolled."
                            + "</green> <gray>Put the emeralds and a book in the trader's backpack.");
                }
            }
            default -> help(p);
        }
        return true;
    }

    private void help(Player p) {
        Msg.send(p, "<gold>NPCBA</gold> <gray>· /npcba (website) · deposit · mailbox · start [worker] · cancel <worker> · contracts"
                + " · hire <job> <small|medium|large|coins> [miner: ores...] · topup <worker> <coins> · enchant <trader> <enchantment> [level] [stall] · roster");
    }

    private void overview(Player p) {
        Bank b = npcba.bank();
        var web = npcba.plugin().web();
        Msg.send(p, "<gold><bold>NPCBA</bold></gold> <gray>· NPC Banking Association");
        Msg.send(p, "<gray>On you: <gold>" + Coins.text(Coins.count(p)) + "</gold> · minted this week <white>" + b.weeklyUsed(p.getUniqueId())
                + "/" + b.weeklyLimit() + "</white>" + (b.mailboxSize(p.getUniqueId()) > 0 ? " · <yellow>mailbox: " + b.mailboxSize(p.getUniqueId()) + "</yellow>" : ""));
        for (Guild.Contract c : npcba.guild().contractsOf(p.getUniqueId())) Msg.send(p, "<gold>• </gold><white>" + npcba.guild().describe(c));
        String link = web != null && web.running() ? web.loginLink(p.getUniqueId(), "npcba") : null;
        Msg.send(p, (link != null ? "<click:open_url:'" + link + "'><green>[Open the NPCBA website]</green></click>  " : "")
                + "<click:run_command:/npcba deposit><aqua>[Deposit]</aqua></click>  <click:run_command:/npcba mailbox><aqua>[Mailbox]</aqua></click>"
                + (link == null ? " <gray>(the website is off: /npcba hire works from chat)" : ""));
    }

    private void hire(Player p, String[] a) {
        if (a.length < 3) {
            Msg.error(p, "/npcba hire <job> <small|medium|large|coins>   e.g. /npcba hire lumberjack small (farmers and ranchers: days)");
            return;
        }
        JobType job = JobType.parse(a[1]);
        if (job == null || !job.isWork()) {
            Msg.error(p, "No such job. Jobs: " + String.join(", ", JobType.WORK.stream().map(JobType::key).toList()));
            return;
        }
        Guild g = npcba.guild();
        String size = a[2].toLowerCase(Locale.ROOT);
        if (Guild.wageJob(job)) {   // a daily wage: the size is in days
            int days = switch (size) {
                case "small" -> 3;
                case "medium" -> 7;
                case "large" -> g.maxDays();
                default -> parse(size);
            };
            if (days < 1) {
                Msg.error(p, "/npcba hire " + job.key() + " <small|medium|large|days>: " + Guild.coinsText(g.wagePerDay(job))
                        + " a day, up to " + g.maxDays() + " days.");
                return;
            }
            String why = g.hire(p, job, Math.min(days, g.maxDays() + 1), SIZES.containsKey(size) ? Msg.titleCase(size) : days + " days");
            if (why != null) Msg.error(p, why);
            return;
        }
        int coins = SIZES.containsKey(size) ? SIZES.get(size) : parse(size);
        if (coins < g.minCoins()) {
            Msg.error(p, "At least " + Coins.text(g.minCoins()) + ".");
            return;
        }
        double units = coins * g.unitsPerCoin(job);
        List<String> ores = List.of();
        if (job == JobType.MINER) {   // /npcba hire miner small iron gold: the ores it looks for (none named: every ore)
            ores = Guild.parseOres(java.util.Arrays.asList(a).subList(3, a.length));
            if (ores == null) {
                Msg.error(p, "/npcba hire miner <small|medium|large|coins> [ores...]: ores are " + String.join(", ", Guild.ORE_KINDS)
                        + " (none named: every one).");
                return;
            }
        }
        String why = g.hire(p, job, units, SIZES.containsKey(size) ? Msg.titleCase(size) : "Exact amount", ores);
        if (why != null) Msg.error(p, why);
        else if (job == JobType.MINER) Msg.send(p, "<gray>They'll look for <white>" + Guild.oresText(ores) + "</white>.");
    }

    private void roster(CommandSender s) {
        Guild g = npcba.guild();
        var targets = g.targets();
        Msg.send(s, "<gold>NPCBA roster</gold> <gray>(" + g.roster().size() + " workers for " + g.activePlayers() + " active players)");
        for (JobType j : JobType.WORK) {
            List<String> names = new ArrayList<>();
            for (Guild.Member m : g.roster()) {
                if (g.memberJob(m) != j) continue;
                names.add((g.memberContract(m) == null ? "<green>" : "<gray>") + g.memberName(m) + (g.memberContract(m) == null ? "</green>" : "</gray>"));
            }
            int q = g.queueLength(j);
            Msg.send(s, "<white>" + j.display() + "</white> <dark_gray>(" + targets.get(j) + ")</dark_gray>: " + String.join(", ", names)
                    + (q > 0 ? " <yellow>· " + q + " queued" : ""));
        }
    }

    private void admin(CommandSender s, String[] a) {
        if (!s.hasPermission("employees.admin")) {
            Msg.error(s, "Admins only.");
            return;
        }
        Bank b = npcba.bank();
        if (a.length >= 2 && a[1].equalsIgnoreCase("info")) {
            Msg.send(s, "<gold>NPCBA books:</gold> <gray>minted <white>" + b.minted() + "</white>, taken back <white>" + b.spent() + "</white>"
                    + (b.alarm() ? " <red>DUPE ALARM: more taken back than minted" : " <green>(ok)"));
            return;
        }
        if (a.length < 4 || !(a[1].equalsIgnoreCase("give") || a[1].equalsIgnoreCase("take"))) {
            Msg.error(s, "/npcba admin give|take <player> <coins> · /npcba admin info");
            return;
        }
        OfflinePlayer target = Bukkit.getOfflinePlayerIfCached(a[2]);
        if (target == null) {
            Msg.error(s, "No player called " + a[2] + " has been on this server.");
            return;
        }
        int n = parse(a[3]);
        if (n <= 0) {
            Msg.error(s, "How many coins?");
            return;
        }
        if (a[1].equalsIgnoreCase("give")) {
            b.mint(target.getUniqueId(), n, "from an admin (" + s.getName() + ")", false);
            Msg.send(s, "<green>Gave " + target.getName() + " " + Coins.text(n) + (target.isOnline() ? "." : " (in their mailbox)."));
            return;
        }
        Player online = target.getPlayer();
        if (online == null) {
            Msg.error(s, target.getName() + " has to be online: coins are taken from their inventory.");
            return;
        }
        int have = Coins.count(online);
        int k = Math.min(have, n);
        if (k == 0 || !Coins.take(online, k)) {
            Msg.error(s, target.getName() + " isn't carrying any coins.");
            return;
        }
        b.spent(target.getUniqueId(), k, "taken by an admin (" + s.getName() + ")");
        Msg.send(s, "<green>Took " + Coins.text(k) + " from " + target.getName() + (k < n ? " (all they had)." : "."));
    }

    private static int parse(String s) {
        try {
            return Integer.parseInt(s.trim());
        } catch (NumberFormatException ex) {
            return -1;
        }
    }

    @Override
    public List<String> onTabComplete(@NotNull CommandSender s, @NotNull Command cmd, @NotNull String label, String @NotNull [] a) {
        List<String> out = new ArrayList<>();
        if (a.length == 1) {
            out.addAll(List.of("deposit", "mailbox", "start", "cancel", "contracts", "hire", "topup", "enchant", "roster"));
            if (s.hasPermission("employees.admin")) out.add("admin");
        } else if (a.length == 2) {
            switch (a[0].toLowerCase(Locale.ROOT)) {
                case "hire" -> JobType.WORK.forEach(j -> out.add(j.key()));
                case "admin" -> out.addAll(List.of("give", "take", "info"));
                case "start", "cancel", "topup", "enchant" -> {
                    if (s instanceof Player p) for (Guild.Contract c : npcba.guild().contractsOf(p.getUniqueId())) if (c.worker != null) out.add(c.worker);
                }
                default -> { }
            }
        } else if (a.length == 3) {
            switch (a[0].toLowerCase(Locale.ROOT)) {
                case "hire" -> out.addAll(List.of("small", "medium", "large", "10"));
                case "admin" -> Bukkit.getOnlinePlayers().forEach(p -> out.add(p.getName()));
                case "enchant" -> out.addAll(List.of("mending", "silk_touch", "fortune", "looting", "unbreaking", "efficiency", "protection", "sharpness"));
                default -> { }
            }
        } else if (a[0].equalsIgnoreCase("hire") && JobType.parse(a[1]) == JobType.MINER) {
            out.addAll(Guild.ORE_KINDS);
        }
        String last = a.length == 0 ? "" : a[a.length - 1].toLowerCase(Locale.ROOT);
        out.removeIf(x -> !x.toLowerCase(Locale.ROOT).startsWith(last));
        return out;
    }
}
