// SPDX-License-Identifier: GPL-3.0-or-later

package dev.chulo.core.util;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SlugsTest {
    @Test
    void normalizesNames() {
        assertEquals("1-8-9-forge-n", Slugs.slug("1.8.9 Forge ñ"));
        assertEquals("instancia", Slugs.slug("!!!"));
        assertTrue(Slugs.slug("x".repeat(100)).length() <= 40);
    }

    @Test
    void stableIdIsDeterministicAndSafe() {
        String first = Slugs.stableId("Mi perfil", "Mi perfil", "/tmp/a", "1.8.9");
        String second = Slugs.stableId("Mi perfil", "Mi perfil", "/tmp/a", "1.8.9");
        assertEquals(first, second);
        assertTrue(Slugs.isSafeId(first));
        assertNotEquals(first, Slugs.stableId("Mi perfil", "Mi perfil", "/tmp/b", "1.8.9"));
    }

    @Test
    void rejectsUnsafeIds() {
        assertFalse(Slugs.isSafeId("../fuera"));
        assertFalse(Slugs.isSafeId("Nombre con espacios"));
        assertFalse(Slugs.isSafeId(""));
        assertTrue(Slugs.isSafeId("ok-123"));
    }
}
