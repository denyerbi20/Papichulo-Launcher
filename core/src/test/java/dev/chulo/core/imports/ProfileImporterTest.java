// SPDX-License-Identifier: GPL-3.0-or-later

package dev.chulo.core.imports;

import dev.chulo.core.config.ChuloPaths;
import dev.chulo.core.instance.InstanceStore;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ProfileImporterTest {
    @TempDir
    Path temp;

    @Test
    void scansWithoutWritingAndMapsProfilesAndMods() throws IOException {
        Path work = temp.resolve("minecraft");
        Files.createDirectories(work);
        writeProfiles(work, profilesJson(work));
        Files.createDirectories(work.resolve("mods/1.8.9"));
        Files.createDirectories(work.resolve("mods/1.12.2"));
        Files.writeString(work.resolve("mods/1.8.9/optifine.jar"), "jar");
        Files.writeString(work.resolve("mods/jei.jar.mdoff"), "jar");
        Files.writeString(work.resolve("mods/1.12.2/otro.jar"), "jar");

        ChuloPaths paths = new ChuloPaths(temp.resolve("chulo"));
        paths.ensureDirectories();
        InstanceStore store = new InstanceStore(paths);
        ProfileImporter importer = new ProfileImporter(paths, store);
        ImportReport report = importer.scan(work);

        assertEquals(2, report.profiles().size());
        ImportedProfile forge = report.profiles().get(0);
        assertEquals("1.8.9 Forge", forge.instance().name);
        assertEquals("1.8.9", forge.instance().mcVersion);
        assertEquals("forge", forge.instance().loader.type);
        assertEquals("11.15.1.2318", forge.instance().loader.version);
        assertEquals(2048, forge.instance().memory.maxMiB);
        assertEquals(512, forge.instance().memory.minMiB);
        assertEquals(1280, forge.instance().resolution.width);
        assertEquals("Jugador", forge.instance().account);
        assertTrue(forge.instance().jvmArgs.contains("-XX:+UseG1GC"));
        assertNotNull(forge.instance().java.path);
        assertEquals(2, forge.mods().size());
        assertEquals(1, forge.mods().stream().filter(mod -> !mod.enabled()).count());

        ImportedProfile vanilla = report.profiles().get(1);
        assertEquals("Vacío", vanilla.instance().name);
        assertEquals("1.12.2", vanilla.instance().mcVersion);
        assertEquals("vanilla", vanilla.instance().loader.type);
        assertEquals(2, vanilla.mods().size());

        try (var stream = Files.list(paths.instancesDir())) {
            assertEquals(0, stream.count());
        }

        ImportResult result = importer.apply(report, true);
        assertEquals(2, result.created());
        assertEquals(0, result.skipped());
        assertTrue(Files.isDirectory(result.backupDir()));
        assertEquals(2, store.list().size());
        assertTrue(Files.isRegularFile(store.directory(forge.instance().id).resolve("mods/optifine.jar")));
        assertTrue(Files.isRegularFile(store.directory(forge.instance().id).resolve("mods/jei.jar.mdoff")));

        String json = Files.readString(store.file(forge.instance().id));
        assertFalse(json.contains("clientToken"));
        assertFalse(json.contains("IPEstado"));
        assertFalse(json.contains("rememberMe"));
        assertFalse(json.toLowerCase().contains("password"));

        ImportResult again = importer.apply(report, false);
        assertEquals(0, again.created());
        assertEquals(2, again.skipped());
        assertEquals(2, store.list().size());
    }

    @Test
    void readsCp1252Profiles() throws IOException {
        Path work = temp.resolve("cp1252");
        Files.createDirectories(work);
        String json = """
                {"profiles":{"Añejo":{"name":"Añejo","lastVersionId":"1.8.9"}}}
                """;
        Files.write(work.resolve("launcher_profiles.json"), json.getBytes(StandardCharsets.ISO_8859_1));
        ProfileImporter importer = new ProfileImporter(new ChuloPaths(temp.resolve("chulo2")),
                new InstanceStore(new ChuloPaths(temp.resolve("chulo2"))));
        ImportReport report = importer.scan(work);
        assertEquals(1, report.profiles().size());
        assertEquals("Añejo", report.profiles().get(0).instance().name);
    }

    @Test
    void marksExternalGameDirWithoutCopying() throws IOException {
        Path work = temp.resolve("externo");
        Files.createDirectories(work);
        String json = """
                {"profiles":{"Externo":{"name":"Externo","lastVersionId":"1.12.2",
                  "gameDir":"/otra/ruta/.minecraft"}}}
                """;
        Files.writeString(work.resolve("launcher_profiles.json"), json);
        ChuloPaths paths = new ChuloPaths(temp.resolve("chulo3"));
        ProfileImporter importer = new ProfileImporter(paths, new InstanceStore(paths));
        ImportReport report = importer.scan(work);
        assertTrue(report.profiles().get(0).externalGameDir());
    }

    private static String jsonPath(Path path) {
        return path.toString().replace("\\", "\\\\");
    }

    private static String jsonPath(String path) {
        return path.replace("\\", "\\\\");
    }

    private static void writeProfiles(Path work, String json) throws IOException {
        Files.writeString(work.resolve("launcher_profiles.json"), json, StandardCharsets.UTF_8);
    }

    /**
     * Path of the Java executable that runs the tests. On Windows the launcher file is
     * {@code java.exe}, not {@code java}, so the name has to be resolved per platform.
     */
    private static String javaExecutable() {
        String executable = System.getProperty("os.name", "").toLowerCase(Locale.ROOT).contains("win")
                ? "java.exe" : "java";
        return Path.of(System.getProperty("java.home"), "bin", executable).toString();
    }

    private static String profilesJson(Path work) {
        String java = javaExecutable();
        return """
                {
                  "profiles": {
                    "1.8.9 Forge": {
                      "name": "1.8.9 Forge",
                      "gameDir": "__WORK__/game",
                      "lastVersionId": "1.8.9-forge1.8.9-11.15.1.2318-1.8.9",
                      "javaDir": "__JAVA__",
                      "javaArgs": "-Xmx2G -Xms512M -XX:+UseG1GC",
                      "resolution": {"width": 1280, "height": 720},
                      "authentication": {"username": "Jugador", "uuid": "00000000000000000000000000000000",
                        "rememberMe": "false"},
                      "typo": "Chulo",
                      "useForge": true,
                      "forgeLastVersionId": "1.8.9-forge1.8.9-11.15.1.2318-1.8.9"
                    },
                    "Vacío": {
                      "name": "",
                      "lastVersionId": "1.12.2"
                    }
                  },
                  "selectedProfile": "1.8.9 Forge",
                  "clientToken": "0123456789abcdef0123456789abcdef",
                  "IPEstado": "mc.ejemplo.net"
                }
                """.replace("__WORK__", jsonPath(work)).replace("__JAVA__", jsonPath(java));
    }

}
