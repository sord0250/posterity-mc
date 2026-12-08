package site.remotearc.employees.job;

import org.bukkit.Material;
import org.bukkit.Tag;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.data.BlockData;
import org.bukkit.block.data.type.Leaves;
import site.remotearc.employees.util.BlockPos;
import site.remotearc.employees.util.WorkArea;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Finds and measures trees for the lumberjack.
 *
 * A "tree" is a trunk of one natural log type standing on soil, connected to
 * at least a few NATURAL leaves. Player-placed leaves are always persistent,
 * so log builds (cabins, fences of logs) are never mistaken for trees, even
 * inside the work area.
 *
 * Mangroves stand on an arch of mangrove roots instead of soil: their trunk
 * counts as standing on those roots, the roots are cut with the tree, and a
 * propagule is planted on the mud (or dirt, or clay) under where the trunk
 * stood, in the water if that's where the tree grew.
 */
final class Trees {

    static final Map<Material, Material> SAPLING_FOR_LOG = new EnumMap<>(Map.of(
            Material.OAK_LOG, Material.OAK_SAPLING,
            Material.SPRUCE_LOG, Material.SPRUCE_SAPLING,
            Material.BIRCH_LOG, Material.BIRCH_SAPLING,
            Material.JUNGLE_LOG, Material.JUNGLE_SAPLING,
            Material.ACACIA_LOG, Material.ACACIA_SAPLING,
            Material.DARK_OAK_LOG, Material.DARK_OAK_SAPLING,
            Material.CHERRY_LOG, Material.CHERRY_SAPLING,
            Material.PALE_OAK_LOG, Material.PALE_OAK_SAPLING,
            Material.MANGROVE_LOG, Material.MANGROVE_PROPAGULE,
            Material.POPLAR_LOG, Material.POPLAR_SAPLING));   // new in 26.3: one log type, orange, red or yellow leaves

    /** Ground a propagule takes besides soil: mangroves grow out of mud and clay under water. */
    private static final Set<Material> MANGROVE_GROUND = java.util.EnumSet.of(Material.MUD, Material.MUDDY_MANGROVE_ROOTS, Material.CLAY);
    private static final int MAX_ROOTS = 400;
    /** How far below the trunk the roots (and the ground under them) may reach. */
    private static final int ROOT_DEPTH = 16;

    private static final int MAX_LOGS = 400;
    private static final int MAX_LEAVES = 2500;
    private static final int MAX_REACH_XZ = 10;
    private static final int MAX_HEIGHT = 40;
    private static final int MIN_NATURAL_LEAVES = 4;

    private static final int[][] FACES = {{1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}};

    /**
     * bases: the bottom of the trunk. roots: mangrove roots cut with it (empty
     * for other trees). plantAt: where the new sapling(s) go: the bases, or for
     * a mangrove the ground under its roots.
     */
    record Tree(Material log, Material sapling, List<BlockPos> bases, List<BlockPos> logs, List<BlockPos> roots,
                List<BlockPos> leaves, List<BlockPos> plantAt) {}

    private Trees() {}

    /**
     * Ground a sapling grows on. In 26.x #minecraft:dirt is only dirt, coarse
     * and rooted dirt; grass, podzol, moss and mud moved to other tags, all
     * gathered (with farmland) in #supports_vegetation.
     */
    static boolean isSoil(Material m) {
        return Tag.SUPPORTS_VEGETATION.isTagged(m);
    }

    static boolean isSapling(Material m) {
        return Tag.SAPLINGS.isTagged(m);
    }

    /** Whether this sapling grows on this block. */
    static boolean isGround(Material sapling, Material below) {
        return isSoil(below) || (sapling == Material.MANGROVE_PROPAGULE && MANGROVE_GROUND.contains(below));
    }

    /** What the bottom of a trunk stands on: soil, or for a mangrove its roots (or the mud they grow from). */
    static boolean isFooting(Material log, Material below) {
        return isSoil(below) || (log == Material.MANGROVE_LOG && (below == Material.MANGROVE_ROOTS || MANGROVE_GROUND.contains(below)));
    }

    /**
     * Looks at one column for a trunk base (logs on soil) or a sapling planting
     * spot. Called a column at a time so a huge area is spread over many ticks
     * instead of scanned all at once.
     */
    static void scanColumn(World w, WorkArea a, Map<BlockPos, Material> spots, int x, int z, List<BlockPos> basesOut) {
        if (!w.isChunkLoaded(x >> 4, z >> 4)) return;
        Material below = w.getType(x, a.minY() - 1, z);
        for (int y = a.minY(); y <= a.maxY(); y++) {
            Material m = w.getType(x, y, z);
            if (SAPLING_FOR_LOG.containsKey(m)) {
                if (isFooting(m, below)) basesOut.add(new BlockPos(x, y, z));
            } else if (isSapling(m) && isGround(m, below)) {
                spots.putIfAbsent(new BlockPos(x, y, z), m);
            }
            below = m;
        }
    }

