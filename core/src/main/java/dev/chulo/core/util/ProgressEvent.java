// SPDX-License-Identifier: GPL-3.0-or-later

package dev.chulo.core.util;

/** Evento de progreso de una fase de instalación o lanzamiento. */
public record ProgressEvent(String phase, String message, long completed, long total) {
    public ProgressEvent {
        phase = phase == null ? "" : phase;
        message = message == null ? "" : message;
    }

    public static ProgressEvent message(String phase, String message) {
        return new ProgressEvent(phase, message, 0, 0);
    }

    public int percent() {
        if (total <= 0) {
            return -1;
        }
        return (int) Math.min(100, Math.max(0, completed * 100 / total));
    }
}
