// SPDX-License-Identifier: GPL-3.0-or-later

package dev.chulo.core.auth;

import dev.chulo.core.config.ChuloPaths;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AuthServiceTest {
    @TempDir
    Path temp;

    @Test
    void offlineLoginPersistsAndRestoresSession() {
        AccountStore store = new AccountStore(new ChuloPaths(temp));
        AuthService auth = new AuthService(store);

        Account account = auth.login("offline", new LoginRequest("Steve"));
        assertEquals("offline", account.provider());
        assertEquals(1, store.list().size());

        Session session = auth.sessionFor(store.list().get(0));
        assertEquals("Steve", session.username());
        assertEquals("legacy", session.userType());
        assertEquals("offline", session.provider());
    }

    @Test
    void unknownProviderFails() {
        AuthService auth = new AuthService(new AccountStore(new ChuloPaths(temp)));
        assertThrows(AuthException.class, () -> auth.login("nope", new LoginRequest("Steve")));
        assertFalse(auth.hasProvider("nope"));
    }

    @Test
    void logoutRemovesAccount() {
        AccountStore store = new AccountStore(new ChuloPaths(temp));
        AuthService auth = new AuthService(store);
        Account account = auth.login("offline", new LoginRequest("Steve"));

        auth.logout(account);

        assertTrue(store.list().isEmpty());
    }

    @Test
    void offlineAccountNeverNeedsRefresh() {
        AccountStore store = new AccountStore(new ChuloPaths(temp));
        AuthService auth = new AuthService(store);
        Account account = auth.login("offline", new LoginRequest("Steve"));

        assertEquals(account, auth.refreshIfNeeded(account));
    }
}