    /** Forgets spots that can no longer hold a sapling; call once a full scan pass finishes. */
    static void pruneSpots(World w, WorkArea a, Map<BlockPos, Material> spots) {
        spots.entrySet().removeIf(e -> {
            BlockPos p = e.getKey();
            return !a.contains(p)
                    || (w.isChunkLoaded(p.x() >> 4, p.z() >> 4) && !isGround(e.getValue(), w.getType(p.x(), p.y() - 1, p.z())));
        });
    }

    /** Measures the tree whose trunk includes {@code start}, or returns null if it is not a tree. */
    static Tree measure(World w, BlockPos start) {
        Material log = w.getType(start.x(), start.y(), start.z());
        Material sapling = SAPLING_FOR_LOG.get(log);
        if (sapling == null) return null;

        List<BlockPos> logs = new ArrayList<>();
        Set<Long> seen = new HashSet<>();
        ArrayDeque<BlockPos> queue = new ArrayDeque<>();
        queue.add(start);
        seen.add(start.key());
        while (!queue.isEmpty()) {
            BlockPos p = queue.poll();
            logs.add(p);
            if (logs.size() > MAX_LOGS) return null;
            for (int dx = -1; dx <= 1; dx++) {
                for (int dy = -1; dy <= 1; dy++) {
                    for (int dz = -1; dz <= 1; dz++) {
                        if (dx == 0 && dy == 0 && dz == 0) continue;
                        BlockPos q = p.offset(dx, dy, dz);
                        if (Math.abs(q.x() - start.x()) > MAX_REACH_XZ || Math.abs(q.z() - start.z()) > MAX_REACH_XZ) continue;
                        if (q.y() < start.y() - 2 || q.y() > start.y() + MAX_HEIGHT) continue;
                        if (!seen.add(q.key())) continue;
                        if (!w.isChunkLoaded(q.x() >> 4, q.z() >> 4)) continue;
                        if (w.getType(q.x(), q.y(), q.z()) == log) queue.add(q);
                    }
                }
            }
        }

        int bottom = logs.stream().mapToInt(BlockPos::y).min().orElse(start.y());
        List<BlockPos> bases = new ArrayList<>();
        for (BlockPos p : logs) {
            if (p.y() == bottom && isFooting(log, w.getType(p.x(), p.y() - 1, p.z()))) bases.add(p);
        }
        if (bases.isEmpty()) return null;

        List<BlockPos> leaves = leavesOf(w, logs);
        if (leaves.size() < MIN_NATURAL_LEAVES) return null;

        BlockPos origin = bases.getFirst();
        List<BlockPos> roots = List.of();
        List<BlockPos> plantAt = bases;
        if (log == Material.MANGROVE_LOG) {
            roots = rootsOf(w, logs, origin);
            plantAt = new ArrayList<>();
            for (BlockPos b : bases) {
                BlockPos g = groundUnder(w, b);
                if (g != null && !plantAt.contains(g)) plantAt.add(g);
            }
        }
        logs.sort(Comparator.<BlockPos>comparingInt(BlockPos::y)
                .thenComparingInt(p -> Math.abs(p.x() - origin.x()) + Math.abs(p.z() - origin.z())));
        return new Tree(log, sapling, bases, logs, roots, leaves, plantAt);
    }

    /**
     * The mangrove roots joined to these logs (through other roots), top ones
     * first. Where the roots run into another mangrove's, each root goes with
     * the trunk it is nearer to, so felling one never leaves its neighbour
     * standing on nothing.
     */
    private static List<BlockPos> rootsOf(World w, List<BlockPos> logs, BlockPos origin) {
        Set<Long> own = new HashSet<>();
        for (BlockPos l : logs) own.add(l.key());
        List<BlockPos> roots = new ArrayList<>();
        List<BlockPos> otherTrunks = new ArrayList<>();
        Set<Long> seen = new HashSet<>(own);
        ArrayDeque<BlockPos> queue = new ArrayDeque<>(logs);
        while (!queue.isEmpty() && roots.size() < MAX_ROOTS) {
            BlockPos p = queue.poll();
            for (int dx = -1; dx <= 1; dx++) {
                for (int dy = -1; dy <= 1; dy++) {
                    for (int dz = -1; dz <= 1; dz++) {
                        BlockPos q = p.offset(dx, dy, dz);
                        if (Math.abs(q.x() - origin.x()) > MAX_REACH_XZ || Math.abs(q.z() - origin.z()) > MAX_REACH_XZ) continue;
                        if (q.y() < origin.y() - ROOT_DEPTH || q.y() > origin.y() + 1) continue;
                        if (!seen.add(q.key())) continue;
                        if (!w.isChunkLoaded(q.x() >> 4, q.z() >> 4)) continue;
                        Material m = w.getType(q.x(), q.y(), q.z());
                        if (m == Material.MANGROVE_ROOTS) {
                            roots.add(q);
                            queue.add(q);
                        } else if (m == Material.MANGROVE_LOG) {
                            otherTrunks.add(q);   // a log these roots reach that isn't this tree's
                        }
                    }
                }
            }
        }
        if (!otherTrunks.isEmpty()) {
            roots.removeIf(r -> {
                double mine = flatDistSq(r, origin);
                for (BlockPos t : otherTrunks) if (flatDistSq(r, t) < mine) return true;
                return false;
            });
        }
        roots.sort(Comparator.<BlockPos>comparingInt(BlockPos::y).reversed()
                .thenComparingInt(p -> Math.abs(p.x() - origin.x()) + Math.abs(p.z() - origin.z())));
        return roots;
    }

