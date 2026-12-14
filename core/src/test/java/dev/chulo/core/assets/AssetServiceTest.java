// SPDX-License-Identifier: GPL-3.0-or-later

package dev.chulo.core.assets;

import dev.chulo.core.config.ChuloPaths;
import dev.chulo.core.config.Settings;
import dev.chulo.core.util.AtomicFiles;
import dev.chulo.core.util.Downloader;
import dev.chulo.core.util.ProgressListener;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AssetServiceTest {
    @TempDir
    Path temp;

    private final Downloader downloader = new Downloader("chulo-test", 1);

    @AfterEach
    void close() {
        downloader.close();
    }

    @Test
    void materializesVirtualAndResourcesAssets() throws IOException {
        ChuloPaths paths = new ChuloPaths(temp);
        paths.ensureDirectories();
        Settings settings = new Settings();
        AssetService service = new AssetService(paths, downloader, settings);

        byte[] object = "hola".getBytes(StandardCharsets.UTF_8);
        String hash = AtomicFiles.sha1Hex(object);
        Path stored = paths.objectsDir().resolve(hash.substring(0, 2)).resolve(hash);
        Files.createDirectories(stored.getParent());
        Files.write(stored, object);
        String json = """
                {"virtual":true,"map_to_resources":true,"objects":{
                  "minecraft/sounds/a.ogg":{"hash":"%s","size":%d}
                }}
                """.formatted(hash, object.length);
        AssetIndex index = AssetIndex.parse("1.8", json);

        Path gameDir = temp.resolve("instances/x/game");
        Path used = service.prepare(index, paths.assetsDir(), gameDir, ProgressListener.NOOP);
        assertEquals(paths.virtualAssetsDir().resolve("1.8"), used);
        assertEquals("hola", Files.readString(used.resolve("minecraft/sounds/a.ogg")));
        assertEquals("hola", Files.readString(gameDir.resolve("resources/minecraft/sounds/a.ogg")));
        assertTrue(service.verifyObjects(index).isEmpty());
    }

    @Test
    void modernAssetsUseObjectsDirectory() throws IOException {
        ChuloPaths paths = new ChuloPaths(temp);
        paths.ensureDirectories();
        AssetService service = new AssetService(paths, downloader, new Settings());
        byte[] object = "moderno".getBytes(StandardCharsets.UTF_8);
        String hash = AtomicFiles.sha1Hex(object);
        Path stored = paths.objectsDir().resolve(hash.substring(0, 2)).resolve(hash);
        Files.createDirectories(stored.getParent());
        Files.write(stored, object);
        AssetIndex index = AssetIndex.parse("24", """
                {"objects":{"minecraft/test":{"hash":"%s","size":%d}}}
                """.formatted(hash, object.length));

        Path used = service.prepare(index, paths.assetsDir(), temp.resolve("game"), ProgressListener.NOOP);
        assertEquals(paths.assetsDir(), used);
        assertTrue(service.verifyObjects(index).isEmpty());
        assertEquals(Map.of("minecraft/test", new AssetIndex.AssetObject(hash, object.length)), index.objects());
    }
}
