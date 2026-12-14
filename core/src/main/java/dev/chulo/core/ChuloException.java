// SPDX-License-Identifier: GPL-3.0-or-later

package dev.chulo.core;

/** Error de dominio del launcher. El mensaje es apto para mostrar al usuario. */
public class ChuloException extends RuntimeException {
    public ChuloException(String message) {
        super(message);
    }

    public ChuloException(String message, Throwable cause) {
        super(message, cause);
    }
}
