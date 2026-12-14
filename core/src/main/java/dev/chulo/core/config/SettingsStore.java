// SPDX-License-Identifier: GPL-3.0-or-later

package dev.chulo.core.config;

import com.google.gson.JsonParseException;
import dev.chulo.core.util.AtomicFiles;
import dev.chulo.core.util.Json;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Instant;

/** Lectura y escritura tolerante de los ajustes. */
public final class SettingsStore {
    private static final Logger LOG = LoggerFactory.getLogger(SettingsStore.class);

    private final ChuloPaths paths;

    public SettingsStore(ChuloPaths paths) {
        this.paths = paths;
    }

    public Settings load() {
        Path file = paths.settingsFile();
        if (!Files.isRegularFile(file)) {
            Settings settings = new Settings();
            save(settings);
            return settings;
        }
        try {
            String text = Files.readString(file, StandardCharsets.UTF_8);
            Settings settings = Json.GSON.fromJson(text, Settings.class);
            if (settings == null) {
                throw new JsonParseException("settings.json vacío");
            }
            settings.normalize();
            return settings;
        } catch (IOException | JsonParseException | IllegalStateException e) {
            LOG.warn("settings.json ilegible ({}); se restablecen los valores por defecto", e.getMessage());
            backupCorrupt(file);
            Settings settings = new Settings();
            save(settings);
            return settings;
        }
    }

    public void save(Settings settings) {
        settings.normalize();
        try {
            AtomicFiles.writeString(paths.settingsFile(), Json.GSON.toJson(settings) + System.lineSeparator());
        } catch (IOException e) {
            throw new IllegalStateException("No se pudo guardar settings.json: " + e.getMessage(), e);
        }
    }

    private void backupCorrupt(Path file) {
        try {
            Files.copy(file,
                    file.resolveSibling("settings.json.corrupt-" + Instant.now().toEpochMilli()),
                    StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) {
            LOG.warn("No se pudo respaldar settings.json: {}", e.getMessage());
        }
    }
}
