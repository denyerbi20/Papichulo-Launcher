// SPDX-License-Identifier: GPL-3.0-or-later

package dev.chulo.core.java;

import dev.chulo.core.config.ChuloPaths;
import dev.chulo.core.config.Settings;
import dev.chulo.core.util.Downloader;
import dev.chulo.core.util.ProgressListener;
import dev.chulo.core.version.JavaVersionInfo;
import dev.chulo.core.version.VersionDetails;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** Elige un Java local o descarga el runtime oficial adecuado. */
public final class JavaService {
    private static final Logger LOG = LoggerFactory.getLogger(JavaService.class);

    private final ChuloPaths paths;
    private final Settings settings;
    private final MojangRuntimeInstaller installer;
    private final List<JavaRuntime> cache = new ArrayList<>();

    public JavaService(ChuloPaths paths, Downloader downloader, Settings settings) {
        this.paths = paths;
        this.settings = settings;
        this.installer = new MojangRuntimeInstaller(paths, downloader, settings);
    }

    public List<JavaRuntime> detect() {
        if (cache.isEmpty()) {
            cache.addAll(JavaDetector.detect(paths.javaDir(), settings.javaPath));
        }
        return List.copyOf(cache);
    }

    public void invalidate() {
        cache.clear();
    }

    public JavaRuntime ensure(VersionDetails version, ProgressListener listener) {
        return ensure(version, null, listener);
    }

    /**
     * Elige Java para una versión. Si {@code explicitPath} no está vacío, se usa ese ejecutable
     * (por ejemplo el Java configurado en una instancia); si no, se aplica la configuración global.
     */
    public JavaRuntime ensure(VersionDetails version, String explicitPath, ProgressListener listener) {
        JavaVersionInfo info = version.javaVersionOrDefault();
        if (explicitPath != null && !explicitPath.isBlank()) {
            return ensurePath(explicitPath, info.majorVersion(), listener, "de la instancia");
        }
        return ensure(info.majorVersion(), info.component(), listener);
    }

    public JavaRuntime ensure(int requiredMajor, String component, ProgressListener listener) {
        int required = requiredMajor <= 0 ? 8 : requiredMajor;

        if (settings.javaPath != null && !settings.javaPath.isBlank()) {
            return ensurePath(settings.javaPath, required, listener, "configurada");
        }

        List<JavaRuntime> installed = detect();
        JavaRuntime exact = installed.stream()
                .filter(runtime -> runtime.majorVersion() == required)
                .findFirst()
                .orElse(null);
        if (exact != null) {
            return exact;
        }
        if (requiredMajor > 8) {
            JavaRuntime newer = installed.stream()
                    .filter(runtime -> runtime.majorVersion() >= required)
                    .min(Comparator.comparingInt(JavaRuntime::majorVersion))
                    .orElse(null);
            if (newer != null) {
                if (newer.majorVersion() != required) {
                    listener.message("java", "Aviso: se usa Java " + newer.majorVersion()
                            + " en lugar de Java " + required);
                }
                return newer;
            }
        }

        if (!settings.downloadJava) {
            throw new JavaNotFoundException("No hay Java " + required
                    + " instalado y la descarga automática está desactivada");
        }
        String chosenComponent = component == null || component.isBlank()
                ? componentFor(required) : component;
        listener.message("java", "No hay Java " + required + " local; se descarga "
                + chosenComponent);
        JavaRuntime downloaded = installer.install(chosenComponent, required, listener);
        cache.add(downloaded);
        LOG.info("Runtime instalado: {}", downloaded.display());
        return downloaded;
    }

    private JavaRuntime ensurePath(String path, int requiredMajor, ProgressListener listener,
                                   String origin) {
        int required = requiredMajor <= 0 ? 8 : requiredMajor;
        Path configured = JavaDetector.resolveExecutable(path);
        if (configured == null) {
            throw new JavaNotFoundException("La ruta de Java " + origin
                    + " no existe o no es ejecutable: " + path);
        }
        Path normalized = configured.toAbsolutePath().normalize();
        JavaRuntime runtime = detect().stream()
                .filter(candidate -> candidate.executable().toAbsolutePath().normalize().equals(normalized))
                .findFirst()
                .orElse(null);
        if (runtime == null) {
            runtime = JavaDetector.probe(normalized, paths.javaDir());
        }
        if (runtime == null) {
            throw new JavaNotFoundException("La ruta de Java " + origin
                    + " no es un Java válido: " + path);
        }
        if (runtime.majorVersion() < required) {
            throw new JavaNotFoundException("La versión necesita Java " + required
                    + " y el Java " + origin + " es Java " + runtime.majorVersion());
        }
        if (runtime.majorVersion() != required) {
            listener.message("java", "Aviso: se usa Java " + runtime.majorVersion()
                    + " en lugar de Java " + required);
        }
        return runtime;
    }

    public static String componentFor(int major) {
        if (major <= 8) {
            return "jre-legacy";
        }
        if (major <= 16) {
            return "java-runtime-alpha";
        }
        if (major <= 17) {
            return "java-runtime-gamma";
        }
        return "java-runtime-delta";
    }
}
