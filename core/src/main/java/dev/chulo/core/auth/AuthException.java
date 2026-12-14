// SPDX-License-Identifier: GPL-3.0-or-later

package dev.chulo.core.auth;

import dev.chulo.core.ChuloException;

/** Error de autenticación. */
public final class AuthException extends ChuloException {
    public AuthException(String message) {
        super(message);
    }

    public AuthException(String message, Throwable cause) {
        super(message, cause);
    }
}
