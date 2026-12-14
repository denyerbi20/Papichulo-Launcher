// SPDX-License-Identifier: GPL-3.0-or-later

package dev.chulo.core.version;

import java.util.Locale;

/**
 * Filtra variantes nativas por arquitectura. Los manifiestos de Mojang solo
 * distinguen el sistema operativo en sus reglas; el clasificador sí lleva la
 * arquitectura ({@code linux-x86_64}, {@code natives-windows-arm64}, ...).
 */
public final class NativeClassifier {
    private NativeClassifier() {
    }

    /** Devuelve true si el clasificador es compatible con el entorno actual. */
    public static boolean matches(String classifier, Environment environment) {
        String required = architecture(classifier);
        return required == null || required.equals(environment.arch());
    }

    /** Arquitectura declarada por el clasificador, o {@code null} si es genérico. */
    public static String architecture(String classifier) {
        if (classifier == null || classifier.isBlank()) {
            return null;
        }
        return archToken(classifier);
    }

    private static String archToken(String classifier) {
        for (String token : classifier.toLowerCase(Locale.ROOT).split("-")) {
            switch (token) {
                case "x86_64", "amd64", "x64" -> {
                    return "x86_64";
                }
                case "aarch_64", "aarch64", "arm64" -> {
                    return "arm64";
                }
                case "x86", "i386", "i486", "i586", "i686", "ia32" -> {
                    return "x86";
                }
                case "arm", "arm32", "armv7", "armhf" -> {
                    return "arm32";
                }
                default -> {
                    // Sin marca de arquitectura.
                }
            }
        }
        return null;
    }
}
