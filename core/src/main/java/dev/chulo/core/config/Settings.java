// SPDX-License-Identifier: GPL-3.0-or-later

package dev.chulo.core.config;

import java.nio.file.Path;

/** Ajustes globales persistidos en {@code settings.json}. */
public final class Settings {
    public int formatVersion = 1;
    public String language = "es";
    public int defaultMaxMemoryMiB = 2048;
    public int maxConcurrentDownloads = 4;
    public String javaPath;
    public boolean downloadJava = true;
    public String offlineUsername = "Jugador";
    /** Directorio de juego global compartido; por defecto el .minecraft estándar. */
    public String gameDirectory = defaultGameDirectory();
    /** Mantiene la cuenta encadenada activa entre reinicios mientras esté marcada. */
    public boolean autoLogin = false;
    /** Último perfil seleccionado, para restaurarlo al arrancar. */
    public String lastProfileId;

    public static String defaultGameDirectory() {
        return Path.of(System.getProperty("user.home"), ".minecraft").toString();
    }

    public Settings copy() {
        Settings copy = new Settings();
        copy.formatVersion = formatVersion;
        copy.language = language;
        copy.defaultMaxMemoryMiB = defaultMaxMemoryMiB;
        copy.maxConcurrentDownloads = maxConcurrentDownloads;
        copy.javaPath = javaPath;
        copy.downloadJava = downloadJava;
        copy.offlineUsername = offlineUsername;
        copy.gameDirectory = gameDirectory;
        copy.autoLogin = autoLogin;
        copy.lastProfileId = lastProfileId;
        return copy;
    }

    public void normalize() {
        if (language == null || language.isBlank()) {
            language = "es";
        }
        if (offlineUsername == null || !offlineUsername.matches("[A-Za-z0-9_]{1,16}")) {
            offlineUsername = "Jugador";
        }
        if (defaultMaxMemoryMiB < 512) {
            defaultMaxMemoryMiB = 512;
        }
        if (maxConcurrentDownloads < 1) {
            maxConcurrentDownloads = 1;
        }
        if (maxConcurrentDownloads > 16) {
            maxConcurrentDownloads = 16;
        }
        if (gameDirectory == null || gameDirectory.isBlank()) {
            gameDirectory = defaultGameDirectory();
        }
    }
}
