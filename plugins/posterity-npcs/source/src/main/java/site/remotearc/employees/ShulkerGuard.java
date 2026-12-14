package site.remotearc.employees;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityPickupItemEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataContainer;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Keeps the server's two shulker plugins from losing items together.
 * ShulkerPlus opens a held shulker in a window and writes that window back
 * into the box when it closes; SmartShulkers drops picked-up items straight
 * into a Smart Shulker in your inventory. If the Smart Shulker is the one
 * open in ShulkerPlus, what it collects goes into the box and is then
 * overwritten by the window on close. So while that box is open, the player
 * picks nothing up (it stays on the ground until they close it).
 *
 * Only reads the two plugins' item tags; does nothing when they aren't installed.
 */
final class ShulkerGuard implements Listener {

    private static final NamespacedKey OPEN = NamespacedKey.fromString("shulkerplus:session");
    private static final NamespacedKey SMART = NamespacedKey.fromString("smartshulkers:smartshulker");

    private final Map<UUID, Long> told = new HashMap<>();

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onPickup(EntityPickupItemEvent ev) {
        if (!(ev.getEntity() instanceof Player p)) return;
        for (ItemStack it : p.getInventory().getContents()) {
            if (it == null || !it.hasItemMeta()) continue;
            PersistentDataContainer pdc = it.getItemMeta().getPersistentDataContainer();
            if (!pdc.has(OPEN) || !pdc.has(SMART)) continue;
            ev.setCancelled(true);
            long now = System.currentTimeMillis();
            if (now - told.getOrDefault(p.getUniqueId(), 0L) > 5000) {
                told.put(p.getUniqueId(), now);
                p.sendActionBar(Component.text("Close your Smart Shulker to pick items up", NamedTextColor.YELLOW));
            }
            return;
        }
    }
}
