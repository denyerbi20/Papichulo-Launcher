// SPDX-License-Identifier: GPL-3.0-or-later

package dev.chulo.core.util;

import java.net.URI;
import java.nio.file.Path;

/** Un fichero remoto que debe quedar descargado y verificado. */
public record DownloadTask(String phase, URI uri, Path target, String sha1, long size, String label) {
    public DownloadTask {
        phase = phase == null ? "descarga" : phase;
        label = label == null ? target.getFileName().toString() : label;
    }
}
