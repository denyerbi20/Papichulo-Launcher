// SPDX-License-Identifier: GPL-3.0-or-later

package dev.chulo.core.auth;

import dev.chulo.core.config.ChuloPaths;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermission;
import java.time.Instant;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AccountStoreTest {
    @TempDir
    Path temp;

    @Test
    void savesAndReloadsAccounts() {
        ChuloPaths paths = new ChuloPaths(temp);
        AccountStore store = new AccountStore(paths);

        Account account = new Account("elyby", "Notch", "abc123", "token",
                "refresh", "client", Instant.parse("2030-01-01T00:00:00Z"), "mojang", "0");
        store.save(account);

        // New store instance reads from disk.
        AccountStore reloaded = new AccountStore(paths);
        assertEquals(1, reloaded.list().size());
        assertTrue(reloaded.findByProviderAndUuid("elyby", "abc123").isPresent());
        assertTrue(reloaded.findByProviderAndUsername("elyby", "notch").isPresent());
        assertEquals("token", reloaded.findByProviderAndUuid("elyby", "abc123").orElseThrow().accessToken());
    }

    @Test
    void savingSameAccountReplacesIt() {
        AccountStore store = new AccountStore(new ChuloPaths(temp));
        store.save(Account.offline("Steve", "uuid-1"));
        store.save(new Account("offline", "Steve", "uuid-1", "new", "", "",
                Instant.EPOCH, "legacy", "0"));

        assertEquals(1, store.list().size());
        assertEquals("new", store.list().get(0).accessToken());
    }

    @Test
    void deletesByProviderAndUuid() {
        AccountStore store = new AccountStore(new ChuloPaths(temp));
        store.save(Account.offline("Steve", "uuid-1"));
        store.save(Account.offline("Alex", "uuid-2"));

        store.delete("offline", "uuid-1");
        assertEquals(1, store.list().size());
        assertFalse(store.findByProviderAndUuid("offline", "uuid-1").isPresent());
    }

    @Test
    void accountsFileIsOwnerOnlyOnPosix() throws Exception {
        ChuloPaths paths = new ChuloPaths(temp);
        AccountStore store = new AccountStore(paths);
        store.save(Account.offline("Steve", "uuid-1"));

        Path file = paths.accountsFile();
        assertTrue(Files.isRegularFile(file));
        if (Files.getFileStore(file).supportsFileAttributeView("posix")) {
            Set<PosixFilePermission> perms = Files.getPosixFilePermissions(file);
            assertEquals(Set.of(PosixFilePermission.OWNER_READ,
                    PosixFilePermission.OWNER_WRITE), perms);
        }
    }
}