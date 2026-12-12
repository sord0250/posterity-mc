package site.remotearc.employees.npcba;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.kyori.adventure.resource.ResourcePackInfo;
import net.kyori.adventure.resource.ResourcePackRequest;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import site.remotearc.employees.ArcEmployees;
import site.remotearc.employees.util.Msg;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.UUID;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/**
 * The one-file resource pack that tints coins gold. It replaces the nether
 * star's item definition with a select on its custom model data: the string
 * "npcba_coin" gets the nether star model with a constant gold tint, and
 * everything else (a natural nether star) falls through to the plain model.
 * Served by the plugin's web server at /arc/npcba/pack.zip and offered on join
 * as optional: without it a coin is still a coin, just white.
 */
final class CoinPack {

    private static final UUID PACK_ID = UUID.nameUUIDFromBytes("npcba-coin-pack".getBytes(StandardCharsets.UTF_8));
    /** Gold, as a tint: multiplied into the white star. ARGB with full alpha. */
    private static final int GOLD = 0xFFFFC21A;
    /** The resource pack format of 26.3, if the server's own version.json can't be read. */
    private static final int FALLBACK_FORMAT = 97;

    private final ArcEmployees plugin;
    private final byte[] zip;
    private final String sha1;

    CoinPack(ArcEmployees plugin) {
        this.plugin = plugin;
        int format = packFormat();
        this.zip = build(format);
        this.sha1 = sha1(zip);
    }

    byte[] bytes() {
        return zip;
    }

    /** The format number of this server's resource packs, from the game's own version.json. */
    private static int packFormat() {
        try (InputStream in = Bukkit.getServer().getClass().getClassLoader().getResourceAsStream("version.json")) {
            if (in == null) return FALLBACK_FORMAT;
            JsonObject v = JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
            var pv = v.get("pack_version");
            if (pv == null) return FALLBACK_FORMAT;
            if (pv.isJsonPrimitive()) return pv.getAsInt();
            JsonObject o = pv.getAsJsonObject();
            if (o.has("resource_major")) return o.get("resource_major").getAsInt();
            if (o.has("resource")) return o.get("resource").getAsInt();
        } catch (IOException | RuntimeException ignored) {
            // fall through
        }
        return FALLBACK_FORMAT;
    }

    private static byte[] build(int format) {
        String mcmeta = "{\n  \"pack\": {\n    \"description\": \"NPCBA coins (gold nether stars)\",\n"
                + "    \"pack_format\": " + format + ",\n    \"min_format\": " + format + ",\n    \"max_format\": " + format + "\n  }\n}\n";
        String star = "{\n  \"model\": {\n    \"type\": \"minecraft:select\",\n    \"property\": \"minecraft:custom_model_data\",\n"
                + "    \"index\": 0,\n    \"cases\": [\n      {\n        \"when\": \"" + Coins.MODEL + "\",\n"
                + "        \"model\": {\n          \"type\": \"minecraft:model\",\n          \"model\": \"minecraft:item/nether_star\",\n"
                + "          \"tints\": [ { \"type\": \"minecraft:constant\", \"value\": " + GOLD + " } ]\n        }\n      }\n    ],\n"
                + "    \"fallback\": { \"type\": \"minecraft:model\", \"model\": \"minecraft:item/nether_star\" }\n  }\n}\n";
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (ZipOutputStream z = new ZipOutputStream(out)) {
            put(z, "pack.mcmeta", mcmeta);
            put(z, "assets/minecraft/items/nether_star.json", star);
        } catch (IOException ex) {
            throw new IllegalStateException(ex);
        }
        return out.toByteArray();
    }

    private static void put(ZipOutputStream z, String name, String text) throws IOException {
        ZipEntry e = new ZipEntry(name);
        e.setTime(0);   // the same bytes (and hash) every start, so clients keep their cached copy
        z.putNextEntry(e);
        z.write(text.getBytes(StandardCharsets.UTF_8));
        z.closeEntry();
    }

    private static String sha1(byte[] b) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-1").digest(b));
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException(ex);
        }
    }

    /** Offers the pack to a player who just joined (they can say no: coins work without it). */
    void offer(Player p) {
        if (plugin.web() == null || !plugin.web().running()) return;
        String url = plugin.web().publicUrl() + "arc/npcba/pack.zip";
        try {
            ResourcePackInfo info = ResourcePackInfo.resourcePackInfo(PACK_ID, URI.create(url), sha1);
            p.sendResourcePacks(ResourcePackRequest.resourcePackRequest()
                    .packs(info)
                    .required(false)
                    .replace(false)
                    .prompt(Msg.parse("<gold>NPCBA coins</gold> <gray>are gold nether stars. This tiny optional pack colours them;"
                            + " nothing else changes.")));
        } catch (RuntimeException ex) {
            plugin.getLogger().fine("Couldn't offer the coin pack to " + p.getName() + ": " + ex);
        }
    }
}
