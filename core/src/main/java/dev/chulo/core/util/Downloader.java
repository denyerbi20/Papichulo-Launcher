// SPDX-License-Identifier: GPL-3.0-or-later

package dev.chulo.core.util;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.Semaphore;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Descargas HTTP con verificación SHA-1, reintentos con retroceso y concurrencia acotada.
 * Ningún byte se escribe en su destino final sin pasar la verificación.
 */
public final class Downloader implements AutoCloseable {
    private static final Duration REQUEST_TIMEOUT = Duration.ofMinutes(10);
    private static final int BUFFER = 65536;

    private final HttpClient http;
    private final String userAgent;
    private final int maxAttempts;
    private final Duration baseDelay;

    public Downloader(String userAgent, int maxAttempts) {
        this(HttpClient.newBuilder()
                        .followRedirects(HttpClient.Redirect.NORMAL)
                        .connectTimeout(Duration.ofSeconds(20))
                        .build(),
                userAgent,
                maxAttempts,
                Duration.ofMillis(500));
    }

    Downloader(HttpClient http, String userAgent, int maxAttempts, Duration baseDelay) {
        this.http = Objects.requireNonNull(http);
        this.userAgent = Objects.requireNonNull(userAgent);
        this.maxAttempts = Math.max(1, maxAttempts);
        this.baseDelay = Objects.requireNonNull(baseDelay);
    }

    public void download(URI uri, Path target, String expectedSha1, long expectedSize, ProgressListener listener) {
        Objects.requireNonNull(uri, "uri");
        Objects.requireNonNull(target, "target");
        ProgressListener progress = listener == null ? ProgressListener.NOOP : listener;
        Path absolute = target.toAbsolutePath();

        try {
            Files.createDirectories(absolute.getParent());
            if (expectedSha1 != null && Files.isRegularFile(absolute)
                    && AtomicFiles.hashMatches(absolute, expectedSha1)) {
                return;
            }
            if (expectedSha1 == null && expectedSize > 0 && Files.isRegularFile(absolute)
                    && Files.size(absolute) == expectedSize) {
                return;
            }
        } catch (IOException e) {
            throw new DownloadException("No se pudo preparar " + target + ": " + e.getMessage(), false, e);
        }

        DownloadException last = null;
        for (int attempt = 1; attempt <= maxAttempts; attempt++) {
            if (attempt > 1) {
                pause(baseDelay.multipliedBy(1L << (attempt - 2)));
            }
            try {
                attemptDownload(uri, absolute, expectedSha1, expectedSize, progress);
                return;
            } catch (DownloadException e) {
                last = e;
                deleteQuietly(absolute.resolveSibling(absolute.getFileName() + ".part"));
                if (!e.retryable()) {
                    throw e;
                }
            } catch (IOException e) {
                last = new DownloadException("No se pudo descargar " + uri + ": " + e.getMessage(), e);
                deleteQuietly(absolute.resolveSibling(absolute.getFileName() + ".part"));
            }
        }
        throw last == null ? new DownloadException("No se pudo descargar " + uri) : last;
    }

    public byte[] fetchBytes(URI uri, String expectedSha1, ProgressListener listener) {
        Objects.requireNonNull(uri, "uri");
        ProgressListener progress = listener == null ? ProgressListener.NOOP : listener;
        DownloadException last = null;
        for (int attempt = 1; attempt <= maxAttempts; attempt++) {
            if (attempt > 1) {
                pause(baseDelay.multipliedBy(1L << (attempt - 2)));
            }
            try {
                HttpRequest request = HttpRequest.newBuilder(uri)
                        .timeout(REQUEST_TIMEOUT)
                        .header("User-Agent", userAgent)
                        .GET()
                        .build();
                HttpResponse<byte[]> response = http.send(request, HttpResponse.BodyHandlers.ofByteArray());
                int status = response.statusCode();
                if (status / 100 != 2) {
                    boolean retryable = status >= 500 || status == 429;
                    throw new DownloadException("HTTP " + status + " al pedir " + uri, retryable, null);
                }
                byte[] body = response.body();
                if (expectedSha1 != null) {
                    String actual = AtomicFiles.sha1Hex(body);
                    if (!expectedSha1.equalsIgnoreCase(actual)) {
                        throw new HashMismatchException(
                                "SHA-1 incorrecto para " + uri + ": esperado " + expectedSha1 + ", obtenido " + actual,
                                expectedSha1, actual);
                    }
                }
                progress.onProgress(ProgressEvent.message("descarga", uri.getHost() + uri.getPath()));
                return body;
            } catch (DownloadException e) {
                last = e;
                if (!e.retryable()) {
                    throw e;
                }
            } catch (IOException e) {
                last = new DownloadException("No se pudo leer " + uri + ": " + e.getMessage(), e);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new DownloadException("Descarga interrumpida: " + uri, false, e);
            }
        }
        throw last == null ? new DownloadException("No se pudo leer " + uri) : last;
    }

    public String fetchString(URI uri, String expectedSha1, ProgressListener listener) {
        return new String(fetchBytes(uri, expectedSha1, listener), StandardCharsets.UTF_8);
    }

