package site.remotearc.employees;

import io.papermc.paper.datacomponent.DataComponentTypes;
import io.papermc.paper.datacomponent.item.ItemContainerContents;
import org.bukkit.Bukkit;
import org.bukkit.Sound;
import org.bukkit.SoundCategory;
import org.bukkit.Tag;
import org.bukkit.entity.Player;
import org.bukkit.event.Cancellable;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerInteractAtEntityEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerSwapHandItemsEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Right-click a shulker box in your inventory to open it, like a bundle.
 * Left-click still picks it up.
 *
 * The window is a copy of what's in the box, so two rules keep items from being
 * lost or doubled. Every change is written back into the box straight away
 * (not only on closing), and while the window is open the box can't leave
 * its slot: not clicked, swapped, dropped, placed or handed over.
 */
final class ShulkerBoxes implements Listener {

    private static final int SIZE = 27;

    /** One open box. Also marks its window as ours. */
    private static final class Open implements InventoryHolder {
        final Player player;
        final int slot;
        /** The box as last written: what has to be in the slot for a write to go ahead. */
        ItemStack box;
        Inventory window;
        boolean saveQueued;

        Open(Player player, int slot, ItemStack box) {
            this.player = player;
            this.slot = slot;
            this.box = box;
        }

        @Override
        public @NotNull Inventory getInventory() {
            return window;
        }
    }

    private final ArcEmployees plugin;
    private final Map<UUID, Open> open = new HashMap<>();

    ShulkerBoxes(ArcEmployees plugin) {
        this.plugin = plugin;
    }

    private static boolean isBox(ItemStack s) {
        return s != null && Tag.SHULKER_BOXES.isTagged(s.getType());
    }

    /** What's in the box, or null if it can't be shown whole (more slots than a shulker box, or loot not rolled yet). */
    private static List<ItemStack> contents(ItemStack box) {
        if (box.hasData(DataComponentTypes.CONTAINER_LOOT)) return null;
        ItemContainerContents c = box.getData(DataComponentTypes.CONTAINER);
        List<ItemStack> items = c == null ? List.of() : c.contents();
        return items.size() > SIZE ? null : items;
    }

    // ── opening ───────────────────────────────────────────────────────────

    /** Runs after every other plugin's say, so a click something else blocked never opens a box. */
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onClick(InventoryClickEvent ev) {
        if (!(ev.getWhoClicked() instanceof Player p)) return;
        Open o = open.get(p.getUniqueId());
        if (o != null && (movesOpenBox(ev, o) || nestsBox(ev, o))) {
            ev.setCancelled(true);
            return;
        }
        if (opens(ev, p)) {
            ev.setCancelled(true);
            int slot = ev.getSlot();
            ItemStack box = ev.getCurrentItem().clone();
            // Windows can't be opened from inside a click.
            Bukkit.getScheduler().runTask(plugin, () -> open(p, slot, box));
            return;
        }
        if (o != null) queueSave(o);
    }

    private boolean opens(InventoryClickEvent ev, Player p) {
        if (ev.getClick() != ClickType.RIGHT || ev.getClickedInventory() != p.getInventory()) return false;
        if (!ev.getCursor().isEmpty()) return false;   // putting an item down, as usual
        ItemStack box = ev.getCurrentItem();
        if (!isBox(box) || box.getAmount() != 1 || contents(box) == null) return false;
        if (!plugin.getConfig().getBoolean("shulker-boxes.open-from-inventory", true)) return false;
        // From the inventory screen, a real container or another open box; not from a plugin's menu.
        Inventory top = ev.getView().getTopInventory();
        return top.getType() == InventoryType.CRAFTING || top.getLocation() != null || top.getHolder(false) instanceof Open;
    }

    private void open(Player p, int slot, ItemStack box) {
        if (!p.isOnline() || p.isDead() || !p.getItemOnCursor().isEmpty()) return;
        if (!box.equals(p.getInventory().getItem(slot))) return;   // it moved in the meantime
        List<ItemStack> items = contents(box);
        if (items == null) return;
        Open o = new Open(p, slot, box);
        o.window = Bukkit.createInventory(o, InventoryType.SHULKER_BOX, box.effectiveName());
        for (int i = 0; i < items.size(); i++) o.window.setItem(i, items.get(i));
        // Closes whatever was open first, which saves a box opened before this one.
        if (p.openInventory(o.window) == null) return;
        open.put(p.getUniqueId(), o);
        p.playSound(p.getLocation(), Sound.BLOCK_SHULKER_BOX_OPEN, SoundCategory.BLOCKS, 0.5f, 1f);
    }

    // ── while it's open ───────────────────────────────────────────────────

    /** Would this click move the open box out of its slot? */
    private static boolean movesOpenBox(InventoryClickEvent ev, Open o) {
        if (ev.getClickedInventory() == o.player.getInventory() && ev.getSlot() == o.slot) return true;
        if (ev.getClick() == ClickType.NUMBER_KEY && ev.getHotbarButton() == o.slot) return true;
        if (ev.getClick() == ClickType.SWAP_OFFHAND && o.slot == 40) return true;
        return ev.getClick() == ClickType.DOUBLE_CLICK && isBox(ev.getCursor());
    }

