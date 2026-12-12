package site.remotearc.employees;

import org.bukkit.Material;
import org.bukkit.inventory.ItemStack;
import site.remotearc.employees.job.JobType;
import site.remotearc.employees.job.Worker;
import site.remotearc.employees.storage.StorageTarget;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * The move to the NPCBA, done once (flagged in npcba/bank.yml):
 *
 * Every employee hired the old way becomes a citizen of its owner's kingdom,
 * keeping its name, skin, personality, home and bed. What it carried (backpack,
 * armour, its food store as bread) goes to its owner's NPCBA mailbox; chests
 * stay as they are. Kingdoms with more than 10 keep them all; owners without
 * a kingdom keep theirs too, as citizens waiting by their beds. Each owner
 * also gets their 10 starter coins in the mailbox and a message on joining.
 */
final class Migration {

    private Migration() {}

    /** Food points in a loaf of bread (nutrition 5 + saturation 6), for turning a food store back into bread. */
    private static final double BREAD = 11;

    static void run(ArcEmployees plugin) {
        var npcba = plugin.npcba();
        if (npcba == null || npcba.migrated()) return;
        EmployeeManager mgr = plugin.manager();
        Map<UUID, List<ItemStack>> mail = new HashMap<>();
        Map<UUID, List<String>> who = new HashMap<>();
        int n = 0;
        for (Employee e : List.copyOf(mgr.all())) {
            if (e.job == JobType.CITIZEN || e.contract != null) continue;
            List<ItemStack> items = mail.computeIfAbsent(e.owner, k -> new ArrayList<>());
            for (ItemStack s : e.backpack.getContents()) if (s != null && !s.getType().isAir()) items.add(s.clone());
            e.backpack.clear();
            for (int i = 0; i < e.armor.length; i++) {
                if (e.armor[i] != null && !e.armor[i].getType().isAir()) items.add(e.armor[i].clone());
                e.armor[i] = null;
            }
            items.addAll(e.spill);
            e.spill.clear();
            int bread = (int) Math.min(64 * 9, Math.floor(e.food / BREAD));
            while (bread > 0) {
                int k = Math.min(64, bread);
                items.add(new ItemStack(Material.BREAD, k));
                bread -= k;
            }
            if (e.build != null && !e.build.stock.isEmpty() && plugin.economy() != null) {
                plugin.economy().depositPlayer(e.ownerPlayer(), e.build.takeStockValue());
            }

            String formerJob = e.job.display();
            e.job = JobType.CITIZEN;
            e.status = "At home";
            e.area = null;
            e.storage = StorageTarget.NONE;
            e.pantry = StorageTarget.NONE;
            e.overflow.clear();
            e.supply.clear();
            e.filter.clear();
            e.spots.clear();
            e.stalls.clear();
            e.trades.clear();
            e.routes.clear();
            e.zones.clear();
            e.zonePresets.clear();
            e.build = null;
            e.paused = false;
            e.worksAway = false;
            e.selfBuild = false;
            e.food = 0;
            e.roam = false;
            if (e.house != null) {
                var w = e.house.bukkitWorld();
                if (w != null) e.home = new org.bukkit.Location(w, e.house.bed.x() + 0.5, e.house.bed.y(), e.house.bed.z() + 0.5);
            }
            if (plugin.citizens() != null) plugin.citizens().rollLore(e, e.villagerType, formerJob);
            e.worker = new Worker(plugin, e);
            who.computeIfAbsent(e.owner, k -> new ArrayList<>()).add(e.name);
            n++;
        }
        for (UUID owner : who.keySet()) {
            npcba.migrationMail(owner, mail.getOrDefault(owner, List.of()), true);
            List<String> names = who.get(owner);
            npcba.bank().notice(owner, "<gold>Your NPCs are citizens now:</gold> <white>" + String.join(", ", names)
                    + "</white><gray> live in your kingdom, keep their names, skins and beds, and don't work any more. Workers are"
                    + " hired from the NPCBA now: type <white>/npcba</white>. What your NPCs carried, and 10 starter coins, are in"
                    + " your mailbox: <click:run_command:/npcba mailbox><white>[Open it]</white></click>");
        }
        if (n > 0) {
            mgr.save();
            plugin.getLogger().info("NPCBA: " + n + " employee(s) of " + who.size() + " owner(s) became citizens; their things went to their owners' mailboxes.");
        }
        npcba.migrationDone();
        if (n > 0) plugin.getLogger().info("NPCBA migration done (" + String.join(", ", who.values().stream().flatMap(List::stream).toList()) + ").");
    }
}
