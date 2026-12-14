// SPDX-License-Identifier: GPL-3.0-or-later

package dev.chulo.core.util;

/** El artefacto descargado no coincide con el hash esperado. */
public final class HashMismatchException extends DownloadException {
    private final String expected;
    private final String actual;

    public HashMismatchException(String message, String expected, String actual) {
        super(message, true, null);
        this.expected = expected;
        this.actual = actual;
    }

    public String expected() {
        return expected;
    }

    public String actual() {
        return actual;
    }
}
