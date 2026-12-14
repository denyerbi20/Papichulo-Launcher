// SPDX-License-Identifier: GPL-3.0-or-later

package dev.chulo.core.install;

import dev.chulo.core.assets.AssetIndex;
import dev.chulo.core.version.VersionDetails;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/** Resultado de instalar una versión en la caché local. */
public record InstalledVersion(VersionDetails details, Path versionDir, Path clientJar,
                               List<ResolvedLibrary> libraries, Path librariesRoot,
                               Path assetsRoot, AssetIndex assetIndex, Path loggingConfig) {
    public InstalledVersion {
        libraries = libraries == null ? List.of() : List.copyOf(libraries);
    }

    public List<ResolvedLibrary> classpathLibraries() {
        return libraries.stream().filter(library -> !library.nativeJar()).toList();
    }

    public List<ResolvedLibrary> nativeLibraries() {
        return libraries.stream().filter(ResolvedLibrary::nativeJar).toList();
    }

    public List<Path> classpath() {
        List<Path> paths = new ArrayList<>();
        paths.add(clientJar);
        for (ResolvedLibrary library : classpathLibraries()) {
            paths.add(pathOf(library));
        }
        return paths;
    }

    public Path pathOf(ResolvedLibrary library) {
        return librariesRoot.resolve(library.relativePath()).normalize();
    }
}
