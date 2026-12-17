// SPDX-License-Identifier: GPL-3.0-or-later

package dev.chulo.core.auth;

import com.google.gson.JsonParseException;
import dev.chulo.core.config.ChuloPaths;
import dev.chulo.core.util.AtomicFiles;
import dev.chulo.core.util.Json;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;

/**
 * Almacén de cuentas persistentes en {@code <minecraft>/accounts.json}.
 * <p>
 * El archivo tiene permisos 0600 (solo lectura/escritura del propietario).
 * Nunca se guardan contraseñas, solo tokens y metadatos.
 * </p>
 */
public final class AccountStore {
    private static final Logger LOG = LoggerFactory.getLogger(AccountStore.class);

    private final ChuloPaths paths;

    public AccountStore(ChuloPaths paths) {
        this.paths = paths;
    }

    public List<Account> list() {
        Path file = accountsFile();
        if (!Files.isRegularFile(file)) {
            return List.of();
        }
        List<Account> accounts = new ArrayList<>();
        try {
            String json = Files.readString(file, StandardCharsets.UTF_8);
            if (json.isBlank()) {
                return List.of();
            }
            Account[] array = Json.GSON.fromJson(json, Account[].class);
            if (array != null) {
                for (Account acc : array) {
                    if (acc != null) {
                        accounts.add(acc);
                    }
                }
            }
        } catch (IOException | JsonParseException | IllegalStateException e) {
            LOG.warn("No se pudo leer accounts.json: {}", e.getMessage());
        }
        accounts.sort(Comparator.comparing(Account::username, String.CASE_INSENSITIVE_ORDER));
        return accounts;
    }

    public Optional<Account> findByProviderAndUuid(String provider, String uuid) {
        if (provider == null || uuid == null) {
            return Optional.empty();
        }
        return list().stream()
                .filter(a -> provider.equals(a.provider()) && uuid.equals(a.uuid()))
                .findFirst();
    }

    public Optional<Account> findByProviderAndUsername(String provider, String username) {
        if (provider == null || username == null) {
            return Optional.empty();
        }
        return list().stream()
                .filter(a -> provider.equals(a.provider()) && username.equalsIgnoreCase(a.username()))
                .findFirst();
    }

    public void save(Account account) {
        if (account == null) {
            throw new AuthException("Cuenta nula");
        }
        List<Account> accounts = new ArrayList<>(list());
        accounts.removeIf(a -> account.provider().equals(a.provider()) && account.uuid().equals(a.uuid()));
        accounts.add(account);
        writeAccounts(accounts);
    }

    public void delete(String provider, String uuid) {
        List<Account> accounts = new ArrayList<>(list());
        boolean removed = accounts.removeIf(a -> provider.equals(a.provider()) && uuid.equals(a.uuid()));
        if (removed) {
            writeAccounts(accounts);
        }
    }

    private Path accountsFile() {
        return paths.accountsFile();
    }

    private void writeAccounts(List<Account> accounts) {
        try {
            String json = Json.GSON.toJson(accounts) + System.lineSeparator();
            Path file = accountsFile();
            Files.createDirectories(file.getParent());
            // Escribir con permisos restrictivos (0600)
            AtomicFiles.writeString(file, json);
            try {
                Files.setPosixFilePermissions(file, java.nio.file.attribute.PosixFilePermissions.fromString("rw-------"));
            } catch (UnsupportedOperationException | IOException ignored) {
                // Windows o FS sin POSIX: ignorar
            }
        } catch (IOException e) {
            throw new AuthException("No se pudo guardar accounts.json: " + e.getMessage(), e);
        }
    }
}