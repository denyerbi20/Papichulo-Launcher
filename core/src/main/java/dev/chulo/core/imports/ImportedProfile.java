// SPDX-License-Identifier: GPL-3.0-or-later

package dev.chulo.core.imports;

import dev.chulo.core.profile.Profile;

import java.util.List;

/** Imported legacy profile staged in memory, not written yet. */
public record ImportedProfile(String key, Profile profile, String sourceGameDir,
                              boolean externalGameDir, boolean alreadyExists,
                              List<ImportedMod> mods) {
    public ImportedProfile {
        mods = mods == null ? List.of() : List.copyOf(mods);
    }
}
