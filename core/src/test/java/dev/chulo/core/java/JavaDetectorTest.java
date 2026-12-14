// SPDX-License-Identifier: GPL-3.0-or-later

package dev.chulo.core.java;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

class JavaDetectorTest {
    @TempDir
    Path temp;

    @Test
    void parsesModernAndLegacyVersions() {
        assertEquals("21.0.5", JavaDetector.parseVersion("openjdk version \"21.0.5\" 2024-10-15"));
        assertEquals(21, JavaDetector.majorOf("21.0.5"));
        assertEquals(8, JavaDetector.majorOf("1.8.0_402"));
        assertEquals(17, JavaDetector.majorOf("17.0.21.1-1"));
        assertEquals(-1, JavaDetector.majorOf("desconocida"));
    }

    @Test
    void resolvesDirectoryAndExecutable() throws IOException {
        Path home = temp.resolve("jdk");
        Path bin = home.resolve("bin");
        Files.createDirectories(bin);
        String name = System.getProperty("os.name", "").toLowerCase().contains("win") ? "java.exe" : "java";
        Path executable = bin.resolve(name);
        Files.createFile(executable);
        assertEquals(executable, JavaDetector.resolveExecutable(home.toString()));
        assertEquals(executable, JavaDetector.resolveExecutable(executable.toString()));
        if (!System.getProperty("os.name", "").toLowerCase().contains("win")) {
            assertNotNull(JavaDetector.resolveExecutable("java"));
        }
    }
}
