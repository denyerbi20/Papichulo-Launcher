// SPDX-License-Identifier: GPL-3.0-or-later

package dev.chulo.core.version;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

class VersionManifestTest {
    @Test
    void parsesLatestAndVersions() throws IOException {
        VersionManifest manifest = VersionManifest.parse(resource("/manifest.json"));
        assertNotNull(manifest.latest());
        assertEquals("1.21.4", manifest.latest().release());
        assertEquals("25w01a", manifest.latest().snapshot());
        assertEquals(3, manifest.versions().size());
        VersionSummary first = manifest.versions().get(0);
        assertEquals("1.21.4", first.id());
        assertEquals("release", first.type());
        assertEquals(1, first.complianceLevel());
        assertEquals("2024-12-03T10:12:57+00:00", first.releaseTime());
    }

    @Test
    void parsesVersionDetails() throws IOException {
        VersionDetails details = VersionDetails.parse(com.google.gson.JsonParser
                .parseString(resource("/versions/1.21.4.json")).getAsJsonObject());
        assertEquals("1.21.4", details.id());
        assertEquals("net.minecraft.client.main.Main", details.mainClass());
        assertEquals(21, details.javaVersionOrDefault().majorVersion());
        assertEquals("java-runtime-delta", details.javaVersionOrDefault().component());
        assertEquals(2, details.libraries().size());
        assertNotNull(details.arguments());
        assertNotNull(details.logging());
    }

    private static String resource(String path) throws IOException {
        try (InputStream in = VersionManifestTest.class.getResourceAsStream(path)) {
            if (in == null) {
                throw new IOException("Falta el recurso " + path);
            }
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }
}
