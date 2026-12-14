// SPDX-License-Identifier: GPL-3.0-or-later

package dev.chulo.core.auth;

import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ElyAuthProviderTest {
    @Test
    void loginMapsYggdrasilResponseToAccount() {
        AtomicReference<String> path = new AtomicReference<>();
        AtomicReference<String> body = new AtomicReference<>();
        ElyAuthProvider provider = new ElyAuthProvider((uri, json) -> {
            path.set(uri.getPath());
            body.set(json);
            return "{\"accessToken\":\"access-1\",\"clientToken\":\"client-1\","
                    + "\"selectedProfile\":{\"id\":\"uuid-1\",\"name\":\"Steve\"}}";
        });

        Account account = provider.loginFull(new LoginRequest("Steve", "secret"));

        assertEquals("/auth/authenticate", path.get());
        assertTrue(body.get().contains("\"username\":\"Steve\""));
        assertTrue(body.get().contains("\"password\":\"secret\""));
        assertEquals("elyby", account.provider());
        assertEquals("Steve", account.username());
        assertEquals("uuid-1", account.uuid());
        assertEquals("access-1", account.accessToken());
        assertEquals("client-1", account.clientToken());
        assertEquals("mojang", account.userType());
        assertTrue(account.expiresAt().isAfter(Instant.now()));
    }

    @Test
    void loginRequiresPassword() {
        ElyAuthProvider provider = new ElyAuthProvider((uri, json) -> "{}");
        assertThrows(AuthException.class, () -> provider.loginFull(new LoginRequest("Steve")));
        assertThrows(AuthException.class, () -> provider.loginFull(new LoginRequest("Steve", " ")));
    }

    @Test
    void loginSurfacesServerError() {
        ElyAuthProvider provider = new ElyAuthProvider((uri, json) ->
                "{\"error\":\"ForbiddenOperationException\",\"errorMessage\":\"Invalid credentials\"}");
        AuthException error = assertThrows(AuthException.class,
                () -> provider.loginFull(new LoginRequest("Steve", "bad")));
        assertTrue(error.getMessage().contains("Invalid credentials"));
    }

    @Test
    void refreshUsesClientTokenAndUpdatesAccessToken() {
        AtomicReference<String> body = new AtomicReference<>();
        ElyAuthProvider provider = new ElyAuthProvider((uri, json) -> {
            body.set(json);
            return "{\"accessToken\":\"fresh\",\"clientToken\":\"client-1\","
                    + "\"selectedProfile\":{\"id\":\"uuid-1\",\"name\":\"Steve\"}}";
        });
        Account account = new Account("elyby", "Steve", "uuid-1", "old", "client-1",
                "client-1", Instant.now().minusSeconds(10), "mojang", "0");

        Account refreshed = provider.refreshFull(account);

        assertTrue(body.get().contains("\"accessToken\":\"old\""));
        assertTrue(body.get().contains("\"clientToken\":\"client-1\""));
        assertEquals("fresh", refreshed.accessToken());
        assertEquals("mojang", refreshed.userType());
        assertTrue(refreshed.expiresAt().isAfter(Instant.now()));
    }

    @Test
    void accountNeedsRefreshOnlyWhenExpiredAndRefreshable() {
        Account offline = Account.offline("Steve", "uuid-1");
        assertFalse(offline.needsRefresh());

        Account expired = new Account("elyby", "Steve", "uuid-1", "t", "r", "c",
                Instant.now().minusSeconds(60), "mojang", "0");
        assertTrue(expired.needsRefresh());

        Account fresh = new Account("elyby", "Steve", "uuid-1", "t", "r", "c",
                Instant.now().plusSeconds(3600), "mojang", "0");
        assertFalse(fresh.needsRefresh());
    }
}