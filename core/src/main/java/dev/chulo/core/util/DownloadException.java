// SPDX-License-Identifier: GPL-3.0-or-later

package dev.chulo.core.util;

import dev.chulo.core.ChuloException;

/** Fallo de red o de descarga. */
public class DownloadException extends ChuloException {
    private final boolean retryable;

    public DownloadException(String message) {
        this(message, true, null);
    }

    public DownloadException(String message, Throwable cause) {
        this(message, true, cause);
    }

    public DownloadException(String message, boolean retryable, Throwable cause) {
        super(message, cause);
        this.retryable = retryable;
    }

    public boolean retryable() {
        return retryable;
    }
}
