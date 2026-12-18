package site.remotearc.employees.citizen;

import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.entity.Player;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The players citizens keep clear of, so they aren't underfoot: anyone who
 * asked for some room (the talk window's "Give me some room", for a few
 * minutes), and anyone building right now (placed or broke a block in the
 * last 45 seconds). Citizens step at least {@link #KEEP} blocks away from
 * them, don't wander up to them for a chat, and drop what they're doing if
 * it brings them within {@link #TOO_CLOSE}.
 */
public final class Space {

    /** How far citizens step away. */
    public static final double KEEP = 10;
    /** Closer than this and a citizen stops what it's doing and moves off. */
    public static final double TOO_CLOSE = 6;
    /** How long after a block placed or broken a player still counts as building. */
    private static final long BUILDING_MS = 45_000;

    /** Until when (millis) each player asked for room. */
    private static final Map<UUID, Long> ROOM = new ConcurrentHashMap<>();
    /** When (millis) each player last placed or broke a block. */
    private static final Map<UUID, Long> BUILT = new ConcurrentHashMap<>();

    private Space() {}

    static void giveRoom(UUID player, long millis) {
        ROOM.put(player, System.currentTimeMillis() + millis);
    }

    static void callBack(UUID player) {
        ROOM.remove(player);
    }

    /** Milliseconds of asked-for room left (0: none). */
    static long roomLeft(UUID player) {
        Long until = ROOM.get(player);
        long left = until == null ? 0 : until - System.currentTimeMillis();
        if (until != null && left <= 0) ROOM.remove(player);
        return Math.max(0, left);
    }

    static void built(UUID player) {
        BUILT.put(player, System.currentTimeMillis());
    }

    static void forget(UUID player) {
        BUILT.remove(player);
    }

    /** Whether citizens should keep clear of this player right now. */
    public static boolean wantsSpace(Player p) {
        if (p.getGameMode() == GameMode.SPECTATOR) return false;
        if (roomLeft(p.getUniqueId()) > 0) return true;
        Long at = BUILT.get(p.getUniqueId());
        return at != null && System.currentTimeMillis() - at < BUILDING_MS;
    }

    /** The nearest player within {@code range} of this spot that citizens should keep clear of, or null. */
    public static Player nearest(Location at, double range) {
        if (at == null || at.getWorld() == null || (ROOM.isEmpty() && BUILT.isEmpty())) return null;
        Player best = null;
        double bestD = range * range;
        for (Player p : at.getWorld().getPlayers()) {
            double d = p.getLocation().distanceSquared(at);
            if (d < bestD && wantsSpace(p)) {
                bestD = d;
                best = p;
            }
        }
        return best;
    }
}
