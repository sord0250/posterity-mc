package site.remotearc.employees.citizen;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.entity.Villager;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.scheduler.BukkitTask;
import site.remotearc.employees.ArcEmployees;
import site.remotearc.employees.Employee;
import site.remotearc.employees.EmployeeManager;
import site.remotearc.employees.House;
import site.remotearc.employees.Personality;
import site.remotearc.employees.gui.ChestPick;
import site.remotearc.employees.gui.ConfirmMenu;
import site.remotearc.employees.gui.Describe;
import site.remotearc.employees.gui.Dialogs;
import site.remotearc.employees.gui.Prompt;
import site.remotearc.employees.gui.SkinMenu;
import site.remotearc.employees.job.JobType;
import site.remotearc.employees.util.BlockPos;
import site.remotearc.employees.util.Items;
import site.remotearc.employees.util.KingdomBridge;
import site.remotearc.employees.util.Msg;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.UUID;

/**
 * Citizens: NPCs that just live in a kingdom. They wander near home, chat,
 * visit the hangout spots in the evening and sleep in their own bed. They
 * don't work, hold no chunks loaded and only think while a player is near.
 *
 * A ruler invites one by sneaking and right-clicking a villager from the
 * world: it costs 16 bread and an unclaimed bed with a roof over it, within
 * 128 blocks of the kingdom's Core. One per bed, at most 10 per kingdom.
 * Anyone can talk to a citizen; its kingdom's rulers can also manage it.
 */
public final class Citizens implements Listener {

    private final ArcEmployees plugin;
    private final Gossip gossip;
    private final Random random = new Random();
    /** The last gossip line each player heard, so "More news" says something new. */
    private final Map<UUID, String> lastHeard = new HashMap<>();
    private BukkitTask saver;

    public Citizens(ArcEmployees plugin) {
        this.plugin = plugin;
        this.gossip = new Gossip(plugin);
    }

    public Gossip gossip() {
        return gossip;
    }

    public void start() {
        Bukkit.getPluginManager().registerEvents(this, plugin);
        Bukkit.getPluginManager().registerEvents(gossip, plugin);
        saver = Bukkit.getScheduler().runTaskTimer(plugin, gossip::save, 20L * 120, 20L * 120);
    }

    public void stop() {
        if (saver != null) saver.cancel();
        gossip.save();
    }

    // ── settings ──────────────────────────────────────────────────────────

    public int maxPerKingdom() {
        return Math.max(0, plugin.getConfig().getInt("citizens.max-per-kingdom", 10));
    }

    private int bread() {
        return Math.max(0, plugin.getConfig().getInt("citizens.invite-bread", 16));
    }

    private int bedRadius() {
        return Math.max(8, plugin.getConfig().getInt("citizens.bed-radius", 128));
    }

    /** Citizens only think while a player is this close. */
    public int thinkRadius() {
        return Math.max(16, plugin.getConfig().getInt("citizens.think-radius", 64));
    }

    public long countIn(String kingdom) {
        if (kingdom == null) return 0;
        long n = 0;
        for (Employee e : plugin.manager().all()) {
            if (e.job == JobType.CITIZEN && kingdom.equalsIgnoreCase(plugin.kingdomBridge().kingdomOf(e.owner))) n++;
        }
        return n;
    }

    // ── inviting ──────────────────────────────────────────────────────────

