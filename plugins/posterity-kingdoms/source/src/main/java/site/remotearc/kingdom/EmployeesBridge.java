package site.remotearc.kingdom;

import org.bukkit.Bukkit;
import org.bukkit.plugin.Plugin;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.logging.Level;

/**
 * Calls Posterity NPCs' (ArcEmployees) public static hooks without depending on
 * it: neither plugin needs the other.
 *
 * Uses MethodHandles.findStatic, which looks up only the one method. Not
 * Class.getMethod: that resolves the types of every method on ArcEmployees'
 * main class, including economy(), which returns Vault's Economy, so without
 * Vault installed it threw NoClassDefFoundError and broke /kingdom info and the
 * kingdom settlers.
 */
public final class EmployeesBridge {

    private EmployeesBridge() {
    }

    /** True if Posterity NPCs is installed and running. */
    public static boolean present() {
        Plugin p = Bukkit.getPluginManager().getPlugin("ArcEmployees");
        return p != null && p.isEnabled();
    }

    /**
     * Calls ArcEmployees.{@code name}(args) and returns its result, or
     * {@code fallback} if the plugin isn't there or the call fails (logged).
     */
    public static Object call(String name, Object fallback, MethodType type, Object... args) {
        Plugin p = Bukkit.getPluginManager().getPlugin("ArcEmployees");
        if (p == null || !p.isEnabled()) return fallback;
        try {
            MethodHandle h = MethodHandles.publicLookup().findStatic(p.getClass(), name, type);
            return h.invokeWithArguments(args);
        } catch (Throwable t) {
            PosterityKingdoms k = PosterityKingdoms.instance();
            if (k != null) k.getLogger().log(Level.WARNING, "Couldn't reach Posterity NPCs (" + name + ")", t);
            return fallback;
        }
    }
}
