package site.remotearc.employees.build;

import com.destroystokyo.paper.profile.PlayerProfile;
import com.destroystokyo.paper.profile.ProfileProperty;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.gson.GsonComponentSerializer;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.DyeColor;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Registry;
import org.bukkit.block.Banner;
import org.bukkit.block.Block;
import org.bukkit.block.BlockState;
import org.bukkit.block.Container;
import org.bukkit.block.Sign;
import org.bukkit.block.Skull;
import org.bukkit.block.banner.Pattern;
import org.bukkit.block.banner.PatternType;
import org.bukkit.block.sign.Side;
import org.bukkit.block.sign.SignSide;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * What a blueprint keeps in a block besides its state: a container's items,
 * a sign's text, a banner's patterns, a head's skin. Read from the schematic's
 * block entities. Text, patterns and skins cost nothing and go on as the block
 * is placed; a container's items are taken from the builder's supply like any
 * other material, by type and count (plain items: a named or enchanted item in
 * the schematic is filled with the ordinary kind).
 *
 * Spawners, command blocks and the like aren't built at all, and other block
 * entities (lecterns, jukeboxes, pots...) are left as placed.
 */
public final class BlockExtra {

    /** One container slot: which item and how many. */
    public record Slot(int slot, Material item, int count) {}

    /** One side of a sign. */
    public record SignText(Component[] lines, DyeColor color, boolean glowing) {}

    public final List<Slot> items;
    public final SignText front, back;
    public final boolean waxed;
    public final List<Pattern> patterns;
    public final PlayerProfile profile;

    private BlockExtra(List<Slot> items, SignText front, SignText back, boolean waxed, List<Pattern> patterns, PlayerProfile profile) {
        this.items = items == null ? List.of() : List.copyOf(items);
        this.front = front;
        this.back = back;
        this.waxed = waxed;
        this.patterns = patterns == null ? List.of() : List.copyOf(patterns);
        this.profile = profile;
    }

    /** Anything that goes on for free as the block is placed. */
    public boolean decorates() {
        return front != null || back != null || !patterns.isEmpty() || profile != null;
    }

    /** Items per type, for the materials list and fetching. */
    public Map<Material, Integer> itemTotals() {
        Map<Material, Integer> out = new EnumMap<>(Material.class);
        for (Slot s : items) out.merge(s.item(), s.count(), Integer::sum);
        return out;
    }

    // ── putting it on a placed block ──────────────────────────────────────

    /** Sign text, banner patterns, head skin: put on the block just placed. False if it isn't that kind of block. */
    public boolean decorate(Block b) {
        if (!decorates()) return false;
        BlockState st = b.getState();
        try {
            if (st instanceof Sign sign && (front != null || back != null)) {
                if (front != null) write(sign.getSide(Side.FRONT), front);
                if (back != null) write(sign.getSide(Side.BACK), back);
                sign.setWaxed(waxed);
            } else if (st instanceof Banner banner && !patterns.isEmpty()) {
                banner.setPatterns(patterns);
            } else if (st instanceof Skull skull && profile != null) {
                skull.setPlayerProfile(profile);
            } else {
                return false;
            }
            st.update(true, false);
            return true;
        } catch (RuntimeException ex) {
            return false;   // something this server's version won't take: the block stays plain
        }
    }

    private static void write(SignSide side, SignText t) {
        for (int i = 0; i < 4 && i < t.lines().length; i++) if (t.lines()[i] != null) side.line(i, t.lines()[i]);
        if (t.color() != null) side.setColor(t.color());
        side.setGlowingText(t.glowing());
    }

    /**
     * Fills an empty container from the given takers (backpack first, then
     * bought stock): each slot gets what it can of its item. Returns what
     * couldn't be found, per item.
     */
    public Map<Material, Integer> fill(Block b, java.util.function.BiFunction<Material, Integer, Integer> take) {
        Map<Material, Integer> shortBy = new EnumMap<>(Material.class);
        if (!(b.getState() instanceof Container c)) return shortBy;
        Inventory inv = c.getSnapshotInventory();
        for (Slot s : items) {
            if (s.slot() < 0 || s.slot() >= inv.getSize()) continue;
            int n = Math.min(s.count(), s.item().getMaxStackSize());
            int got = take.apply(s.item(), n);
            if (got > 0) inv.setItem(s.slot(), new ItemStack(s.item(), got));
            if (got < s.count()) shortBy.merge(s.item(), s.count() - got, Integer::sum);
        }
        c.update(true, false);
        return shortBy;
    }

    // ── reading it from a schematic ───────────────────────────────────────