    /** Sneak + right-click a villager: invite it to live in your kingdom (instead of its trades). */
    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onInteract(PlayerInteractEntityEvent ev) {
        if (!(ev.getRightClicked() instanceof Villager v)) return;
        Player p = ev.getPlayer();
        if (!p.isSneaking() || !p.hasPermission("employees.use")) return;
        Material inHand = p.getInventory().getItem(ev.getHand()).getType();
        if (inHand == Material.NAME_TAG || inHand == Material.LEAD) return;
        ev.setCancelled(true);
        if (ev.getHand() != EquipmentSlot.HAND) return;
        String why = whyNot(p, v);
        if (why != null) {
            Msg.error(p, why);
            return;
        }
        String kingdom = plugin.kingdomBridge().kingdomOf(p.getUniqueId());
        String label = site.remotearc.employees.VillagerHiring.label(v);
        List<String> lines = new ArrayList<>();
        lines.add("<white>Invite " + Describe.esc(label) + " to live in <gold>" + Describe.esc(kingdom) + "</gold>?");
        lines.add("<gray>They'll want <white>" + bread() + " bread</white> and a bed of their own: an empty bed with a roof over it,"
                + " within " + bedRadius() + " blocks of your Core. Citizens don't work; they live there, chat and gossip.");
        lines.add("<dark_gray>" + countIn(kingdom) + " of " + maxPerKingdom() + " citizens so far.");
        List<Dialogs.Button> b = new ArrayList<>();
        b.add(Dialogs.button("<green>Invite to live here", "<gray>Then click the bed that'll be theirs.", pl -> pickBed(pl, v)));
        b.add(Dialogs.close("Not now"));
        Dialogs.show(plugin, p, "<gold>" + Describe.esc(label), lines, b, 2, null);
    }

    /** Why this player can't invite this villager, or null. */
    private String whyNot(Player p, Villager v) {
        if (!v.isValid() || v.isDead()) return "That villager isn't there any more.";
        if (!v.isAdult()) return "Only grown-up villagers can be invited.";
        if (v.isLeashed() || v.isInsideVehicle()) return "That villager is on a lead or riding something.";
        if (plugin.villagerHiring() != null && !plugin.villagerHiring().naturalVillager(v)) {
            return "Only villagers from a village (generated, born or cured) can be invited, not ones from spawn eggs or commands.";
        }
        if (plugin.villagerHiring() != null) {
            String stall = plugin.villagerHiring().stallOfVillager(v);
            if (stall != null) return "That villager works in " + stall + "'s trading hall.";
        }
        String kingdom = plugin.kingdomBridge().kingdomOf(p.getUniqueId());
        if (kingdom == null) return "Citizens live in a kingdom: found or join one as a ruler first.";
        if (countIn(kingdom) >= maxPerKingdom() && !p.hasPermission("employees.admin")) {
            return Describe.esc(kingdom) + " already has " + maxPerKingdom() + " citizens; that's the most a kingdom can have.";
        }
        if (Items.count(p.getInventory(), Material.BREAD) < bread()) return "Inviting a villager takes " + bread() + " bread (you have "
                + Items.count(p.getInventory(), Material.BREAD) + ").";
        return null;
    }

    /** Why this bed can't be a citizen's home in this player's kingdom, or null (ignore: the citizen who'd move, for "Move to another bed"). */
    private String bedProblem(Player p, Block clicked, Employee ignore, String kingdom) {
        Block head = House.bedHead(clicked);
        if (head == null) return "That isn't a whole bed.";
        if (!House.roofOver(head)) return "That bed has no roof over it.";
        Employee owner = plugin.manager().bedOwner(head.getWorld().getName(), BlockPos.of(head));
        if (owner != null && owner != ignore) return "That's " + owner.name + "'s bed.";
        KingdomBridge.Core core = plugin.kingdomBridge().core(kingdom);
        if (core != null) {
            if (core.distanceSquared(head.getWorld().getName(), head.getX(), head.getZ()) > (double) bedRadius() * bedRadius()) {
                return "That bed is more than " + bedRadius() + " blocks from " + Describe.esc(kingdom) + "'s Core.";
            }
        }
        return null;
    }

    private void pickBed(Player p, Villager v) {
        String kingdom = plugin.kingdomBridge().kingdomOf(p.getUniqueId());
        ChestPick.askFor(p, "the bed for " + Describe.esc(site.remotearc.employees.VillagerHiring.label(v)), "bed",
                "an empty bed under a roof, within " + bedRadius() + " blocks of your Core", blk -> House.bedHead(blk) != null, blk -> {
                    String why = whyNot(p, v);
                    if (why == null) why = bedProblem(p, blk, null, kingdom);
                    if (why != null) {
                        Msg.error(p, why);
                        return;
                    }
                    invite(p, v, House.bedHead(blk));
                });
    }

