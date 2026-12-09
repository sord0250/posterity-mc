package site.remotearc.employees.gui;

import org.bukkit.Bukkit;
import org.bukkit.block.Block;
import org.bukkit.block.Container;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import site.remotearc.employees.ArcEmployees;
import site.remotearc.employees.util.Msg;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

/** "Click the chest you mean": the next container (or bed, ...) a player clicks within two minutes is handed to a menu. */
public final class ChestPick implements Listener {

    /** What it's waiting for: blocks it accepts, what to call them ("chest", "bed"), and what to do with the one clicked. */
    private record Waiting(java.util.function.Predicate<Block> accepts, String noun, Consumer<Block> then, long until) {}

    private static final Map<UUID, Waiting> WAITING = new ConcurrentHashMap<>();
    private final ArcEmployees plugin;

    public ChestPick(ArcEmployees plugin) {
        this.plugin = plugin;
    }

    /** Two minutes: time to walk over to the chest, through doors and down stairs. */
    private static final long WAIT_MS = 120_000;

    public static void ask(Player p, String what, Consumer<Block> then) {
        askFor(p, what, "chest", "a chest, barrel or other container", b -> b.getState(false) instanceof Container, then);
    }

    /**
     * Waits for the player to click a block {@code accepts} likes (a bed, say).
     * {@code noun} names it in messages; {@code kinds} says what counts, shown once.
     */
    public static void askFor(Player p, String what, String noun, String kinds, java.util.function.Predicate<Block> accepts, Consumer<Block> then) {
        p.closeInventory();
        WAITING.put(p.getUniqueId(), new Waiting(accepts, noun, then, System.currentTimeMillis() + WAIT_MS));
        Msg.send(p, "<yellow>Now click " + what + "</yellow> <gray>(" + kinds + ") within two minutes."
                + " Doors and buttons on the way work as usual. Sneak and click anything else to cancel.");
        p.sendActionBar(Msg.parse("<yellow>Click " + what));
    }

    /** The block just picked, and when: the off-hand half of the same click is swallowed too, so the chest doesn't open. */
    private record Picked(Block block, long at) {}

    private static final Map<UUID, Picked> JUST_PICKED = new ConcurrentHashMap<>();

    /**
     * Only a click on a container finishes the pick. Anything else (opening the
     * door into the storage room, a trapdoor, a button, a stray punch) is left
     * alone and the pick keeps waiting: before, any such click silently
     * cancelled it, so the next click on the chest just opened the chest.
     */
    @EventHandler(priority = EventPriority.LOWEST)
    public void onClick(PlayerInteractEvent ev) {
        Player p = ev.getPlayer();
        Block b = ev.getClickedBlock();
        Picked last = JUST_PICKED.get(p.getUniqueId());
        if (last != null) {
            if (System.currentTimeMillis() - last.at() < 250 && b != null && b.equals(last.block())) {
                ev.setCancelled(true);   // the other hand's half of the click that picked it
                return;
            }
            JUST_PICKED.remove(p.getUniqueId());
        }
        Waiting w = WAITING.get(p.getUniqueId());
        if (w == null) return;
        if (System.currentTimeMillis() > w.until()) {
            WAITING.remove(p.getUniqueId());
            Msg.send(p, "<gray>Picking a " + w.noun() + " timed out; open the menu again to try once more.");
            return;
        }
        if (ev.getAction() != Action.LEFT_CLICK_BLOCK && ev.getAction() != Action.RIGHT_CLICK_BLOCK) {
            if (p.isSneaking() && ev.getAction() != Action.PHYSICAL) cancel(p, w);
            return;
        }
        if (b == null || !w.accepts().test(b)) {
            if (p.isSneaking()) {
                ev.setCancelled(true);
                cancel(p, w);
            }
            return;   // not what it's waiting for: let it do its own thing, and keep waiting
        }
        WAITING.remove(p.getUniqueId());
        JUST_PICKED.put(p.getUniqueId(), new Picked(b, System.currentTimeMillis()));
        ev.setCancelled(true);
        Bukkit.getScheduler().runTask(plugin, () -> {
            if (p.isOnline()) w.then().accept(b);
        });
    }

    private static void cancel(Player p, Waiting w) {
        WAITING.remove(p.getUniqueId());
        Msg.send(p, "<gray>Stopped picking a " + w.noun() + ".");
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent ev) {
        WAITING.remove(ev.getPlayer().getUniqueId());
        JUST_PICKED.remove(ev.getPlayer().getUniqueId());
    }
}
