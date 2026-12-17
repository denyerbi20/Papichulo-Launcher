// SPDX-License-Identifier: GPL-3.0-or-later

package dev.chulo.core.auth;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import dev.chulo.core.config.ChuloPaths;
import dev.chulo.core.util.Downloader;
import dev.chulo.core.util.Json;
import dev.chulo.core.util.ProgressListener;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;

/**
 * Gestión del JAR de authlib-injector necesario para cuentas Ely.by.
 * <p>
 * authlib-injector permite que el cliente de Minecraft use servidores de
 * autenticación alternativos (Yggdrasil) como Ely.by, cargando skins, capas y
 * validando la sesión en servidores online.
 * </p>
 * <p>
 * El JAR se descarga a {@code <minecraft>/cache/authlib-injector.jar} y se añade
 * al lanzamiento como {@code -javaagent:...=https://authserver.ely.by/api/authlib-injector}.
 * </p>
 * <p>
 * El nombre del asset cambia con cada versión (p. ej. {@code authlib-injector-1.2.8.jar}),
 * por lo que una URL fija {@code .../latest/download/authlib-injector.jar} devuelve 404.
 * En su lugar se consulta la API oficial de artefactos, que publica el nombre actual y
 * el checksum SHA-256, con la API de releases de GitHub como respaldo.
 * </p>
 */
public final class AuthlibInjector {
    private static final Logger LOG = LoggerFactory.getLogger(AuthlibInjector.class);

    /** API oficial de artefactos: publica version, download_url y checksums. */
    private static final String ARTIFACT_API =
            "https://authlib-injector.yushi.moe/artifact/latest.json";

    /** Respaldo: API de releases de GitHub. */
    private static final String GITHUB_API =
            "https://api.github.com/repos/yushijinhun/authlib-injector/releases/latest";

    /** Endpoint de API que el cliente usará para resolver skins/sesiones de Ely.by. */
    public static final String ELY_API_URL = "https://authserver.ely.by/api/authlib-injector";

    /** Tamaño mínimo para considerar que la descarga es válida (evita HTML de error). */
    private static final long MIN_VALID_SIZE = 100_000;

    private final ChuloPaths paths;
    private final Downloader downloader;

    public AuthlibInjector(ChuloPaths paths, Downloader downloader) {
        this.paths = paths;
        this.downloader = downloader;
    }

    /** Ruta local del JAR. */
    public Path jarPath() {
        return paths.cacheDir().resolve("authlib-injector.jar");
    }

    /**
     * Devuelve la ruta del JAR, descargándolo si no existe o está corrupto.
     *
     * @throws AuthException si no se puede descargar o el archivo no es válido.
     */
    public Path ensure(ProgressListener listener) {
        Path jar = jarPath();
        if (isValid(jar)) {
            return jar;
        }
        Artifact artifact = resolveArtifact(listener);
        LOG.info("Descargando authlib-injector {} desde {}", artifact.version(), artifact.url());
        try {
            Files.createDirectories(jar.getParent());
            downloader.download(URI.create(artifact.url()), jar, null, 0, listener);
        } catch (IOException | RuntimeException e) {
            throw new AuthException("No se pudo descargar authlib-injector: " + e.getMessage(), e);
        }
        if (!isValid(jar)) {
            throw new AuthException("authlib-injector descargado no es válido (archivo vacío o HTML): " + jar);
        }
        if (artifact.sha256() != null && !artifact.sha256().isBlank()) {
            String actual = sha256(jar);
            if (!artifact.sha256().equalsIgnoreCase(actual)) {
                try {
                    Files.deleteIfExists(jar);
                } catch (IOException ignored) {
                    // Deja el archivo para que la próxima ejecución lo revalide.
                }
                throw new AuthException("authlib-injector descargado con checksum incorrecto: "
                        + actual + " (esperado " + artifact.sha256() + ")");
            }
        }
        return jar;
    }

    /**
     * Argumento JVM {@code -javaagent:...} para lanzar con Ely.by.
     */
    public String javaAgentArgument(Path jar) {
        return "-javaagent:" + jar.toAbsolutePath() + "=" + ELY_API_URL;
    }

    /** Resuelve la URL y el checksum del último release publicado. */
    private Artifact resolveArtifact(ProgressListener listener) {
        try {
            String body = downloader.fetchString(URI.create(ARTIFACT_API), null, listener);
            JsonObject json = Json.parseObject(body);
            String url = stringOrNull(json, "download_url");
            String version = stringOrNull(json, "version");
            String sha256 = null;
            if (json.has("checksums") && json.get("checksums").isJsonObject()) {
                sha256 = stringOrNull(json.getAsJsonObject("checksums"), "sha256");
            }
            if (url != null && !url.isBlank()) {
                return new Artifact(url, version, sha256);
            }
            LOG.warn("La API de authlib-injector no devolvió download_url; se usa GitHub");
        } catch (RuntimeException e) {
            LOG.warn("No se pudo consultar la API de authlib-injector ({}); se usa GitHub", e.getMessage());
        }
        return resolveFromGitHub(listener);
    }

    /** Respaldo mediante la API de releases de GitHub. */
    private Artifact resolveFromGitHub(ProgressListener listener) {
        try {
            String body = downloader.fetchString(URI.create(GITHUB_API), null, listener);
            JsonObject json = Json.parseObject(body);
            String version = stringOrNull(json, "tag_name");
            JsonArray assets = json.has("assets") && json.get("assets").isJsonArray()
                    ? json.getAsJsonArray("assets") : new JsonArray();
            for (JsonElement element : assets) {
                if (!element.isJsonObject()) {
                    continue;
                }
                JsonObject asset = element.getAsJsonObject();
                String name = stringOrNull(asset, "name");
                String url = stringOrNull(asset, "browser_download_url");
                if (name != null && name.endsWith(".jar") && url != null && !url.isBlank()) {
                    return new Artifact(url, version, null);
                }
            }
        } catch (RuntimeException e) {
            throw new AuthException("No se pudo resolver la descarga de authlib-injector: "
                    + e.getMessage(), e);
        }
        throw new AuthException("No se encontró un asset .jar en el último release de authlib-injector");
    }

    private static String stringOrNull(JsonObject json, String key) {
        return json.has(key) && !json.get(key).isJsonNull() ? json.get(key).getAsString() : null;
    }

    private static boolean isValid(Path jar) {
        try {
            return Files.isRegularFile(jar) && Files.size(jar) >= MIN_VALID_SIZE && isZip(jar);
        } catch (IOException e) {
            return false;
        }
    }

    /** Comprueba la firma ZIP/JAR para descartar páginas de error guardadas como .jar. */
    private static boolean isZip(Path jar) throws IOException {
        byte[] header = new byte[2];
        try (var in = Files.newInputStream(jar)) {
            if (in.read(header) != header.length) {
                return false;
            }
        }
        return header[0] == 'P' && header[1] == 'K';
    }

    private static String sha256(Path file) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] data = Files.readAllBytes(file);
            byte[] hash = digest.digest(data);
            StringBuilder sb = new StringBuilder(hash.length * 2);
            for (byte b : hash) {
                sb.append(String.format("%02x", b));
            }
            return sb.toString();
        } catch (IOException | NoSuchAlgorithmException e) {
            throw new IllegalStateException("No se pudo calcular SHA-256: " + e.getMessage(), e);
        }
    }

    /** Artefacto resuelto para descargar. */
    private record Artifact(String url, String version, String sha256) {
    }
}