    private void invite(Player p, Villager v, Block bed) {
        Items.take(p.getInventory(), Material.BREAD, bread());
        Location at = v.getLocation();
        String type = v.getVillagerType().getKey().getKey();
        String profession = v.getProfession() == Villager.Profession.NONE ? null : v.getProfession().getKey().getKey();
        String name = nameFor(p.getUniqueId(), v);
        Personality former = plugin.villagerHiring() == null ? null : plugin.villagerHiring().formerPersonality(v);
        v.getWorld().spawnParticle(Particle.HAPPY_VILLAGER, at.clone().add(0, 1, 0), 20, 0.4, 0.6, 0.4);
        v.getWorld().playSound(at, Sound.ENTITY_VILLAGER_CELEBRATE, 1f, 1f);
        if (plugin.villagerHiring() != null) plugin.villagerHiring().villagerLeaving(v);
        v.remove();
        Employee e = create(p.getUniqueId(), name, at, type, profession == null ? null : Msg.titleCase(profession.replace('_', ' ')));
        if (former != null) e.personality = former;
        plugin.manager().giveHouse(e, new House(bed.getWorld().getName(), BlockPos.of(bed), null, System.currentTimeMillis()));
        plugin.manager().save();
        String kingdom = plugin.kingdomBridge().kingdomOf(p.getUniqueId());
        Msg.send(p, "<green><gold>" + e.name + "</gold> moved into " + Describe.esc(kingdom) + ".</green> <gray>Right-click them for a chat.");
        gossip.add(kingdom, e.name + " just moved in. Seems nice enough.");
        plugin.getLogger().info(p.getName() + " invited a villager to " + kingdom + " as " + e.name + ".");
    }

    private String nameFor(UUID owner, Villager v) {
        EmployeeManager mgr = plugin.manager();
        if (v.customName() != null) {
            String n = net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer.plainText().serialize(v.customName()).trim().replace(' ', '_');
            if (EmployeeManager.NAME.matcher(n).matches() && !mgr.nameTaken(owner, n)) return n;
        }
        String old = plugin.villagerHiring() == null ? null : plugin.villagerHiring().formerName(v);
        if (old != null && EmployeeManager.NAME.matcher(old).matches() && !mgr.nameTaken(owner, old)) return old;
        return mgr.randomName(owner);
    }

    /** A new citizen of {@code owner}'s kingdom, standing at {@code at}, with its lore rolled. */
    public Employee create(UUID owner, String name, Location at, String villagerType, String formerJob) {
        Employee e = plugin.manager().hire(owner, JobType.CITIZEN, name, at);
        e.status = "At home";
        e.villagerType = villagerType == null ? null : "minecraft:" + villagerType.replace("minecraft:", "");
        rollLore(e, villagerType, formerJob);
        plugin.manager().markDirty();
        return e;
    }

    /**
     * A kingdom was founded: its settlers arrive at the Core as its first
     * citizens (no bed yet: a ruler gives them one with Manage, Move to another bed).
     */
    public List<String> settle(UUID founder, Location core, int count) {
        List<String> names = new ArrayList<>();
        int[][] offsets = {{2, 0}, {-2, 0}, {0, 2}, {0, -2}, {2, 2}, {-2, -2}};
        for (int i = 0; i < count; i++) {
            int[] off = offsets[i % offsets.length];
            Location at = core.clone().add(off[0] + 0.5, 0, off[1] + 0.5);
            at.setY(at.getWorld().getHighestBlockYAt(at) + 1);
            Employee e = create(founder, plugin.manager().randomName(founder), at, "plains", null);
            names.add(e.name);
        }
        plugin.manager().save();
        return names;
    }

