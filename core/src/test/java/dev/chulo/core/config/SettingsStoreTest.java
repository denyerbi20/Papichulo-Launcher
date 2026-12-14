// SPDX-License-Identifier: GPL-3.0-or-later

package dev.chulo.core.config;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SettingsStoreTest {
    @TempDir
    Path temp;

    @Test
    void roundTripsSettings() throws IOException {
        ChuloPaths paths = new ChuloPaths(temp);
        paths.ensureDirectories();
        SettingsStore store = new SettingsStore(paths);
        Settings settings = store.load();
        assertEquals(2048, settings.defaultMaxMemoryMiB);
        settings.defaultMaxMemoryMiB = 4096;
        settings.language = "en";
        settings.maxConcurrentDownloads = 2;
        settings.offlineUsername = "Steve_01";
        settings.autoLogin = true;
        settings.lastProfileId = "perfil-123";
        store.save(settings);

        Settings loaded = store.load();
        assertEquals(4096, loaded.defaultMaxMemoryMiB);
        assertEquals("en", loaded.language);
        assertEquals(2, loaded.maxConcurrentDownloads);
        assertEquals("Steve_01", loaded.offlineUsername);
        assertTrue(loaded.autoLogin);
        assertEquals("perfil-123", loaded.lastProfileId);
        assertTrue(Files.isRegularFile(paths.settingsFile()));
    }

    @Test
    void normalizesInvalidOfflineUsername() {
        Settings settings = new Settings();
        settings.offlineUsername = "nombre con espacios";
        settings.normalize();
        assertEquals("Jugador", settings.offlineUsername);
        settings.offlineUsername = "Steve_01";
        settings.normalize();
        assertEquals("Steve_01", settings.offlineUsername);
    }

    @Test
    void resetsCorruptFileAndKeepsBackup() throws IOException {
        ChuloPaths paths = new ChuloPaths(temp);
        paths.ensureDirectories();
        Files.writeString(paths.settingsFile(), "{ esto no es json");
        SettingsStore store = new SettingsStore(paths);
        Settings settings = store.load();
        assertEquals(2048, settings.defaultMaxMemoryMiB);
        try (var stream = Files.list(paths.home())) {
            assertTrue(stream.anyMatch(path -> path.getFileName().toString().startsWith("settings.json.corrupt-")));
        }
    }
}
