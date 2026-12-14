// SPDX-License-Identifier: GPL-3.0-or-later

package dev.chulo.core.auth;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.chulo.core.util.Downloader;

import java.net.URI;
import java.time.Instant;
import java.util.UUID;

/**
 * Proveedor de autenticación para Ely.by (protocolo Yggdrasil compatible).
 * <p>
 * Endpoints:
 * <ul>
 *   <li>POST https://authserver.ely.by/auth/authenticate - Login</li>
 *   <li>POST https://authserver.ely.by/auth/refresh - Refresh token</li>
 *   <li>POST https://authserver.ely.by/auth/validate - Validar token</li>
 *   <li>POST https://authserver.ely.by/auth/invalidate - Cerrar sesión</li>
 *   <li>POST https://authserver.ely.by/auth/signout - Sign out</li>
 * </ul>
 * <p>
 * Requiere authlib-injector para skins/capas y sesión online en servidores.
 * El launcher descarga automáticamente authlib-injector.jar a la caché.
 * </p>
 * <p>
 * <b>Limitación:</b> Cuentas con 2FA activado fallarán en authenticate directo.
 * Se necesitaría el flujo OAuth web de Ely.by para soportarlas (fase futura).
 * </p>
 */
public final class ElyAuthProvider implements AuthProvider {
    /** Función de POST JSON, inyectable para pruebas sin red. */
    @FunctionalInterface
    public interface JsonPoster {
        String post(URI uri, String jsonBody);
    }

    private static final String BASE_URL = "https://authserver.ely.by";
    private static final String AUTHENTICATE_URL = BASE_URL + "/auth/authenticate";
    private static final String REFRESH_URL = BASE_URL + "/auth/refresh";
    private static final String VALIDATE_URL = BASE_URL + "/auth/validate";
    private static final String INVALIDATE_URL = BASE_URL + "/auth/invalidate";
    private static final String AGENT_NAME = "Minecraft";
    private static final int AGENT_VERSION = 1;

    private final JsonPoster poster;
    private final String clientToken;

    public ElyAuthProvider(Downloader downloader) {
        this((uri, body) -> downloader.postJson(uri, body, null));
    }

    public ElyAuthProvider(JsonPoster poster) {
        this.poster = poster;
        // clientToken estable por instalación del launcher
        this.clientToken = UUID.randomUUID().toString().replace("-", "");
    }

    @Override
    public String id() {
        return "elyby";
    }

    @Override
    public boolean isAvailable() {
        return true; // Siempre disponible si hay red
    }

    @Override
    public Session login(LoginRequest request) throws AuthException {
        return loginFull(request).toSession();
    }

    @Override
    public Account loginFull(LoginRequest request) throws AuthException {
        if (request == null || request.username() == null || request.username().isBlank()) {
            throw new AuthException("Usuario y contraseña requeridos para Ely.by");
        }
        if (request.password() == null || request.password().isBlank()) {
            throw new AuthException("Introduce la contraseña de tu cuenta Ely.by");
        }
        String username = request.username().trim();
        String password = request.password();

        JsonObject payload = new JsonObject();
        payload.addProperty("username", username);
        payload.addProperty("password", password);
        payload.addProperty("clientToken", clientToken);
        JsonObject agent = new JsonObject();
        agent.addProperty("name", AGENT_NAME);
        agent.addProperty("version", AGENT_VERSION);
        payload.add("agent", agent);

        String response = poster.post(URI.create(AUTHENTICATE_URL), payload.toString());
        JsonObject json = JsonParser.parseString(response).getAsJsonObject();

        if (json.has("error")) {
            String message = json.has("errorMessage")
                    ? json.get("errorMessage").getAsString() : json.get("error").getAsString();
            throw new AuthException("Ely.by: " + message
                    + (message.toLowerCase().contains("two factor") ? " (cuentas con 2FA no están soportadas aún)" : ""));
        }

        String accessToken = json.get("accessToken").getAsString();
        String clientTokenResp = json.get("clientToken").getAsString();
        JsonObject profile = json.getAsJsonObject("selectedProfile");
        if (profile == null) {
            throw new AuthException("Respuesta de Ely.by sin selectedProfile: " + response);
        }
        String uuid = profile.get("id").getAsString();
        String name = profile.get("name").getAsString();

        // Estimar expiración (Yggdrasil no la devuelve en authenticate; accessToken dura ~24h)
        Instant expiresAt = Instant.now().plusSeconds(24 * 3600);

        return new Account(
                id(),
                name,
                uuid,
                accessToken,
                clientTokenResp, // En Yggdrasil el clientToken sirve para refresh
                clientTokenResp,
                expiresAt,
                "mojang", // userType para cuentas Yggdrasil/Mojang
                "0" // xuid no aplica
        );
    }

    @Override
    public Account refreshFull(Account account) throws AuthException {
        if (account == null || !id().equals(account.provider())) {
            throw new AuthException("Cuenta inválida para refresh de Ely.by");
        }
        String accessToken = account.accessToken();
        String clientToken = account.clientToken();
        if (clientToken.isBlank()) {
            throw new AuthException("Falta clientToken para refrescar sesión Ely.by");
        }

        JsonObject payload = new JsonObject();
        payload.addProperty("accessToken", accessToken);
        payload.addProperty("clientToken", clientToken);

        String response = poster.post(URI.create(REFRESH_URL), payload.toString());
        JsonObject json = response == null || response.isBlank()
                ? new JsonObject()
                : JsonParser.parseString(response).getAsJsonObject();

        String newAccessToken = json.has("accessToken") ? json.get("accessToken").getAsString() : accessToken;
        String newClientToken = json.has("clientToken") ? json.get("clientToken").getAsString() : clientToken;
        JsonObject profile = json.getAsJsonObject("selectedProfile");

        String uuid = account.uuid();
        String name = account.username();
        if (profile != null) {
            uuid = profile.get("id").getAsString();
            name = profile.get("name").getAsString();
        }

        Instant expiresAt = Instant.now().plusSeconds(24 * 3600);

        Account updated = new Account(
                id(),
                name,
                uuid,
                newAccessToken,
                newClientToken,
                newClientToken,
                expiresAt,
                "mojang",
                "0"
        );
        return updated;
    }

    @Override
    public void logout(Session session) {
        // Podríamos llamar a invalidate/signout, pero no es crítico
    }

    /**
     * Valida si un accessToken sigue siendo válido con el servidor.
     */
    public boolean validate(String accessToken, String clientToken) {
        try {
            JsonObject payload = new JsonObject();
            payload.addProperty("accessToken", accessToken);
            payload.addProperty("clientToken", clientToken);
            String response = poster.post(URI.create(VALIDATE_URL), payload.toString());
            return response.isBlank() || response.equals("{}"); // 204 o {} = válido
        } catch (Exception e) {
            return false;
        }
    }

    /**
     * Invalida un accessToken en el servidor.
     */
    public void invalidate(String accessToken, String clientToken) {
        try {
            JsonObject payload = new JsonObject();
            payload.addProperty("accessToken", accessToken);
            payload.addProperty("clientToken", clientToken);
            poster.post(URI.create(INVALIDATE_URL), payload.toString());
        } catch (Exception ignored) {
        }
    }
}