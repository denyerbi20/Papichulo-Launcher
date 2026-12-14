// SPDX-License-Identifier: GPL-3.0-or-later

package dev.chulo.core.util;

import java.text.Normalizer;
import java.util.Locale;

/** Identificadores estables y seguros para nombres de carpeta. */
public final class Slugs {
    private Slugs() {
    }

    public static String slug(String text) {
        if (text == null) {
            return "instancia";
        }
        String normalized = Normalizer.normalize(text, Normalizer.Form.NFD)
                .replaceAll("\\p{M}+", "")
                .toLowerCase(Locale.ROOT)
                .replaceAll("[^a-z0-9]+", "-")
                .replaceAll("(^-+)|(-+$)", "");
        if (normalized.isBlank()) {
            normalized = "instancia";
        }
        if (normalized.length() > 40) {
            normalized = normalized.substring(0, 40).replaceAll("-+$", "");
        }
        return normalized;
    }

    public static String stableId(String name, String... seed) {
        StringBuilder joined = new StringBuilder(name == null ? "" : name);
        for (String part : seed) {
            joined.append('\0').append(part == null ? "" : part);
        }
        String suffix = AtomicFiles.sha256Hex(joined.toString()).substring(0, 8);
        return slug(name) + "-" + suffix;
    }

    public static boolean isSafeId(String id) {
        return id != null && id.matches("[a-z0-9][a-z0-9._-]{0,63}");
    }
}
