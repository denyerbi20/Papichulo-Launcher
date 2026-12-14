// SPDX-License-Identifier: GPL-3.0-or-later

package dev.chulo.core.version;

import dev.chulo.core.Chulo;
import dev.chulo.core.config.ChuloPaths;
import dev.chulo.core.install.LibraryResolver;
import dev.chulo.core.install.ResolvedLibraries;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Pruebas de metadatos reales; no descargan assets ni cliente. */
@Tag("network")
class NetworkSmokeTest {
    @TempDir
    Path temp;

    @Test
    void resolvesTargetVanillaVersionsAndLibraries() {
        try (Chulo chulo = Chulo.open(new ChuloPaths(temp))) {
            for (String version : List.of("1.8.9", "1.12.2", "1.21.4")) {
                VersionDetails details = chulo.versions().details(version);
                assertNotNull(details.mainClass(), "mainClass de " + version);
                assertNotNull(details.client(), "cliente de " + version);
                assertTrue(details.client().hasUrl());
                assertNotNull(details.assetIndex(), "assets de " + version);
                ResolvedLibraries resolved = LibraryResolver.resolve(details.libraries(),
                        Environment.current());
                assertFalse(resolved.classpath().isEmpty(), "classpath de " + version);
                if (OperatingSystem.current() == OperatingSystem.LINUX) {
                    if (details.arguments() == null) {
                        assertFalse(resolved.natives().isEmpty(), "nativos extraíbles de " + version);
                    } else {
                        // Las versiones modernas llevan sus nativos en el classpath.
                        assertTrue(resolved.classpath().stream()
                                        .anyMatch(library -> library.relativePath().contains("natives")),
                                "nativos modernos de " + version);
                    }
                }
            }
            String latest = chulo.versions().latestRelease();
            VersionDetails latestDetails = chulo.versions().details(latest);
            assertNotNull(latestDetails.mainClass());
            assertTrue(latestDetails.javaVersionOrDefault().majorVersion() >= 8);
        }
    }
}
