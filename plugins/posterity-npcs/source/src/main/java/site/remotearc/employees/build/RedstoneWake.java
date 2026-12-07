package site.remotearc.employees.build;

import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.TileState;
import org.bukkit.block.data.AnaloguePowerable;
import org.bukkit.block.data.BlockData;
import org.bukkit.block.data.Powerable;
import org.bukkit.block.data.type.Comparator;
import org.bukkit.block.data.type.Dispenser;
import org.bukkit.block.data.type.Hopper;
import org.bukkit.block.data.type.Observer;
import org.bukkit.block.data.type.Piston;
import org.bukkit.block.data.type.RedstoneWire;
import org.bukkit.block.data.type.Repeater;
import site.remotearc.employees.util.BlockPos;

import java.util.EnumSet;
import java.util.LinkedHashSet;
import java.util.Set;

/**
 * Wakes a finished build's redstone. A builder places blocks without block
 * updates (so nothing pops off or flows while half built), which leaves
 * circuits as the schematic froze them: a torch lit that should be off, a
 * clock that never got its first pulse. Real redstone only reacts to a
 * change next to it, so each redstone part, and each block touching one, is
 * set again with updates on, the way a player placing it would: wire works
 * out its power, torches and repeaters check their input, observers see the
 * change, and clocks start.
 *
 * Blocks with contents (chests, hoppers, dispensers, comparators...) are not
 * set again, which would empty them; the updates from their neighbours reach
 * them anyway.
 */
public final class RedstoneWake {

    private RedstoneWake() {}

    private static final Set<Material> PARTS = EnumSet.of(Material.REDSTONE_WIRE, Material.REDSTONE_TORCH, Material.REDSTONE_WALL_TORCH,
            Material.REDSTONE_BLOCK, Material.REDSTONE_LAMP, Material.REPEATER, Material.COMPARATOR, Material.OBSERVER,
            Material.PISTON, Material.STICKY_PISTON, Material.PISTON_HEAD, Material.DISPENSER, Material.DROPPER, Material.HOPPER,
            Material.TARGET, Material.TNT, Material.NOTE_BLOCK, Material.DAYLIGHT_DETECTOR, Material.LEVER, Material.TRIPWIRE_HOOK,
            Material.POWERED_RAIL, Material.DETECTOR_RAIL, Material.ACTIVATOR_RAIL, Material.CRAFTER);

    private static final BlockFace[] SIDES = {BlockFace.DOWN, BlockFace.UP, BlockFace.NORTH, BlockFace.SOUTH, BlockFace.WEST, BlockFace.EAST};

    /** Whether a block takes part in redstone. */
    static boolean redstone(BlockData d) {
        return PARTS.contains(d.getMaterial()) || d instanceof RedstoneWire || d instanceof Repeater || d instanceof Comparator
                || d instanceof Observer || d instanceof Piston || d instanceof Dispenser || d instanceof Hopper
                || d instanceof Powerable || d instanceof AnaloguePowerable;
    }

    /** Whether the plan has any redstone at all (most houses don't: then nothing is done). */
    public static boolean hasRedstone(BuildOrder o) {
        if (o.plan == null) return false;
        for (int i = 0; i < o.plan.palette.size(); i++) if (redstone(o.data(i)) && !(o.data(i).getMaterial().isAir())) return true;
        return false;
    }

    /**
     * Sets every redstone part of the build, and each block of the build
     * touching one, again with block updates. Returns how many blocks were
     * set again.
     */
    public static int wake(BuildOrder o, World world) {
        if (o.plan == null || world == null || !hasRedstone(o)) return 0;
        boolean[] parts = new boolean[o.plan.palette.size()];
        for (int i = 0; i < parts.length; i++) parts[i] = redstone(o.data(i));
        Set<Long> todo = new LinkedHashSet<>();
        for (int ly = 0; ly < o.plan.sy; ly++) {
            for (int lz = 0; lz < o.plan.sz; lz++) {
                for (int lx = 0; lx < o.plan.sx; lx++) {
                    int idx = o.cell(lx, ly, lz);
                    if (idx < 0 || !parts[idx]) continue;
                    BlockPos p = o.toWorld(lx, ly, lz);
                    todo.add(p.key());
                    for (BlockFace f : SIDES) todo.add(new BlockPos(p.x() + f.getModX(), p.y() + f.getModY(), p.z() + f.getModZ()).key());
                }
            }
        }
        BlockData marker = Material.STRUCTURE_VOID.createBlockData();
        int n = 0;
        // Bottom up, so what's underneath is settled before what stands on it.
        java.util.List<BlockPos> list = new java.util.ArrayList<>();
        for (long k : todo) list.add(BlockPos.unpack(k));
        list.sort(java.util.Comparator.comparingInt(BlockPos::y));
        for (BlockPos p : list) {
            if (!world.isChunkLoaded(p.x() >> 4, p.z() >> 4)) continue;
            int[] l = o.toLocal(p.x(), p.y(), p.z());
            if (l == null) continue;   // outside the build: not ours to touch
            int idx = o.cell(l[0], l[1], l[2]);
            if (idx < 0) continue;
            Block b = p.block(world);
            BlockData now = b.getBlockData();
            Material m = now.getMaterial();
            // Only what the build put there, and nothing that would fall, flow or lose its contents.
            if (m.isAir() || m != o.data(idx).getMaterial() || b.isLiquid() || m.hasGravity()) continue;
            if (b.getState(false) instanceof TileState) continue;
            b.setBlockData(marker, false);
            b.setBlockData(now, true);
            n++;
        }
        return n;
    }
}
