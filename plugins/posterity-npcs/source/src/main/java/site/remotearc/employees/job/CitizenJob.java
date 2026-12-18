package site.remotearc.employees.job;

import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.Material;

/**
 * A citizen's "job": living in the kingdom. By day it potters about near
 * home: its own pastime, a chat with whoever's about, a stroll, now and then
 * a hangout spot. The evening (hangouts) and night (its own bed) are the same
 * as everyone's and handled by {@link Worker}. It never breaks, places or
 * picks anything up.
 */
final class CitizenJob implements Job {

    /** Further than this from home, it heads back before doing anything else. */
    private static final double HOME_RANGE = 24;
    /** Further than this (or another world, or a walk back that failed), it goes straight there in a puff of smoke. */
    private static final double FAR = 160;

    /** The walk home it set off on last, to tell whether it got there. */
    private Distractions.Hangout walkingHome;
    private int failedWalks;

    @Override
    public Task next(Worker w) {
        Task away = Distractions.keepAway(w);   // someone building close by, or who asked for room: out of their way first
        if (away != null) return away;
        Location home = w.e.home;
        if (w.e.house != null && w.e.house.bukkitWorld() != null) {
            var b = w.e.house.bed;
            home = new Location(w.e.house.bukkitWorld(), b.x() + 0.5, b.y(), b.z() + 0.5);
        }
        if (home == null || home.getWorld() == null) return relax(w);
        boolean otherWorld = home.getWorld() != w.world();
        double d2 = otherWorld ? Double.MAX_VALUE : home.distanceSquared(w.e.location);
        if (walkingHome != null) {
            // Back from a walk home: still far away means it didn't make it.
            failedWalks = d2 > HOME_RANGE * HOME_RANGE ? failedWalks + 1 : 0;
            walkingHome = null;
        }
        if (d2 <= HOME_RANGE * HOME_RANGE) {
            failedWalks = 0;
            return relax(w);
        }
        if (otherWorld || d2 > FAR * FAR || failedWalks >= 2) {
            // Lost (deep in an old mine, another world, walled in): straight home, as workers do.
            w.world().spawnParticle(Particle.CLOUD, w.e.location.clone().add(0, 1, 0), 10, 0.3, 0.5, 0.3, 0.02);
            w.plugin().manager().teleport(w.e, home);
            failedWalks = 0;
            return null;
        }
        walkingHome = new Distractions.Hangout(home.toVector(), "home", 60 * 20);
        walkingHome.label = null;
        return walkingHome;
    }

    private static Task relax(Worker w) {
        Task t = Distractions.relax(w, w.random().nextInt(6) == 0);
        if (t instanceof Distractions.Distraction d) d.label = null;   // "Chatting with Fern", not "Relaxing: ..."
        return t;
    }

    @Override
    public String idleStatus(Worker w) {
        return "Taking it easy";
    }

    @Override
    public boolean isReserved(Material m) {
        return false;
    }

    @Override
    public boolean collects(Material m) {
        return false;
    }

    @Override
    public boolean canWorkWhenFull() {
        return true;
    }
}
