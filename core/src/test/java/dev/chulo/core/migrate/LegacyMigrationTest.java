// SPDX-License-Identifier: GPL-3.0-or-later

package dev.chulo.core.migrate;

import dev.chulo.core.config.ChuloPaths;
import dev.chulo.core.profile.Profile;
import dev.chulo.core.profile.ProfileStore;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LegacyMigrationTest {
    @TempDir
    Path temp;

    private Path createLegacyHome() throws IOException {
        Path legacy = temp.resolve(".chulo");
        Files.createDirectories(legacy.resolve("instances/forge-12345678/logs"));
        Files.createDirectories(legacy.resolve("instances/forge-12345678/mods"));
        Files.createDirectories(legacy.resolve("cache/manifests"));
        Files.createDirectories(legacy.resolve("backup/old"));
        Files.createDirectories(legacy.resolve("logs"));

        Files.writeString(legacy.resolve("settings.json"), """
                {"formatVersion":1,"language":"es","defaultMaxMemoryMiB":4096,
                 "gameDirectory":"/old/custom/.minecraft","lastProfileId":"forge-12345678"}
                """);
        Files.writeString(legacy.resolve("accounts.json"), """
                [{"provider":"offline","uuid":"8667ba71-b85a-4004-af54-457a9734eed7",
                  "username":"Steve","accessToken":"0"}]
                """);
        Files.writeString(legacy.resolve("cache/manifests/version_manifest_v2.json"), "{\"versions\":[]}");
        Files.writeString(legacy.resolve("backup/old/instance.json"), "{}");
        Files.writeString(legacy.resolve("logs/old.log"), "old log");
        Files.writeString(legacy.resolve("instances/forge-12345678/instance.json"), """
                {"formatVersion":1,"id":"forge-12345678","name":"Forge 1.12.2",
                 "mcVersion":"1.12.2-forge-14.23.5.2859",
                 "loader":{"type":"forge","version":"14.23.5.2859"},
                 "java":{"path":"/usr/bin/java"},
                 "memory":{"minMiB":1024,"maxMiB":4096},
                 "jvmArgs":["-XX:+UseG1GC"],
                 "gameArgs":["--fullscreen"],
                 "resolution":{"width":1280,"height":720},
                 "account":"Steve","sessionActive":true,
                 "accountRef":{"provider":"offline",
                   "uuid":"8667ba71-b85a-4004-af54-457a9734eed7","name":"Steve"},
                 "createdAt":"2026-01-01T00:00:00Z"}
                """);
        Files.writeString(legacy.resolve("instances/forge-12345678/logs/launch-1.log"), "old launch");
        Files.writeString(legacy.resolve("instances/forge-12345678/mods/old.jar"), "jar");
        return legacy;
    }

    @Test
    void copiesLegacyDataAndProfilesWithoutTouchingTheSource() throws IOException {
        Path legacy = createLegacyHome();
        String originalSettings = Files.readString(legacy.resolve("settings.json"));
        String originalAccounts = Files.readString(legacy.resolve("accounts.json"));
        String originalInstance = Files.readString(legacy.resolve("instances/forge-12345678/instance.json"));

        ChuloPaths paths = new ChuloPaths(temp.resolve("minecraft"));
        paths.ensureDirectories();
        LegacyMigration.Report report = LegacyMigration.migrate(paths, legacy);

        assertTrue(report.migrated());
        assertFalse(report.alreadyDone());
        assertEquals(1, report.profilesCopied());
        assertEquals(0, report.profilesSkipped());
        assertTrue(report.warnings().isEmpty(), report.warnings().toString());

        assertEquals(originalSettings, Files.readString(paths.settingsFile()));
        assertEquals(originalAccounts, Files.readString(paths.accountsFile()));
        assertTrue(Files.isRegularFile(paths.cacheDir().resolve("manifests/version_manifest_v2.json")));
        assertTrue(Files.isRegularFile(paths.backupDir().resolve("old/instance.json")));
        assertTrue(Files.isRegularFile(paths.logsDir().resolve("old.log")));
        assertTrue(Files.isRegularFile(paths.logsDir().resolve("legacy/forge-12345678/launch-1.log")));
        assertTrue(Files.isRegularFile(paths.modsDir().resolve("old.jar")));
        assertTrue(Files.isRegularFile(paths.root().resolve("legacy-migration.json")));
        try {
            assertEquals("rw-------",
                    PosixFilePermissions.toString(Files.getPosixFilePermissions(paths.accountsFile())));
        } catch (UnsupportedOperationException ignored) {
            // Non-POSIX filesystem.
        }

        Profile profile = new ProfileStore(paths).load("forge-12345678");
        assertEquals("Forge 1.12.2", profile.name);
        assertEquals("1.12.2-forge-14.23.5.2859", profile.versionId);
        assertEquals("forge", profile.loader.type);
        assertEquals(4096, profile.memory.maxMiB);
        assertEquals(1024, profile.memory.minMiB);
        assertEquals("Steve", profile.account);
        assertTrue(profile.sessionActive);
        assertEquals("Steve", profile.accountRef.name);

        // The legacy folder remains intact as a backup.
        assertEquals(originalSettings, Files.readString(legacy.resolve("settings.json")));
        assertEquals(originalAccounts, Files.readString(legacy.resolve("accounts.json")));
        assertEquals(originalInstance, Files.readString(legacy.resolve("instances/forge-12345678/instance.json")));
        assertTrue(Files.isDirectory(legacy));
    }

    @Test
    void isIdempotentAndDoesNotResurrectDeletedProfiles() throws IOException {
        Path legacy = createLegacyHome();
        ChuloPaths paths = new ChuloPaths(temp.resolve("minecraft"));
        paths.ensureDirectories();
        LegacyMigration.migrate(paths, legacy);

        ProfileStore store = new ProfileStore(paths);
        store.delete("forge-12345678");
        assertFalse(store.exists("forge-12345678"));

        LegacyMigration.Report second = LegacyMigration.migrate(paths, legacy);
        assertTrue(second.alreadyDone());
        assertFalse(second.migrated());
        assertEquals(0, second.profilesCopied());
        assertFalse(store.exists("forge-12345678"));
    }

    @Test
    void skipsExistingFilesAndProfilesWhenMarkerIsMissing() throws IOException {
        Path legacy = createLegacyHome();
        ChuloPaths paths = new ChuloPaths(temp.resolve("minecraft"));
        paths.ensureDirectories();
        LegacyMigration.migrate(paths, legacy);

        Files.writeString(paths.settingsFile(), "{\"language\":\"en\"}");
        Files.delete(paths.root().resolve("legacy-migration.json"));

        LegacyMigration.Report again = LegacyMigration.migrate(paths, legacy);
        assertTrue(again.migrated());
        assertEquals(0, again.profilesCopied());
        assertEquals(1, again.profilesSkipped());
        assertEquals(0, again.filesCopied());
        assertEquals("{\"language\":\"en\"}", Files.readString(paths.settingsFile()));
        assertEquals(1, new ProfileStore(paths).list().size());
    }

    @Test
    void ignoresLegacyHomeEqualToTheRoot() throws IOException {
        ChuloPaths paths = new ChuloPaths(temp.resolve("minecraft"));
        paths.ensureDirectories();
        Files.writeString(paths.root().resolve("settings.json"), "{}");
        LegacyMigration.Report report = LegacyMigration.migrate(paths, paths.root());
        assertFalse(report.migrated());
        assertEquals(0, report.filesCopied());
    }
}
