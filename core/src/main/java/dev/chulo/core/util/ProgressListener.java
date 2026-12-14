// SPDX-License-Identifier: GPL-3.0-or-later

package dev.chulo.core.util;

/** Receptor de progreso. Las implementaciones no deben bloquear. */
@FunctionalInterface
public interface ProgressListener {
    ProgressListener NOOP = event -> {
    };

    void onProgress(ProgressEvent event);

    default void message(String phase, String text) {
        onProgress(ProgressEvent.message(phase, text));
    }
}
