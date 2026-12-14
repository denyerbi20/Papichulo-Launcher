// SPDX-License-Identifier: GPL-3.0-or-later

package dev.chulo.core.version;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Biblioteca del manifiesto, con artefacto principal, clasificadores y reglas. */
public record Library(String name, List<Rule> rules, Map<String, String> natives,
                      List<String> extractExclude, DownloadInfo artifact,
                      Map<String, DownloadInfo> classifiers) {
    public Library {
        rules = rules == null ? List.of() : List.copyOf(rules);
        natives = natives == null ? Map.of() : Map.copyOf(natives);
        extractExclude = extractExclude == null ? List.of() : List.copyOf(extractExclude);
        classifiers = classifiers == null ? Map.of() : Map.copyOf(classifiers);
    }

    public static Library parse(JsonObject object) {
        String name = object.has("name") ? object.get("name").getAsString() : "";
        List<Rule> rules = Rule.parseAll(object.get("rules"));

        Map<String, String> natives = new LinkedHashMap<>();
        if (object.has("natives") && object.get("natives").isJsonObject()) {
            for (Map.Entry<String, JsonElement> entry : object.getAsJsonObject("natives").entrySet()) {
                if (!entry.getValue().isJsonNull()) {
                    natives.put(entry.getKey(), entry.getValue().getAsString());
                }
            }
        }

        List<String> extractExclude = new ArrayList<>();
        if (object.has("extract") && object.get("extract").isJsonObject()) {
            JsonObject extract = object.getAsJsonObject("extract");
            if (extract.has("exclude") && extract.get("exclude").isJsonArray()) {
                for (JsonElement entry : extract.getAsJsonArray("exclude")) {
                    extractExclude.add(entry.getAsString());
                }
            }
        }

        DownloadInfo artifact = null;
        Map<String, DownloadInfo> classifiers = new LinkedHashMap<>();
        if (object.has("downloads") && object.get("downloads").isJsonObject()) {
            JsonObject downloads = object.getAsJsonObject("downloads");
            if (downloads.has("artifact")) {
                artifact = DownloadInfo.parse(downloads.getAsJsonObject("artifact"));
            }
            if (downloads.has("classifiers") && downloads.get("classifiers").isJsonObject()) {
                for (Map.Entry<String, JsonElement> entry : downloads.getAsJsonObject("classifiers").entrySet()) {
                    DownloadInfo info = DownloadInfo.parse(entry.getValue().getAsJsonObject());
                    if (info != null) {
                        classifiers.put(entry.getKey(), info);
                    }
                }
            }
        }
        return new Library(name, rules, natives, extractExclude, artifact, classifiers);
    }

    public boolean allows(Environment environment) {
        return RuleEvaluator.allows(rules, environment);
    }

    public String groupId() {
        return coordinate(0);
    }

    public String artifactId() {
        return coordinate(1);
    }

    public String version() {
        return coordinate(2);
    }

    public String classifier() {
        return coordinate(3);
    }

    public String extension() {
        int at = name.indexOf('@');
        return at >= 0 && at + 1 < name.length() ? name.substring(at + 1) : "jar";
    }

    /**
     * Solo los nativos del formato antiguo (campo {@code natives}) se extraen.
     * Los JAR nativos clasificados de versiones modernas van al classpath.
     */
    public boolean nativeJar() {
        return !natives.isEmpty();
    }

    public DownloadInfo download(Environment environment) {
        if (!allows(environment)) {
            return null;
        }
        if (!natives.isEmpty()) {
            String nativeClassifier = natives.get(environment.os().mojangName());
            if (nativeClassifier == null || !NativeClassifier.matches(nativeClassifier, environment)) {
                return null;
            }
            return classifiers.get(nativeClassifier);
        }
        String classifier = classifier();
        if (classifier != null && !classifier.isBlank()
                && !NativeClassifier.matches(classifier, environment)) {
            return null;
        }
        if (classifier != null && classifier.startsWith("natives")) {
            DownloadInfo fromClassifiers = classifiers.get(classifier);
            return fromClassifiers != null ? fromClassifiers : artifact;
        }
        return artifact;
    }

    public String fallbackPath(DownloadInfo download) {
        if (download != null && download.path() != null) {
            return download.path();
        }
        StringBuilder path = new StringBuilder();
        path.append(groupId().replace('.', '/')).append('/')
                .append(artifactId()).append('/')
                .append(version()).append('/')
                .append(artifactId()).append('-').append(version());
        String classifier = classifier();
        if (classifier != null && !classifier.isBlank()) {
            path.append('-').append(classifier);
        }
        return path.append('.').append(extension()).toString();
    }

    private String coordinate(int index) {
        String raw = name;
        int at = raw.indexOf('@');
        if (at >= 0) {
            raw = raw.substring(0, at);
        }
        String[] parts = raw.split(":");
        return index < parts.length ? parts[index] : null;
    }
}
