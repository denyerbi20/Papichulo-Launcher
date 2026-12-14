// SPDX-License-Identifier: GPL-3.0-or-later

package dev.chulo.core.auth;

/**
 * Petición de inicio de sesión.
 * En modo offline solo se usa {@code username}; Ely.by requiere además {@code password}.
 */
public record LoginRequest(String username, String password) {
    /** Constructor para autenticación offline (sin contraseña). */
    public LoginRequest(String username) {
        this(username, null);
    }

    public LoginRequest {
        password = password == null ? "" : password;
    }
}