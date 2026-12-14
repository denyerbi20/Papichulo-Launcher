// SPDX-License-Identifier: GPL-3.0-or-later

package dev.chulo.core.version;

import java.util.Locale;

/** Sistema operativo y arquitectura vistos por el manifiesto de Mojang. */
public enum OperatingSystem {
    LINUX("linux"),
    WINDOWS("windows"),
    MACOS("osx"),
    UNKNOWN("unknown");

    private final String mojangName;

    OperatingSystem(String mojangName) {
        this.mojangName = mojangName;
    }

    public static OperatingSystem current() {
        String name = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
        if (name.contains("win")) {
            return WINDOWS;
        }
        if (name.contains("mac") || name.contains("darwin")) {
            return MACOS;
        }
        if (name.contains("linux") || name.contains("unix")) {
            return LINUX;
        }
        return UNKNOWN;
    }

    public static String architecture() {
        String arch = System.getProperty("os.arch", "").toLowerCase(Locale.ROOT);
        return switch (arch) {
            case "x86_64", "amd64" -> "x86_64";
            case "aarch64", "arm64" -> "arm64";
            case "x86", "i386", "i486", "i586", "i686" -> "x86";
            case "arm" -> "arm32";
            default -> arch.isBlank() ? "unknown" : arch;
        };
    }

    public static String osVersion() {
        return System.getProperty("os.version", "");
    }

    public String mojangName() {
        return mojangName;
    }

    /** Clave de plataforma usada por el manifiesto de runtimes de Mojang. */
    public String runtimePlatform() {
        String arch = architecture();
        return switch (this) {
            case LINUX -> "x86".equals(arch) ? "linux-i386" : "linux";
            case WINDOWS -> "x86".equals(arch) ? "windows-x86"
                    : "arm64".equals(arch) ? "windows-arm64" : "windows-x64";
            case MACOS -> "arm64".equals(arch) ? "mac-os-arm64" : "mac-os";
            default -> "linux";
        };
    }

    public boolean isWindows() {
        return this == WINDOWS;
    }
}
