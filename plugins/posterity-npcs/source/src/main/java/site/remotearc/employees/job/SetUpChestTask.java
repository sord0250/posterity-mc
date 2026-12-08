package site.remotearc.employees.job;

import org.bukkit.Material;
import org.bukkit.Tag;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.entity.LivingEntity;
import org.bukkit.inventory.ItemStack;
import org.bukkit.util.BoundingBox;
import org.bukkit.util.Vector;
import site.remotearc.employees.storage.StorageTarget;
import site.remotearc.employees.util.BlockPos;
import site.remotearc.employees.util.Items;

import java.util.List;

/**
 * Its backpack is full and it has nowhere to deliver (no /chest, no chest set):
 * it sets down a chest of its own next to its home spot and delivers there from
 * then on, rather than stand about full. The chest is one it carries, or made
 * as a player would from 8 planks (or 2 logs): a lumberjack makes its own from
 * the wood it has cut.
 */
final class SetUpChestTask extends WalkThenAct {

    private final BlockPos spot;
    private int timer;

    private SetUpChestTask(BlockPos spot) {
        super(new Vector(spot.centerX(), spot.y(), spot.centerZ()), 3.0, 2, 2.5);
        this.spot = spot;
    }

    /** A task to set one up, or null if it has nothing to make a chest from or nowhere to put it. */
    static Task create(Worker w) {
        if (!canMakeChest(w)) return null;
        BlockPos p = findSpot(w);
        return p == null ? null : new SetUpChestTask(p);
    }

    /** A chest item, or wood enough for one: planks count once each, logs four. */
    static boolean canMakeChest(Worker w) {
        if (Items.count(w.e.backpack, Material.CHEST) > 0) return true;
        int planks = 0;
        for (ItemStack s : w.e.backpack.getStorageContents()) {
            if (!Items.isPlain(s)) continue;
            if (Tag.PLANKS.isTagged(s.getType())) planks += s.getAmount();
            else if (Tag.LOGS_THAT_BURN.isTagged(s.getType())) planks += 4 * s.getAmount();
            if (planks >= 8) return true;
        }
        return false;
    }

    /** Uses up a chest item, or the wood for one. False if it no longer has it. */
    private static boolean takeChest(Worker w) {
        if (Items.take(w.e.backpack, Material.CHEST, 1) == 1) return true;
        if (!canMakeChest(w)) return false;
        int need = 8;
        for (boolean logs : new boolean[]{false, true}) {
            for (ItemStack s : w.e.backpack.getStorageContents()) {
                if (need <= 0) break;
                if (!Items.isPlain(s)) continue;
                Material m = s.getType();
                if (!logs && Tag.PLANKS.isTagged(m)) {
                    need -= Items.take(w.e.backpack, m, need);
                } else if (logs && Tag.LOGS_THAT_BURN.isTagged(m)) {
                    int took = Items.take(w.e.backpack, m, (need + 3) / 4);
                    int made = took * 4;
                    if (made > need) {   // planks left over from the last log go back in the backpack
                        Material planks = planksFor(m);
                        if (planks != null) w.stash(List.of(new ItemStack(planks, made - need)));
                    }
                    need -= made;
                }
            }
        }
        return need <= 0;
    }

    /** The planks a log saws into (oak log, stripped oak wood -> oak planks). */
    private static Material planksFor(Material log) {
        String n = log.name().replace("STRIPPED_", "");
        for (String end : new String[]{"_LOG", "_WOOD", "_STEM", "_HYPHAE"}) {
            if (n.endsWith(end)) {
                Material m = Material.matchMaterial(n.substring(0, n.length() - end.length()) + "_PLANKS");
                if (m != null) return m;
            }
        }
        return null;
    }

