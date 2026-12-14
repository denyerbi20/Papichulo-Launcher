// SPDX-License-Identifier: GPL-3.0-or-later

package dev.chulo.core.instance;

import dev.chulo.core.ChuloException;

/** Error de instancia: datos inválidos, identificador inseguro o nombre ambiguo. */
public final class InstanceException extends ChuloException {
    public InstanceException(String message) {
        super(message);
    }

    public InstanceException(String message, Throwable cause) {
        super(message, cause);
    }
}
