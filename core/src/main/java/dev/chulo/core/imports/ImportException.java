// SPDX-License-Identifier: GPL-3.0-or-later

package dev.chulo.core.imports;

import dev.chulo.core.ChuloException;

/** Fallo al leer o aplicar una importación. */
public final class ImportException extends ChuloException {
    public ImportException(String message) {
        super(message);
    }

    public ImportException(String message, Throwable cause) {
        super(message, cause);
    }
}