    /** Open floor a step or three from its home spot (or from where it is, with no home here). */
    private static BlockPos findSpot(Worker w) {
        World world = w.world();
        org.bukkit.Location c = w.e.home != null && w.e.home.getWorld() == world ? w.e.home : w.e.location;
        int cx = c.getBlockX(), cy = c.getBlockY(), cz = c.getBlockZ();
        if (!world.isChunkLoaded(cx >> 4, cz >> 4)) return null;
        for (int r = 1; r <= 4; r++) {
            for (int dx = -r; dx <= r; dx++) {
                for (int dz = -r; dz <= r; dz++) {
                    if (Math.max(Math.abs(dx), Math.abs(dz)) != r) continue;   // the ring at this distance
                    for (int dy : new int[]{0, 1, -1}) {
                        int x = cx + dx, y = cy + dy, z = cz + dz;
                        if (!world.isChunkLoaded(x >> 4, z >> 4)) continue;
                        if (fits(w, world, x, y, z)) return new BlockPos(x, y, z);
                    }
                }
            }
        }
        return null;
    }

    private static boolean fits(Worker w, World world, int x, int y, int z) {
        Block b = world.getBlockAt(x, y, z);
        if (!(b.getType().isAir() || (b.isReplaceable() && !b.isLiquid()))) return false;
        if (!b.getRelative(BlockFace.DOWN).getType().isSolid()) return false;
        Material above = b.getRelative(BlockFace.UP).getType();
        if (above.isOccluding()) return false;   // a chest under a solid block won't open
        // Never next to another chest: it would join a player's chest into a double one.
        for (BlockFace f : new BlockFace[]{BlockFace.NORTH, BlockFace.SOUTH, BlockFace.EAST, BlockFace.WEST}) {
            Material m = b.getRelative(f).getType();
            if (m == Material.CHEST || m == Material.TRAPPED_CHEST) return false;
        }
        BlockPos p = new BlockPos(x, y, z);
        if (!w.mayWork(p) || w.isUnreachable(p)) return false;
        if (!w.plugin().manager().mayUseChest(w.e.owner, world.getName(), x, y, z)) return false;
        return world.getNearbyEntities(BoundingBox.of(b), en -> en instanceof LivingEntity).isEmpty();
    }

    @Override
    protected Result act(Worker w) {
        if (++timer < w.clickTicks()) return Result.RUNNING;
        World world = w.world();
        if (!fits(w, world, spot.x(), spot.y(), spot.z())) return Result.FAILED;   // the spot changed meanwhile
        if (w.e.storage.kind() != StorageTarget.Kind.NONE) return Result.DONE;   // its owner set one meanwhile
        if (!takeChest(w)) return Result.DONE;
        Block b = spot.block(world);
        w.lookAt(spot);
        w.swing();
        w.plugin().blockLog().removing(w.e, b);
        b.setType(Material.CHEST, false);
        if (b.getBlockData() instanceof org.bukkit.block.data.Directional d) {
            // Facing the employee, as a player's chest faces whoever put it down.
            double ex = w.e.location.getX() - spot.centerX(), ez = w.e.location.getZ() - spot.centerZ();
            d.setFacing(Math.abs(ex) > Math.abs(ez) ? (ex > 0 ? BlockFace.EAST : BlockFace.WEST) : (ez > 0 ? BlockFace.SOUTH : BlockFace.NORTH));
            b.setBlockData(d, false);
        }
        w.plugin().blockLog().placed(w.e, b);
        w.placeEffect(b);
        // Not setStorage(): that interrupts the worker, and this is the task it's running.
        w.e.overflow.clear();
        w.e.storage = StorageTarget.chest(b);
        w.plugin().manager().refreshTickets();
        w.plugin().manager().markDirty();
        w.plugin().manager().notifyOwner(w.e, "<yellow>" + w.e.name + "'s backpack was full with nowhere to deliver, so they put down a chest by "
                + "their home at " + spot.x() + ", " + spot.y() + ", " + spot.z() + " and will deliver there.</yellow> <gray>Pick another "
                + "in their menu under Storage.", false);
        return Result.DONE;
    }

    @Override
    public Vector workTarget() {
        return null;   // a chest by its home, not work in its area
    }

    @Override
    public String status(Worker w) {
        return "Setting down a chest to store things in";
    }
}
