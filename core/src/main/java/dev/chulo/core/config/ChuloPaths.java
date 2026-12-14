// SPDX-License-Identifier: GPL-3.0-or-later

package dev.chulo.core.config;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Rutas de datos del launcher. Se pueden aislar con CHULO_HOME.
 *
 * <p>El launcher usa un único directorio de juego global (por defecto
 * {@code ~/.minecraft}) que contiene {@code versions/}, {@code libraries/},
 * {@code assets/} y {@code mods/}. Así los loaders instalados manualmente
 * (Forge/Fabric/NeoForge/Quilt) encuentran sus librerías en el layout estándar
 * de Minecraft. {@code ~/.chulo} queda para perfiles, ajustes, caché y logs.</p>
 */
public final class ChuloPaths {
    private final Path home;
    private Path gameDirectory;

    public ChuloPaths(Path home) {
        this.home = home.toAbsolutePath().normalize();
        // Default isolated under the launcher home so unit tests never touch the
        // real ~/.minecraft. Production overrides this from settings.json.
        this.gameDirectory = this.home.resolve("minecraft");
    }

    public static ChuloPaths defaultPaths() {
        String override = System.getenv("CHULO_HOME");
        if (override != null && !override.isBlank()) {
            return new ChuloPaths(Path.of(override));
        }
        return new ChuloPaths(Path.of(System.getProperty("user.home"), ".chulo"));
    }

    public Path home() {
        return home;
    }

    public Path settingsFile() {
        return home.resolve("settings.json");
    }

    public Path accountsFile() {
        return home.resolve("accounts.json");
    }

    public Path instancesDir() {
        return home.resolve("instances");
    }

    public Path cacheDir() {
        return home.resolve("cache");
    }

    /** Directorio de juego global compartido (contiene versions, libraries, assets y mods). */
    public Path gameDirectory() {
        return gameDirectory;
    }

    public void setGameDirectory(Path directory) {
        if (directory == null) {
            return;
        }
        this.gameDirectory = directory.toAbsolutePath().normalize();
    }

    public Path versionsDir() {
        return gameDirectory.resolve("versions");
    }

    public Path librariesDir() {
        return gameDirectory.resolve("libraries");
    }

    public Path assetsDir() {
        return gameDirectory.resolve("assets");
    }

    public Path indexesDir() {
        return assetsDir().resolve("indexes");
    }

    public Path objectsDir() {
        return assetsDir().resolve("objects");
    }

    public Path virtualAssetsDir() {
        return assetsDir().resolve("virtual");
    }

    public Path modsDir() {
        return gameDirectory.resolve("mods");
    }

    /** Archivo que los instaladores de loaders usan para detectar la carpeta. */
    public Path launcherProfilesFile() {
        return gameDirectory.resolve("launcher_profiles.json");
    }

    public Path javaDir() {
        return cacheDir().resolve("java");
    }

    public Path manifestsDir() {
        return cacheDir().resolve("manifests");
    }

    public Path backupDir() {
        return home.resolve("backup");
    }

    public Path logsDir() {
        return home.resolve("logs");
    }

    public Path versionDir(String versionId) {
        return versionsDir().resolve(versionId);
    }

    public Path versionFile(String versionId) {
        return versionDir(versionId).resolve(versionId + ".json");
    }

    public Path clientJar(String versionId) {
        return versionDir(versionId).resolve(versionId + ".jar");
    }

    public Path instanceDir(String instanceId) {
        return instancesDir().resolve(instanceId);
    }

    public void ensureDirectories() throws IOException {
        Files.createDirectories(home);
        Files.createDirectories(instancesDir());
        Files.createDirectories(cacheDir());
        Files.createDirectories(backupDir());
        Files.createDirectories(logsDir());
        Files.createDirectories(gameDirectory);
        Files.createDirectories(versionsDir());
        Files.createDirectories(librariesDir());
        Files.createDirectories(assetsDir());
    }
}
