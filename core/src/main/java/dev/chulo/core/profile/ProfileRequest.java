// SPDX-License-Identifier: GPL-3.0-or-later

package dev.chulo.core.profile;

/** Datos para crear un perfil desde la CLI o la UI. */
public record ProfileRequest(String name, String versionId, int memoryMinMiB, int memoryMaxMiB,
                            String javaPath, Profile.Resolution resolution, String account,
                            String loaderType) {
    public static ProfileRequest vanilla(String name, String versionId, int maxMemoryMiB) {
        return new ProfileRequest(name, versionId, 512, maxMemoryMiB, null, null, "Jugador", "vanilla");
    }
}