    /**
     * Puts a citizen at home straight away, wherever it is: in its bed's house,
     * or else next to its kingdom's Core (which becomes its home), or else on
     * the ground above where it stands (out of an old mine). For the employees
     * that became citizens in the move to the NPCBA. {@code n} spreads several
     * round the Core. Returns where it went, or null if its world isn't loaded.
     */
    public Location sendHome(Employee e, int n) {
        Location to = null;
        if (e.house != null && e.house.bukkitWorld() != null) {
            to = new Location(e.house.bukkitWorld(), e.house.bed.x() + 0.5, e.house.bed.y(), e.house.bed.z() + 0.5);
        }
        if (to == null) {
            KingdomBridge.Core core = plugin.kingdomBridge().core(plugin.kingdomBridge().kingdomOf(e.owner));
            org.bukkit.World w = core == null ? null : Bukkit.getWorld(core.world());
            if (w != null) {
                int[][] ring = {{2, 0}, {-2, 0}, {0, 2}, {0, -2}, {2, 2}, {-2, -2}, {2, -2}, {-2, 2}, {3, 0}, {-3, 0}};
                int[] off = ring[Math.floorMod(n, ring.length)];
                to = new Location(w, core.x() + off[0] + 0.5, core.y() + 1, core.z() + off[1] + 0.5);
            }
        }
        if (to == null) {
            Location at = e.location != null ? e.location : e.home;
            if (at == null || at.getWorld() == null) return null;
            to = at.clone();
            if (at.getWorld().getEnvironment() == org.bukkit.World.Environment.NORMAL) {
                to.setY(at.getWorld().getHighestBlockYAt(at.getBlockX(), at.getBlockZ()) + 1);
            }
        }
        plugin.manager().relocate(e, to);   // its home is there now too
        return e.location;
    }

    /**
     * A kingdom settler from before the NPCBA, still waiting to be hired: it
     * becomes one of the founder's citizens (free, no bed yet). A founder with
     * no kingdom any more gets nothing: the settler just goes back to being a
     * villager. Returns true if it became a citizen.
     */
    public boolean adoptSettler(UUID founder, Villager v) {
        String kingdom = plugin.kingdomBridge().kingdomOf(founder);
        if (kingdom == null) return false;
        String type = v.getVillagerType().getKey().getKey();
        String name = nameFor(founder, v);
        Personality former = plugin.villagerHiring() == null ? null : plugin.villagerHiring().formerPersonality(v);
        Location at = v.getLocation();
        v.getWorld().spawnParticle(Particle.HAPPY_VILLAGER, at.clone().add(0, 1, 0), 20, 0.4, 0.6, 0.4);
        v.remove();
        Employee e = create(founder, name, at, type, null);
        if (former != null) e.personality = former;
        plugin.manager().save();
        gossip.add(kingdom, e.name + " has settled in for good.");
        if (plugin.npcba() != null) {
            plugin.npcba().bank().notice(founder, "<gold>" + e.name + "</gold> <gray>(one of " + Describe.esc(kingdom) + "'s settlers) is a citizen now."
                    + " Give them a bed: right-click them, <white>Manage</white>, <white>Move to another bed</white>.");
        }
        plugin.getLogger().info("Settler " + e.name + " became a citizen of " + kingdom + ".");
        return true;
    }

    // ── lore ──────────────────────────────────────────────────────────────

    private static final Map<String, String> BIOME = Map.of(
            "plains", "the plains", "desert", "a desert village", "savanna", "a savanna village", "snow", "the snowy tundra",
            "taiga", "the taiga", "swamp", "the swamps", "jungle", "the jungle");
    private static final List<String> PLACES = List.of("the plains", "a desert village", "the taiga", "the snowy tundra", "the swamps",
            "a savanna village", "the jungle", "the badlands", "a cherry grove", "a mushroom island (or so they claim)", "a mountain village");
    private static final List<String> JOBS = List.of("a fisherman", "a shepherd", "a fletcher", "a librarian", "a cartographer", "a cleric",
            "an armorer", "a butcher", "a leatherworker", "a mason", "a toolsmith", "a weaponsmith", "a farmer", "a wandering trader's mule-minder");
    private static final List<String> QUIRKS = List.of("Hums when nervous.", "Counts the chickens every morning.", "Can't stand the sound of rain on a roof.",
            "Talks to the cats.", "Keeps a pressed flower in every book.", "Swears they once saw a ghast in the Overworld.",
            "Never sits with their back to a door.", "Collects interesting pebbles.", "Laughs at their own jokes before the punchline.",
            "Is scared of bees.", "Whistles the same three notes over and over.", "Says 'mark my words' a lot. The words are rarely right.",
            "Thinks the moon follows them.", "Is secretly brilliant at cards.", "Sleeps with one sock on.");