    /**
     * Realiza una petición HTTP POST con cuerpo JSON y devuelve la respuesta como String.
     * Incluye reintentos con retroceso exponencial para errores 5xx y 429.
     */
    public String postJson(URI uri, String jsonBody, ProgressListener listener) {
        Objects.requireNonNull(uri, "uri");
        Objects.requireNonNull(jsonBody, "jsonBody");
        ProgressListener progress = listener == null ? ProgressListener.NOOP : listener;
        DownloadException last = null;
        for (int attempt = 1; attempt <= maxAttempts; attempt++) {
            if (attempt > 1) {
                pause(baseDelay.multipliedBy(1L << (attempt - 2)));
            }
            try {
                HttpRequest request = HttpRequest.newBuilder(uri)
                        .timeout(REQUEST_TIMEOUT)
                        .header("User-Agent", userAgent)
                        .header("Content-Type", "application/json")
                        .POST(HttpRequest.BodyPublishers.ofString(jsonBody, StandardCharsets.UTF_8))
                        .build();
                HttpResponse<String> response = http.send(request, HttpResponse.BodyHandlers.ofString());
                int status = response.statusCode();
                if (status / 100 != 2) {
                    boolean retryable = status >= 500 || status == 429;
                    throw new DownloadException("HTTP " + status + " al POST " + uri + ": " + response.body(), retryable, null);
                }
                progress.onProgress(ProgressEvent.message("post", uri.getHost() + uri.getPath()));
                return response.body();
            } catch (DownloadException e) {
                last = e;
                if (!e.retryable()) {
                    throw e;
                }
            } catch (IOException e) {
                last = new DownloadException("No se pudo hacer POST a " + uri + ": " + e.getMessage(), e);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new DownloadException("Petición interrumpida: " + uri, false, e);
            }
        }
        throw last == null ? new DownloadException("No se pudo hacer POST a " + uri) : last;
    }

    public void downloadAll(List<DownloadTask> tasks, int concurrency, ProgressListener listener) {
        if (tasks == null || tasks.isEmpty()) {
            return;
        }
        List<DownloadTask> unique = new ArrayList<>(tasks.size());
        List<String> seen = new ArrayList<>(tasks.size());
        for (DownloadTask task : tasks) {
            String key = task.target().toAbsolutePath().normalize().toString();
            if (!seen.contains(key)) {
                seen.add(key);
                unique.add(task);
            }
        }
        ProgressListener progress = listener == null ? ProgressListener.NOOP : listener;
        int total = unique.size();
        AtomicInteger done = new AtomicInteger();
        Semaphore permits = new Semaphore(Math.max(1, concurrency));
        List<Future<?>> futures = new ArrayList<>(total);
        try (ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor()) {
            for (DownloadTask task : unique) {
                futures.add(executor.submit(() -> {
                    permits.acquire();
                    try {
                        download(task.uri(), task.target(), task.sha1(), task.size(), progress);
                        int completed = done.incrementAndGet();
                        progress.onProgress(new ProgressEvent(task.phase(), task.label(), completed, total));
                    } finally {
                        permits.release();
                    }
                    return null;
                }));
            }
            Throwable failure = null;
            for (Future<?> future : futures) {
                try {
                    future.get();
                } catch (ExecutionException e) {
                    if (failure == null) {
                        failure = e.getCause();
                    }
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    throw new DownloadException("Descarga interrumpida", false, e);
                }
            }
            if (failure != null) {
                if (failure instanceof RuntimeException runtime) {
                    throw runtime;
                }
                throw new DownloadException("Falló una descarga: " + failure.getMessage(), failure);
            }
        }
    }

    public boolean verify(Path file, String expectedSha1) {
        try {
            return AtomicFiles.hashMatches(file, expectedSha1);
        } catch (IOException e) {
            return false;
        }
    }

    @Override
    public void close() {
        http.close();
    }

    private void attemptDownload(URI uri, Path target, String expectedSha1, long expectedSize,
                                 ProgressListener listener) throws IOException {
        HttpRequest request = HttpRequest.newBuilder(uri)
                .timeout(REQUEST_TIMEOUT)
                .header("User-Agent", userAgent)
                .GET()
                .build();
        HttpResponse<InputStream> response;
        try {
            response = http.send(request, HttpResponse.BodyHandlers.ofInputStream());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new DownloadException("Descarga interrumpida: " + uri, false, e);
        }
        int status = response.statusCode();
        if (status / 100 != 2) {
            try {
                response.body().close();
            } catch (IOException ignored) {
                // Cerrar el cuerpo evita fugas de conexión.
            }
            boolean retryable = status >= 500 || status == 429;
            throw new DownloadException("HTTP " + status + " al pedir " + uri, retryable, null);
        }

        Path part = target.resolveSibling(target.getFileName() + ".part");
        MessageDigest digest = sha1();
        long total = 0;
        try (InputStream in = response.body();
             OutputStream out = Files.newOutputStream(part,
                     StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING,
                     StandardOpenOption.WRITE)) {
            byte[] buffer = new byte[BUFFER];
            int read;
            while ((read = in.read(buffer)) >= 0) {
                out.write(buffer, 0, read);
                digest.update(buffer, 0, read);
                total += read;
            }
        }

        if (expectedSize > 0 && total != expectedSize) {
            throw new DownloadException("Tamaño incorrecto para " + uri + ": esperado " + expectedSize
                    + ", obtenido " + total, true, null);
        }
        String actual = HexFormat.of().formatHex(digest.digest());
        if (expectedSha1 != null && !expectedSha1.equalsIgnoreCase(actual)) {
            throw new HashMismatchException(
                    "SHA-1 incorrecto para " + uri + ": esperado " + expectedSha1 + ", obtenido " + actual,
                    expectedSha1, actual);
        }
        AtomicFiles.move(part, target);
    }

    private void pause(Duration duration) {
        try {
            Thread.sleep(duration);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private static void deleteQuietly(Path path) {
        try {
            Files.deleteIfExists(path);
        } catch (IOException ignored) {
            // El siguiente intento truncará el fichero temporal.
        }
    }

    private static MessageDigest sha1() {
        try {
            return MessageDigest.getInstance("SHA-1");
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-1 no disponible", e);
        }
    }
}
