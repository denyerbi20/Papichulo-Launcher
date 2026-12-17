// SPDX-License-Identifier: GPL-3.0-or-later

package dev.chulo.core.config;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Launcher data paths. Everything lives under a single Minecraft directory
 * (by default {@code ~/.minecraft}): profiles, settings, accounts, caches,
 * logs, backups and the game files ({@code versions/}, {@code libraries/},
 * {@code assets/} and {@code mods/}).
 *
 * <p>The root can be isolated with the {@code CHULO_MINECRAFT} environment
 * variable. {@code CHULO_HOME} is still accepted as a deprecated alias for
 * backwards compatibility.</p>
 */
public final class ChuloPaths {
    private final Path root;
    private final Path legacyHome;

    public ChuloPaths(Path root) {
        this(root, null);
    }

    private ChuloPaths(Path root, Path legacyHome) {
        this.root = root.toAbsolutePath().normalize();
        this.legacyHome = legacyHome == null ? null : legacyHome.toAbsolutePath().normalize();
    }

    public static ChuloPaths defaultPaths() {
        String override = System.getenv("CHULO_MINECRAFT");
        if (override != null && !override.isBlank()) {
            return new ChuloPaths(Path.of(override));
        }
        String legacyOverride = System.getenv("CHULO_HOME");
        if (legacyOverride != null && !legacyOverride.isBlank()) {
            return new ChuloPaths(Path.of(legacyOverride));
        }
        Path home = Path.of(System.getProperty("user.home"));
        return new ChuloPaths(home.resolve(".minecraft"), home.resolve(".chulo"));
    }

    /** Root directory that contains all launcher and game data. */
    public Path root() {
        return root;
    }

    /** Legacy data folder to migrate once, or {@code null} when isolated. */
    public Path legacyHome() {
        return legacyHome;
    }

    public Path settingsFile() {
        return root.resolve("settings.json");
    }

    public Path accountsFile() {
        return root.resolve("accounts.json");
    }

    public Path cacheDir() {
        return root.resolve("cache");
    }

    /** Global game directory (the Minecraft root itself). */
    public Path gameDirectory() {
        return root;
    }

    public Path versionsDir() {
        return root.resolve("versions");
    }

    public Path librariesDir() {
        return root.resolve("libraries");
    }

    public Path assetsDir() {
        return root.resolve("assets");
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
        return root.resolve("mods");
    }

    /** File that mod loader installers use to detect the game directory. */
    public Path launcherProfilesFile() {
        return root.resolve("launcher_profiles.json");
    }

    public Path javaDir() {
        return cacheDir().resolve("java");
    }

    public Path manifestsDir() {
        return cacheDir().resolve("manifests");
    }

    public Path backupDir() {
        return root.resolve("backup");
    }

    public Path logsDir() {
        return root.resolve("logs");
    }

    /** Per-version extracted natives shared by every profile. */
    public Path nativesDir(String versionId) {
        return root.resolve("natives").resolve(versionId);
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

    public void ensureDirectories() throws IOException {
        Files.createDirectories(root);
        Files.createDirectories(cacheDir());
        Files.createDirectories(backupDir());
        Files.createDirectories(logsDir());
        Files.createDirectories(versionsDir());
        Files.createDirectories(librariesDir());
        Files.createDirectories(assetsDir());
    }
}
