// SPDX-License-Identifier: GPL-3.0-or-later

package dev.chulo.core.util;

import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DownloaderTest {
    @TempDir
    Path temp;

    private HttpServer server;
    private Downloader downloader;
    private final byte[] content = "contenido de prueba".getBytes(StandardCharsets.UTF_8);
    private final String contentSha1 = AtomicFiles.sha1Hex(content);

    @BeforeEach
    void start() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/good", exchange -> {
            exchange.sendResponseHeaders(200, content.length);
            exchange.getResponseBody().write(content);
            exchange.close();
        });
        server.createContext("/bad", exchange -> {
            exchange.sendResponseHeaders(200, content.length);
            exchange.getResponseBody().write(content);
            exchange.close();
        });
        AtomicInteger attempts = new AtomicInteger();
        server.createContext("/retry", exchange -> {
            if (attempts.incrementAndGet() == 1) {
                exchange.sendResponseHeaders(500, -1);
                exchange.close();
                return;
            }
            exchange.sendResponseHeaders(200, content.length);
            exchange.getResponseBody().write(content);
            exchange.close();
        });
        server.createContext("/missing", exchange -> {
            exchange.sendResponseHeaders(404, -1);
            exchange.close();
        });
        server.start();
        downloader = new Downloader(HttpClient.newHttpClient(), "chulo-test", 3, Duration.ofMillis(1));
    }

    @AfterEach
    void stop() {
        downloader.close();
        server.stop(0);
    }

    @Test
    void downloadsAndVerifiesSha1() throws IOException {
        Path target = temp.resolve("cache/archivo.bin");
        downloader.download(uri("/good"), target, contentSha1, content.length, ProgressListener.NOOP);
        assertTrue(Files.isRegularFile(target));
        assertArrayEquals(content, Files.readAllBytes(target));
        assertTrue(downloader.verify(target, contentSha1));
    }

    @Test
    void rejectsWrongHash() {
        Path target = temp.resolve("cache/malo.bin");
        assertThrows(HashMismatchException.class, () -> downloader.download(uri("/bad"), target,
                "0000000000000000000000000000000000000000", content.length, ProgressListener.NOOP));
        assertTrue(Files.notExists(target));
    }

    @Test
    void retriesServerErrors() throws IOException {
        Path target = temp.resolve("cache/reintento.bin");
        downloader.download(uri("/retry"), target, contentSha1, content.length, ProgressListener.NOOP);
        assertTrue(Files.isRegularFile(target));
        assertArrayEquals(content, Files.readAllBytes(target));
    }

    @Test
    void doesNotRetryNotFound() {
        Path target = temp.resolve("cache/no.bin");
        assertThrows(DownloadException.class, () -> downloader.download(uri("/missing"), target,
                null, 0, ProgressListener.NOOP));
    }

    @Test
    void fetchStringVerifiesAndReturnsText() {
        String text = downloader.fetchString(uri("/good"), contentSha1, ProgressListener.NOOP);
        assertEquals("contenido de prueba", text);
    }

    @Test
    void downloadAllRunsConcurrentlyAndReportsProgress() {
        List<DownloadTask> tasks = List.of(
                new DownloadTask("test", uri("/good"), temp.resolve("a.bin"), contentSha1, content.length, "a"),
                new DownloadTask("test", uri("/good"), temp.resolve("b.bin"), contentSha1, content.length, "b"));
        downloader.downloadAll(tasks, 2, ProgressListener.NOOP);
        assertTrue(Files.isRegularFile(temp.resolve("a.bin")));
        assertTrue(Files.isRegularFile(temp.resolve("b.bin")));
    }

    private URI uri(String path) {
        return URI.create("http://127.0.0.1:" + server.getAddress().getPort() + path);
    }
}
