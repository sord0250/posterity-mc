package site.remotearc.kingdom;

import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.io.IOException;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import java.util.logging.Level;

/** Every kingdom, by id (its lowercase name). Saved in kingdoms.yml. */
public final class Kingdoms {

    private final PosterityKingdoms plugin;
    private final File file;
    private final File retiredFile;
    private final Map<String, Kingdom> byId = new LinkedHashMap<>();
    /**
     * Every id a kingdom has ever had, even disbanded ones: kept forever so a
     * reused name can never inherit a disbanded kingdom's old employees (an
     * employee is tagged with the kingdom's id it was hired under, and that
     * id is never handed to a different kingdom).
     */
    private final java.util.Set<String> everUsed = new java.util.HashSet<>();

    Kingdoms(PosterityKingdoms plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), "kingdoms.yml");
        this.retiredFile = new File(plugin.getDataFolder(), "retired-kingdoms.yml");
        load();
    }

    /** True once this name has ever belonged to a kingdom, disbanded or not. */
    public boolean everUsed(String name) {
        return name != null && everUsed.contains(Kingdom.key(name));
    }

    public Collection<Kingdom> all() {
        return byId.values();
    }

    /** By its current name; failing that, by its id (the name it was founded under, still reserved for it after a rename). */
    public Kingdom get(String name) {
        if (name == null) return null;
        String key = Kingdom.key(name);
        for (Kingdom k : byId.values()) if (Kingdom.key(k.name).equals(key)) return k;
        return byId.get(key);
    }

    /**
     * Whether {@code k} may take this name: free, never used by another
     * kingdom (disbanded or not), or one of its own (its founding name, or the
     * same name in different capitals).
     */
    public boolean nameFreeFor(Kingdom k, String name) {
        String key = Kingdom.key(name);
        if (key.equals(k.id) || key.equals(Kingdom.key(k.name))) return true;
        return get(name) == null && !everUsed(name);
    }

    /**
     * Renames a kingdom. Its id (and so everything keyed by it) stays; the new
     * name is reserved forever, like a founding name, and the old one stays
     * reserved too, so nobody else can take it and be mistaken for this kingdom.
     */
    void rename(Kingdom k, String name) {
        k.name = name;
        if (everUsed.add(Kingdom.key(name))) saveRetired();
        save();
    }

    /** Moves a kingdom's Core to a new block. */
    void moveCore(Kingdom k, org.bukkit.Location at) {
        k.world = at.getWorld().getName();
        k.coreX = at.getBlockX();
        k.coreY = at.getBlockY();
        k.coreZ = at.getBlockZ();
        save();
    }

    /** The kingdom this player owns or rules, or null. */
    public Kingdom of(UUID player) {
        for (Kingdom k : byId.values()) if (k.isRuler(player)) return k;
        return null;
    }

    void found(Kingdom k) {
        byId.put(k.id, k);
        if (everUsed.add(k.id)) saveRetired();
        save();
    }

    void disband(Kingdom k) {
        byId.remove(k.id);
        save();
    }

    /** An async write already in flight; a save() that lands while one is running just marks pendingResave instead of overlapping it. */
    private volatile boolean writing;
    private boolean pendingResave;

    /** Snapshots the kingdoms (cheap: no backpacks or entities here) on the caller's thread, then writes the file off it. */
    void save() {
        String yaml = snapshot();
        long seq = ++snapshots;
        if (writing) {
            pendingResave = true;
            return;
        }
        writing = true;
        org.bukkit.Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> writeToDisk(yaml, seq));
    }

    /**
     * Writes the file on the caller's thread. For shutdown: a disabled plugin
     * can't schedule tasks, so save() would fail there and lose the last changes.
     */
    void saveNow() {
        pendingResave = false;
        String yaml = snapshot();
        write(yaml, ++snapshots);
    }

    private String snapshot() {
        YamlConfiguration y = new YamlConfiguration();
        y.options().setHeader(java.util.List.of("Kingdoms: who founded one, where its Core is, and who else rules it.",
                "The plugin rewrites this file while it runs."));
        for (Kingdom k : byId.values()) k.save(y.createSection(k.id));
        return y.saveToString();
    }

    /** Snapshots taken (main thread), and the newest one written: an older one never overwrites a newer one. */
    private long snapshots;
    private long written;

    /** One writer at a time, so a shutdown save can't race an async write still in flight. */
    private synchronized void write(String yaml, long seq) {
        if (seq <= written) return;
        written = seq;
        try {
            plugin.getDataFolder().mkdirs();
            java.nio.file.Path tmp = file.toPath().resolveSibling("kingdoms.yml.tmp");
            java.nio.file.Files.writeString(tmp, yaml, java.nio.charset.StandardCharsets.UTF_8);
            java.nio.file.Files.move(tmp, file.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING, java.nio.file.StandardCopyOption.ATOMIC_MOVE);
        } catch (IOException ex) {
            plugin.getLogger().log(Level.SEVERE, "Could not save kingdoms.yml", ex);
        }
    }

    private void writeToDisk(String yaml, long seq) {
        try {
            write(yaml, seq);
        } finally {
            writing = false;
            if (pendingResave && plugin.isEnabled()) {
                pendingResave = false;
                org.bukkit.Bukkit.getScheduler().runTask(plugin, this::save);
            }
        }
    }

    private void load() {
        if (retiredFile.exists()) everUsed.addAll(YamlConfiguration.loadConfiguration(retiredFile).getStringList("ids"));
        if (!file.exists()) return;
        YamlConfiguration y = YamlConfiguration.loadConfiguration(file);
        for (String key : y.getKeys(false)) {
            ConfigurationSection s = y.getConfigurationSection(key);
            if (s == null) continue;
            try {
                Kingdom k = Kingdom.load(s);
                byId.put(k.id, k);
                everUsed.add(k.id);
            } catch (RuntimeException ex) {
                plugin.getLogger().warning("Couldn't load kingdom " + key + ": " + ex);
            }
        }
    }

    private void saveRetired() {
        YamlConfiguration y = new YamlConfiguration();
        y.set("ids", new java.util.ArrayList<>(everUsed));
        try {
            plugin.getDataFolder().mkdirs();
            y.save(retiredFile);
        } catch (IOException ex) {
            plugin.getLogger().log(Level.SEVERE, "Could not save retired-kingdoms.yml", ex);
        }
    }
}
