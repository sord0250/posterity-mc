package site.remotearc.kingdom;

import net.milkbowl.vault.economy.Economy;
import org.bukkit.command.PluginCommand;
import org.bukkit.plugin.RegisteredServiceProvider;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.UUID;

/**
 * PosterityKingdoms: claim a single spot as your kingdom's Core. That's it -
 * no territory, no land to buy or sell. A kingdom exists so NPCs (with
 * Posterity NPCs / ArcEmployees installed) can be told apart by whose
 * kingdom they belong to; a kingdom's first two NPCs arrive at its Core free
 * to hire.
 */
public final class PosterityKingdoms extends JavaPlugin {

    private static PosterityKingdoms instance;

    /** The running plugin, or null while it's disabled. */
    static PosterityKingdoms instance() {
        return instance;
    }

    private Economy economy;
    private Settings settings;
    private Kingdoms kingdoms;

    @Override
    public void onEnable() {
        instance = this;
        saveDefaultConfig();
        getConfig().options().copyDefaults(true);
        saveConfig();
        settings = new Settings(getConfig());
        Msg.setCurrency(settings.currency);

        try {
            RegisteredServiceProvider<Economy> rsp = getServer().getServicesManager().getRegistration(Economy.class);
            economy = rsp == null ? null : rsp.getProvider();
        } catch (NoClassDefFoundError noVault) {
            economy = null;
        }
        
        kingdoms = new Kingdoms(this);
        KingdomCommand cmd = new KingdomCommand(this);
        PluginCommand pc = getCommand("kingdom");
        if (pc != null) {
            pc.setExecutor(cmd);
            pc.setTabCompleter(cmd);
        }
        getServer().getPluginManager().registerEvents(new site.remotearc.kingdom.gui.Prompt(this), this);
        getServer().getPluginManager().registerEvents(new CoreListener(this), this);
        getLogger().info("Loaded " + kingdoms.all().size() + " kingdom(s).");
    }

    @Override
    public void onDisable() {
        if (kingdoms != null) kingdoms.saveNow();
        instance = null;
    }

    void reloadSettings() {
        reloadConfig();
        settings = new Settings(getConfig());
        Msg.setCurrency(settings.currency);
    }

    public Economy economy() { return economy; }

    /** True if Vault and an economy plugin are installed (safe to call without Vault: it never touches Vault's classes). */
    public boolean hasEconomy() { return economy != null; }
    public Settings settings() { return settings; }
    public Kingdoms kingdoms() { return kingdoms; }

    /**
     * For other plugins (Posterity NPCs / ArcEmployees asks this when an
     * employee is hired): the kingdom this player owns or rules, by name, or
     * null if they aren't in one. Reached by reflection, so neither plugin
     * needs the other.
     */
    public static String kingdomOf(UUID player) {
        PosterityKingdoms p = instance;
        if (p == null || !p.isEnabled()) return null;
        Kingdom k = p.kingdoms.of(player);
        return k == null ? null : k.name;
    }

    /**
     * For other plugins: the UUID of whoever owns this player's kingdom
     * (themselves, if they're the owner; the owner, if they're only a
     * ruler), or null. A stable identity to key things by, unlike a
     * kingdom's name, which can change if it's disbanded and refounded.
     */
    public static UUID kingdomOwnerOf(UUID player) {
        PosterityKingdoms p = instance;
        if (p == null || !p.isEnabled()) return null;
        Kingdom k = p.kingdoms.of(player);
        return k == null ? null : k.owner;
    }

    /**
     * For other plugins (Posterity NPCs keeps NPCBA workers away from other
     * kingdoms' Cores): every kingdom's Core, one string each,
     * "name;ownerUuid;world;x;y;z". Plain strings, so the caller needs none
     * of this plugin's classes.
     */
    public static java.util.List<String> kingdomCores() {
        PosterityKingdoms p = instance;
        if (p == null || !p.isEnabled()) return java.util.List.of();
        java.util.List<String> out = new java.util.ArrayList<>();
        for (Kingdom k : p.kingdoms.all()) {
            if (k.world == null) continue;
            out.add(k.name + ";" + k.owner + ";" + k.world + ";" + k.coreX + ";" + k.coreY + ";" + k.coreZ);
        }
        return out;
    }
}