    private static double flatDistSq(BlockPos a, BlockPos b) {
        double dx = a.x() - b.x(), dz = a.z() - b.z();
        return dx * dx + dz * dz;
    }

    /**
     * Where a propagule goes to regrow a mangrove: straight down from the trunk,
     * through its roots and any water, onto the mud. Null if there's no ground.
     */
    private static BlockPos groundUnder(World w, BlockPos base) {
        for (int y = base.y() - 1; y >= base.y() - ROOT_DEPTH && y > w.getMinHeight(); y--) {
            Block b = w.getBlockAt(base.x(), y, base.z());
            Material m = b.getType();
            if (isGround(Material.MANGROVE_PROPAGULE, m)) return new BlockPos(base.x(), y + 1, base.z());
            if (m == Material.MANGROVE_ROOTS || m == Material.MOSS_CARPET || m == Material.WATER || b.isEmpty() || b.isReplaceable()) continue;
            return null;
        }
        return null;
    }

    /**
     * The natural leaves that belong to these logs: reached through leaves only,
     * where each leaf's own distance-to-nearest-log equals its distance from
     * this tree. A leaf whose distance is smaller is closer to some other tree's
     * logs, so it is left for that tree.
     */
    private static List<BlockPos> leavesOf(World w, List<BlockPos> logs) {
        List<BlockPos> out = new ArrayList<>();
        Map<Long, Integer> depth = new HashMap<>();
        ArrayDeque<BlockPos> queue = new ArrayDeque<>();
        for (BlockPos l : logs) {
            depth.put(l.key(), 0);
            queue.add(l);
        }
        while (!queue.isEmpty() && out.size() < MAX_LEAVES) {
            BlockPos p = queue.poll();
            int d = depth.get(p.key());
            if (d >= 6) continue;
            for (int[] f : FACES) {
                BlockPos q = p.offset(f[0], f[1], f[2]);
                if (depth.containsKey(q.key())) continue;
                if (!w.isChunkLoaded(q.x() >> 4, q.z() >> 4)) continue;
                BlockData data = w.getBlockData(q.x(), q.y(), q.z());
                if (data instanceof Leaves leaf && !leaf.isPersistent() && leaf.getDistance() == d + 1) {
                    depth.put(q.key(), d + 1);
                    out.add(q);
                    queue.add(q);
                }
            }
        }
        return out;
    }

    static boolean isNaturalLeaf(Block b) {
        return b.getBlockData() instanceof Leaves leaf && !leaf.isPersistent();
    }

    /** Whether a sapling can go here now: open space (no liquid) on soil. */
    static boolean canPlant(World w, BlockPos p) {
        return canPlant(w, p, null);
    }

    /**
     * Whether this sapling can go here now: open space on ground it grows on.
     * A propagule may also go into still water (it is waterlogged), as
     * mangroves grow in swamps.
     */
    static boolean canPlant(World w, BlockPos p, Material sapling) {
        if (!w.isChunkLoaded(p.x() >> 4, p.z() >> 4)) return false;
        Block b = p.block(w);
        if (inWater(b)) {
            if (sapling != Material.MANGROVE_PROPAGULE) return false;
        } else if (b.isLiquid() || !(b.getType().isAir() || (b.isReplaceable() && !isSapling(b.getType())))) {
            return false;
        }
        Material below = w.getType(p.x(), p.y() - 1, p.z());
        return sapling == null ? isSoil(below) : isGround(sapling, below);
    }

    /** A still water block (a source), which a propagule can be planted into. */
    static boolean inWater(Block b) {
        return b.getType() == Material.WATER && b.getBlockData() instanceof org.bukkit.block.data.Levelled l && l.getLevel() == 0;
    }
}
