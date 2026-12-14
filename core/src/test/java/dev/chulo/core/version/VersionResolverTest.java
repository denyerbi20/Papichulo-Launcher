// SPDX-License-Identifier: GPL-3.0-or-later

package dev.chulo.core.version;

import dev.chulo.core.ChuloException;
import dev.chulo.core.config.ChuloPaths;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class VersionResolverTest {
    @TempDir
    Path temp;

    private Path writeVersion(ChuloPaths paths, String id, String json) throws IOException {
        Path dir = paths.versionDir(id);
        Files.createDirectories(dir);
        Path file = dir.resolve(id + ".json");
        Files.writeString(file, json);
        return file;
    }

    private VersionService service(ChuloPaths paths) {
        // Local JSON files are used, so the downloader is never touched.
        return new VersionService(paths, null);
    }

    @Test
    void mergesParentAndChildForLoaders() throws IOException {
        ChuloPaths paths = new ChuloPaths(temp);
        paths.ensureDirectories();
        writeVersion(paths, "1.20.1", """
                {"id":"1.20.1","type":"release","mainClass":"net.minecraft.client.main.Main",
                 "assetIndex":{"id":"5","sha1":"1111111111111111111111111111111111111111","size":1,"url":"https://example.invalid/i.json"},
                 "downloads":{"client":{"sha1":"2222222222222222222222222222222222222222","size":1,"url":"https://example.invalid/c.jar"}},
                 "javaVersion":{"component":"java-runtime-gamma","majorVersion":17},
                 "arguments":{"jvm":["-cp","${classpath}"],"game":["--username","${auth_player_name}"]},
                 "libraries":[{"name":"org.example:parent:1.0","downloads":{"artifact":{"path":"org/example/parent/1.0/parent-1.0.jar","sha1":"3333333333333333333333333333333333333333","size":1,"url":"https://example.invalid/p.jar"}}}],
                 "logging":{"client":{"argument":"-Dlog4j.configurationFile=${path}","file":{"path":"client-1.12.xml","sha1":"4444444444444444444444444444444444444444","size":1,"url":"https://example.invalid/log.xml"}}}}
                """);
        writeVersion(paths, "1.20.1-forge-47.2.0", """
                {"id":"1.20.1-forge-47.2.0","inheritsFrom":"1.20.1","type":"release",
                 "mainClass":"cpw.mods.bootstraplauncher.BootstrapLauncher",
                 "arguments":{"jvm":["-p","${library_directory}/mods"],"game":["--launchTarget","forge_client"]},
                 "libraries":[{"name":"net.minecraftforge:forge:1.20.1-47.2.0"}]}
                """);

        VersionResolver resolver = new VersionResolver(service(paths));
        ResolvedVersion resolved = resolver.resolve("1.20.1-forge-47.2.0");

        assertTrue(resolved.hasInheritance());
        assertEquals("1.20.1", resolved.baseVersionId());
        VersionDetails details = resolved.details();
        assertEquals("1.20.1-forge-47.2.0", details.id());
        assertEquals("cpw.mods.bootstraplauncher.BootstrapLauncher", details.mainClass());
        assertNotNull(details.client());
        assertEquals("5", details.assetIndex().id());
        assertEquals(17, details.javaVersion().majorVersion());
        assertEquals(2, details.libraries().size(), "parent + child libraries");
        assertEquals(4, details.arguments().getAsJsonObject().getAsJsonArray("jvm").size());
        assertEquals(4, details.arguments().getAsJsonObject().getAsJsonArray("game").size());
        assertNotNull(details.logging());
    }

    @Test
    void childOverridesParentLibraryOfSameArtifact() throws IOException {
        ChuloPaths paths = new ChuloPaths(temp);
        paths.ensureDirectories();
        writeVersion(paths, "1.16.5", """
                {"id":"1.16.5","type":"release","mainClass":"net.minecraft.client.main.Main",
                 "arguments":{"game":[]},
                 "libraries":[{"name":"org.example:lib:1.0"},{"name":"org.example:keep:1.0"}]}
                """);
        writeVersion(paths, "1.16.5-forge", """
                {"id":"1.16.5-forge","inheritsFrom":"1.16.5","mainClass":"a.b.C",
                 "libraries":[{"name":"org.example:lib:2.0"}]}
                """);

        VersionDetails details = new VersionResolver(service(paths)).resolve("1.16.5-forge").details();
        assertEquals(2, details.libraries().size());
        assertTrue(details.libraries().stream()
                .anyMatch(library -> "2.0".equals(library.version())));
        assertTrue(details.libraries().stream()
                .anyMatch(library -> "keep".equals(library.artifactId())));
    }

    @Test
    void keepsPlatformSpecificVersionsOfSameArtifact() throws IOException {
        ChuloPaths paths = new ChuloPaths(temp);
        paths.ensureDirectories();
        // Vanilla manifests ship different versions of the same artifact per OS
        // (LWJGL 2 for Linux/Windows and another one for macOS). Merging a loader
        // must not collapse them, or the game classpath loses LWJGL.
        writeVersion(paths, "1.12.2", """
                {"id":"1.12.2","type":"release","mainClass":"net.minecraft.client.main.Main",
                 "libraries":[
                   {"name":"org.lwjgl.lwjgl:lwjgl:2.9.4",
                    "rules":[{"action":"allow"},{"action":"disallow","os":{"name":"osx"}}]},
                   {"name":"org.lwjgl.lwjgl:lwjgl:2.9.2",
                    "rules":[{"action":"allow","os":{"name":"osx"}}]}
                 ]}
                """);
        writeVersion(paths, "1.12.2-forge-14.23.5.2859", """
                {"id":"1.12.2-forge-14.23.5.2859","inheritsFrom":"1.12.2",
                 "mainClass":"net.minecraft.launchwrapper.Launch",
                 "libraries":[{"name":"net.minecraftforge:forge:1.12.2-14.23.5.2859"}]}
                """);

        VersionDetails details = new VersionResolver(service(paths))
                .resolve("1.12.2-forge-14.23.5.2859").details();

        assertEquals(3, details.libraries().size(), "both LWJGL variants plus Forge");
        assertTrue(details.libraries().stream()
                .anyMatch(library -> "2.9.4".equals(library.version())));
        assertTrue(details.libraries().stream()
                .anyMatch(library -> "2.9.2".equals(library.version())));
    }

    @Test
    void detectsInheritanceCycles() throws IOException {
        ChuloPaths paths = new ChuloPaths(temp);
        paths.ensureDirectories();
        writeVersion(paths, "cycle-a", """
                {"id":"cycle-a","inheritsFrom":"cycle-b","mainClass":"a.A"}
                """);
        writeVersion(paths, "cycle-b", """
                {"id":"cycle-b","inheritsFrom":"cycle-a","mainClass":"a.B"}
                """);

        VersionResolver resolver = new VersionResolver(service(paths));
        assertThrows(ChuloException.class, () -> resolver.resolve("cycle-a"));
    }

    @Test
    void listsLocalVersions() throws IOException {
        ChuloPaths paths = new ChuloPaths(temp);
        paths.ensureDirectories();
        writeVersion(paths, "1.20.1-fabric", """
                {"id":"1.20.1-fabric","type":"release","mainClass":"x.Y"}
                """);
        writeVersion(paths, "1.19.2-forge", """
                {"id":"1.19.2-forge","type":"release","mainClass":"x.Z"}
                """);

        List<VersionSummary> local = service(paths).localVersions();
        assertEquals(2, local.size());
        assertTrue(local.stream().anyMatch(version -> "1.20.1-fabric".equals(version.id())));
        assertTrue(service(paths).isLocal("1.19.2-forge"));
    }
}
