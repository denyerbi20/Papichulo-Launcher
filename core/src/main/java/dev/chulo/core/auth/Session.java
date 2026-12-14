// SPDX-License-Identifier: GPL-3.0-or-later

package dev.chulo.core.auth;

/**
 * Sesión para construir la línea de lanzamiento.
 * <p>
 * {@code userType} indica el tipo de autenticación: {@code legacy} (offline), {@code mojang}
 * (cuentas Mojang/Yggdrasil como Ely.by), {@code msa} (Microsoft/Xbox). El juego usa este
 * valor en el argumento {@code --userType}.
 * </p>
 * <p>
 * {@code xuid} es el Xbox User ID (solo para cuentas Microsoft). Se envía como
 * {@code --authXuid} o variable {@code auth_xuid}.
 * </p>
 */
public record Session(
        String username,
        String uuid,
        String accessToken,
        String provider,
        String userType,
        String xuid
) {
    public Session {
        if (username == null || username.isBlank()) {
            throw new IllegalArgumentException("username vacío");
        }
        if (uuid == null || uuid.isBlank()) {
            throw new IllegalArgumentException("uuid vacío");
        }
        accessToken = accessToken == null ? "0" : accessToken;
        provider = provider == null ? "offline" : provider;
        userType = userType == null ? "legacy" : userType;
        xuid = xuid == null ? "0" : xuid;
    }

    /** Constructor compatible con código existente (offline). */
    public Session(String username, String uuid, String accessToken, String provider) {
        this(username, uuid, accessToken, provider, "legacy", "0");
    }

    public String undashedUuid() {
        return uuid.replace("-", "");
    }
}
