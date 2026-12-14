// SPDX-License-Identifier: GPL-3.0-or-later

package dev.chulo.cli;

import dev.chulo.core.util.ProgressEvent;
import dev.chulo.core.util.ProgressListener;

import java.util.HashMap;
import java.util.Map;

/** Progreso compacto para terminal: una línea por fase y saltos del 10 %. */
final class ConsoleProgress implements ProgressListener {
    private final Map<String, Integer> lastPercent = new HashMap<>();
    private final Map<String, String> lastMessage = new HashMap<>();

    @Override
    public void onProgress(ProgressEvent event) {
        if (event.total() <= 0) {
            String previous = lastMessage.put(event.phase(), event.message());
            if (!event.message().equals(previous)) {
                System.out.println("[" + event.phase() + "] " + event.message());
            }
            return;
        }
        int percent = event.percent();
        Integer previous = lastPercent.get(event.phase());
        if (previous == null || percent >= previous + 10 || event.completed() == event.total()) {
            lastPercent.put(event.phase(), percent);
            System.out.printf("[%s] %s (%d/%d, %d%%)%n", event.phase(), event.message(),
                    event.completed(), event.total(), percent);
        }
    }
}
