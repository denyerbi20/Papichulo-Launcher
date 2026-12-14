// SPDX-License-Identifier: GPL-3.0-or-later

package dev.chulo.core.auth;

import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class OfflineAuthProviderTest {
    private final OfflineAuthProvider provider = new OfflineAuthProvider();

    @Test
    void uuidIsStableAndMatchesMojangOfflineFormula() {
        Session first = provider.login(new LoginRequest("Steve"));
        Session second = provider.login(new LoginRequest("Steve"));
        assertEquals(first.uuid(), second.uuid());
        assertEquals(32, first.uuid().length());
        UUID expected = UUID.nameUUIDFromBytes("OfflinePlayer:Steve".getBytes(java.nio.charset.StandardCharsets.UTF_8));
        assertEquals(expected.toString().replace("-", ""), first.uuid());
        assertEquals("offline", first.provider());
        assertEquals("0", first.accessToken());
        assertEquals("legacy", first.userType());
        assertEquals("0", first.xuid());
    }

    @Test
    void rejectsInvalidNames() {
        assertThrows(AuthException.class, () -> provider.login(new LoginRequest("")));
        assertThrows(AuthException.class, () -> provider.login(new LoginRequest("nombre con espacios")));
        assertThrows(AuthException.class, () -> provider.login(new LoginRequest("a".repeat(17))));
    }
}
