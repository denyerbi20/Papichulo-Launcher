// SPDX-License-Identifier: GPL-3.0-or-later

package dev.chulo.core.imports;

import dev.chulo.core.instance.Instance;

import java.util.List;

/** Perfil traducido a instancia, todavía sin escribir. */
public record ImportedProfile(String key, Instance instance, String sourceGameDir,
                              boolean externalGameDir, boolean alreadyExists,
                              List<ImportedMod> mods) {
    public ImportedProfile {
        mods = mods == null ? List.of() : List.copyOf(mods);
    }
}
