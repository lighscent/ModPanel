package mcassets;

import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import lib.minecraft.renderer.content.client.ClientAcquisition;
import lib.minecraft.renderer.content.client.ClientOptions;
import lib.minecraft.renderer.vanilla.DyeColor;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/** Reads the 26.x client jar's item definitions, blockstates and language file into a catalog. */
public final class Catalog {

    private static final Gson GSON = new Gson();

    private Catalog() {
    }

    public static Jobs.CatalogPayload build(Jobs.CatalogRequest request) throws Exception {
        ClientOptions options = ClientOptions.builder()
            .version(request.version())
            .cacheRoot(new java.io.File(request.cacheRoot()))
            .build();

        ClientAcquisition.acquire(options);
        Path jar = ClientAcquisition.downloadJarToCache(options);

        TreeSet<String> blockIds = new TreeSet<>();
        TreeSet<String> itemIds = new TreeSet<>();
        Map<String, String> itemModels = new HashMap<>();
        Map<String, String> blockModels = new HashMap<>();
        Map<String, String> lang;

        try (ZipFile zip = new ZipFile(jar.toFile())) {
            for (ZipEntry entry : Collections.list(zip.entries())) {
                String name = entry.getName();
                if (name.startsWith("assets/minecraft/blockstates/") && name.endsWith(".json")) {
                    blockIds.add("minecraft:" + name.substring(
                        "assets/minecraft/blockstates/".length(), name.length() - 5));
                } else if (name.startsWith("assets/minecraft/items/") && name.endsWith(".json")) {
                    itemIds.add("minecraft:" + name.substring(
                        "assets/minecraft/items/".length(), name.length() - 5));
                }
            }

            for (String id : itemIds) {
                ZipEntry entry = zip.getEntry("assets/minecraft/items/" + local(id) + ".json");
                if (entry == null) continue;
                JsonObject json = read(zip, entry);
                String model = itemModel(json);
                if (model != null) itemModels.put(id, model);
            }

            for (String id : blockIds) {
                ZipEntry entry = zip.getEntry("assets/minecraft/blockstates/" + local(id) + ".json");
                if (entry == null) continue;
                JsonObject json = read(zip, entry);
                String model = blockModel(json);
                if (model != null) blockModels.put(id, model);
            }

            ZipEntry langEntry = zip.getEntry("assets/minecraft/lang/en_us.json");
            lang = langEntry == null
                ? Map.of()
                : GSON.fromJson(new InputStreamReader(zip.getInputStream(langEntry), StandardCharsets.UTF_8),
                    JsonObject.class).asMap().entrySet().stream()
                    .collect(java.util.stream.Collectors.toMap(Map.Entry::getKey, e -> e.getValue().getAsString()));
        }

        Set<String> itemSet = new HashSet<>(itemIds);
        List<Jobs.CatalogEntry> blocks = new ArrayList<>();
        for (String id : blockIds) {
            boolean hasItem = itemSet.contains(id);
            String model = hasItem ? itemModels.get(id) : null;
            if (model == null) model = blockModels.get(id);
            blocks.add(new Jobs.CatalogEntry(id, name(lang, id, true), model, hasItem));
        }

        List<Jobs.CatalogEntry> items = new ArrayList<>();
        for (String id : itemIds) {
            if (blockIds.contains(id)) continue;
            items.add(new Jobs.CatalogEntry(id, name(lang, id, false), itemModels.get(id), null));
        }

        return new Jobs.CatalogPayload(
            request.version(),
            jar.toString(),
            blocks,
            items,
            effects(lang),
            dyes()
        );
    }

    private static String local(String id) {
        int colon = id.indexOf(':');
        return colon < 0 ? id : id.substring(colon + 1);
    }

    private static String name(Map<String, String> lang, String id, boolean block) {
        String local = local(id);
        String itemKey = "item.minecraft." + local;
        String blockKey = "block.minecraft." + local;
        String value = block ? lang.get(blockKey) : lang.get(itemKey);
        if (value == null) value = block ? lang.get(itemKey) : lang.get(blockKey);
        return value != null ? value : prettify(local);
    }

    private static String prettify(String local) {
        StringBuilder out = new StringBuilder();
        for (String part : local.split("_")) {
            if (part.isEmpty()) continue;
            if (!out.isEmpty()) out.append(' ');
            out.append(Character.toUpperCase(part.charAt(0))).append(part.substring(1));
        }
        return out.isEmpty() ? local : out.toString();
    }

    private static JsonObject read(ZipFile zip, ZipEntry entry) {
        try (InputStream in = zip.getInputStream(entry)) {
            return JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
        } catch (Exception ex) {
            return new JsonObject();
        }
    }

    private static String itemModel(JsonObject json) {
        JsonElement model = json.get("model");
        if (model == null) return null;
        if (model.isJsonPrimitive()) return model.getAsString();
        if (!model.isJsonObject()) return null;

        JsonObject obj = model.getAsJsonObject();
        String type = obj.has("type") ? obj.get("type").getAsString() : "";
        if (type.equals("minecraft:model") && obj.has("model") && obj.get("model").isJsonPrimitive()) {
            return obj.get("model").getAsString();
        }
        if (type.equals("minecraft:special") && obj.has("base") && obj.get("base").isJsonPrimitive()) {
            return obj.get("base").getAsString();
        }
        return null;
    }

    private static String blockModel(JsonObject json) {
        if (json.has("variants") && json.get("variants").isJsonObject()) {
            for (Map.Entry<String, JsonElement> variant : json.getAsJsonObject("variants").entrySet()) {
                String model = modelOf(variant.getValue());
                if (model != null) return model;
            }
        }
        if (json.has("multipart") && json.get("multipart").isJsonArray()) {
            for (JsonElement part : json.getAsJsonArray("multipart")) {
                if (!part.isJsonObject()) continue;
                String model = modelOf(part.getAsJsonObject().get("apply"));
                if (model != null) return model;
            }
        }
        return null;
    }

    private static String modelOf(JsonElement element) {
        if (element == null) return null;
        if (element.isJsonArray() && element.getAsJsonArray().size() > 0) {
            return modelOf(element.getAsJsonArray().get(0));
        }
        if (!element.isJsonObject()) return null;
        JsonElement model = element.getAsJsonObject().get("model");
        return model != null && model.isJsonPrimitive() ? model.getAsString() : null;
    }

    private static List<Jobs.Effect> effects(Map<String, String> lang) {
        List<Jobs.Effect> effects = new ArrayList<>();
        try (InputStream in = Catalog.class.getResourceAsStream("/lib/minecraft/renderer/potion_colors.json")) {
            if (in == null) return effects;
            JsonObject root = JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
            JsonObject table = root.getAsJsonObject("effects");
            if (table == null) return effects;
            for (String id : new TreeSet<>(table.keySet())) {
                String key = "effect.minecraft." + local(id);
                effects.add(new Jobs.Effect(id, lang.getOrDefault(key, prettify(local(id)))));
            }
        } catch (Exception ignored) {
            return effects;
        }
        return effects;
    }

    private static List<Jobs.Dye> dyes() {
        List<Jobs.Dye> dyes = new ArrayList<>();
        for (DyeColor.Vanilla dye : DyeColor.Vanilla.values()) {
            String name = dye.name();
            dyes.add(new Jobs.Dye(
                "minecraft:" + name.toLowerCase(Locale.ROOT),
                prettify(name.toLowerCase(Locale.ROOT)),
                dye.argb()
            ));
        }
        return dyes;
    }
}
