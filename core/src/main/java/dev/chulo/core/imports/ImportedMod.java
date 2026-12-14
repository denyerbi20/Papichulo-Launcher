// SPDX-License-Identifier: GPL-3.0-or-later

package dev.chulo.core.imports;

import java.nio.file.Path;

/** Mod detectado en la carpeta antigua. */
public record ImportedMod(String fileName, String parent, boolean enabled, Path source) {
}
