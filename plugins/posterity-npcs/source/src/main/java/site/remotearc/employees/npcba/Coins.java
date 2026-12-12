package site.remotearc.employees.npcba;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.components.CustomModelDataComponent;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.Plugin;

import java.util.ArrayList;
import java.util.List;

/**
 * The NPCBA Coin: a nether star with a hidden tag. Every coin is exactly the
 * same item (no serial numbers), so they stack to 64 like any nether star.
 * Only the tag makes a coin: a nether star renamed "NPCBA Coin" on an anvil
 * is still just a nether star. 1 coin = 1 diamond at the bank.
 */
public final class Coins {

    private Coins() {}

    /** The custom model data string the resource pack tints gold (see CoinPack). */
    public static final String MODEL = "npcba_coin";

    private static NamespacedKey key;

    static void init(Plugin plugin) {
        key = new NamespacedKey(plugin, "npcba-coin");
    }

    /** {@code n} coins, in stacks of up to 64. */
    public static List<ItemStack> make(int n) {
        List<ItemStack> out = new ArrayList<>();
        while (n > 0) {
            int k = Math.min(64, n);
            ItemStack s = one();
            s.setAmount(k);
            out.add(s);
            n -= k;
        }
        return out;
    }

    /** One coin. */
    public static ItemStack one() {
        ItemStack s = new ItemStack(Material.NETHER_STAR);
        ItemMeta m = s.getItemMeta();
        m.itemName(Component.text("NPCBA Coin", NamedTextColor.GOLD));
        m.lore(List.of(Component.text("Minted by the NPCBA", NamedTextColor.GRAY).decoration(TextDecoration.ITALIC, false)));
        m.getPersistentDataContainer().set(key, PersistentDataType.BYTE, (byte) 1);
        CustomModelDataComponent cmd = m.getCustomModelDataComponent();
        cmd.setStrings(List.of(MODEL));
        m.setCustomModelDataComponent(cmd);
        s.setItemMeta(m);
        return s;
    }

    /** True for a real coin (the hidden tag), whatever it's called. */
    public static boolean is(ItemStack s) {
        if (s == null || s.getType() != Material.NETHER_STAR || !s.hasItemMeta()) return false;
        return s.getItemMeta().getPersistentDataContainer().has(key, PersistentDataType.BYTE);
    }

    /**
     * How many coins the player is carrying: their inventory and off hand
     * only. Not chests, ender chests or shulker boxes: the website takes coins
     * the same way a shopkeeper would, from your pockets.
     */
    public static int count(Player p) {
        int n = 0;
        PlayerInventory inv = p.getInventory();
        for (ItemStack s : inv.getStorageContents()) if (is(s)) n += s.getAmount();
        if (is(inv.getItemInOffHand())) n += inv.getItemInOffHand().getAmount();
        return n;
    }

    /** Takes {@code n} coins from the player's inventory if they carry that many. False (and nothing taken) if not. */
    public static boolean take(Player p, int n) {
        if (n <= 0) return true;
        if (count(p) < n) return false;
        PlayerInventory inv = p.getInventory();
        ItemStack[] slots = inv.getStorageContents();
        for (int i = 0; i < slots.length && n > 0; i++) {
            if (!is(slots[i])) continue;
            int k = Math.min(n, slots[i].getAmount());
            n -= k;
            if (k == slots[i].getAmount()) slots[i] = null;
            else slots[i].setAmount(slots[i].getAmount() - k);
        }
        inv.setStorageContents(slots);
        if (n > 0 && is(inv.getItemInOffHand())) {
            ItemStack off = inv.getItemInOffHand();
            int k = Math.min(n, off.getAmount());
            n -= k;
            if (k == off.getAmount()) inv.setItemInOffHand(null);
            else off.setAmount(off.getAmount() - k);
        }
        return n == 0;
    }

    /** "1 coin", "12 coins". */
    public static String text(long n) {
        return n + (n == 1 ? " coin" : " coins");
    }
}
