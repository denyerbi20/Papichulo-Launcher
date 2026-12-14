// SPDX-License-Identifier: GPL-3.0-or-later

package dev.chulo.core.version;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.util.ArrayList;
import java.util.List;

/** {@code version_manifest_v2.json}. */
public record VersionManifest(Latest latest, List<VersionSummary> versions) {
    public VersionManifest {
        versions = versions == null ? List.of() : List.copyOf(versions);
    }

    public static VersionManifest parse(String json) {
        JsonObject root = com.google.gson.JsonParser.parseString(json).getAsJsonObject();
        Latest latest = null;
        if (root.has("latest") && root.get("latest").isJsonObject()) {
            JsonObject object = root.getAsJsonObject("latest");
            latest = new Latest(string(object, "release"), string(object, "snapshot"));
        }
        List<VersionSummary> versions = new ArrayList<>();
        if (root.has("versions") && root.get("versions").isJsonArray()) {
            for (JsonElement entry : root.getAsJsonArray("versions")) {
                if (entry.isJsonObject()) {
                    versions.add(VersionSummary.parse(entry.getAsJsonObject()));
                }
            }
        }
        return new VersionManifest(latest, versions);
    }

    private static String string(JsonObject object, String key) {
        return object.has(key) && !object.get(key).isJsonNull() ? object.get(key).getAsString() : null;
    }

    public record Latest(String release, String snapshot) {
    }
}
