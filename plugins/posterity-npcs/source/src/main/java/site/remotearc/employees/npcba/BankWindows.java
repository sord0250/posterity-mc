package site.remotearc.employees.npcba;

import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryAction;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.jetbrains.annotations.NotNull;
import site.remotearc.employees.util.Items;
import site.remotearc.employees.util.Msg;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * The bank's two chest windows.
 *
 * Deposit: put diamonds (and the like) in the top two rows; the bottom row
 * shows what they're worth, with Confirm and Cancel. Confirm turns them into
 * coins; closing or Cancel hands everything back.
 *
 * Mailbox: refunds and leftovers waiting for you. Click a stack to take it;
 * nothing can be put in.
 */
final class BankWindows implements Listener {

    private final Npcba npcba;
    private final NamespacedKey buttonKey;

    BankWindows(Npcba npcba) {
        this.npcba = npcba;
        this.buttonKey = new NamespacedKey(npcba.plugin(), "npcba-button");
    }

    // ── deposit ───────────────────────────────────────────────────────────

    static final int INPUT = 18;
    static final int CONFIRM = 20, VALUE = 22, CANCEL = 24;

    final class Deposit implements InventoryHolder {
        final UUID player;
        final Inventory inv;
        boolean done;

        Deposit(Player p) {
            this.player = p.getUniqueId();
            this.inv = Bukkit.createInventory(this, 27, Msg.parse("<dark_gray>NPCBA · Deposit"));
            for (int i = INPUT; i < 27; i++) inv.setItem(i, pane());
            draw();
        }

        @Override
        public @NotNull Inventory getInventory() {
            return inv;
        }

        int[] tally() {
            int value = 0, refused = 0;
            for (int i = 0; i < INPUT; i++) {
                ItemStack s = inv.getItem(i);
                if (s == null || s.getType().isAir()) continue;
                Integer v = Bank.VALUES.get(s.getType());
                if (v == null || renamed(s)) refused += s.getAmount();
                else value += v * s.getAmount();
            }
            return new int[]{value, refused};
        }

        void draw() {
            int[] t = tally();
            int left = npcba.bank().weeklyLeft(player);
            List<String> lore = new ArrayList<>();
            lore.add("<gray>You can mint <white>" + left + "</white> more this week.");
            if (t[1] > 0) lore.add("<red>" + t[1] + " item" + (t[1] == 1 ? "" : "s") + " can't be deposited (given back when you close).");
            if (t[0] > left) lore.add("<red>That's more than you can mint this week: take some out.");
            lore.add("");
            lore.add("<dark_gray>Diamond 1 · Diamond block 9 · Netherite ingot 8");
            lore.add("<dark_gray>Ancient debris 2 · Netherite scrap 2 · Echo shard 2");
            lore.add("<dark_gray>Renamed items aren't taken.");
            inv.setItem(VALUE, button(Material.NETHER_STAR, "<gold>Worth " + Coins.text(t[0]), lore));
            boolean ok = t[0] > 0 && t[0] <= left;
            inv.setItem(CONFIRM, button(ok ? Material.LIME_CONCRETE : Material.GRAY_CONCRETE,
                    ok ? "<green>Confirm: mint " + Coins.text(t[0]) : "<gray>Confirm", List.of(ok
                            ? "<gray>The items are taken and you get the coins." : "<gray>Put diamonds or the like in the top two rows.")));
            inv.setItem(CANCEL, button(Material.RED_CONCRETE, "<red>Cancel", List.of("<gray>Gives everything back.")));
        }
    }

    void openDeposit(Player p) {
        if (p.getGameMode() != GameMode.SURVIVAL) {
            Msg.error(p, "The NPCBA only takes deposits in survival mode.");
            return;
        }
        p.openInventory(new Deposit(p).inv);
    }

    private static boolean renamed(ItemStack s) {
        if (!s.hasItemMeta()) return false;
        ItemMeta m = s.getItemMeta();
        return m.hasCustomName() || m.hasDisplayName() || m.hasLore();
    }

