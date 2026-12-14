// SPDX-License-Identifier: GPL-3.0-or-later

package dev.chulo.core.imports;

import java.nio.file.Path;
import java.util.List;

/** Resultado de leer los ficheros antiguos, sin modificar nada. */
public record ImportReport(Path workDir, Path profilesFile, Path modsFile,
                           List<ImportedProfile> profiles, List<String> warnings) {
    public ImportReport {
        profiles = profiles == null ? List.of() : List.copyOf(profiles);
        warnings = warnings == null ? List.of() : List.copyOf(warnings);
    }

    public int modCount() {
        return profiles.stream().mapToInt(profile -> profile.mods().size()).sum();
    }
}
