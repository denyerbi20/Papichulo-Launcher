// SPDX-License-Identifier: GPL-3.0-or-later

package dev.chulo.core.version;

import com.google.gson.JsonParseException;
import dev.chulo.core.config.ChuloPaths;
import dev.chulo.core.util.AtomicFiles;
import dev.chulo.core.util.DownloadException;
import dev.chulo.core.util.Downloader;
import dev.chulo.core.util.ProgressListener;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

/** Acceso al manifiesto v2 y a los detalles de cada versión, con caché local. */
public final class VersionService {
    private static final Logger LOG = LoggerFactory.getLogger(VersionService.class);
    private static final Duration MANIFEST_TTL = Duration.ofMinutes(10);

    private final ChuloPaths paths;
    private final Downloader downloader;
    private VersionManifest cachedManifest;

    public VersionService(ChuloPaths paths, Downloader downloader) {
        this.paths = paths;
        this.downloader = downloader;
    }

    public VersionManifest manifest(boolean refresh) {
        if (!refresh && cachedManifest != null) {
            return cachedManifest;
        }
        Path file = paths.cacheDir().resolve("version_manifest_v2.json");
        if (!refresh && isFresh(file, MANIFEST_TTL)) {
            Optional<VersionManifest> local = readManifest(file);
            if (local.isPresent()) {
                cachedManifest = local.get();
                return cachedManifest;
            }
        }
        try {
            String json = downloader.fetchString(MojangUrls.VERSION_MANIFEST_V2, null, ProgressListener.NOOP);
            AtomicFiles.writeString(file, json);
            cachedManifest = VersionManifest.parse(json);
            return cachedManifest;
        } catch (DownloadException e) {
            Optional<VersionManifest> local = readManifest(file);
            if (local.isPresent()) {
                LOG.warn("No se pudo actualizar el manifiesto ({}); se usa la copia local", e.getMessage());
                cachedManifest = local.get();
                return cachedManifest;
            }
            throw e;
        } catch (IOException e) {
            throw new DownloadException("No se pudo guardar el manifiesto de versiones: " + e.getMessage(), e);
        }
    }

    public List<VersionSummary> versions() {
        return manifest(false).versions();
    }

    public String latestRelease() {
        VersionManifest manifest = manifest(false);
        if (manifest.latest() == null || manifest.latest().release() == null) {
            throw new VersionNotFoundException("El manifiesto no declara una versión release reciente");
        }
        return manifest.latest().release();
    }

    public VersionSummary summary(String id) {
        return manifest(false).versions().stream()
                .filter(version -> version.id().equals(id))
                .findFirst()
                .orElseThrow(() -> new VersionNotFoundException(
                        "La versión '" + id + "' no está en el manifiesto de Mojang"));
    }

    public VersionDetails details(String id) {
        Path file = paths.versionFile(id);
        if (Files.isRegularFile(file)) {
            return parseFile(file);
        }
        VersionSummary summary = summary(id);
        if (summary.url() == null) {
            throw new VersionNotFoundException("La versión '" + id + "' no tiene URL de detalle");
        }
        try {
            String json = downloader.fetchString(java.net.URI.create(summary.url()), summary.sha1(),
                    ProgressListener.NOOP);
            AtomicFiles.writeString(file, json);
            return VersionDetails.parse(com.google.gson.JsonParser.parseString(json).getAsJsonObject());
        } catch (IOException e) {
            throw new DownloadException("No se pudo guardar el detalle de " + id + ": " + e.getMessage(), e);
        }
    }

    /** Versiones instaladas localmente en {@code <gameDirectory>/versions/<id>/<id>.json}. */
    public List<VersionSummary> localVersions() {
        Path root = paths.versionsDir();
        if (!Files.isDirectory(root)) {
            return List.of();
        }
        List<VersionSummary> local = new java.util.ArrayList<>();
        try (var stream = Files.list(root)) {
            stream.filter(Files::isDirectory).forEach(dir -> {
                String id = dir.getFileName().toString();
                Path file = dir.resolve(id + ".json");
                if (!Files.isRegularFile(file)) {
                    return;
                }
                try {
                    String json = Files.readString(file, StandardCharsets.UTF_8);
                    com.google.gson.JsonObject rootJson = com.google.gson.JsonParser.parseString(json)
                            .getAsJsonObject();
                    String type = rootJson.has("type") && !rootJson.get("type").isJsonNull()
                            ? rootJson.get("type").getAsString() : "local";
                    local.add(new VersionSummary(id, type, null, null, null, 0));
                } catch (IOException | JsonParseException | IllegalStateException e) {
                    LOG.warn("Versión local ignorada {}: {}", file, e.getMessage());
                }
            });
        } catch (IOException e) {
            LOG.warn("No se pudieron listar las versiones locales: {}", e.getMessage());
        }
        local.sort((a, b) -> a.id().compareToIgnoreCase(b.id()));
        return local;
    }

    /** ¿Existe un JSON de versión local (instalación manual de un loader incluida)? */
    public boolean isLocal(String id) {
        return id != null && isSafeVersionId(id) && Files.isRegularFile(paths.versionFile(id));
    }

    /** Valida un ID de versión para evitar rutas fuera de {@code versions/}. */
    public static boolean isSafeVersionId(String id) {
        return id != null && id.matches("[A-Za-z0-9][A-Za-z0-9._+\\-]{0,127}");
    }

    private Optional<VersionManifest> readManifest(Path file) {
        if (!Files.isRegularFile(file)) {
            return Optional.empty();
        }
        try {
            String json = Files.readString(file, StandardCharsets.UTF_8);
            return Optional.of(VersionManifest.parse(json));
        } catch (IOException | JsonParseException | IllegalStateException e) {
            LOG.warn("Manifiesto local inválido: {}", e.getMessage());
            return Optional.empty();
        }
    }

    private VersionDetails parseFile(Path file) {
        try {
            String json = Files.readString(file, StandardCharsets.UTF_8);
            return VersionDetails.parse(com.google.gson.JsonParser.parseString(json).getAsJsonObject());
        } catch (IOException | JsonParseException | IllegalStateException e) {
            throw new VersionNotFoundException("Detalle de versión inválido: " + file + " (" + e.getMessage() + ")", e);
        }
    }

    private static boolean isFresh(Path file, Duration ttl) {
        try {
            return Files.isRegularFile(file)
                    && Files.getLastModifiedTime(file).toInstant().isAfter(Instant.now().minus(ttl));
        } catch (IOException e) {
            return false;
        }
    }
}
