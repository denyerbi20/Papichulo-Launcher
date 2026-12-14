// SPDX-License-Identifier: GPL-3.0-or-later

package dev.chulo.core.version;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.util.ArrayList;
import java.util.List;

/** Detalle de una versión ({@code <id>.json}). */
public record VersionDetails(String id, String type, String mainClass, String inheritsFrom,
                             DownloadInfo client, AssetIndexInfo assetIndex,
                             JavaVersionInfo javaVersion, List<Library> libraries,
                             JsonElement arguments, String minecraftArguments, LoggingClient logging) {
    public VersionDetails {
        libraries = libraries == null ? List.of() : List.copyOf(libraries);
    }

    public static VersionDetails parse(JsonObject root) {
        String id = string(root, "id");
        String type = string(root, "type");
        String mainClass = string(root, "mainClass");
        String inheritsFrom = string(root, "inheritsFrom");

        DownloadInfo client = null;
        if (root.has("downloads") && root.get("downloads").isJsonObject()) {
            JsonObject downloads = root.getAsJsonObject("downloads");
            if (downloads.has("client") && downloads.get("client").isJsonObject()) {
                client = DownloadInfo.parse(downloads.getAsJsonObject("client"));
            }
        }

        AssetIndexInfo assetIndex = root.has("assetIndex") && root.get("assetIndex").isJsonObject()
                ? AssetIndexInfo.parse(root.getAsJsonObject("assetIndex")) : null;

        JavaVersionInfo javaVersion = null;
        if (root.has("javaVersion") && root.get("javaVersion").isJsonObject()) {
            JsonObject object = root.getAsJsonObject("javaVersion");
            String component = string(object, "component");
            int major = object.has("majorVersion") && !object.get("majorVersion").isJsonNull()
                    ? object.get("majorVersion").getAsInt() : 8;
            javaVersion = new JavaVersionInfo(component, major);
        }

        List<Library> libraries = new ArrayList<>();
        if (root.has("libraries") && root.get("libraries").isJsonArray()) {
            for (JsonElement entry : root.getAsJsonArray("libraries")) {
                if (entry.isJsonObject()) {
                    libraries.add(Library.parse(entry.getAsJsonObject()));
                }
            }
        }

        JsonElement arguments = root.has("arguments") && root.get("arguments").isJsonObject()
                ? root.get("arguments") : null;
        String minecraftArguments = string(root, "minecraftArguments");

        LoggingClient logging = null;
        if (root.has("logging") && root.get("logging").isJsonObject()) {
            JsonObject loggingObject = root.getAsJsonObject("logging");
            if (loggingObject.has("client") && loggingObject.get("client").isJsonObject()) {
                JsonObject clientLogging = loggingObject.getAsJsonObject("client");
                String argument = string(clientLogging, "argument");
                DownloadInfo file = null;
                if (clientLogging.has("file") && clientLogging.get("file").isJsonObject()) {
                    file = DownloadInfo.parse(clientLogging.getAsJsonObject("file"));
                }
                logging = new LoggingClient(argument, file);
            }
        }

        return new VersionDetails(id, type, mainClass, inheritsFrom, client, assetIndex,
                javaVersion, libraries, arguments, minecraftArguments, logging);
    }

    public JavaVersionInfo javaVersionOrDefault() {
        return javaVersion == null ? new JavaVersionInfo(null, 8) : javaVersion;
    }

    private static String string(JsonObject object, String key) {
        return object.has(key) && !object.get(key).isJsonNull() ? object.get(key).getAsString() : null;
    }
}
