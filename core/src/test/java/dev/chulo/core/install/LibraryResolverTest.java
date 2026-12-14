// SPDX-License-Identifier: GPL-3.0-or-later

package dev.chulo.core.install;

import com.google.gson.JsonParser;
import dev.chulo.core.version.Environment;
import dev.chulo.core.version.Library;
import dev.chulo.core.version.OperatingSystem;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LibraryResolverTest {
    private static final Environment LINUX = new Environment(OperatingSystem.LINUX, "x86_64", "6.6", Map.of());

    @Test
    void separatesClasspathAndNativeLibraries() {
        List<Library> libraries = List.of(
                library("""
                        {"name":"org.example:comun:1.0","downloads":{"artifact":{
                          "path":"org/example/comun/1.0/comun-1.0.jar","sha1":"1111111111111111111111111111111111111111",
                          "size":1,"url":"https://example.invalid/comun.jar"}}}
                        """),
                library("""
                        {"name":"org.example:solo-linux:1.0","rules":[{"action":"allow","os":{"name":"linux"}}],
                         "downloads":{"artifact":{"path":"org/example/solo-linux/1.0/solo-linux-1.0.jar",
                         "sha1":"2222222222222222222222222222222222222222","size":1,
                         "url":"https://example.invalid/solo.jar"}}}
                        """),
                library("""
                        {"name":"org.lwjgl:lwjgl:2.9.4","natives":{"linux":"natives-linux"},
                         "downloads":{"classifiers":{"natives-linux":{
                         "path":"org/lwjgl/lwjgl/2.9.4/lwjgl-2.9.4-natives-linux.jar",
                         "sha1":"3333333333333333333333333333333333333333","size":1,
                         "url":"https://example.invalid/natives.jar"}}}}
                        """),
                library("""
                        {"name":"org.lwjgl:lwjgl:3.3.3:natives-linux",
                         "rules":[{"action":"allow","os":{"name":"linux"}}],
                         "downloads":{"artifact":{"path":"org/lwjgl/lwjgl/3.3.3/lwjgl-3.3.3-natives-linux.jar",
                         "sha1":"4444444444444444444444444444444444444444","size":1,
                         "url":"https://example.invalid/natives3.jar"}}}
                        """));
        ResolvedLibraries resolved = LibraryResolver.resolve(libraries, LINUX);
        assertEquals(3, resolved.classpath().size());
        assertEquals(1, resolved.natives().size());
        assertTrue(resolved.classpath().stream().anyMatch(library -> library.relativePath().contains("comun")));
        assertTrue(resolved.natives().stream().anyMatch(library -> library.relativePath().contains("2.9.4")));
        // Los nativos clasificados modernos van al classpath, no se extraen.
        assertTrue(resolved.classpath().stream().anyMatch(library -> library.relativePath().contains("3.3.3")));
    }

    @Test
    void filtersNativeVariantsByArchitecture() {
        List<Library> libraries = List.of(
                library("""
                        {"name":"io.netty:netty-transport-native-epoll:4.1.115.Final:linux-aarch_64",
                         "rules":[{"action":"allow","os":{"name":"linux"}}],
                         "downloads":{"artifact":{"path":"io/netty/epoll-4.1.115.Final-linux-aarch_64.jar",
                         "sha1":"aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa","size":1,
                         "url":"https://example.invalid/epoll-arm.jar"}}}
                        """),
                library("""
                        {"name":"io.netty:netty-transport-native-epoll:4.1.115.Final:linux-x86_64",
                         "rules":[{"action":"allow","os":{"name":"linux"}}],
                         "downloads":{"artifact":{"path":"io/netty/epoll-4.1.115.Final-linux-x86_64.jar",
                         "sha1":"bbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb","size":1,
                         "url":"https://example.invalid/epoll-x86.jar"}}}
                        """));
        ResolvedLibraries onX86 = LibraryResolver.resolve(libraries, LINUX);
        assertEquals(1, onX86.classpath().size());
        assertTrue(onX86.classpath().get(0).relativePath().contains("linux-x86_64"));

        ResolvedLibraries onArm = LibraryResolver.resolve(libraries,
                new Environment(OperatingSystem.LINUX, "arm64", "6.6", Map.of()));
        assertEquals(1, onArm.classpath().size());
        assertTrue(onArm.classpath().get(0).relativePath().contains("linux-aarch_64"));
    }

    @Test
    void filtersMacosArm64Natives() {
        Environment macX64 = new Environment(OperatingSystem.MACOS, "x86_64", "14.0", Map.of());
        Environment macArm = new Environment(OperatingSystem.MACOS, "arm64", "14.0", Map.of());
        List<Library> libraries = List.of(
                library("""
                        {"name":"org.lwjgl:lwjgl:3.3.3:natives-macos",
                         "rules":[{"action":"allow","os":{"name":"osx"}}],
                         "downloads":{"artifact":{"path":"org/lwjgl/lwjgl/3.3.3/lwjgl-3.3.3-natives-macos.jar",
                         "sha1":"cccccccccccccccccccccccccccccccccccccccc","size":1,
                         "url":"https://example.invalid/lwjgl-macos.jar"}}}
                        """),
                library("""
                        {"name":"org.lwjgl:lwjgl:3.3.3:natives-macos-arm64",
                         "rules":[{"action":"allow","os":{"name":"osx"}}],
                         "downloads":{"artifact":{"path":"org/lwjgl/lwjgl/3.3.3/lwjgl-3.3.3-natives-macos-arm64.jar",
                         "sha1":"dddddddddddddddddddddddddddddddddddddddd","size":1,
                         "url":"https://example.invalid/lwjgl-macos-arm64.jar"}}}
                        """));
        assertEquals(1, LibraryResolver.resolve(libraries, macX64).classpath().size());
        assertTrue(LibraryResolver.resolve(libraries, macX64).classpath().get(0)
                .relativePath().contains("natives-macos.jar"));
        assertEquals(1, LibraryResolver.resolve(libraries, macArm).classpath().size());
        assertTrue(LibraryResolver.resolve(libraries, macArm).classpath().get(0)
                .relativePath().contains("natives-macos-arm64.jar"));
    }

    @Test
    void addsArtifactOfLibrariesWithNativesToClasspath() {
        // Old-format libraries may declare both a real artifact and a natives
        // classifier (vanilla 1.12.2 does this for com.mojang:text2speech).
        // The artifact must stay on the classpath or the client crashes with
        // ClassNotFoundException: com.mojang.text2speech.Narrator.
        List<Library> libraries = List.of(
                library("""
                        {"name":"com.mojang:text2speech:1.10.3","natives":{"linux":"natives-linux"},
                         "downloads":{
                           "artifact":{"path":"com/mojang/text2speech/1.10.3/text2speech-1.10.3.jar",
                             "sha1":"6666666666666666666666666666666666666666","size":1,
                             "url":"https://example.invalid/text2speech.jar"},
                           "classifiers":{"natives-linux":{
                             "path":"com/mojang/text2speech/1.10.3/text2speech-1.10.3-natives-linux.jar",
                             "sha1":"7777777777777777777777777777777777777777","size":1,
                             "url":"https://example.invalid/text2speech-natives.jar"}}}}
                        """));
        ResolvedLibraries resolved = LibraryResolver.resolve(libraries, LINUX);
        assertEquals(1, resolved.classpath().size());
        assertEquals(1, resolved.natives().size());
        assertTrue(resolved.classpath().get(0).relativePath().contains("text2speech-1.10.3.jar"));
        assertTrue(resolved.natives().get(0).relativePath().contains("natives-linux"));
    }

    @Test
    void deniesWindowsOnlyLibraryOnLinux() {
        Library windows = library("""
                {"name":"org.example:win:1.0","rules":[{"action":"allow","os":{"name":"windows"}}],
                 "downloads":{"artifact":{"path":"org/example/win/1.0/win-1.0.jar",
                 "sha1":"5555555555555555555555555555555555555555","size":1,
                 "url":"https://example.invalid/win.jar"}}}
                """);
        ResolvedLibraries resolved = LibraryResolver.resolve(List.of(windows), LINUX);
        assertTrue(resolved.all().isEmpty());
    }

    private static Library library(String json) {
        return Library.parse(JsonParser.parseString(json).getAsJsonObject());
    }
}
