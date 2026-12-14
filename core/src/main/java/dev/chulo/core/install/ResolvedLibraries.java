// SPDX-License-Identifier: GPL-3.0-or-later

package dev.chulo.core.install;

import java.util.List;

/** Bibliotecas separadas en classpath y nativos. */
public record ResolvedLibraries(List<ResolvedLibrary> classpath, List<ResolvedLibrary> natives) {
    public ResolvedLibraries {
        classpath = classpath == null ? List.of() : List.copyOf(classpath);
        natives = natives == null ? List.of() : List.copyOf(natives);
    }

    public List<ResolvedLibrary> all() {
        java.util.ArrayList<ResolvedLibrary> all = new java.util.ArrayList<>(classpath.size() + natives.size());
        all.addAll(classpath);
        all.addAll(natives);
        return all;
    }
}
