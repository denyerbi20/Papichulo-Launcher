// SPDX-License-Identifier: GPL-3.0-or-later

package dev.chulo.core.version;

import java.util.Map;

/** Entorno usado para evaluar reglas y argumentos del manifiesto. */
public record Environment(OperatingSystem os, String arch, String osVersion, Map<String, Boolean> features) {
    public Environment {
        os = os == null ? OperatingSystem.UNKNOWN : os;
        arch = arch == null ? "unknown" : arch;
        osVersion = osVersion == null ? "" : osVersion;
        features = features == null ? Map.of() : Map.copyOf(features);
    }

    public static Environment current(Map<String, Boolean> features) {
        return new Environment(OperatingSystem.current(), OperatingSystem.architecture(),
                OperatingSystem.osVersion(), features);
    }

    public static Environment current() {
        return current(Map.of());
    }
}
