// SPDX-License-Identifier: GPL-3.0-or-later

package dev.chulo.core.version;

import com.google.gson.JsonObject;

/** Índice de assets declarado por una versión. */
public record AssetIndexInfo(String id, String sha1, long size, long totalSize, String url) {
    public static AssetIndexInfo parse(JsonObject object) {
        if (object == null || object.isJsonNull()) {
            return null;
        }
        String id = string(object, "id");
        String sha1 = string(object, "sha1");
        long size = object.has("size") && !object.get("size").isJsonNull() ? object.get("size").getAsLong() : 0L;
        long totalSize = object.has("totalSize") && !object.get("totalSize").isJsonNull()
                ? object.get("totalSize").getAsLong() : 0L;
        String url = string(object, "url");
        return new AssetIndexInfo(id, sha1, size, totalSize, url);
    }

    private static String string(JsonObject object, String key) {
        return object.has(key) && !object.get(key).isJsonNull() ? object.get(key).getAsString() : null;
    }
}
