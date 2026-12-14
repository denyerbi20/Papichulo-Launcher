// SPDX-License-Identifier: GPL-3.0-or-later

package dev.chulo.core.version;

import com.google.gson.JsonObject;

import java.net.URI;

/** Artefacto descargable descrito por el manifiesto de Mojang. */
public record DownloadInfo(String path, String sha1, long size, String url) {
    public static DownloadInfo parse(JsonObject object) {
        if (object == null || object.isJsonNull()) {
            return null;
        }
        String path = string(object, "path");
        String sha1 = string(object, "sha1");
        long size = object.has("size") && !object.get("size").isJsonNull() ? object.get("size").getAsLong() : 0L;
        String url = string(object, "url");
        return new DownloadInfo(path, sha1, size, url);
    }

    public boolean hasUrl() {
        return url != null && !url.isBlank();
    }

    public URI uri() {
        return URI.create(url);
    }

    private static String string(JsonObject object, String key) {
        return object.has(key) && !object.get(key).isJsonNull() ? object.get(key).getAsString() : null;
    }
}
