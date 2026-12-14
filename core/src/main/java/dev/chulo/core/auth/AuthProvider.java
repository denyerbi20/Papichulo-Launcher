// SPDX-License-Identifier: GPL-3.0-or-later

package dev.chulo.core.auth;

/** Proveedor de autenticación. Microsoft se añadirá como segunda implementación. */
public interface AuthProvider {
    String id();

    boolean isAvailable();

    /**
     * Inicia sesión y devuelve una sesión básica.
     * Para persistir tokens completos (clientToken, expiresAt), sobrescribir
     * {@link #loginFull(LoginRequest)}.
     */
    Session login(LoginRequest request) throws AuthException;

    /**
     * Inicia sesión y devuelve la cuenta completa con todos los tokens.
     * Por defecto construye una Account mínima desde la Session.
     */
    default Account loginFull(LoginRequest request) throws AuthException {
        Session session = login(request);
        return new Account(
                id(),
                session.username(),
                session.uuid(),
                session.accessToken(),
                "",
                "",
                java.time.Instant.EPOCH,
                session.userType(),
                session.xuid()
        );
    }

    /**
     * Refresca la sesión usando solo la sesión (compatibilidad).
     * Implementaciones que necesiten clientToken/refreshToken deben sobrescribir
     * {@link #refresh(Account)}.
     */
    default Session refresh(Session session) throws AuthException {
        throw new AuthException("Refresh no implementado para " + id());
    }

    /**
     * Refresca la sesión usando la cuenta completa (incluye clientToken, refreshToken).
     * Por defecto delega en {@link #refresh(Session)}.
     */
    default Session refresh(Account account) throws AuthException {
        return refresh(account.toSession());
    }

    /**
     * Refresca y devuelve la cuenta completa actualizada (tokens y expiración).
     * Por defecto conserva los metadatos de la cuenta original.
     */
    default Account refreshFull(Account account) throws AuthException {
        Session session = refresh(account);
        return new Account(
                account.provider(),
                session.username(),
                session.uuid(),
                session.accessToken(),
                account.refreshToken(),
                account.clientToken(),
                account.expiresAt(),
                session.userType(),
                session.xuid()
        );
    }

    void logout(Session session);
}
