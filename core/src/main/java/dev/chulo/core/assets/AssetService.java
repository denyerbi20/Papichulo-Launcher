// SPDX-License-Identifier: GPL-3.0-or-later

package dev.chulo.core.assets;

import dev.chulo.core.ChuloException;
import dev.chulo.core.config.ChuloPaths;
import dev.chulo.core.config.Settings;
import dev.chulo.core.util.AtomicFiles;
import dev.chulo.core.util.DownloadTask;
import dev.chulo.core.util.Downloader;
import dev.chulo.core.util.ProgressEvent;
import dev.chulo.core.util.ProgressListener;
import dev.chulo.core.version.AssetIndexInfo;
import dev.chulo.core.version.MojangUrls;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * Descarga y materialización de assets. Las versiones antiguas usan el almacén
 * {@code virtual/<índice>} o copian a {@code resources/}; las modernas leen {@code objects/}.
 */
public final class AssetService {
    private static final Logger LOG = LoggerFactory.getLogger(AssetService.class);
    private static final Pattern HASH = Pattern.compile("[0-9a-f]{40}");

    private final ChuloPaths paths;
    private final Downloader downloader;
    private final Settings settings;

    public AssetService(ChuloPaths paths, Downloader downloader, Settings settings) {
        this.paths = paths;
        this.downloader = downloader;
        this.settings = settings;
    }

    public AssetIndex ensureIndex(AssetIndexInfo info, ProgressListener listener) {
        if (info == null || info.id() == null) {
            throw new ChuloException("La versión no declara un índice de assets");
        }
        Path target = paths.indexesDir().resolve(info.id() + ".json");
        if (info.sha1() != null && downloader.verify(target, info.sha1())) {
            return parse(target, info.id());
        }
        if (info.url() == null) {
            throw new ChuloException("El índice de assets " + info.id() + " no tiene URL");
        }
        listener.message("assets", "Índice de assets " + info.id());
        downloader.download(URI.create(info.url()), target, info.sha1(), info.size(), listener);
        return parse(target, info.id());
    }

    public void ensureObjects(AssetIndex index, ProgressListener listener) {
        List<DownloadTask> tasks = new ArrayList<>();
        for (Map.Entry<String, AssetIndex.AssetObject> entry : index.objects().entrySet()) {
            AssetIndex.AssetObject object = entry.getValue();
            if (!HASH.matcher(object.hash()).matches()) {
                throw new ChuloException("Hash de asset inválido: " + object.hash());
            }
            Path target = objectPath(object.hash());
            if (isPresent(target, object)) {
                continue;
            }
            URI uri = URI.create(MojangUrls.RESOURCES_BASE + object.hash().substring(0, 2) + "/" + object.hash());
            tasks.add(new DownloadTask("assets", uri, target, object.hash(), object.size(), entry.getKey()));
        }
        if (!tasks.isEmpty()) {
            listener.message("assets", "Descargando " + tasks.size() + " assets");
            downloader.downloadAll(tasks, settings.maxConcurrentDownloads, listener);
        }
    }

    /**
     * Prepara los assets para el juego. Devuelve el directorio que debe recibir {@code --assetsDir}.
     */
    public Path prepare(AssetIndex index, Path assetsRoot, Path gameDir, ProgressListener listener) {
        ensureObjects(index, listener);
        if (index.virtual()) {
            Path virtualRoot = assetsRoot.resolve("virtual").resolve(index.id());
            materialize(index, virtualRoot, listener, "assets virtuales");
            if (index.mapToResources() && gameDir != null) {
                materialize(index, gameDir.resolve("resources"), listener, "resources");
            }
            return virtualRoot;
        }
        if (index.mapToResources() && gameDir != null) {
            materialize(index, gameDir.resolve("resources"), listener, "resources");
        }
        return assetsRoot;
    }

    public Path objectPath(String hash) {
        return paths.objectsDir().resolve(hash.substring(0, 2)).resolve(hash);
    }

    /** Verifica todos los objetos del índice; devuelve los hashes que faltan o no coinciden. */
    public List<String> verifyObjects(AssetIndex index) {
        List<String> failures = new ArrayList<>();
        for (Map.Entry<String, AssetIndex.AssetObject> entry : index.objects().entrySet()) {
            Path target = objectPath(entry.getValue().hash());
            try {
                if (!Files.isRegularFile(target) || !AtomicFiles.hashMatches(target, entry.getValue().hash())) {
                    failures.add(entry.getKey());
                }
            } catch (IOException e) {
                failures.add(entry.getKey());
            }
        }
        return failures;
    }

    private void materialize(AssetIndex index, Path root, ProgressListener listener, String label) {
        int total = index.objects().size();
        int done = 0;
        for (Map.Entry<String, AssetIndex.AssetObject> entry : index.objects().entrySet()) {
            Path target = safeResolve(root, entry.getKey());
            Path source = objectPath(entry.getValue().hash());
            try {
                Files.createDirectories(target.getParent());
                if (!Files.isRegularFile(target) || Files.size(target) != entry.getValue().size()) {
                    copyLink(source, target);
                }
            } catch (IOException e) {
                throw new ChuloException("No se pudo preparar el asset " + entry.getKey() + ": " + e.getMessage(), e);
            }
            done++;
            if (done % 200 == 0 || done == total) {
                listener.onProgress(new ProgressEvent("assets", label, done, total));
            }
        }
        LOG.debug("Assets materializados en {} ({} entradas)", root, total);
    }

    private static Path safeResolve(Path root, String name) {
        Path resolved = root.resolve(name).normalize();
        if (!resolved.startsWith(root.normalize())) {
            throw new ChuloException("Nombre de asset fuera del directorio: " + name);
        }
        return resolved;
    }

    private static void copyLink(Path source, Path target) throws IOException {
        Files.deleteIfExists(target);
        try {
            Files.createLink(target, source);
        } catch (IOException | UnsupportedOperationException e) {
            Files.copy(source, target, StandardCopyOption.REPLACE_EXISTING);
        }
    }

    private static boolean isPresent(Path target, AssetIndex.AssetObject object) {
        try {
            return Files.isRegularFile(target) && Files.size(target) == object.size();
        } catch (IOException e) {
            return false;
        }
    }

    private AssetIndex parse(Path file, String id) {
        try {
            return AssetIndex.parse(id, Files.readString(file, StandardCharsets.UTF_8));
        } catch (IOException e) {
            throw new ChuloException("No se pudo leer el índice de assets " + file + ": " + e.getMessage(), e);
        }
    }
}
