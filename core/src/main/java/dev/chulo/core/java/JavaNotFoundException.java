// SPDX-License-Identifier: GPL-3.0-or-later

package dev.chulo.core.java;

import dev.chulo.core.ChuloException;

/** No hay un Java compatible y no se puede obtener uno. */
public final class JavaNotFoundException extends ChuloException {
    public JavaNotFoundException(String message) {
        super(message);
    }

    public JavaNotFoundException(String message, Throwable cause) {
        super(message, cause);
    }
}
