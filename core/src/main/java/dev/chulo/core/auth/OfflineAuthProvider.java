// SPDX-License-Identifier: GPL-3.0-or-later

package dev.chulo.core.auth;

import java.nio.charset.StandardCharsets;
import java.util.UUID;

/** Autenticación offline: UUID estable derivado del nombre, sin red ni credenciales. */
public final class OfflineAuthProvider implements AuthProvider {
    private static final String PREFIX = "OfflinePlayer:";

    @Override
    public String id() {
        return "offline";
    }

    @Override
    public boolean isAvailable() {
        return true;
    }

    @Override
    public Session login(LoginRequest request) {
        String username = request == null ? null : request.username();
        if (username == null || !username.matches("[A-Za-z0-9_]{1,16}")) {
            throw new AuthException("Nombre offline inválido: usa de 1 a 16 caracteres [A-Za-z0-9_]");
        }
        UUID uuid = UUID.nameUUIDFromBytes((PREFIX + username).getBytes(StandardCharsets.UTF_8));
        return new Session(username, uuid.toString().replace("-", ""), "0", id(), "legacy", "0");
    }

    @Override
    public Session refresh(Session session) {
        return session; // Offline no expira
    }

    @Override
    public void logout(Session session) {
        // Sin efecto
    }
}
