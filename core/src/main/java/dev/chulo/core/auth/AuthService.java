// SPDX-License-Identifier: GPL-3.0-or-later

package dev.chulo.core.auth;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

/**
 * Registro y orquestación de proveedores de autenticación.
 * <p>
 * Mantiene un mapa {@code id -> AuthProvider} y expone operaciones de alto nivel:
 * login, refresh (si el token ha expirado) y logout.
 * </p>
 */
public final class AuthService {
    private final Map<String, AuthProvider> providers = new HashMap<>();
    private final AccountStore accountStore;

    public AuthService(AccountStore accountStore) {
        this.accountStore = accountStore;
        // Registrar proveedor offline por defecto
        register(new OfflineAuthProvider());
    }

    public void register(AuthProvider provider) {
        if (provider == null || provider.id() == null || provider.id().isBlank()) {
            throw new AuthException("Proveedor inválido: id nulo o vacío");
        }
        providers.put(provider.id(), provider);
    }

    public Optional<AuthProvider> get(String providerId) {
        return Optional.ofNullable(providers.get(providerId));
    }

    public boolean hasProvider(String providerId) {
        return providers.containsKey(providerId);
    }

    /**
     * Inicia sesión y persiste la cuenta resultante.
     */
    public Account login(String providerId, LoginRequest request) throws AuthException {
        AuthProvider provider = providers.get(providerId);
        if (provider == null) {
            throw new AuthException("Proveedor desconocido: " + providerId);
        }
        if (!provider.isAvailable()) {
            throw new AuthException("Proveedor no disponible: " + providerId);
        }
        Account account = provider.loginFull(request);
        accountStore.save(account);
        return account;
    }

    /**
     * Refresca la sesión si el token ha expirado y hay refreshToken disponible.
     * Devuelve la cuenta actualizada (o la misma si no hacía falta refrescar).
     */
    public Account refreshIfNeeded(Account account) throws AuthException {
        if (account == null) {
            throw new AuthException("Cuenta nula");
        }
        AuthProvider provider = providers.get(account.provider());
        if (provider == null) {
            throw new AuthException("Proveedor no registrado: " + account.provider());
        }
        if (!account.needsRefresh()) {
            return account;
        }
        Account updated = provider.refreshFull(account);
        accountStore.save(updated);
        return updated;
    }

    /**
     * Cierra sesión y elimina la cuenta del almacén.
     */
    public void logout(Account account) {
        if (account == null) {
            return;
        }
        AuthProvider provider = providers.get(account.provider());
        if (provider != null) {
            provider.logout(account.toSession());
        }
        accountStore.delete(account.provider(), account.uuid());
    }

    /**
     * Obtiene una sesión válida para lanzar, refrescando si es necesario.
     */
    public Session sessionFor(Account account) throws AuthException {
        Account fresh = refreshIfNeeded(account);
        return fresh.toSession();
    }
}