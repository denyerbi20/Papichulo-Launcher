// SPDX-License-Identifier: GPL-3.0-or-later

package dev.chulo.core.version;

import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

class ArgumentEvaluatorTest {
    private static final Environment WITH_RESOLUTION =
            new Environment(OperatingSystem.LINUX, "x86_64", "6.6", Map.of("has_custom_resolution", true));
    private static final Environment WITHOUT_RESOLUTION =
            new Environment(OperatingSystem.LINUX, "x86_64", "6.6", Map.of("has_custom_resolution", false));

    @Test
    void substitutesVariablesAndFeatureGatedArguments() {
        var element = JsonParser.parseString("""
                [
                  "--username", "${auth_player_name}",
                  {
                    "rules": [{"action":"allow","features":{"has_custom_resolution":true}}],
                    "value": ["--width", "${resolution_width}"]
                  }
                ]
                """);
        Map<String, String> variables = Map.of("auth_player_name", "Steve", "resolution_width", "1280");
        assertEquals(List.of("--username", "Steve", "--width", "1280"),
                ArgumentEvaluator.evaluate(element, WITH_RESOLUTION, variables));
        assertEquals(List.of("--username", "Steve"),
                ArgumentEvaluator.evaluate(element, WITHOUT_RESOLUTION, variables));
    }

    @Test
    void unknownVariablesRemainVisible() {
        var element = JsonParser.parseString("[\"${desconocida}\"]");
        assertEquals(List.of("${desconocida}"),
                ArgumentEvaluator.evaluate(element, WITH_RESOLUTION, Map.of()));
    }

    @Test
    void legacyArgumentsAreSplitAndSubstituted() {
        List<String> args = ArgumentEvaluator.legacy(
                "--username ${auth_player_name} --gameDir ${game_directory}",
                Map.of("auth_player_name", "Alex", "game_directory", "/tmp/juego"));
        assertEquals(List.of("--username", "Alex", "--gameDir", "/tmp/juego"), args);
    }

    @Test
    void noUnresolvedVariablesInNormalFlow() {
        String text = ArgumentEvaluator.substitute("-Dfoo=${value}", Map.of("value", "bar"));
        assertFalse(text.contains("${"));
        assertEquals("-Dfoo=bar", text);
    }
}
