// SPDX-License-Identifier: GPL-3.0-or-later

package dev.chulo.core.auth;

import java.time.Instant;

/**
 * Cuenta persistente global. Se guarda en {@code <minecraft>/accounts.json}.
 * <p>
 * Nunca contiene contraseñas. Solo tokens y metadatos necesarios para
 * refrescar y lanzar el juego.
 * </p>
 */
public record Account(
        String provider,
        String username,
        String uuid,
        String accessToken,
        String refreshToken,
        String clientToken,
        Instant expiresAt,
        String userType,
        String xuid
) {
    public Account {
        if (provider == null || provider.isBlank()) {
            throw new IllegalArgumentException("provider vacío");
        }
        if (username == null || username.isBlank()) {
            throw new IllegalArgumentException("username vacío");
        }
        if (uuid == null || uuid.isBlank()) {
            throw new IllegalArgumentException("uuid vacío");
        }
        accessToken = accessToken == null ? "0" : accessToken;
        refreshToken = refreshToken == null ? "" : refreshToken;
        clientToken = clientToken == null ? "" : clientToken;
        expiresAt = expiresAt == null ? Instant.EPOCH : expiresAt;
        userType = userType == null ? "legacy" : userType;
        xuid = xuid == null ? "0" : xuid;
    }

    /**
     * Crea una cuenta offline (sin tokens reales).
     */
    public static Account offline(String username, String uuid) {
        return new Account("offline", username, uuid, "0", "", "", Instant.EPOCH, "legacy", "0");
    }

    /**
     * Devuelve true si el accessToken ha expirado y hay refreshToken para renovar.
     */
    public boolean needsRefresh() {
        return !refreshToken.isBlank() && Instant.now().isAfter(expiresAt.minusSeconds(60));
    }

    /**
     * Convierte la cuenta persistente en una sesión transitoria para lanzar.
     */
    public Session toSession() {
        return new Session(username, uuid, accessToken, provider, userType, xuid);
    }
}