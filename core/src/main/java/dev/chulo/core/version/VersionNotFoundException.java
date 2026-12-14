// SPDX-License-Identifier: GPL-3.0-or-later

package dev.chulo.core.version;

import dev.chulo.core.ChuloException;

/** La versión pedida no existe en el manifiesto ni en la caché local. */
public final class VersionNotFoundException extends ChuloException {
    public VersionNotFoundException(String message) {
        super(message);
    }

    public VersionNotFoundException(String message, Throwable cause) {
        super(message, cause);
    }
}
