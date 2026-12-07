package site.remotearc.kingdom;

import org.bukkit.configuration.file.FileConfiguration;

/** A typed snapshot of config.yml. */
public final class Settings {

    public final String currency;
    public final int flagEmeralds;
    /** Closest one kingdom's Core may be placed to another's, in blocks (across, ignoring height); 0 = no limit. */
    public final int minCoreDistance;

    Settings(FileConfiguration c) {
        currency = c.getString("currency-symbol", "$");
        flagEmeralds = c.getInt("flag-emeralds", 3);
        minCoreDistance = Math.max(0, c.getInt("min-distance-between-kingdoms", 300));
    }
}
