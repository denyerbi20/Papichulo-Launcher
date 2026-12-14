// SPDX-License-Identifier: GPL-3.0-or-later

package dev.chulo.core.install;

import dev.chulo.core.version.DownloadInfo;
import dev.chulo.core.version.Library;

/** Una biblioteca ya resuelta para la plataforma actual. */
public record ResolvedLibrary(Library library, DownloadInfo download, boolean nativeJar, String classifier) {
    public String relativePath() {
        String path = download.path();
        return path != null && !path.isBlank() ? path : library.fallbackPath(download);
    }
}
