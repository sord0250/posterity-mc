package site.remotearc.employees.job;

import org.bukkit.Location;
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

    @Override
    public Task next(Worker w) {
        Location home = w.e.home;
        if (w.e.house != null && w.e.house.bukkitWorld() == w.world()) {
            var b = w.e.house.bed;
            home = new Location(w.world(), b.x() + 0.5, b.y(), b.z() + 0.5);
        }
        if (home != null && home.getWorld() == w.world() && home.distanceSquared(w.e.location) > HOME_RANGE * HOME_RANGE
                && w.world().isChunkLoaded(home.getBlockX() >> 4, home.getBlockZ() >> 4)) {
            Distractions.Hangout back = new Distractions.Hangout(home.toVector(), "home", 20 * 20);
            back.label = null;
            return back;
        }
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
