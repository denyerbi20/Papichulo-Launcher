// SPDX-License-Identifier: GPL-3.0-or-later

package dev.chulo.core.profile;

import com.google.gson.JsonObject;
import dev.chulo.core.config.ChuloPaths;
import dev.chulo.core.util.Json;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ProfileStoreTest {
    @TempDir
    Path temp;

    private ChuloPaths paths() throws IOException {
        ChuloPaths paths = new ChuloPaths(temp);
        paths.ensureDirectories();
        return paths;
    }

    @Test
    void roundTripsProfileInLauncherProfiles() throws IOException {
        ChuloPaths paths = paths();
        ProfileStore store = new ProfileStore(paths);
        Profile profile = new Profile();
        profile.id = "mi-perfil-12345678";
        profile.name = "Mi perfil";
        profile.versionId = "1.8.9";
        profile.loader = new Profile.Loader("forge", "11.15.1.2318");
        profile.memory = new Profile.MemorySettings(512, 3072);
        profile.resolution = new Profile.Resolution(1280, 720);
        profile.jvmArgs = List.of("-XX:+UseG1GC");
        profile.gameArgs = List.of("--fullscreen");
        profile.account = "Steve";
        profile.java.path = "/usr/bin/java";
        profile.createdAt = "2026-01-02T03:04:05Z";
        store.save(profile);

        Profile loaded = store.load(profile.id);
        assertEquals(profile.name, loaded.name);
        assertEquals(profile.versionId, loaded.versionId);
        assertEquals("forge", loaded.loader.type);
        assertEquals("11.15.1.2318", loaded.loader.version);
        assertEquals(3072, loaded.memory.maxMiB);
        assertEquals(512, loaded.memory.minMiB);
        assertEquals(1280, loaded.resolution.width);
        assertEquals(List.of("-XX:+UseG1GC"), loaded.jvmArgs);
        assertEquals(List.of("--fullscreen"), loaded.gameArgs);
        assertEquals("Steve", loaded.account);
        assertEquals("/usr/bin/java", loaded.java.path);
        assertEquals(1, store.list().size());
        assertEquals(profile.id, store.find("Mi perfil").orElseThrow().id);

        JsonObject root = Json.GSON.fromJson(
                Files.readString(paths.launcherProfilesFile()), JsonObject.class);
        JsonObject entry = root.getAsJsonObject("profiles").getAsJsonObject(profile.id);
        assertEquals("Mi perfil", entry.get("name").getAsString());
        assertEquals("1.8.9", entry.get("lastVersionId").getAsString());
        assertEquals("/usr/bin/java", entry.get("javaDir").getAsString());
        assertTrue(entry.get("javaArgs").getAsString().contains("-Xms512M"));
        assertTrue(entry.get("javaArgs").getAsString().contains("-Xmx3072M"));
        assertTrue(entry.get("javaArgs").getAsString().contains("-XX:+UseG1GC"));
        assertEquals(1280, entry.getAsJsonObject("resolution").get("width").getAsInt());
        assertTrue(entry.has("chulo"));
        assertFalse(Files.readString(paths.launcherProfilesFile()).contains("accessToken"));
    }

    @Test
    void mapsLegacyFieldsOnRead() throws IOException {
        ChuloPaths paths = paths();
        Files.writeString(paths.launcherProfilesFile(), """
                {
                  "profiles": {
                    "default": {
                      "name": "Legacy",
                      "lastVersionId": "1.12.2-forge-14.23.5.2859",
                      "javaDir": "/opt/java/bin/java",
                      "javaArgs": "-Xms1G -Xmx4G -XX:+UseG1GC",
                      "resolution": {"width": 1920, "height": 1080},
                      "authentication": {"username": "Alex"},
                      "useForge": true,
                      "forgeLastVersionId": "1.12.2-forge-14.23.5.2859",
                      "unknown": {"keep": true}
                    }
                  },
                  "settings": {"soundOn": false},
                  "version": 3,
                  "extra": "value"
                }
                """);
        ProfileStore store = new ProfileStore(paths);
        Profile loaded = store.load("default");
        assertEquals("Legacy", loaded.name);
        assertEquals("1.12.2-forge-14.23.5.2859", loaded.versionId);
        assertEquals("forge", loaded.loader.type);
        assertEquals("14.23.5.2859", loaded.loader.version);
        assertEquals("/opt/java/bin/java", loaded.java.path);
        assertEquals(1024, loaded.memory.minMiB);
        assertEquals(4096, loaded.memory.maxMiB);
        assertEquals(List.of("-XX:+UseG1GC"), loaded.jvmArgs);
        assertEquals(1920, loaded.resolution.width);
        assertEquals(1080, loaded.resolution.height);
        assertEquals("Alex", loaded.account);
        assertFalse(loaded.sessionActive);

        store.save(loaded);
        JsonObject root = Json.GSON.fromJson(
                Files.readString(paths.launcherProfilesFile()), JsonObject.class);
        assertEquals("value", root.get("extra").getAsString());
        assertEquals("soundOn", root.getAsJsonObject("settings").keySet().iterator().next());
        JsonObject entry = root.getAsJsonObject("profiles").getAsJsonObject("default");
        assertTrue(entry.getAsJsonObject("unknown").get("keep").getAsBoolean());
        assertEquals("1.12.2-forge-14.23.5.2859", entry.get("lastVersionId").getAsString());
    }

    @Test
    void activeSessionKeepsChainedAccount() throws IOException {
        ChuloPaths paths = paths();
        ProfileStore store = new ProfileStore(paths);
        Profile profile = new Profile();
        profile.id = "activa-12345678";
        profile.name = "Activa";
        profile.versionId = "1.12.2";
        profile.account = "Steve";
        profile.sessionActive = true;
        profile.accountRef = new Profile.AccountRef("offline",
                "8667ba71-b85a-4004-af54-457a9734eed7", "Steve");
        store.save(profile);

        Profile loaded = store.load(profile.id);
        assertTrue(loaded.sessionActive);
        assertEquals("Steve", loaded.accountRef.name);
    }

    @Test
    void legacyProfileWithoutSessionFlagReadsAsDisconnected() throws IOException {
        ChuloPaths paths = paths();
        ProfileStore store = new ProfileStore(paths);
        String id = "antigua-12345678";
        Files.writeString(paths.launcherProfilesFile(), """
                {"profiles":{"%s":{"name":"Antigua","lastVersionId":"1.12.2",
                  "chulo":{"account":"Steve","accountRef":{"provider":"offline",
                  "uuid":"8667ba71-b85a-4004-af54-457a9734eed7","name":"Steve"}}}},
                 "version":3}
                """.formatted(id));

        Profile loaded = store.load(id);
        assertFalse(loaded.sessionActive);
        assertNull(loaded.accountRef);
        assertEquals("Jugador", loaded.account);

        // Loading a legacy entry rewrites it as a disconnected profile.
        String rewritten = Files.readString(paths.launcherProfilesFile());
        assertTrue(rewritten.contains("\"sessionActive\": false"));
        assertFalse(rewritten.contains("\"accountRef\""));
        assertTrue(rewritten.contains("\"account\": \"Jugador\""));
    }

    @Test
    void disconnectingRemovesChainedAccountFromDisk() throws IOException {
        ChuloPaths paths = paths();
        ProfileStore store = new ProfileStore(paths);
        Profile profile = new Profile();
        profile.id = "cierra-12345678";
        profile.name = "Cierra";
        profile.versionId = "1.21.4";
        profile.account = "Steve";
        profile.sessionActive = true;
        profile.accountRef = new Profile.AccountRef("offline",
                "8667ba71-b85a-4004-af54-457a9734eed7", "Steve");
        store.save(profile);

        // Same operation the UI performs on «Desconectar».
        profile.sessionActive = false;
        profile.accountRef = null;
        profile.account = "Jugador";
        store.save(profile);

        Profile loaded = store.load(profile.id);
        assertFalse(loaded.sessionActive);
        assertNull(loaded.accountRef);
        assertEquals("Jugador", loaded.account);
    }

    @Test
    void rejectsPathTraversal() throws IOException {
        ChuloPaths paths = paths();
        ProfileStore store = new ProfileStore(paths);
        assertThrows(ProfileException.class, () -> store.load("../fuera"));
        Profile profile = new Profile();
        profile.id = "a/b";
        profile.name = "Mala";
        profile.versionId = "1.21.4";
        assertThrows(ProfileException.class, () -> store.save(profile));
    }

    @Test
    void validatesMemoryAndResolution() {
        Profile profile = new Profile();
        profile.id = "valida-12345678";
        profile.name = "Válida";
        profile.versionId = "1.21.4";
        profile.memory = new Profile.MemorySettings(4096, 2048);
        assertThrows(ProfileException.class, () -> ProfileStore.validate(profile));
        profile.memory = new Profile.MemorySettings(512, 2048);
        profile.resolution = new Profile.Resolution(0, 720);
        assertThrows(ProfileException.class, () -> ProfileStore.validate(profile));
    }

    @Test
    void deleteMovesProfileEntryToBackupAndPreservesOthers() throws IOException {
        ChuloPaths paths = paths();
        ProfileStore store = new ProfileStore(paths);
        Profile keep = new Profile();
        keep.id = "conservar-12345678";
        keep.name = "Conservar";
        keep.versionId = "1.21.4";
        store.save(keep);
        Profile profile = new Profile();
        profile.id = "borrar-12345678";
        profile.name = "Borrar";
        profile.versionId = "1.21.4";
        store.save(profile);
        Files.writeString(paths.gameDirectory().resolve("nivel.dat"), "datos");

        Path backup = store.delete(profile.id);

        assertTrue(Files.isDirectory(backup));
        Path backupFile = backup.resolve("launcher_profiles.json");
        assertTrue(Files.isRegularFile(backupFile));
        JsonObject backupRoot = Json.GSON.fromJson(Files.readString(backupFile), JsonObject.class);
        assertTrue(backupRoot.getAsJsonObject("profiles").has(keep.id));
        assertTrue(backupRoot.getAsJsonObject("profiles").has(profile.id));
        assertTrue(Files.isRegularFile(paths.gameDirectory().resolve("nivel.dat")));
        assertFalse(store.exists(profile.id));
        assertTrue(store.list().stream().anyMatch(p -> p.id.equals(keep.id)));
        assertEquals(1, store.list().size());
    }
}
