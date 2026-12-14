// SPDX-License-Identifier: GPL-3.0-or-later

package dev.chulo.core.java;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.chulo.core.ChuloException;
import dev.chulo.core.config.ChuloPaths;
import dev.chulo.core.config.Settings;
import dev.chulo.core.util.AtomicFiles;
import dev.chulo.core.util.DownloadException;
import dev.chulo.core.util.DownloadTask;
import dev.chulo.core.util.Downloader;
import dev.chulo.core.util.ProgressListener;
import dev.chulo.core.version.MojangUrls;
import dev.chulo.core.version.OperatingSystem;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/** Descarga runtimes oficiales de Java desde el manifiesto de Mojang. */
public final class MojangRuntimeInstaller {
    private static final Logger LOG = LoggerFactory.getLogger(MojangRuntimeInstaller.class);
    private static final Duration ALL_TTL = Duration.ofHours(24);
    private static final List<String> PREFERRED =
            List.of("java-runtime-delta", "java-runtime-gamma", "java-runtime-beta",
                    "java-runtime-alpha", "jre-legacy");
    private static final Pattern VERSION_MAJOR = Pattern.compile("^(?:1\\.)?(\\d+)");

    private final ChuloPaths paths;
    private final Downloader downloader;
    private final Settings settings;

    public MojangRuntimeInstaller(ChuloPaths paths, Downloader downloader, Settings settings) {
        this.paths = paths;
        this.downloader = downloader;
        this.settings = settings;
    }

    public JavaRuntime install(String requestedComponent, int requiredMajor, ProgressListener listener) {
        String platform = OperatingSystem.current().runtimePlatform();
        JsonObject all = loadAll(listener);
        if (!all.has(platform) || !all.get(platform).isJsonObject()) {
            throw new JavaNotFoundException("Mojang no publica runtimes para la plataforma " + platform);
        }
        JsonObject platformObject = all.getAsJsonObject(platform);
        Candidate candidate = choose(platformObject, requestedComponent, requiredMajor);
        if (candidate == null) {
            throw new JavaNotFoundException("No hay un runtime oficial para Java " + requiredMajor
                    + " en " + platform);
        }
        listener.message("java", "Descargando " + candidate.component() + " " + candidate.versionName());

        Path manifestFile = paths.manifestsDir().resolve(candidate.component() + "-" + platform + ".json");
        downloader.download(java.net.URI.create(candidate.manifestUrl()), manifestFile,
                candidate.manifestSha1(), candidate.manifestSize(), listener);

        JsonObject manifest;
        try {
            manifest = JsonParser.parseString(Files.readString(manifestFile, StandardCharsets.UTF_8))
                    .getAsJsonObject();
        } catch (IOException | IllegalStateException e) {
            throw new JavaNotFoundException("Manifiesto de runtime inválido: " + manifestFile, e);
        }

        Path root = paths.javaDir().resolve(candidate.component()).resolve(platform);
        List<DownloadTask> tasks = new ArrayList<>();
        List<Path> executables = new ArrayList<>();
        try {
            Files.createDirectories(root);
            if (manifest.has("files") && manifest.get("files").isJsonObject()) {
                for (Map.Entry<String, JsonElement> entry : manifest.getAsJsonObject("files").entrySet()) {
                    JsonObject file = entry.getValue().getAsJsonObject();
                    Path target = safeResolve(root, entry.getKey());
                    String type = file.has("type") && !file.get("type").isJsonNull()
                            ? file.get("type").getAsString() : "file";
                    if ("directory".equals(type)) {
                        Files.createDirectories(target);
                        continue;
                    }
                    if (!file.has("downloads") || !file.get("downloads").isJsonObject()) {
                        continue;
                    }
                    JsonObject downloads = file.getAsJsonObject("downloads");
                    if (!downloads.has("raw") || !downloads.get("raw").isJsonObject()) {
                        LOG.debug("Runtime sin descarga directa: {}", entry.getKey());
                        continue;
                    }
                    JsonObject raw = downloads.getAsJsonObject("raw");
                    String url = raw.has("url") ? raw.get("url").getAsString() : null;
                    String sha1 = raw.has("sha1") ? raw.get("sha1").getAsString() : null;
                    long size = raw.has("size") && !raw.get("size").isJsonNull() ? raw.get("size").getAsLong() : 0L;
                    if (url == null) {
                        continue;
                    }
                    tasks.add(new DownloadTask("java", java.net.URI.create(url), target, sha1, size,
                            entry.getKey()));
                    if (file.has("executable") && !file.get("executable").isJsonNull()
                            && file.get("executable").getAsBoolean()) {
                        executables.add(target);
                    }
                }
            }
        } catch (IOException e) {
            throw new JavaNotFoundException("No se pudo preparar el runtime: " + e.getMessage(), e);
        }

        listener.message("java", "Runtime " + candidate.versionName() + ": " + tasks.size() + " ficheros");
        downloader.downloadAll(tasks, settings.maxConcurrentDownloads, listener);
        for (Path executable : executables) {
            markExecutable(executable);
        }

        Path java = findJava(root);
        if (java == null) {
            throw new JavaNotFoundException("El runtime descargado no contiene bin/java en " + root);
        }
        markExecutable(java);
        JavaRuntime runtime = JavaDetector.probe(java, paths.javaDir());
        if (runtime == null) {
            throw new JavaNotFoundException("El runtime descargado no responde a -version: " + java);
        }
        return new JavaRuntime(runtime.executable(), runtime.majorVersion(), runtime.version(),
                runtime.vendor(), true);
    }

