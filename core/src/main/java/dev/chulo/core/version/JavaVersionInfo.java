// SPDX-License-Identifier: GPL-3.0-or-later

package dev.chulo.core.version;

/** Runtime de Java recomendado por Mojang para una versión. */
public record JavaVersionInfo(String component, int majorVersion) {
    public JavaVersionInfo {
        majorVersion = majorVersion <= 0 ? 8 : majorVersion;
    }
}
