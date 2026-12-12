package site.remotearc.kingdom.gui;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import site.remotearc.kingdom.Kingdom;
import site.remotearc.kingdom.Msg;
import site.remotearc.kingdom.PosterityKingdoms;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * Every kingdom on the server, nearest first (/kingdom list), and one kingdom's
 * details (/kingdom info <kingdom>): who rules it, where its Core is and which
 * way to walk, with a button that guides you there.
 */
public final class KingdomListMenu {

    private static final int PER_PAGE = 12;
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("MMM d, yyyy", Locale.ENGLISH).withZone(ZoneId.systemDefault());

    private KingdomListMenu() {}

    public static void show(PosterityKingdoms plugin, Player p, int page) {
        Location me = p.getLocation();
        List<Kingdom> all = new ArrayList<>(plugin.kingdoms().all());
        all.sort(Comparator.comparingDouble((Kingdom k) -> distanceSq(k, me)).thenComparing(k -> k.name.toLowerCase(Locale.ROOT)));
        int pages = Math.max(1, (all.size() + PER_PAGE - 1) / PER_PAGE);
        int pg = Math.max(0, Math.min(page, pages - 1));

        List<String> lines = new ArrayList<>();
        lines.add(all.isEmpty() ? "<gray>There are no kingdoms yet."
                : "<gray>" + all.size() + (all.size() == 1 ? " kingdom" : " kingdoms") + ", nearest first"
                        + (pages > 1 ? " <dark_gray>(page " + (pg + 1) + " of " + pages + ")" : "")
                        + "<gray>. Click one to see who rules it and how to get there.");

        List<Dialogs.Button> b = new ArrayList<>();
        for (int i = pg * PER_PAGE; i < Math.min(all.size(), (pg + 1) * PER_PAGE); i++) {
            Kingdom k = all.get(i);
            boolean mine = k.isRuler(p.getUniqueId());
            b.add(Dialogs.button((mine ? "<green>" : "<gold>") + Msg.esc(k.name) + (mine ? " (yours)" : "") + " <gray>· " + where(k, me),
                    "<gray>Owner: <white>" + Msg.esc(k.ownerName()) + "\n<gray>Core: <white>" + k.coreX + ", " + k.coreY + ", " + k.coreZ,
                    pl -> details(plugin, pl, k, pg)));
        }
        if (pg > 0) b.add(Dialogs.button("<yellow>Previous page", null, pl -> show(plugin, pl, pg - 1)));
        if (pg + 1 < pages) b.add(Dialogs.button("<yellow>Next page", null, pl -> show(plugin, pl, pg + 1)));

        Dialogs.show(plugin, p, "<gold>All kingdoms", lines, b, 1, Dialogs.back(pl -> KingdomMenu.show(plugin, pl)));
    }

    /** One kingdom: its rulers, Core, distance and direction, NPCs and flag, and a way to get there. */
    public static void details(PosterityKingdoms plugin, Player p, Kingdom k, int backPage) {
        if (plugin.kingdoms().get(k.name) == null) {   // disbanded while the list was open
            show(plugin, p, backPage);
            return;
        }
        Location me = p.getLocation();
        List<String> lines = new ArrayList<>();
        lines.add("<gray>Owner: <white>" + Msg.esc(k.ownerName()));
        List<String> co = new ArrayList<>();
        for (UUID id : k.rulers) {
            String n = Bukkit.getOfflinePlayer(id).getName();
            if (n != null) co.add(n);
        }
        lines.add("<gray>Co-rulers: <white>" + (co.isEmpty() ? "none" : Msg.esc(String.join(", ", co))));
        lines.add("<gray>Core: <white>" + k.coreX + ", " + k.coreY + ", " + k.coreZ + "</white>"
                + (k.world.equals("world") ? "" : " in " + Msg.esc(k.world)) + " <dark_gray>·</dark_gray> <white>" + where(k, me));
        int npcs = (int) site.remotearc.kingdom.EmployeesBridge.call("employeesInKingdom", -1,
                java.lang.invoke.MethodType.methodType(int.class, String.class), k.name);
        if (npcs >= 0) lines.add("<gray>Citizens: <white>" + npcs);
        lines.add("<gray>Flag: <white>" + (k.flagBase == null ? "none yet" : "yes (anyone in it can buy a copy)"));
        lines.add("<gray>Founded: <white>" + DATE.format(Instant.ofEpochMilli(k.since)));

        List<Dialogs.Button> b = new ArrayList<>();
        boolean sameWorld = me.getWorld() != null && me.getWorld().getName().equals(k.world);
        if (sameWorld && site.remotearc.kingdom.EmployeesBridge.present()) {
            b.add(Dialogs.button("<green>Guide me there", "<gray>An arrow and a trail lead you to " + Msg.esc(k.name)
                    + "'s Core on foot. Stop with /guide off.", pl -> pl.performCommand("guide " + k.coreX + " " + (k.coreY + 1) + " " + k.coreZ)));
        }
        b.add(Dialogs.button("<aqua>Coordinates in chat", "<gray>Puts the Core's coordinates in chat; click them there to copy.", pl -> {
            String xyz = k.coreX + " " + k.coreY + " " + k.coreZ;
            pl.sendMessage(Msg.parse("<gold>" + Msg.esc(k.name) + "</gold> <gray>Core:</gray> <click:copy_to_clipboard:'" + xyz + "'>"
                    + "<hover:show_text:'<gray>Click to copy'><white><u>" + xyz + "</u></white></hover></click>"
                    + (k.world.equals("world") ? "" : " <gray>in " + Msg.esc(k.world))));
        }));
        if (k.isRuler(p.getUniqueId())) {
            b.add(Dialogs.button("<gold>My kingdom's menu", "<gray>Rulers, flag, hangouts and more.", pl -> KingdomMenu.show(plugin, pl)));
        }
        if (p.hasPermission("posteritykingdoms.admin")) {
            b.add(Dialogs.button("<red>Teleport there <gray>(admin)", "<gray>Onto its Core.", pl -> {
                Location at = k.coreLocation();
                if (at == null) Msg.error(pl, "Its world isn't loaded.");
                else pl.teleport(at.add(0, 1, 0));
            }));
        }
        Dialogs.show(plugin, p, "<gold>" + Msg.esc(k.name), lines, b, 1, Dialogs.back(pl -> show(plugin, pl, backPage)));
    }

    /** Squared distance to the kingdom's Core, or "very far" for one in another world. */
    private static double distanceSq(Kingdom k, Location me) {
        if (me.getWorld() == null || !me.getWorld().getName().equals(k.world)) return Double.MAX_VALUE;
        double dx = k.coreX + 0.5 - me.getX(), dz = k.coreZ + 0.5 - me.getZ();
        return dx * dx + dz * dz;
    }

    /** "340 blocks NE", "right here", or "in world_nether" for one in another world. */
    public static String where(Kingdom k, Location me) {
        if (me.getWorld() == null || !me.getWorld().getName().equals(k.world)) return "in " + k.world;
        double dx = k.coreX + 0.5 - me.getX(), dz = k.coreZ + 0.5 - me.getZ();
        double d = Math.sqrt(dx * dx + dz * dz);
        if (d < 16) return "right here";
        // Minecraft's north is -Z and east is +X.
        double angle = Math.toDegrees(Math.atan2(dx, -dz));
        if (angle < 0) angle += 360;
        String[] dirs = {"N", "NE", "E", "SE", "S", "SW", "W", "NW"};
        return Math.round(d) + " blocks " + dirs[(int) Math.round(angle / 45) % 8];
    }
}
