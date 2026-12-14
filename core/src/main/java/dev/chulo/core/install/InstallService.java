// SPDX-License-Identifier: GPL-3.0-or-later

package dev.chulo.core.install;

import com.google.gson.JsonObject;
import dev.chulo.core.ChuloException;
import dev.chulo.core.assets.AssetIndex;
import dev.chulo.core.assets.AssetService;
import dev.chulo.core.config.ChuloPaths;
import dev.chulo.core.config.Settings;
import dev.chulo.core.util.AtomicFiles;
import dev.chulo.core.util.DownloadTask;
import dev.chulo.core.util.Downloader;
import dev.chulo.core.util.Json;
import dev.chulo.core.util.ProgressListener;
import dev.chulo.core.version.DownloadInfo;
import dev.chulo.core.version.Environment;
import dev.chulo.core.version.Library;
import dev.chulo.core.version.LoggingClient;
import dev.chulo.core.version.ResolvedVersion;
import dev.chulo.core.version.VersionDetails;
import dev.chulo.core.version.VersionResolver;
import dev.chulo.core.version.VersionService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Instala cliente, librerías, nativos, assets y configuración de logging.
 *
 * <p>Soporta versiones con {@code inheritsFrom} (loaders instalados a mano):
 * solo se descarga el padre vanilla (cliente, librerías vanilla y assets); las
 * librerías del loader se usan tal cual están en {@code <gameDirectory>/libraries}
 * y nunca se descargan.</p>
 */
public final class InstallService {
    private static final Logger LOG = LoggerFactory.getLogger(InstallService.class);

    private final ChuloPaths paths;
    private final VersionService versions;
    private final VersionResolver resolver;
    private final AssetService assets;
    private final Downloader downloader;
    private final Settings settings;

    public InstallService(ChuloPaths paths, VersionService versions, AssetService assets,
                          Downloader downloader, Settings settings) {
        this.paths = paths;
        this.versions = versions;
        this.resolver = new VersionResolver(versions);
        this.assets = assets;
        this.downloader = downloader;
        this.settings = settings;
    }

    public InstalledVersion install(String versionId, ProgressListener listener) {
        listener.message("versión", "Resolviendo " + versionId);
        ResolvedVersion resolved = resolver.resolve(versionId);
        VersionDetails details = resolved.details();
        if (details.mainClass() == null || details.mainClass().isBlank()) {
            throw new ChuloException("La versión " + versionId + " no declara mainClass");
        }

        Path versionDir = paths.versionDir(versionId);
        Path clientJar = paths.clientJar(resolved.baseVersionId());
        try {
            Files.createDirectories(versionDir);
            Files.createDirectories(paths.librariesDir());
            Files.createDirectories(paths.assetsDir());
        } catch (IOException e) {
            throw new ChuloException("No se pudo crear la caché de " + versionId + ": " + e.getMessage(), e);
        }

        // Let Forge/Fabric installers detect the shared game directory.
        ensureLauncherProfiles();

        if (details.client() != null && details.client().hasUrl()) {
            listener.message("cliente", "Cliente " + resolved.baseVersionId());
            downloader.download(details.client().uri(), clientJar, details.client().sha1(),
                    details.client().size(), listener);
        } else if (!Files.isRegularFile(clientJar)) {
            throw new ChuloException("La versión " + versionId + " no declara cliente descargable"
                    + " y falta " + clientJar);
        }

        Environment environment = Environment.current(Map.of());
        ResolvedLibraries downloadable = LibraryResolver.resolve(details.libraries(), environment);
        List<DownloadTask> tasks = new ArrayList<>();
        Set<String> knownPaths = new HashSet<>();
        for (ResolvedLibrary library : downloadable.all()) {
            Path target = safeLibraryPath(library.relativePath());
            knownPaths.add(library.relativePath());
            tasks.add(new DownloadTask(library.nativeJar() ? "nativos" : "librerías",
                    library.download().uri(), target, library.download().sha1(),
                    library.download().size(), library.relativePath()));
        }
        if (!tasks.isEmpty()) {
            listener.message("librerías", tasks.size() + " artefactos");
            downloader.downloadAll(tasks, settings.maxConcurrentDownloads, listener);
        }

        List<ResolvedLibrary> classpath = new ArrayList<>(downloadable.classpath());
        List<ResolvedLibrary> natives = new ArrayList<>(downloadable.natives());
        if (resolved.hasInheritance()) {
            // Loader libraries usually carry only a Maven coordinate: verify the
            // files the manual installer left behind and never download them.
            for (Library library : details.libraries()) {
                if (!library.allows(environment) || library.nativeJar()) {
                    continue;
                }
                DownloadInfo download = library.download(environment);
                if (download != null && download.hasUrl()) {
                    continue; // handled above
                }
                String relative = library.fallbackPath(download);
                if (!knownPaths.add(relative)) {
                    continue;
                }
                Path target = safeLibraryPath(relative);
                if (!Files.isRegularFile(target)) {
                    throw new ChuloException("Falta la librería del loader '" + library.name()
                            + "' (" + target + "). Vuelve a instalar el loader en "
                            + paths.gameDirectory());
                }
                DownloadInfo local = new DownloadInfo(relative, null, 0, null);
                classpath.add(new ResolvedLibrary(library, local, false, library.classifier()));
            }
        }

        if (details.assetIndex() == null) {
            throw new ChuloException("La versión " + versionId + " no declara índice de assets");
        }
        AssetIndex assetIndex = assets.ensureIndex(details.assetIndex(), listener);
        assets.ensureObjects(assetIndex, listener);

        Path loggingConfig = downloadLogging(details.logging(), listener);

        List<ResolvedLibrary> all = new ArrayList<>(classpath);
        all.addAll(natives);
        LOG.info("Versión {} instalada: {} librerías, {} assets", versionId,
                all.size(), assetIndex.objects().size());
        return new InstalledVersion(details, versionDir, clientJar, all,
                paths.librariesDir(), paths.assetsDir(), assetIndex, loggingConfig);
    }

