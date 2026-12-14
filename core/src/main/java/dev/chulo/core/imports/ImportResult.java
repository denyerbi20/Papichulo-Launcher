// SPDX-License-Identifier: GPL-3.0-or-later

package dev.chulo.core.imports;

import java.nio.file.Path;
import java.util.List;

/** Resultado de aplicar una importación. */
public record ImportResult(int created, int skipped, int modsCopied, Path backupDir,
                           List<String> warnings) {
    public ImportResult {
        warnings = warnings == null ? List.of() : List.copyOf(warnings);
    }
}
