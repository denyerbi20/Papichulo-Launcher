// SPDX-License-Identifier: GPL-3.0-or-later

package dev.chulo.core.instance;

import dev.chulo.core.config.ChuloPaths;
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

class InstanceStoreTest {
    @TempDir
    Path temp;

    @Test
    void roundTripsInstanceJson() throws IOException {
        ChuloPaths paths = new ChuloPaths(temp);
        paths.ensureDirectories();
        InstanceStore store = new InstanceStore(paths);
        Instance instance = new Instance();
        instance.id = "mi-instancia-12345678";
        instance.name = "Mi instancia";
        instance.mcVersion = "1.8.9";
        instance.loader = new Instance.Loader("forge", "11.15.1.2318");
        instance.memory = new Instance.MemorySettings(512, 3072);
        instance.resolution = new Instance.Resolution(1280, 720);
        instance.jvmArgs = List.of("-XX:+UseG1GC");
        instance.account = "Steve";
        instance.java.path = "/usr/bin/java";
        store.save(instance);

        Instance loaded = store.load(instance.id);
        assertEquals(instance.name, loaded.name);
        assertEquals(instance.mcVersion, loaded.mcVersion);
        assertEquals("forge", loaded.loader.type);
        assertEquals("11.15.1.2318", loaded.loader.version);
        assertEquals(3072, loaded.memory.maxMiB);
        assertEquals(1280, loaded.resolution.width);
        assertEquals(List.of("-XX:+UseG1GC"), loaded.jvmArgs);
        assertEquals("Steve", loaded.account);
        assertEquals(1, store.list().size());
        assertEquals(instance.id, store.find("Mi instancia").orElseThrow().id);

        String json = Files.readString(store.file(instance.id));
        assertTrue(json.contains("\"formatVersion\": 1"));
        assertTrue(json.contains("\"lastPlayed\": null"));
    }

    @Test
    void activeSessionKeepsChainedAccount() throws IOException {
        ChuloPaths paths = new ChuloPaths(temp);
        paths.ensureDirectories();
        InstanceStore store = new InstanceStore(paths);
        Instance instance = new Instance();
        instance.id = "activa-12345678";
        instance.name = "Activa";
        instance.mcVersion = "1.12.2";
        instance.account = "Steve";
        instance.sessionActive = true;
        instance.accountRef = new Instance.AccountRef("offline",
                "8667ba71-b85a-4004-af54-457a9734eed7", "Steve");
        store.save(instance);

        Instance loaded = store.load(instance.id);
        assertTrue(loaded.sessionActive);
        assertEquals("Steve", loaded.accountRef.name);
    }

    @Test
    void legacyProfileWithoutSessionFlagReadsAsDisconnected() throws IOException {
        ChuloPaths paths = new ChuloPaths(temp);
        paths.ensureDirectories();
        InstanceStore store = new InstanceStore(paths);
        String id = "antigua-12345678";
        Files.createDirectories(store.directory(id));
        // Legacy instance.json: it has an accountRef but no sessionActive field.
        Files.writeString(store.file(id), """
                {"formatVersion":1,"id":"%s","name":"Antigua","mcVersion":"1.12.2",
                 "account":"Steve","accountRef":{"provider":"offline",
                 "uuid":"8667ba71-b85a-4004-af54-457a9734eed7","name":"Steve"}}
                """.formatted(id));

        Instance loaded = store.load(id);
        assertFalse(loaded.sessionActive);
        assertNull(loaded.accountRef);
        assertEquals("Jugador", loaded.account);

        // Loading a legacy profile rewrites instance.json as disconnected.
        String rewritten = Files.readString(store.file(id));
        assertTrue(rewritten.contains("\"sessionActive\": false"));
        assertTrue(rewritten.contains("\"accountRef\": null"));
        assertTrue(rewritten.contains("\"account\": \"Jugador\""));
    }

    @Test
    void disconnectingRemovesChainedAccountFromDisk() throws IOException {
        ChuloPaths paths = new ChuloPaths(temp);
        paths.ensureDirectories();
        InstanceStore store = new InstanceStore(paths);
        Instance instance = new Instance();
        instance.id = "cierra-12345678";
        instance.name = "Cierra";
        instance.mcVersion = "1.21.4";
        instance.account = "Steve";
        instance.sessionActive = true;
        instance.accountRef = new Instance.AccountRef("offline",
                "8667ba71-b85a-4004-af54-457a9734eed7", "Steve");
        store.save(instance);

        // Same operation the UI performs on «Desconectar».
        instance.sessionActive = false;
        instance.accountRef = null;
        instance.account = "Jugador";
        store.save(instance);

        Instance loaded = store.load(instance.id);
        assertFalse(loaded.sessionActive);
        assertNull(loaded.accountRef);
        assertEquals("Jugador", loaded.account);
    }

    @Test
    void rejectsPathTraversal() {
        ChuloPaths paths = new ChuloPaths(temp);
        InstanceStore store = new InstanceStore(paths);
        assertThrows(InstanceException.class, () -> store.load("../fuera"));
        assertThrows(InstanceException.class, () -> store.directory("a/b"));
    }

    @Test
    void validatesMemoryAndResolution() {
        Instance instance = new Instance();
        instance.id = "valida-12345678";
        instance.name = "Válida";
        instance.mcVersion = "1.21.4";
        instance.memory = new Instance.MemorySettings(4096, 2048);
        assertThrows(InstanceException.class, () -> InstanceStore.validate(instance));
        instance.memory = new Instance.MemorySettings(512, 2048);
        instance.resolution = new Instance.Resolution(0, 720);
        assertThrows(InstanceException.class, () -> InstanceStore.validate(instance));
    }

    @Test
    void deleteMovesInstanceToBackup() throws IOException {
        ChuloPaths paths = new ChuloPaths(temp);
        paths.ensureDirectories();
        InstanceStore store = new InstanceStore(paths);
        Instance instance = new Instance();
        instance.id = "borrar-12345678";
        instance.name = "Borrar";
        instance.mcVersion = "1.21.4";
        store.save(instance);
        // Game data lives in the shared global directory now; deleting a profile
        // must not touch it.
        Files.createDirectories(paths.gameDirectory());
        Files.writeString(paths.gameDirectory().resolve("nivel.dat"), "datos");

        Path backup = store.delete(instance.id);

        assertTrue(Files.isDirectory(backup));
        assertTrue(Files.isRegularFile(backup.resolve("instance.json")));
        assertTrue(Files.isRegularFile(paths.gameDirectory().resolve("nivel.dat")));
        assertFalse(Files.exists(store.directory(instance.id)));
        assertTrue(store.list().isEmpty());
    }
}
