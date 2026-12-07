package site.remotearc.employees;

import org.bukkit.Bukkit;
import org.bukkit.Tag;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import site.remotearc.employees.util.BlockPos;

/**
 * An employee's home: its bed (the head half), with a roof over it. Without one
 * an employee is homeless: it works, but unhappily and slower
 * ({@code homes.homeless-work-speed}). A home is claimed by looking at a bed
 * under a roof ({@code /employees house}), or built from a house blueprint.
 */
public final class House {

    public final String world;
    public final BlockPos bed;
    /** Its door, for homes from before roofs replaced the door rule; null for newer ones (no longer needed). */
    public final BlockPos door;
    public final long since;

    public House(String world, BlockPos bed, BlockPos door, long since) {
        this.world = world;
        this.bed = bed;
        this.door = door;
        this.since = since;
    }

    public World bukkitWorld() {
        return Bukkit.getWorld(world);
    }

    /** False once the bed has been broken (checked only while its chunk is loaded); true if it can't be checked. */
    public boolean bedStanding() {
        World w = bukkitWorld();
        if (w == null || !w.isChunkLoaded(bed.x() >> 4, bed.z() >> 4)) return true;
        return Tag.BEDS.isTagged(bed.block(w).getType());
    }

    public String describe() {
        return "bed at " + bed.x() + " " + bed.y() + " " + bed.z() + (world.equals("world") ? "" : " (" + world + ")");
    }

    String save() {
        return world + "|" + bed + "|" + (door == null ? "" : door) + "|" + since;
    }

    static House load(String s) {
        if (s == null || s.isEmpty()) return null;
        try {
            String[] a = s.split("\\|");
            return new House(a[0], BlockPos.parse(a[1]), a[2].isEmpty() ? null : BlockPos.parse(a[2]), Long.parseLong(a[3]));
        } catch (RuntimeException ex) {
            return null;
        }
    }

    /** The head half of a bed (where a sleeper's head goes), or null if it isn't a bed. */
    public static Block bedHead(Block b) {
        if (b == null || !Tag.BEDS.isTagged(b.getType()) || !(b.getBlockData() instanceof org.bukkit.block.data.type.Bed bed)) return null;
        // A whole bed only: a lone head (no foot) isn't one.
        BlockFace f = bed.getFacing();
        if (bed.getPart() == org.bukkit.block.data.type.Bed.Part.HEAD) {
            return Tag.BEDS.isTagged(b.getRelative(f.getOppositeFace()).getType()) ? b : null;
        }
        Block head = b.getRelative(f);
        return Tag.BEDS.isTagged(head.getType()) ? head : null;
    }

    /**
     * Something solid over both halves of the bed, however high up: a roof (or
     * a ceiling, or a floor above). Leaves don't count, so a tree isn't a roof;
     * glass does.
     */
    public static boolean roofOver(Block bedHead) {
        if (!(bedHead.getBlockData() instanceof org.bukkit.block.data.type.Bed bed)) return false;
        Block foot = bedHead.getRelative(bed.getFacing().getOppositeFace());
        return covered(bedHead) && covered(foot);
    }

    private static boolean covered(Block b) {
        int top = b.getWorld().getHighestBlockYAt(b.getX(), b.getZ(), org.bukkit.HeightMap.MOTION_BLOCKING_NO_LEAVES);
        return top > b.getY();
    }
}
