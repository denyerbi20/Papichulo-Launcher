// SPDX-License-Identifier: GPL-3.0-or-later

package dev.chulo.cli;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Parser mínimo de opciones: {@code --clave valor}, {@code --clave=valor} y banderas. */
final class Args {
    private final List<String> positionals = new ArrayList<>();
    private final Map<String, String> options = new LinkedHashMap<>();
    private final Set<String> flags = new LinkedHashSet<>();

    static Args parse(List<String> argv, Set<String> booleanFlags) {
        Args args = new Args();
        for (int i = 0; i < argv.size(); i++) {
            String token = argv.get(i);
            if (!token.startsWith("--")) {
                args.positionals.add(token);
                continue;
            }
            String name = token.substring(2);
            String value = null;
            int equals = name.indexOf('=');
            if (equals >= 0) {
                value = name.substring(equals + 1);
                name = name.substring(0, equals);
            }
            if (booleanFlags.contains(name)) {
                args.flags.add(name);
                continue;
            }
            if (value == null && i + 1 < argv.size() && !argv.get(i + 1).startsWith("--")) {
                value = argv.get(++i);
            }
            if (value == null) {
                args.flags.add(name);
            } else {
                args.options.put(name, value);
            }
        }
        return args;
    }

    List<String> positionals() {
        return positionals;
    }

    String option(String name) {
        return options.get(name);
    }

    String option(String name, String defaultValue) {
        return options.getOrDefault(name, defaultValue);
    }

    boolean flag(String name) {
        return flags.contains(name);
    }

    void validate(Set<String> allowedOptions, Set<String> allowedFlags) {
        for (String option : options.keySet()) {
            if (!allowedOptions.contains(option)) {
                throw new CliException("Opción desconocida: --" + option);
            }
        }
        for (String flag : flags) {
            if (!allowedFlags.contains(flag)) {
                throw new CliException("Opción desconocida: --" + flag);
            }
        }
    }
}