    private void confirm(Player p, Deposit d) {
        if (p.getGameMode() != GameMode.SURVIVAL) {
            Msg.error(p, "The NPCBA only takes deposits in survival mode.");
            return;
        }
        int[] t = d.tally();
        int left = npcba.bank().weeklyLeft(p.getUniqueId());
        if (t[0] <= 0) return;
        if (t[0] > left) {
            Msg.error(p, "That's worth " + Coins.text(t[0]) + ", but you can only mint " + left + " more this week.");
            return;
        }
        List<String> took = new ArrayList<>();
        for (int i = 0; i < INPUT; i++) {
            ItemStack s = d.inv.getItem(i);
            if (s == null || !Bank.VALUES.containsKey(s.getType()) || renamed(s)) continue;
            took.add(s.getAmount() + " " + Items.name(s.getType()));
            d.inv.setItem(i, null);
        }
        npcba.bank().mint(p.getUniqueId(), t[0], "deposited " + String.join(", ", took), true);
        npcba.plugin().getLogger().info(p.getName() + " deposited " + String.join(", ", took) + " for " + Coins.text(t[0]) + ".");
        p.playSound(p.getLocation(), Sound.BLOCK_AMETHYST_BLOCK_CHIME, 1f, 1.2f);
        Msg.send(p, "<gold>The NPCBA minted you " + Coins.text(t[0]) + ".</gold> <gray>(" + npcba.bank().weeklyLeft(p.getUniqueId())
                + " more this week)");
        d.done = true;
        p.closeInventory();
    }

    private void giveBack(Player p, Deposit d) {
        List<ItemStack> back = new ArrayList<>();
        for (int i = 0; i < INPUT; i++) {
            ItemStack s = d.inv.getItem(i);
            if (s != null && !s.getType().isAir()) back.add(s);
            d.inv.setItem(i, null);
        }
        for (ItemStack s : Items.add(p.getInventory(), back)) p.getWorld().dropItemNaturally(p.getLocation(), s);
    }

    // ── mailbox ───────────────────────────────────────────────────────────

    static final int PER_PAGE = 45;

    final class Mailbox implements InventoryHolder {
        final UUID player;
        final Inventory inv;
        int page;

        Mailbox(Player p, int page) {
            this.player = p.getUniqueId();
            this.page = page;
            this.inv = Bukkit.createInventory(this, 54, Msg.parse("<dark_gray>NPCBA · Mailbox"));
            draw();
        }

        @Override
        public @NotNull Inventory getInventory() {
            return inv;
        }

        void draw() {
            inv.clear();
            List<ItemStack> mail = npcba.bank().mailbox(player);
            int pages = Math.max(1, (mail.size() + PER_PAGE - 1) / PER_PAGE);
            page = Math.max(0, Math.min(page, pages - 1));
            for (int i = 0; i < PER_PAGE && page * PER_PAGE + i < mail.size(); i++) inv.setItem(i, mail.get(page * PER_PAGE + i).clone());
            for (int i = 45; i < 54; i++) inv.setItem(i, pane());
            if (page > 0) inv.setItem(45, button(Material.ARROW, "<yellow>Previous page", List.of()));
            inv.setItem(49, button(Material.CHEST, "<green>Take all", List.of("<gray>As much as fits in your inventory.",
                    "<gray>" + mail.size() + " stack" + (mail.size() == 1 ? "" : "s") + " waiting · page " + (page + 1) + " of " + pages)));
            if (page < pages - 1) inv.setItem(53, button(Material.ARROW, "<yellow>Next page", List.of()));
        }
    }

    void openMailbox(Player p) {
        p.openInventory(new Mailbox(p, 0).inv);
    }

    private void take(Player p, Mailbox m, int index) {
        List<ItemStack> mail = npcba.bank().mailbox(p.getUniqueId());
        if (index < 0 || index >= mail.size()) return;
        ItemStack s = mail.get(index);
        List<ItemStack> left = Items.add(p.getInventory(), List.of(s.clone()));
        if (left.isEmpty()) mail.remove(index);
        else if (left.get(0).getAmount() != s.getAmount()) s.setAmount(left.get(0).getAmount());
        else Msg.error(p, "Your inventory is full.");
        npcba.bank().mailboxChanged();
        m.draw();
    }

