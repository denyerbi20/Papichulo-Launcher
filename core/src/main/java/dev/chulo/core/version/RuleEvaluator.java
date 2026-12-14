// SPDX-License-Identifier: GPL-3.0-or-later

package dev.chulo.core.version;

import java.util.List;

/** Semántica de reglas de Mojang: sin reglas se permite; la última que aplica decide. */
public final class RuleEvaluator {
    private RuleEvaluator() {
    }

    public static boolean allows(List<Rule> rules, Environment environment) {
        boolean allowed = rules == null || rules.isEmpty();
        if (rules != null) {
            for (Rule rule : rules) {
                if (rule.applies(environment)) {
                    allowed = rule.allows(environment);
                }
            }
        }
        return allowed;
    }
}
