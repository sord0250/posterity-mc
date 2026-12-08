package site.remotearc.employees.gui;

import net.kyori.adventure.text.Component;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import site.remotearc.employees.ArcEmployees;
import site.remotearc.employees.Employee;
import site.remotearc.employees.storage.StorageTarget;
import site.remotearc.employees.util.Msg;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Choose where an employee delivers: a /chest number, a chest you click or look at, or its backpack. */
final class StorageMenu extends Menu {

    private final Employee e;
    private final Menu back;

    /** {@code page} is kept only so existing callers compile; the /chest number is now typed, not paged through. */
    StorageMenu(ArcEmployees plugin, Employee e, Menu back, int page) {
        super(plugin, 1, Component.empty());
        this.e = e;
        this.back = back;
    }

    @Override
    protected void draw() {}

    @Override
    public void open(Player p) {
        StorageTarget st = e.storage;
        List<String> lines = new ArrayList<>();
        lines.add("<gray>Now: <white>" + Describe.esc(st.describe()));

        List<Dialogs.Button> b = new ArrayList<>();
        b.add(Dialogs.button("<aqua>Keep in backpack", "<gray>Nothing is delivered; 36 slots.", pl -> {
            run(pl, "storage " + ref(pl, e) + " backpack");
            back.open(pl);
        }));
        if (plugin.settings().chestsEnabled) {
            b.add(Dialogs.button("<aqua>The chest you're looking at", "<gray>Look at a chest or barrel (within 6 blocks) first.", pl -> {
                run(pl, "storage " + ref(pl, e) + " chest");
                back.open(pl);
            }));
            b.add(Dialogs.button("<aqua>Click a chest", "<gray>Then click the chest or barrel " + Describe.esc(e.name) + " should deliver to.",
                    pl -> ChestPick.ask(pl, "the chest " + e.name + " should deliver to", block -> pick(pl, block))));
            b.add(Dialogs.button("<aqua>Pick a chest from above", "<gray>Leave your body, fly over and click the chest or barrel.",
                    pl -> OutOfBody.start(plugin, pl, e, OutOfBody.Goal.STORAGE)));
        }
        if (plugin.settings().vcEnabled && plugin.vchests().available()) {
            if (st.kind() == StorageTarget.Kind.VIRTUAL) {
                b.add(Dialogs.button("<aqua>Open /chest " + st.chestNumber(), null,
                        pl -> openThenReturn(pl, () -> plugin.vchests().open(pl, e.ownerPlayer(), st.chestNumber()))));
            }
            b.add(Dialogs.button("<aqua>Deliver to a /chest number", "<gray>Current: <white>" + (st.kind() == StorageTarget.Kind.VIRTUAL
                    ? "/chest " + st.chestNumber() : "none") + "\n<gray>See who uses which in Chests, on the previous menu.", pl ->
                    Prompt.ask(pl, "Which /chest number should " + e.name + " deliver to?", text -> {
                try {
                    int n = Integer.parseInt(text);
                    run(pl, "storage " + ref(pl, e) + " vc " + n);
                } catch (NumberFormatException ex) {
                    Msg.error(pl, "That's not a number.");
                }
                back.open(pl);
            })));
        }
        Dialogs.show(plugin, p, "<gold>Where " + e.name + " delivers", lines, b, 2, Dialogs.back(pl -> back.open(pl)));
    }

    /** The chest the player clicked after "Click a chest". */
    private void pick(Player p, Block b) {
        if (!plugin.settings().chestsEnabled) {
            Msg.error(p, "Placed chests are turned off in the config.");
            return;
        }
        if (plugin.manager().byId(e.id) == null) return;   // fired meanwhile
        if (!p.hasPermission("employees.admin")
                && !plugin.manager().mayUseChest(e.owner, b.getWorld().getName(), b.getX(), b.getY(), b.getZ())) {
            Msg.error(p, "Someone else's employees already use that chest.");
            return;
        }
        plugin.manager().setStorage(e, StorageTarget.chest(b));
        Msg.send(p, "<green>" + e.name + " will carry their work to that " + b.getType().name().toLowerCase(Locale.ROOT).replace('_', ' ') + ".");
        if (e.area != null && (!e.area.world().equals(b.getWorld().getName()) || !e.area.expand(12, 8).contains(b.getX(), b.getY(), b.getZ()))) {
            p.sendMessage(Msg.parse("<yellow>That's more than 12 blocks outside the work area; " + e.name + " may not be able to walk to it."));
        }
        open(p);
    }
}