    private void takeAll(Player p, Mailbox m) {
        List<ItemStack> mail = npcba.bank().mailbox(p.getUniqueId());
        List<ItemStack> left = Items.add(p.getInventory(), mail.stream().map(ItemStack::clone).toList());
        mail.clear();
        mail.addAll(left);
        npcba.bank().mailboxChanged();
        if (!left.isEmpty()) Msg.send(p, "<yellow>Your inventory is full: " + left.size() + " stack" + (left.size() == 1 ? "" : "s") + " still waiting.");
        m.draw();
    }

    // ── shared ────────────────────────────────────────────────────────────

    private ItemStack pane() {
        return button(Material.GRAY_STAINED_GLASS_PANE, " ", List.of());
    }

    /** A bottom-row icon, tagged so a player's own item can never stack onto it. */
    private ItemStack button(Material m, String name, List<String> lore) {
        ItemStack s = new ItemStack(m);
        ItemMeta meta = s.getItemMeta();
        meta.itemName(Msg.parse(name));
        meta.lore(Msg.lore(lore));
        meta.getPersistentDataContainer().set(buttonKey, PersistentDataType.BYTE, (byte) 1);
        s.setItemMeta(meta);
        return s;
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onClick(InventoryClickEvent ev) {
        InventoryHolder h = ev.getView().getTopInventory().getHolder(false);
        if (!(ev.getWhoClicked() instanceof Player p)) return;
        if (h instanceof Deposit d) {
            int raw = ev.getRawSlot();
            if (raw >= INPUT && raw < 27) {
                ev.setCancelled(true);
                if (raw == CONFIRM) confirm(p, d);
                else if (raw == CANCEL) p.closeInventory();
                return;
            }
            if (ev.getAction() == InventoryAction.COLLECT_TO_CURSOR) {
                ev.setCancelled(true);   // a double-click would pull the window's own icons onto the cursor
                return;
            }
            Bukkit.getScheduler().runTask(npcba.plugin(), () -> {
                if (p.getOpenInventory().getTopInventory() == d.inv) d.draw();
            });
        } else if (h instanceof Mailbox m) {
            ev.setCancelled(true);
            int raw = ev.getRawSlot();
            if (raw < 0 || raw >= 54) return;   // their own inventory: nothing goes in
            if (raw < PER_PAGE) take(p, m, m.page * PER_PAGE + raw);
            else if (raw == 45 && m.page > 0) {
                m.page--;
                m.draw();
            } else if (raw == 53) {
                m.page++;
                m.draw();
            } else if (raw == 49) takeAll(p, m);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onDrag(InventoryDragEvent ev) {
        InventoryHolder h = ev.getView().getTopInventory().getHolder(false);
        if (h instanceof Mailbox) {
            for (int s : ev.getRawSlots()) if (s < 54) ev.setCancelled(true);
        } else if (h instanceof Deposit d) {
            for (int s : ev.getRawSlots()) if (s >= INPUT && s < 27) ev.setCancelled(true);
            if (!ev.isCancelled() && ev.getWhoClicked() instanceof Player p) {
                Bukkit.getScheduler().runTask(npcba.plugin(), () -> {
                    if (p.getOpenInventory().getTopInventory() == d.inv) d.draw();
                });
            }
        }
    }

    @EventHandler
    public void onClose(InventoryCloseEvent ev) {
        if (ev.getInventory().getHolder(false) instanceof Deposit d && ev.getPlayer() instanceof Player p) giveBack(p, d);
    }

    /** Hands back whatever is in deposit windows still open (the plugin is stopping). */
    void closeAll() {
        for (Player p : Bukkit.getOnlinePlayers()) {
            InventoryHolder h = p.getOpenInventory().getTopInventory().getHolder(false);
            if (h instanceof Deposit || h instanceof Mailbox) p.closeInventory();
        }
    }
}
