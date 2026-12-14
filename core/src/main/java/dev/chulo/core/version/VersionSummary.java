// SPDX-License-Identifier: GPL-3.0-or-later

package dev.chulo.core.version;

import com.google.gson.JsonObject;

/** Entrada de la lista de versiones. */
public record VersionSummary(String id, String type, String url, String sha1,
                             String releaseTime, int complianceLevel) {
    public static VersionSummary parse(JsonObject object) {
        String id = string(object, "id");
        String type = string(object, "type");
        String url = string(object, "url");
        String sha1 = string(object, "sha1");
        String releaseTime = string(object, "releaseTime");
        int complianceLevel = object.has("complianceLevel") && !object.get("complianceLevel").isJsonNull()
                ? object.get("complianceLevel").getAsInt() : 0;
        return new VersionSummary(id, type, url, sha1, releaseTime, complianceLevel);
    }

    private static String string(JsonObject object, String key) {
        return object.has(key) && !object.get(key).isJsonNull() ? object.get(key).getAsString() : null;
    }
}