    /** Rolled once: where they grew up, what they used to do, a quirk. Kept for life. */
    public void rollLore(Employee e, String villagerType, String formerJob) {
        e.lore.clear();
        String key = villagerType == null ? null : villagerType.replace("minecraft:", "").toLowerCase(Locale.ROOT);
        String from = key != null && BIOME.containsKey(key) ? BIOME.get(key) : PLACES.get(random.nextInt(PLACES.size()));
        e.lore.add("Grew up in " + from + ".");
        e.lore.add(formerJob != null ? "Used to be " + article(formerJob.toLowerCase(Locale.ROOT)) + "." : "Used to be " + JOBS.get(random.nextInt(JOBS.size())) + ".");
        e.lore.add(QUIRKS.get(random.nextInt(QUIRKS.size())));
    }

    private static String article(String s) {
        if (s.startsWith("a ") || s.startsWith("an ")) return s;
        return ("aeiou".indexOf(s.charAt(0)) >= 0 ? "an " : "a ") + s;
    }

    // ── keeping out of the way ────────────────────────────────────────────

    /** Minutes "Give me some room" lasts ({@code citizens.room-minutes}, 10). */
    private int roomMinutes() {
        return Math.max(1, Math.min(120, plugin.getConfig().getInt("citizens.room-minutes", 10)));
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPlace(BlockPlaceEvent ev) {
        if (plugin.getConfig().getBoolean("citizens.keep-clear-of-builders", true)) Space.built(ev.getPlayer().getUniqueId());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBreak(BlockBreakEvent ev) {
        if (plugin.getConfig().getBoolean("citizens.keep-clear-of-builders", true)) Space.built(ev.getPlayer().getUniqueId());
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent ev) {
        Space.forget(ev.getPlayer().getUniqueId());
    }

    /** "Give me some room": every citizen near the player steps away and keeps its distance for a while. */
    private void giveRoom(Player p) {
        int minutes = roomMinutes();
        Space.giveRoom(p.getUniqueId(), minutes * 60_000L);
        int moved = 0;
        for (Employee c : plugin.manager().all()) {
            if (c.job != JobType.CITIZEN || !c.isLoaded() || c.worker == null || c.location.getWorld() != p.getWorld()) continue;
            if (c.location.distanceSquared(p.getLocation()) > 48 * 48) continue;
            if (c.worker.makeRoom()) moved++;
        }
        Msg.send(p, "<gray>Citizens will keep at least " + (int) Space.KEEP + " blocks away from you for " + minutes + " minutes"
                + (moved > 0 ? " (" + moved + " nearby stepping off now)" : "") + ". <white><click:run_command:/employees room off>[Call them back]</click>");
    }

    /** /employees room [off]: the same as the talk window's button, from chat. */
    public void roomCommand(Player p, String mode) {
        boolean off = mode != null && (mode.equalsIgnoreCase("off") || mode.equalsIgnoreCase("back"));
        if (off) {
            Space.callBack(p.getUniqueId());
            Msg.send(p, "<gray>Citizens can come round again.");
        } else giveRoom(p);
    }

    // ── talking ───────────────────────────────────────────────────────────

    /** The chat: one thing about them, one bit of news. [More news] [Bye], and [Manage] for their rulers. */
    public void talk(Player p, Employee e) {
        if (!plugin.manager().all().contains(e)) return;
        String title = "<gold>" + Describe.esc(e.name) + "</gold><gray> · " + (e.personality == null ? "Citizen" : e.personality.display);
        List<String> lines = new ArrayList<>();
        if (!e.lore.isEmpty()) lines.add("<gray><i>" + Describe.esc(e.lore.get(random.nextInt(e.lore.size()))));
        String said = gossip.line(e, lastHeard.get(p.getUniqueId()));
        lastHeard.put(p.getUniqueId(), said);
        lines.add("<white>\"" + Describe.esc(said) + "\"");
        if (e.isLoaded()) {
            e.worker.lookAt(p.getEyeLocation().getX(), p.getEyeLocation().getY(), p.getEyeLocation().getZ());
            e.entity.getWorld().playSound(e.entity.getLocation(), Sound.ENTITY_VILLAGER_AMBIENT, 0.6f, 1f);
        }
        List<Dialogs.Button> b = new ArrayList<>();
        b.add(Dialogs.button("<aqua>More news", null, pl -> talk(pl, e)));
        if (plugin.manager().canManage(p, e)) b.add(Dialogs.button("<yellow>Manage", null, pl -> manage(pl, e)));
        long room = Space.roomLeft(p.getUniqueId());
        if (room > 0) {
            b.add(Dialogs.button("<green>Come round again", "<gray>Citizens are keeping their distance from you for another "
                    + Math.max(1, room / 60_000) + " min. Click to call that off.", pl -> {
                Space.callBack(pl.getUniqueId());
                Msg.send(pl, "<gray>Citizens can come round again.");
            }));
        } else {
            b.add(Dialogs.button("<white>Give me some room", "<gray>Every citizen near you steps away and stays at least " + (int) Space.KEEP
                    + " blocks off for " + roomMinutes() + " minutes.\n<gray>(They already keep clear while you're building.)", this::giveRoom));
        }
        b.add(Dialogs.close("Bye"));
        Dialogs.show(plugin, p, title, lines, b, b.size(), null);
    }

    private void manage(Player p, Employee e) {
        if (!plugin.manager().all().contains(e) || !plugin.manager().canManage(p, e)) return;
        List<String> lines = new ArrayList<>();
        lines.add("<gray>Lives in " + (e.house == null ? "<yellow>no bed yet</yellow> <gray>(give them one: Move to another bed)" : "<white>" + e.house.describe()) + "<gray>.");
        List<Dialogs.Button> b = new ArrayList<>();
        b.add(Dialogs.button("<white>Rename", null, pl -> Prompt.ask(pl, "What should " + e.name + " be called?", name -> {
            name = name.trim().replace(' ', '_');
            if (!EmployeeManager.NAME.matcher(name).matches()) {
                Msg.error(pl, "Names are 1-16 letters, digits or underscores.");
                return;
            }
            if (plugin.manager().nameTaken(e.owner, name)) {
                Msg.error(pl, "There's already someone called " + name + ".");
                return;
            }
            plugin.manager().rename(e, name);
            Msg.send(pl, "<green>They're " + name + " now.");
        })));
        b.add(Dialogs.button("<white>Change skin", null, pl -> new SkinMenu(plugin, e, null).open(pl)));
        b.add(Dialogs.button("<white>Move to another bed", "<gray>Then click the bed: empty, under a roof, near your Core.", pl -> {
            String kingdom = plugin.manager().kingdomOf(e);
            ChestPick.askFor(pl, "the new bed for " + e.name, "bed", "an empty bed under a roof", blk -> House.bedHead(blk) != null, blk -> {
                String why = bedProblem(pl, blk, e, kingdom);
                if (why != null) {
                    Msg.error(pl, why);
                    return;
                }
                Block head = House.bedHead(blk);
                plugin.manager().giveHouse(e, new House(head.getWorld().getName(), BlockPos.of(head), null, System.currentTimeMillis()));
                Location h = head.getLocation().add(0.5, 0, 0.5);
                e.home = h;
                Msg.send(pl, "<green>" + e.name + " will sleep there from tonight.");
            });
        }));
        b.add(Dialogs.button("<red>Ask to leave", "<gray>They pack up and go back to being a villager.", pl ->
                new ConfirmMenu(plugin, "Ask " + e.name + " to leave?", "<red>Yes, ask them to leave", x -> leave(x, e), x -> manage(x, e)).open(pl)));
        b.add(Dialogs.back(pl -> talk(pl, e)));
        Dialogs.show(plugin, p, "<gold>" + Describe.esc(e.name) + "</gold><gray> · Manage", lines, b, 2, null);
    }

    private void leave(Player p, Employee e) {
        if (!plugin.manager().all().contains(e)) return;
        String kingdom = plugin.manager().kingdomOf(e);
        plugin.manager().dismiss(e);
        if (plugin.villagerHiring() != null) plugin.villagerHiring().becomeVillager(e);
        gossip.add(kingdom, e.name + " packed up and left. Didn't even say goodbye.");
        Msg.send(p, "<gray>" + e.name + " packed up and left.");
    }
}