    /**
     * Crea un {@code launcher_profiles.json} mínimo para que los instaladores de
     * loaders (Forge, NeoForge, Fabric, Quilt) detecten la carpeta de juego.
     *
     * <p>Se invoca al arrancar, de modo que el usuario puede instalar un loader
     * en un {@code .minecraft} vacío sin instalar antes la versión vanilla. Los
     * instaladores abortan con «There is no launcher_profiles.json» si el
     * archivo no existe.</p>
     *
     * @return {@code true} si el archivo se acaba de crear; {@code false} si ya
     *         existía o no se pudo escribir
     */
    public boolean ensureLauncherProfiles() {
        Path file = paths.launcherProfilesFile();
        if (Files.isRegularFile(file)) {
            return false;
        }
        try {
            JsonObject root = new JsonObject();
            root.add("profiles", new JsonObject());
            JsonObject profileSettings = new JsonObject();
            profileSettings.addProperty("enableSnapshots", false);
            profileSettings.addProperty("keepLauncherOpen", false);
            profileSettings.addProperty("showGameLog", false);
            profileSettings.addProperty("showMenu", false);
            profileSettings.addProperty("soundOn", false);
            root.add("settings", profileSettings);
            root.addProperty("version", 3);
            AtomicFiles.writeString(file, Json.GSON.toJson(root) + System.lineSeparator());
            LOG.info("launcher_profiles.json creado en {}", file);
            return true;
        } catch (IOException e) {
            LOG.warn("No se pudo crear launcher_profiles.json en {}: {}", file, e.getMessage());
            return false;
        }
    }

    private Path safeLibraryPath(ResolvedLibrary library) {
        return safeLibraryPath(library.relativePath());
    }

    private Path safeLibraryPath(String relativePath) {
        Path root = paths.librariesDir();
        Path target = root.resolve(relativePath).normalize();
        if (!target.startsWith(root.normalize())) {
            throw new ChuloException("Ruta de librería fuera de la carpeta de librerías: " + relativePath);
        }
        return target;
    }

    private Path downloadLogging(LoggingClient logging, ProgressListener listener) {
        if (logging == null || logging.file() == null || !logging.file().hasUrl()) {
            return null;
        }
        DownloadInfo file = logging.file();
        String name = file.path() != null && !file.path().isBlank()
                ? Path.of(file.path()).getFileName().toString() : "client-logging.xml";
        Path target = paths.assetsDir().resolve("log_configs").resolve(name).normalize();
        if (!target.startsWith(paths.assetsDir().normalize())) {
            throw new ChuloException("Nombre de configuración de logging inválido: " + file.path());
        }
        listener.message("logging", "Configuración de registro del cliente");
        downloader.download(file.uri(), target, file.sha1(), file.size(), listener);
        return target;
    }
}
