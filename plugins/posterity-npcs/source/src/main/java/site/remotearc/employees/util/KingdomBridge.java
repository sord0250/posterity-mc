package site.remotearc.employees.util;

import org.bukkit.Bukkit;
import org.bukkit.plugin.Plugin;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.UUID;

/**
 * Which kingdom (PosterityKingdoms) a player owns or rules, if it's installed:
 * tags a newly hired employee with its kingdom automatically. Reached by
 * reflection, so neither plugin needs the other.
 */
public final class KingdomBridge {

    private MethodHandle kingdomOf;
    private MethodHandle kingdomOwnerOf;
    private MethodHandle kingdomCores;
    private boolean looked;
    /** Every kingdom's Core, cached for a minute: looked up on every block a worker touches (see the 150-block rule). */
    private java.util.List<Core> cores = java.util.List.of();
    private long coresAt;

    /** A kingdom's name, its owner and where its Core is. */
    public record Core(String kingdom, UUID owner, String world, int x, int y, int z) {
        public double distanceSquared(String w, double px, double pz) {
            if (!world.equals(w)) return Double.MAX_VALUE;
            double dx = px - x, dz = pz - z;
            return dx * dx + dz * dz;
        }
    }

    private void look() {
        if (looked) return;
        looked = true;
        Plugin p = Bukkit.getPluginManager().getPlugin("PosterityKingdoms");
        if (p == null) return;
        try {
            kingdomOf = MethodHandles.publicLookup().findStatic(p.getClass(), "kingdomOf",
                    MethodType.methodType(String.class, UUID.class));
        } catch (ReflectiveOperationException | LinkageError ignored) {
            kingdomOf = null;
        }
        try {
            kingdomOwnerOf = MethodHandles.publicLookup().findStatic(p.getClass(), "kingdomOwnerOf",
                    MethodType.methodType(UUID.class, UUID.class));
        } catch (ReflectiveOperationException | LinkageError ignored) {
            kingdomOwnerOf = null;
        }
        try {
            kingdomCores = MethodHandles.publicLookup().findStatic(p.getClass(), "kingdomCores",
                    MethodType.methodType(java.util.List.class));
        } catch (ReflectiveOperationException | LinkageError ignored) {
            kingdomCores = null;
        }
    }

    /** Every kingdom's Core (empty without PosterityKingdoms), refreshed at most once a minute. */
    @SuppressWarnings("unchecked")
    public java.util.List<Core> cores() {
        long now = System.currentTimeMillis();
        if (now - coresAt < 60_000) return cores;
        coresAt = now;
        look();
        if (kingdomCores == null) return cores = java.util.List.of();
        java.util.List<Core> out = new java.util.ArrayList<>();
        try {
            // "name;ownerUuid;world;x;y;z" each: plain strings, so no class is shared between the plugins.
            for (Object o : (java.util.List<Object>) kingdomCores.invoke()) {
                String[] a = String.valueOf(o).split(";");
                if (a.length < 6) continue;
                out.add(new Core(a[0], UUID.fromString(a[1]), a[2], Integer.parseInt(a[3]), Integer.parseInt(a[4]), Integer.parseInt(a[5])));
            }
        } catch (Throwable t) {
            return cores = java.util.List.of();
        }
        return cores = java.util.List.copyOf(out);
    }

    /** The Core of the kingdom with this name, or null. */
    public Core core(String kingdom) {
        if (kingdom == null) return null;
        for (Core c : cores()) if (c.kingdom().equalsIgnoreCase(kingdom)) return c;
        return null;
    }

    /**
     * The name of a kingdom other than {@code own} whose Core is within
     * {@code radius} blocks (sideways) of this spot, or null: NPCBA workers
     * never work near someone else's Core.
     */
    public String foreignCoreNear(String own, String world, double x, double z, int radius) {
        double r2 = (double) radius * radius;
        for (Core c : cores()) {
            if (own != null && c.kingdom().equalsIgnoreCase(own)) continue;
            if (c.distanceSquared(world, x, z) <= r2) return c.kingdom();
        }
        return null;
    }

    /** Whether PosterityKingdoms is installed and answers. */
    public boolean available() {
        look();
        return kingdomOf != null;
    }

    /** The kingdom this player owns or rules, or null (not in one, or the plugin isn't installed). */
    public String kingdomOf(UUID player) {
        look();
        if (kingdomOf == null) return null;
        try {
            return (String) kingdomOf.invokeExact(player);
        } catch (Throwable t) {
            return null;
        }
    }

    /**
     * The UUID of whoever owns this player's kingdom (themselves, if they're
     * the owner; the owner, if they're only a ruler), or null (not in one, or
     * the plugin isn't installed). A stable identity to key things by, unlike
     * a kingdom's name: it survives the kingdom being renamed.
     */
    public UUID kingdomOwnerOf(UUID player) {
        look();
        if (kingdomOwnerOf == null) return null;
        try {
            return (UUID) kingdomOwnerOf.invokeExact(player);
        } catch (Throwable t) {
            return null;
        }
    }

    /** Look PosterityKingdoms up again (after a reload). */
    public void reset() {
        looked = false;
        kingdomOf = null;
        kingdomOwnerOf = null;
        kingdomCores = null;
        coresAt = 0;
    }
}
