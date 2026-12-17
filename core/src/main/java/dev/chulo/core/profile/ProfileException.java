// SPDX-License-Identifier: GPL-3.0-or-later

package dev.chulo.core.profile;

import dev.chulo.core.ChuloException;

/** Error de perfil: datos inválidos, identificador inseguro o nombre ambiguo. */
public final class ProfileException extends ChuloException {
    public ProfileException(String message) {
        super(message);
    }

    public ProfileException(String message, Throwable cause) {
        super(message, cause);
    }
}
