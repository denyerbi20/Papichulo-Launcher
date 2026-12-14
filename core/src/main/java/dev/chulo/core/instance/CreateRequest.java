// SPDX-License-Identifier: GPL-3.0-or-later

package dev.chulo.core.instance;

/** Datos para crear una instancia desde la CLI o la UI. */
public record CreateRequest(String name, String mcVersion, int memoryMinMiB, int memoryMaxMiB,
                            String javaPath, Instance.Resolution resolution, String account,
                            String loaderType) {
    public static CreateRequest vanilla(String name, String mcVersion, int maxMemoryMiB) {
        return new CreateRequest(name, mcVersion, 512, maxMemoryMiB, null, null, "Jugador", "vanilla");
    }
}