    /**
     * From a block entity as the file has it (vanilla NBT of the version the
     * file was saved with; in Sponge v3 files, the part under "Data"). Null if
     * there's nothing it keeps.
     */
    static BlockExtra fromNbt(Map<String, Object> nbt, int dataVersion) {
        if (nbt == null) return null;
        String id = Nbt.string(nbt, "id");
        if (id == null) id = Nbt.string(nbt, "Id");
        if (id != null) {
            String n = id.toLowerCase(Locale.ROOT);
            // Never copied: they'd hand out mobs or run commands.
            if (n.contains("spawner") || n.contains("command_block") || n.contains("structure_block") || n.contains("jigsaw")) return null;
        }
        List<Slot> items = items(Nbt.list(nbt, "Items"), dataVersion);
        SignText front = null, back = null;
        boolean waxed = false;
        if (nbt.get("front_text") instanceof Map<?, ?> f) {
            front = side(cast(f), dataVersion);
            if (nbt.get("back_text") instanceof Map<?, ?> bk) back = side(cast(bk), dataVersion);
            waxed = Nbt.integer(nbt, "is_waxed", 0) != 0;
        } else if (nbt.containsKey("Text1")) {
            Component[] lines = new Component[4];
            for (int i = 0; i < 4; i++) lines[i] = text(nbt.get("Text" + (i + 1)), dataVersion);
            front = new SignText(lines, color(nbt.get("Color")), Nbt.integer(nbt, "GlowingText", 0) != 0);
        }
        List<Pattern> patterns = patterns(nbt.containsKey("patterns") ? Nbt.list(nbt, "patterns") : Nbt.list(nbt, "Patterns"));
        PlayerProfile profile = profile(nbt.containsKey("profile") ? nbt.get("profile") : nbt.get("SkullOwner"));
        if (items.isEmpty() && front == null && patterns.isEmpty() && profile == null) return null;
        return new BlockExtra(items, front, back, waxed, patterns, profile);
    }

    /** From a block of a structure file, which Paper has already read (and brought up to date). */
    static BlockExtra fromState(BlockState st) {
        try {
            if (st instanceof Container c) {
                List<Slot> items = new ArrayList<>();
                ItemStack[] slots = c.getSnapshotInventory().getContents();
                for (int i = 0; i < slots.length; i++) {
                    ItemStack it = slots[i];
                    if (it != null && !it.getType().isAir()) items.add(new Slot(i, it.getType(), it.getAmount()));
                }
                return items.isEmpty() ? null : new BlockExtra(items, null, null, false, null, null);
            }
            if (st instanceof Sign sign) {
                SignText f = side(sign.getSide(Side.FRONT)), b = side(sign.getSide(Side.BACK));
                if (f == null && b == null) return null;
                return new BlockExtra(null, f, b, sign.isWaxed(), null, null);
            }
            if (st instanceof Banner banner) {
                return banner.getPatterns().isEmpty() ? null : new BlockExtra(null, null, null, false, banner.getPatterns(), null);
            }
            if (st instanceof Skull skull) {
                return skull.getPlayerProfile() == null ? null : new BlockExtra(null, null, null, false, null, skull.getPlayerProfile());
            }
        } catch (RuntimeException ignored) {
            // leave it plain
        }
        return null;
    }