    /** Would this click put a shulker box in the open one? */
    private static boolean nestsBox(InventoryClickEvent ev, Open o) {
        if (ev.getClickedInventory() != o.window) return ev.isShiftClick() && isBox(ev.getCurrentItem());
        return switch (ev.getClick()) {
            case NUMBER_KEY -> isBox(o.player.getInventory().getItem(ev.getHotbarButton()));
            case SWAP_OFFHAND -> isBox(o.player.getInventory().getItemInOffHand());
            default -> isBox(ev.getCursor());
        };
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onDrag(InventoryDragEvent ev) {
        Open o = open.get(ev.getWhoClicked().getUniqueId());
        if (o == null) return;
        if (isBox(ev.getOldCursor())) ev.setCancelled(true);
        else queueSave(o);
    }

    /** Clicks are announced before they happen, so what they changed is written on the next tick. */
    private void queueSave(Open o) {
        if (o.saveQueued) return;
        o.saveQueued = true;
        Bukkit.getScheduler().runTask(plugin, () -> {
            o.saveQueued = false;
            if (open.get(o.player.getUniqueId()) != o) return;   // closed since, and saved then
            if (save(o, Arrays.asList(o.player.getInventory().getContents()))) return;
            open.remove(o.player.getUniqueId());
            o.player.closeInventory();
        });
    }

    /**
     * Writes the window into the box, looked for in its slot first and then
     * anywhere in these items (a command may have moved it). False if it's gone.
     */
    private boolean save(Open o, List<ItemStack> where) {
        List<ItemStack> now = new ArrayList<>();
        for (ItemStack s : o.window.getContents()) now.add(s == null ? ItemStack.empty() : s.clone());
        ItemStack updated = o.box.clone();
        // An emptied box goes back to being a plain one.
        if (o.window.isEmpty()) updated.resetData(DataComponentTypes.CONTAINER);
        else updated.setData(DataComponentTypes.CONTAINER, ItemContainerContents.containerContents(now));

        ItemStack found = o.slot < where.size() && o.box.equals(where.get(o.slot)) ? where.get(o.slot) : null;
        for (int i = 0; found == null && i < where.size(); i++) if (o.box.equals(where.get(i))) found = where.get(i);
        if (found == null) {
            if (!updated.equals(o.box)) {
                plugin.getLogger().warning("The shulker box " + o.player.getName() + " had open is gone; the last change to it wasn't saved.");
            }
            return false;
        }
        if (!updated.equals(o.box)) {
            if (!o.window.isEmpty()) found.setData(DataComponentTypes.CONTAINER, updated.getData(DataComponentTypes.CONTAINER));
            else found.resetData(DataComponentTypes.CONTAINER);
            o.box = updated;
        }
        return true;
    }

    private void lock(Player p, Cancellable ev) {
        if (open.containsKey(p.getUniqueId())) ev.setCancelled(true);
    }

    // A normal game can't do these with a window open, but a modified one can.

    @EventHandler(priority = EventPriority.LOWEST)
    public void onDrop(PlayerDropItemEvent ev) {
        Open o = open.get(ev.getPlayer().getUniqueId());
        if (o != null && o.box.equals(ev.getItemDrop().getItemStack())) ev.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onSwap(PlayerSwapHandItemsEvent ev) {
        lock(ev.getPlayer(), ev);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onUse(PlayerInteractEvent ev) {
        lock(ev.getPlayer(), ev);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onPlace(BlockPlaceEvent ev) {
        lock(ev.getPlayer(), ev);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onUseOn(PlayerInteractEntityEvent ev) {
        lock(ev.getPlayer(), ev);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onUseAt(PlayerInteractAtEntityEvent ev) {
        lock(ev.getPlayer(), ev);
    }

    // ── closing ───────────────────────────────────────────────────────────

    @EventHandler(priority = EventPriority.LOWEST)
    public void onClose(InventoryCloseEvent ev) {
        if (!(ev.getInventory().getHolder(false) instanceof Open o) || !open.remove(o.player.getUniqueId(), o)) return;
        save(o, Arrays.asList(o.player.getInventory().getContents()));
        o.player.playSound(o.player.getLocation(), Sound.BLOCK_SHULKER_BOX_CLOSE, SoundCategory.BLOCKS, 0.5f, 1f);
    }

    /** The window normally closes before this; if it hasn't, the box may already be among the drops. */
    @EventHandler(priority = EventPriority.LOWEST)
    public void onDeath(PlayerDeathEvent ev) {
        Open o = open.remove(ev.getPlayer().getUniqueId());
        if (o != null) save(o, ev.getKeepInventory() ? Arrays.asList(ev.getPlayer().getInventory().getContents()) : ev.getDrops());
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onQuit(PlayerQuitEvent ev) {
        Open o = open.remove(ev.getPlayer().getUniqueId());
        if (o != null) save(o, Arrays.asList(ev.getPlayer().getInventory().getContents()));
    }

    /** The plugin is stopping: save and close every open box. */
    void stop() {
        for (Open o : List.copyOf(open.values())) {
            open.remove(o.player.getUniqueId());
            save(o, Arrays.asList(o.player.getInventory().getContents()));
            o.player.closeInventory();
        }
    }
}
