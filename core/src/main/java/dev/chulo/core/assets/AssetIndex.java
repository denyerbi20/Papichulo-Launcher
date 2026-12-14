// SPDX-License-Identifier: GPL-3.0-or-later

package dev.chulo.core.assets;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.util.LinkedHashMap;
import java.util.Map;

/** Índice de assets por hash. */
public record AssetIndex(String id, boolean virtual, boolean mapToResources, Map<String, AssetObject> objects) {
    public AssetIndex {
        objects = objects == null ? Map.of() : Map.copyOf(objects);
    }

    public static AssetIndex parse(String id, String json) {
        JsonObject root = JsonParser.parseString(json).getAsJsonObject();
        boolean virtual = root.has("virtual") && !root.get("virtual").isJsonNull() && root.get("virtual").getAsBoolean();
        boolean mapToResources = root.has("map_to_resources") && !root.get("map_to_resources").isJsonNull()
                && root.get("map_to_resources").getAsBoolean();
        Map<String, AssetObject> objects = new LinkedHashMap<>();
        if (root.has("objects") && root.get("objects").isJsonObject()) {
            for (Map.Entry<String, JsonElement> entry : root.getAsJsonObject("objects").entrySet()) {
                if (!entry.getValue().isJsonObject()) {
                    continue;
                }
                JsonObject object = entry.getValue().getAsJsonObject();
                String hash = object.has("hash") ? object.get("hash").getAsString() : null;
                long size = object.has("size") && !object.get("size").isJsonNull() ? object.get("size").getAsLong() : 0L;
                if (hash != null) {
                    objects.put(entry.getKey(), new AssetObject(hash, size));
                }
            }
        }
        return new AssetIndex(id, virtual, mapToResources, objects);
    }

    public record AssetObject(String hash, long size) {
    }
}