    private static SignText side(SignSide s) {
        boolean any = false;
        Component[] lines = new Component[4];
        for (int i = 0; i < 4; i++) {
            lines[i] = s.line(i);
            if (!PlainTextComponentSerializer.plainText().serialize(lines[i]).isEmpty()) any = true;
        }
        if (!any && !s.isGlowingText() && (s.getColor() == null || s.getColor() == DyeColor.BLACK)) return null;
        return new SignText(lines, s.getColor(), s.isGlowingText());
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> cast(Map<?, ?> m) {
        return (Map<String, Object>) m;
    }

    // ── items ──

    /** Item names already looked up, with the data version they were read for. */
    private static final Map<String, Material> ITEM_CACHE = new java.util.concurrent.ConcurrentHashMap<>();

    private static List<Slot> items(List<Object> list, int dataVersion) {
        List<Slot> out = new ArrayList<>();
        for (Object o : list) {
            if (!(o instanceof Map<?, ?> raw)) continue;
            Map<String, Object> it = cast(raw);
            String id = Nbt.string(it, "id");
            if (id == null) continue;
            int count = it.containsKey("count") ? Nbt.integer(it, "count", 1) : Nbt.integer(it, "Count", 1);
            int slot = Nbt.integer(it, "Slot", -1);
            Material m = item(id, dataVersion);
            if (m == null || m.isAir() || count <= 0 || slot < 0) continue;
            out.add(new Slot(slot, m, count));
        }
        return out;
    }

    /** An item by its name in the file; names from older versions are brought up to date by Minecraft's own upgrader. */
    static Material item(String id, int dataVersion) {
        String key = dataVersion + "|" + id;
        Material known = ITEM_CACHE.get(key);
        if (known != null) return known == Material.AIR ? null : known;
        Material m = Material.matchMaterial(id);
        if (m != null && !m.isItem()) m = null;
        int now = Bukkit.getUnsafe().getDataVersion();
        if (m == null && dataVersion > 0 && dataVersion < now) {
            try {
                Map<String, Object> nbt = new LinkedHashMap<>();
                nbt.put("id", id);
                if (dataVersion >= 3837) nbt.put("count", 1);   // 1.20.5 and later
                else nbt.put("Count", (byte) 1);
                nbt.put("DataVersion", dataVersion);
                java.io.ByteArrayOutputStream bytes = new java.io.ByteArrayOutputStream();
                Nbt.write(bytes, "", nbt);
                ItemStack fixed = ItemStack.deserializeBytes(bytes.toByteArray());
                if (fixed != null && !fixed.getType().isAir()) m = fixed.getType();
            } catch (Exception | LinkageError ignored) {
                // not an item this server has
            }
        }
        ITEM_CACHE.put(key, m == null ? Material.AIR : m);
        return m;
    }

    // ── sign text ──

    private static SignText side(Map<String, Object> side, int dataVersion) {
        Component[] lines = new Component[4];
        List<Object> msgs = Nbt.list(side, "messages");
        for (int i = 0; i < 4 && i < msgs.size(); i++) lines[i] = text(msgs.get(i), dataVersion);
        return new SignText(lines, color(side.get("color")), Nbt.integer(side, "has_glowing_text", 0) != 0);
    }

    /**
     * A line of text: before 1.21.5 a JSON string; since then a plain string
     * for plain text, or a compound (or list) for styled text.
     */
    static Component text(Object v, int dataVersion) {
        if (v == null) return Component.empty();
        if (v instanceof String s) {
            boolean json = dataVersion > 0 ? dataVersion < 4325 : looksJson(s);
            if (json || looksJsonStrict(s)) {
                try {
                    return GsonComponentSerializer.gson().deserialize(s);
                } catch (RuntimeException ex) {
                    // not JSON after all
                }
            }
            return Component.text(s);
        }
        try {
            return GsonComponentSerializer.gson().deserializeFromTree(json(v));
        } catch (RuntimeException ex) {
            return Component.text(plain(v));
        }
    }

    private static boolean looksJson(String s) {
        String t = s.strip();
        return t.startsWith("{") || t.startsWith("[") || t.startsWith("\"");
    }

    /** Clearly a JSON component even in newer files ({"text":...}). */
    private static boolean looksJsonStrict(String s) {
        String t = s.strip();
        return t.startsWith("{\"") && t.endsWith("}");
    }

    private static final java.util.Set<String> FLAGS = java.util.Set.of("bold", "italic", "underlined", "strikethrough", "obfuscated");

    /** NBT text (1.21.5+) as the JSON tree the serializer reads. */
    private static JsonElement json(Object v) {
        if (v instanceof Map<?, ?> m) {
            JsonObject o = new JsonObject();
            for (Map.Entry<?, ?> e : m.entrySet()) {
                String k = String.valueOf(e.getKey());
                Object val = e.getValue();
                if (FLAGS.contains(k) && val instanceof Number n) o.addProperty(k, n.intValue() != 0);
                else o.add(k, json(val));
            }
            return o;
        }
        if (v instanceof List<?> l) {
            JsonArray a = new JsonArray();
            for (Object x : l) a.add(json(x));
            return a;
        }
        if (v instanceof Number n) return new JsonPrimitive(n);
        return new JsonPrimitive(String.valueOf(v));
    }

    private static String plain(Object v) {
        if (v instanceof String s) return s;
        StringBuilder sb = new StringBuilder();
        if (v instanceof Map<?, ?> m) {
            if (m.get("text") instanceof String t) sb.append(t);
            if (m.get("extra") instanceof List<?> l) for (Object x : l) sb.append(plain(x));
        } else if (v instanceof List<?> l) {
            for (Object x : l) sb.append(plain(x));
        }
        return sb.toString();
    }

    private static DyeColor color(Object v) {
        if (v instanceof String s) {
            try {
                return DyeColor.valueOf(s.toUpperCase(Locale.ROOT));
            } catch (IllegalArgumentException ex) {
                return null;
            }
        }
        if (v instanceof Number n && n.intValue() >= 0 && n.intValue() < DyeColor.values().length) return DyeColor.values()[n.intValue()];
        return null;
    }

    // ── banners ──

    /** Pattern codes from before 1.20.5. */
    private static final Map<String, String> OLD_PATTERNS = new HashMap<>();

    static {
        String[] pairs = {"b", "base", "bs", "stripe_bottom", "ts", "stripe_top", "ls", "stripe_left", "rs", "stripe_right",
                "cs", "stripe_center", "ms", "stripe_middle", "drs", "stripe_downright", "dls", "stripe_downleft",
                "ss", "small_stripes", "cr", "cross", "sc", "straight_cross", "ld", "diagonal_left", "rud", "diagonal_up_right",
                "lud", "diagonal_up_left", "rd", "diagonal_right", "vh", "half_vertical", "vhr", "half_vertical_right",
                "hh", "half_horizontal", "hhb", "half_horizontal_bottom", "bl", "square_bottom_left", "br", "square_bottom_right",
                "tl", "square_top_left", "tr", "square_top_right", "bt", "triangle_bottom", "tt", "triangle_top",
                "bts", "triangles_bottom", "tts", "triangles_top", "mc", "circle", "mr", "rhombus", "bo", "border",
                "cbo", "curly_border", "bri", "bricks", "gra", "gradient", "gru", "gradient_up", "cre", "creeper",
                "sku", "skull", "flo", "flower", "moj", "mojang", "glb", "globe", "pig", "piglin", "flw", "flow", "gus", "guster"};
        for (int i = 0; i + 1 < pairs.length; i += 2) OLD_PATTERNS.put(pairs[i], pairs[i + 1]);
    }

    private static List<Pattern> patterns(List<Object> list) {
        List<Pattern> out = new ArrayList<>();
        for (Object o : list) {
            if (!(o instanceof Map<?, ?> raw)) continue;
            Map<String, Object> p = cast(raw);
            Object pat = p.containsKey("pattern") ? p.get("pattern") : p.get("Pattern");
            DyeColor c = color(p.containsKey("color") ? p.get("color") : p.get("Color"));
            if (!(pat instanceof String s) || c == null) continue;
            String key = s.contains(":") || s.length() > 3 ? s : OLD_PATTERNS.getOrDefault(s, s);
            NamespacedKey k = NamespacedKey.fromString(key.toLowerCase(Locale.ROOT));
            PatternType type = k == null ? null : Registry.BANNER_PATTERN.get(k);
            if (type != null) out.add(new Pattern(c, type));
        }
        return out;
    }

    // ── heads ──

    private static PlayerProfile profile(Object v) {
        try {
            if (v instanceof String name && !name.isBlank()) return Bukkit.createProfile(null, name);
            if (!(v instanceof Map<?, ?> raw)) return null;
            Map<String, Object> p = cast(raw);
            String name = Nbt.string(p, "name");
            if (name == null) name = Nbt.string(p, "Name");
            UUID id = uuid(p.containsKey("id") ? p.get("id") : p.get("Id"));
            List<ProfileProperty> props = new ArrayList<>();
            if (p.get("properties") instanceof List<?> l) {
                // 1.20.5+: [{name, value, signature}]
                for (Object o : l) {
                    if (o instanceof Map<?, ?> m && m.get("name") instanceof String n && m.get("value") instanceof String val) {
                        props.add(new ProfileProperty(n, val, m.get("signature") instanceof String sig ? sig : null));
                    }
                }
            } else if (p.get("Properties") instanceof Map<?, ?> m && m.get("textures") instanceof List<?> l) {
                // older: {textures: [{Value, Signature}]}
                for (Object o : l) {
                    if (o instanceof Map<?, ?> t && t.get("Value") instanceof String val) {
                        props.add(new ProfileProperty("textures", val, t.get("Signature") instanceof String sig ? sig : null));
                    }
                }
            }
            if (name == null && id == null && props.isEmpty()) return null;
            // A skin without a known player still needs an id or a name to be a profile.
            PlayerProfile profile = Bukkit.createProfile(id == null && name == null ? UUID.nameUUIDFromBytes(props.toString().getBytes()) : id, name);
            for (ProfileProperty pp : props) profile.setProperty(pp);
            return profile;
        } catch (RuntimeException ex) {
            return null;
        }
    }

    private static UUID uuid(Object v) {
        if (v instanceof int[] a && a.length == 4) {
            return new UUID((long) a[0] << 32 | (a[1] & 0xFFFFFFFFL), (long) a[2] << 32 | (a[3] & 0xFFFFFFFFL));
        }
        if (v instanceof String s) {
            try {
                return UUID.fromString(s);
            } catch (IllegalArgumentException ex) {
                return null;
            }
        }
        return null;
    }
}