    private JsonObject loadAll(ProgressListener listener) {
        Path file = paths.javaDir().resolve("all.json");
        if (isFresh(file)) {
            try {
                return JsonParser.parseString(Files.readString(file, StandardCharsets.UTF_8)).getAsJsonObject();
            } catch (IOException | IllegalStateException e) {
                LOG.warn("all.json local inválido: {}", e.getMessage());
            }
        }
        try {
            String json = downloader.fetchString(MojangUrls.JAVA_RUNTIME_ALL, null, listener);
            AtomicFiles.writeString(file, json);
            return JsonParser.parseString(json).getAsJsonObject();
        } catch (DownloadException | IOException e) {
            if (Files.isRegularFile(file)) {
                try {
                    LOG.warn("No se pudo actualizar all.json ({}); se usa la copia local", e.getMessage());
                    return JsonParser.parseString(Files.readString(file, StandardCharsets.UTF_8)).getAsJsonObject();
                } catch (IOException | IllegalStateException ignored) {
                    // Se informa del error original.
                }
            }
            throw new JavaNotFoundException("No se pudo obtener el manifiesto de runtimes de Mojang: "
                    + e.getMessage(), e);
        }
    }

    private Candidate choose(JsonObject platformObject, String requested, int requiredMajor) {
        if (requested != null && platformObject.has(requested)) {
            Candidate candidate = firstCandidate(platformObject, requested);
            if (candidate != null) {
                return candidate;
            }
        }
        List<Candidate> candidates = new ArrayList<>();
        for (String component : PREFERRED) {
            if (platformObject.has(component)) {
                Candidate candidate = firstCandidate(platformObject, component);
                if (candidate != null) {
                    candidates.add(candidate);
                }
            }
        }
        if (candidates.isEmpty()) {
            return null;
        }
        // Exacto primero; luego el menor runtime que cubra la versión pedida.
        return candidates.stream()
                .filter(candidate -> candidate.major() == requiredMajor)
                .findFirst()
                .orElseGet(() -> candidates.stream()
                        .filter(candidate -> candidate.major() >= requiredMajor)
                        .min(Comparator.comparingInt(Candidate::major))
                        .orElseGet(() -> candidates.stream()
                                .max(Comparator.comparingInt(Candidate::major))
                                .orElse(null)));
    }

    private Candidate firstCandidate(JsonObject platformObject, String component) {
        JsonArray array = platformObject.getAsJsonArray(component);
        if (array == null || array.isEmpty() || !array.get(0).isJsonObject()) {
            return null;
        }
        JsonObject entry = array.get(0).getAsJsonObject();
        JsonObject manifest = entry.has("manifest") ? entry.getAsJsonObject("manifest") : null;
        JsonObject version = entry.has("version") ? entry.getAsJsonObject("version") : null;
        if (manifest == null || !manifest.has("url")) {
            return null;
        }
        String versionName = version != null && version.has("name") ? version.get("name").getAsString() : "?";
        String sha1 = manifest.has("sha1") ? manifest.get("sha1").getAsString() : null;
        long size = manifest.has("size") && !manifest.get("size").isJsonNull() ? manifest.get("size").getAsLong() : 0L;
        return new Candidate(component, versionName, majorOf(versionName), manifest.get("url").getAsString(),
                sha1, size);
    }

    private static int majorOf(String versionName) {
        Matcher matcher = VERSION_MAJOR.matcher(versionName);
        if (matcher.find()) {
            try {
                return Integer.parseInt(matcher.group(1));
            } catch (NumberFormatException ignored) {
                return -1;
            }
        }
        return -1;
    }

    private static Path safeResolve(Path root, String name) {
        Path target = root.resolve(name).normalize();
        if (!target.startsWith(root.normalize())) {
            throw new ChuloException("Ruta de runtime fuera del directorio: " + name);
        }
        return target;
    }

    private static Path findJava(Path root) {
        Path direct = root.resolve("bin").resolve(OperatingSystem.current().isWindows() ? "java.exe" : "java");
        if (Files.isRegularFile(direct)) {
            return direct;
        }
        try (Stream<Path> stream = Files.walk(root, 4)) {
            return stream.filter(Files::isRegularFile)
                    .filter(path -> path.getFileName().toString().equals("java")
                            || path.getFileName().toString().equals("java.exe"))
                    .findFirst()
                    .orElse(null);
        } catch (IOException e) {
            return null;
        }
    }

    private static void markExecutable(Path file) {
        try {
            file.toFile().setExecutable(true, false);
        } catch (RuntimeException e) {
            LOG.debug("No se pudo marcar como ejecutable {}: {}", file, e.getMessage());
        }
    }

    private static boolean isFresh(Path file) {
        try {
            return Files.isRegularFile(file)
                    && Files.getLastModifiedTime(file).toInstant().isAfter(Instant.now().minus(ALL_TTL));
        } catch (IOException e) {
            return false;
        }
    }

    private record Candidate(String component, String versionName, int major, String manifestUrl,
                             String manifestSha1, long manifestSize) {
    }
}
