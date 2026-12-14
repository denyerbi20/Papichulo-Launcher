// SPDX-License-Identifier: GPL-3.0-or-later

package dev.chulo.core.version;

import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RuleTest {
    private static final Environment LINUX = new Environment(OperatingSystem.LINUX, "x86_64", "6.6", Map.of());

    @Test
    void emptyRulesAllow() {
        assertTrue(RuleEvaluator.allows(List.of(), LINUX));
    }

    @Test
    void allowRuleOnlyMatchesItsOs() {
        List<Rule> rules = Rule.parseAll(JsonParser.parseString(
                "[{\"action\":\"allow\",\"os\":{\"name\":\"linux\"}}]"));
        assertTrue(RuleEvaluator.allows(rules, LINUX));
        assertFalse(RuleEvaluator.allows(rules,
                new Environment(OperatingSystem.WINDOWS, "x86_64", "10.0", Map.of())));
    }

    @Test
    void lastMatchingRuleWins() {
        List<Rule> rules = Rule.parseAll(JsonParser.parseString("""
                [
                  {"action":"allow"},
                  {"action":"deny","os":{"name":"linux"}}
                ]
                """));
        assertFalse(RuleEvaluator.allows(rules, LINUX));
        assertTrue(RuleEvaluator.allows(rules,
                new Environment(OperatingSystem.MACOS, "arm64", "14.0", Map.of())));
    }

    @Test
    void featureRulesRequireExactValue() {
        List<Rule> rules = Rule.parseAll(JsonParser.parseString(
                "[{\"action\":\"allow\",\"features\":{\"has_custom_resolution\":true}}]"));
        assertTrue(RuleEvaluator.allows(rules,
                new Environment(OperatingSystem.LINUX, "x86_64", "6.6", Map.of("has_custom_resolution", true))));
        assertFalse(RuleEvaluator.allows(rules,
                new Environment(OperatingSystem.LINUX, "x86_64", "6.6", Map.of("has_custom_resolution", false))));
        assertFalse(RuleEvaluator.allows(rules, LINUX));
    }

    @Test
    void architectureRule() {
        List<Rule> rules = Rule.parseAll(JsonParser.parseString(
                "[{\"action\":\"allow\",\"os\":{\"name\":\"linux\",\"arch\":\"x86_64\"}}]"));
        assertTrue(RuleEvaluator.allows(rules, LINUX));
        assertFalse(RuleEvaluator.allows(rules,
                new Environment(OperatingSystem.LINUX, "arm64", "6.6", Map.of())));
    }
}
