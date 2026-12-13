package site.remotearc.employees.npcba;

import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityPickupItemEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.inventory.CraftItemEvent;
import org.bukkit.event.inventory.InventoryAction;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.inventory.PrepareAnvilEvent;
import org.bukkit.event.inventory.PrepareGrindstoneEvent;
import org.bukkit.event.inventory.PrepareItemCraftEvent;
import org.bukkit.event.inventory.PrepareSmithingEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.MerchantInventory;

/**
 * Keeps coins as coins: they can't be crafted with (a beacon would eat one),
 * renamed or reworked on an anvil, smithing table or grindstone, traded to a
 * villager, or picked up by a mob (an NPCBA worker never picks one up either,
 * see PickupTask). Players hand them to each other freely.
 */
final class CoinGuard implements Listener {

    private static boolean any(ItemStack... items) {
        for (ItemStack s : items) if (Coins.is(s)) return true;
        return false;
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onPrepareCraft(PrepareItemCraftEvent ev) {
        if (any(ev.getInventory().getMatrix())) ev.getInventory().setResult(null);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onCraft(CraftItemEvent ev) {
        if (any(ev.getInventory().getMatrix())) ev.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onAnvil(PrepareAnvilEvent ev) {
        if (any(ev.getInventory().getFirstItem(), ev.getInventory().getSecondItem())) ev.setResult(null);
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onSmithing(PrepareSmithingEvent ev) {
        if (any(ev.getInventory().getContents())) ev.setResult(null);
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onGrindstone(PrepareGrindstoneEvent ev) {
        if (any(ev.getInventory().getContents())) ev.setResult(null);
    }

    /** No coins into a villager's trading window (or a crafter's grid, should one ever take them). */
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onClick(InventoryClickEvent ev) {
        Inventory top = ev.getView().getTopInventory();
        if (!(top instanceof MerchantInventory)) return;
        boolean intoTop = ev.getClickedInventory() == top;
        if (intoTop && Coins.is(ev.getCursor())) {
            ev.setCancelled(true);
            return;
        }
        if (!intoTop && ev.isShiftClick() && Coins.is(ev.getCurrentItem())) {
            ev.setCancelled(true);
            return;
        }
        if (intoTop && ev.getAction() == InventoryAction.HOTBAR_SWAP && ev.getWhoClicked() instanceof Player p
                && ev.getHotbarButton() >= 0 && Coins.is(p.getInventory().getItem(ev.getHotbarButton()))) {
            ev.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onDrag(InventoryDragEvent ev) {
        if (!(ev.getView().getTopInventory() instanceof MerchantInventory) || !Coins.is(ev.getOldCursor())) return;
        int topSize = ev.getView().getTopInventory().getSize();
        for (int slot : ev.getRawSlots()) {
            if (slot < topSize) {
                ev.setCancelled(true);
                return;
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onPickup(EntityPickupItemEvent ev) {
        if (!(ev.getEntity() instanceof Player) && Coins.is(ev.getItem().getItemStack())) ev.setCancelled(true);
    }

    /** Coins aren't dropped on death: they stay in the inventory, as with keepInventory. */
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onDeath(PlayerDeathEvent ev) {
        if (ev.getKeepInventory()) return;
        for (var it = ev.getDrops().iterator(); it.hasNext(); ) {
            ItemStack s = it.next();
            if (Coins.is(s)) {
                it.remove();
                ev.getItemsToKeep().add(s);
            }
        }
    }
}
