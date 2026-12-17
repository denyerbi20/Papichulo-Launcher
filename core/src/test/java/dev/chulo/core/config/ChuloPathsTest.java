// SPDX-License-Identifier: GPL-3.0-or-later

package dev.chulo.core.config;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ChuloPathsTest {
    @TempDir
    Path temp;

    @Test
    void keepsEveryLauncherPathInsideTheMinecraftRoot() {
        Path root = temp.resolve("minecraft");
        ChuloPaths paths = new ChuloPaths(root);

        Path normalized = root.toAbsolutePath().normalize();
        assertEquals(normalized, paths.root());
        assertEquals(normalized, paths.gameDirectory());
        assertTrue(paths.settingsFile().startsWith(normalized));
        assertTrue(paths.accountsFile().startsWith(normalized));
        assertTrue(paths.cacheDir().startsWith(normalized));
        assertTrue(paths.backupDir().startsWith(normalized));
        assertTrue(paths.logsDir().startsWith(normalized));
        assertTrue(paths.versionsDir().startsWith(normalized));
        assertTrue(paths.librariesDir().startsWith(normalized));
        assertTrue(paths.assetsDir().startsWith(normalized));
        assertTrue(paths.modsDir().startsWith(normalized));
        assertTrue(paths.launcherProfilesFile().startsWith(normalized));
        assertEquals(normalized.resolve("natives").resolve("1.12.2"), paths.nativesDir("1.12.2"));
        assertEquals(normalized.resolve("logs"), paths.logsDir());
        assertFalse(paths.root().toString().contains(".chulo"));
    }

    @Test
    void normalizesTheRootPath() {
        ChuloPaths paths = new ChuloPaths(temp.resolve("a").resolve("..").resolve("minecraft"));
        assertEquals(temp.resolve("minecraft").toAbsolutePath().normalize(), paths.root());
    }

    @Test
    void createsDirectoriesInsideTheRootOnly() throws IOException {
        Path root = temp.resolve("minecraft");
        ChuloPaths paths = new ChuloPaths(root);
        paths.ensureDirectories();

        assertTrue(Files.isDirectory(paths.root()));
        assertTrue(Files.isDirectory(paths.cacheDir()));
        assertTrue(Files.isDirectory(paths.backupDir()));
        assertTrue(Files.isDirectory(paths.logsDir()));
        assertTrue(Files.isDirectory(paths.versionsDir()));
        assertTrue(Files.isDirectory(paths.librariesDir()));
        assertTrue(Files.isDirectory(paths.assetsDir()));
        assertFalse(Files.exists(paths.root().resolve("instances")));
        assertFalse(Files.exists(temp.resolve(".chulo")));
    }
}
