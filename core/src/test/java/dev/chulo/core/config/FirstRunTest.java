// SPDX-License-Identifier: GPL-3.0-or-later

package dev.chulo.core.config;

import com.google.gson.JsonObject;
import dev.chulo.core.Chulo;
import dev.chulo.core.util.Json;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * First run over an empty game directory: the shared folder and
 * {@code launcher_profiles.json} must exist before any version is installed, so
 * a mod loader installer can be run straight away.
 */
class FirstRunTest {
    @TempDir
    Path temp;

    @Test
    void createsLauncherProfilesOnStartupWithoutInstallingAnything() throws IOException {
        ChuloPaths paths = isolatedPaths();

        try (Chulo chulo = Chulo.open(paths)) {
            Path profiles = chulo.paths().launcherProfilesFile();
            assertTrue(Files.isRegularFile(profiles), "launcher_profiles.json debe existir al arrancar");
            assertTrue(chulo.createdLauncherProfiles(), "el primer arranque debe informar de la creación");

            JsonObject root = Json.GSON.fromJson(Files.readString(profiles), JsonObject.class);
            assertTrue(root.has("profiles") && root.getAsJsonObject("profiles").isEmpty(),
                    "profiles debe ser un objeto vacío");
            assertTrue(root.has("settings"));
            assertEquals(3, root.get("version").getAsInt());

            try (var entries = Files.list(chulo.paths().versionsDir())) {
                assertEquals(0, entries.count(), "no debe instalarse ninguna versión");
            }
        }
    }

    @Test
    void keepsAnExistingLauncherProfilesUntouched() throws IOException {
        ChuloPaths paths = isolatedPaths();
        Path profiles = paths.launcherProfilesFile();
        String custom = "{\"profiles\":{\"mio\":{}},\"version\":3}";
        Files.writeString(profiles, custom);

        try (Chulo chulo = Chulo.open(paths)) {
            assertFalse(chulo.createdLauncherProfiles(), "no debe recrearse un archivo existente");
            assertEquals(custom, Files.readString(profiles), "el contenido del usuario debe conservarse");
        }
    }

    /**
     * Points the launcher at a temporary game directory so the test never
     * touches the real {@code ~/.minecraft}.
     */
    private ChuloPaths isolatedPaths() throws IOException {
        ChuloPaths paths = new ChuloPaths(temp.resolve("chulo-home"));
        paths.setGameDirectory(temp.resolve("minecraft"));
        paths.ensureDirectories();
        Settings settings = new Settings();
        settings.gameDirectory = paths.gameDirectory().toString();
        new SettingsStore(paths).save(settings);
        return paths;
    }
}
