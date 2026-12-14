// SPDX-License-Identifier: GPL-3.0-or-later

package dev.chulo.core.version;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;

/** Una regla {@code allow}/{@code deny} del manifiesto. */
public record Rule(String action, OsRule os, Map<String, Boolean> features) {
    public Rule {
        action = action == null ? "allow" : action;
        features = features == null ? Map.of() : Map.copyOf(features);
    }

    public static List<Rule> parseAll(JsonElement element) {
        if (element == null || element.isJsonNull()) {
            return List.of();
        }
        List<Rule> rules = new ArrayList<>();
        if (element.isJsonArray()) {
            for (JsonElement entry : element.getAsJsonArray()) {
                if (entry.isJsonObject()) {
                    rules.add(parse(entry.getAsJsonObject()));
                }
            }
        } else if (element.isJsonObject()) {
            rules.add(parse(element.getAsJsonObject()));
        }
        return rules;
    }

    private static Rule parse(JsonObject object) {
        String action = object.has("action") && !object.get("action").isJsonNull()
                ? object.get("action").getAsString() : "allow";
        OsRule osRule = null;
        if (object.has("os") && object.get("os").isJsonObject()) {
            JsonObject os = object.getAsJsonObject("os");
            osRule = new OsRule(string(os, "name"), string(os, "arch"), string(os, "version"));
        }
        Map<String, Boolean> features = new LinkedHashMap<>();
        if (object.has("features") && object.get("features").isJsonObject()) {
            for (Map.Entry<String, JsonElement> entry : object.getAsJsonObject("features").entrySet()) {
                if (!entry.getValue().isJsonNull()) {
                    features.put(entry.getKey(), entry.getValue().getAsBoolean());
                }
            }
        }
        return new Rule(action, osRule, features);
    }

    public boolean applies(Environment environment) {
        if (os != null) {
            if (os.name() != null && !os.name().equalsIgnoreCase(environment.os().mojangName())) {
                return false;
            }
            if (os.arch() != null && !os.arch().equalsIgnoreCase(environment.arch())) {
                return false;
            }
            if (os.version() != null && !matchesVersion(os.version(), environment.osVersion())) {
                return false;
            }
        }
        for (Map.Entry<String, Boolean> feature : features.entrySet()) {
            Boolean actual = environment.features().get(feature.getKey());
            if (actual == null || !actual.equals(feature.getValue())) {
                return false;
            }
        }
        return true;
    }

    public boolean allows(Environment environment) {
        return "allow".equalsIgnoreCase(action);
    }

    private static boolean matchesVersion(String pattern, String version) {
        try {
            return Pattern.compile(pattern).matcher(version).find();
        } catch (PatternSyntaxException e) {
            return false;
        }
    }

    private static String string(JsonObject object, String key) {
        return object.has(key) && !object.get(key).isJsonNull() ? object.get(key).getAsString() : null;
    }

    public record OsRule(String name, String arch, String version) {
    }
}
