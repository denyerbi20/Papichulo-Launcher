// SPDX-License-Identifier: GPL-3.0-or-later

package dev.chulo.core.version;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Evaluación de {@code arguments} modernos y {@code minecraftArguments} heredados. */
public final class ArgumentEvaluator {
    private static final Pattern VARIABLE = Pattern.compile("\\$\\{([^}]+)}");

    private ArgumentEvaluator() {
    }

    public static List<String> evaluate(JsonElement element, Environment environment, Map<String, String> variables) {
        List<String> result = new ArrayList<>();
        addValue(element, environment, variables, result);
        return result;
    }

    public static List<String> legacy(String arguments, Map<String, String> variables) {
        List<String> result = new ArrayList<>();
        if (arguments == null || arguments.isBlank()) {
            return result;
        }
        for (String token : arguments.trim().split("\\s+")) {
            result.add(substitute(token, variables));
        }
        return result;
    }

    public static String substitute(String text, Map<String, String> variables) {
        Matcher matcher = VARIABLE.matcher(text);
        StringBuilder result = new StringBuilder();
        while (matcher.find()) {
            String key = matcher.group(1);
            String value = variables.get(key);
            matcher.appendReplacement(result, Matcher.quoteReplacement(value == null ? matcher.group() : value));
        }
        matcher.appendTail(result);
        return result.toString();
    }

    private static void addValue(JsonElement element, Environment environment,
                                 Map<String, String> variables, List<String> result) {
        if (element == null || element.isJsonNull()) {
            return;
        }
        if (element.isJsonPrimitive()) {
            result.add(substitute(element.getAsString(), variables));
            return;
        }
        if (element.isJsonArray()) {
            JsonArray array = element.getAsJsonArray();
            for (JsonElement entry : array) {
                addValue(entry, environment, variables, result);
            }
            return;
        }
        if (!element.isJsonObject()) {
            return;
        }
        JsonObject object = element.getAsJsonObject();
        List<Rule> rules = Rule.parseAll(object.get("rules"));
        if (!RuleEvaluator.allows(rules, environment)) {
            return;
        }
        addValue(object.get("value"), environment, variables, result);
    }
}
