// SPDX-License-Identifier: GPL-3.0-or-later

package dev.chulo.core;

import dev.chulo.core.auth.AccountStore;
import dev.chulo.core.auth.AuthService;
import dev.chulo.core.auth.AuthlibInjector;
import dev.chulo.core.auth.ElyAuthProvider;
import dev.chulo.core.auth.OfflineAuthProvider;
import dev.chulo.core.assets.AssetService;
import dev.chulo.core.config.ChuloPaths;
import dev.chulo.core.config.Settings;
import dev.chulo.core.config.SettingsStore;
import dev.chulo.core.imports.ProfileImporter;
import dev.chulo.core.install.InstallService;
import dev.chulo.core.migrate.LegacyMigration;
import dev.chulo.core.profile.ProfileService;
import dev.chulo.core.profile.ProfileStore;
import dev.chulo.core.java.JavaService;
import dev.chulo.core.util.Downloader;
import dev.chulo.core.version.VersionService;

import java.io.IOException;

/** Punto de entrada del núcleo: rutas, ajustes y servicios compartidos. */
public final class Chulo implements AutoCloseable {
    public static final String VERSION = "0.1.0-SNAPSHOT";
    public static final String USER_AGENT = "chulo/" + VERSION + " (launcher de codigo abierto)";

    private final ChuloPaths paths;
    private final SettingsStore settingsStore;
    private final Settings settings;
    private final Downloader downloader;
    private final VersionService versions;
    private final AssetService assets;
    private final JavaService javaService;
    private final InstallService installer;
    private final ProfileStore profileStore;
    private final AccountStore accountStore;
    private final AuthService authService;
    private final AuthlibInjector authlibInjector;
    private final ProfileService profileService;
    private final ProfileImporter importer;
    private final LegacyMigration.Report legacyMigration;
    private final boolean createdLauncherProfiles;

    private Chulo(ChuloPaths paths) throws IOException {
        this.paths = paths;
        paths.ensureDirectories();
        this.legacyMigration = LegacyMigration.migrate(paths);
        this.settingsStore = new SettingsStore(paths);
        this.settings = settingsStore.load();
        this.downloader = new Downloader(USER_AGENT, 3);
        this.versions = new VersionService(paths, downloader);
        this.assets = new AssetService(paths, downloader, settings);
        this.javaService = new JavaService(paths, downloader, settings);
        this.installer = new InstallService(paths, versions, assets, downloader, settings);
        this.profileStore = new ProfileStore(paths);
        this.accountStore = new AccountStore(paths);
        this.authService = new AuthService(accountStore);
        // Registrar proveedor offline por defecto
        this.authService.register(new OfflineAuthProvider());
        // Registrar proveedor Ely.by (Yggdrasil)
        this.authService.register(new ElyAuthProvider(downloader));
        this.authlibInjector = new AuthlibInjector(paths, downloader);
        this.profileService = new ProfileService(paths, profileStore, installer, javaService,
                assets, settings, authService, accountStore, authlibInjector, VERSION);
        this.importer = new ProfileImporter(paths, profileStore);
        // Prepare the shared game directory on first run: the loaders' installers
        // refuse to run without launcher_profiles.json, and the user may want to
        // install Forge/Fabric before any vanilla version exists.
        this.createdLauncherProfiles = installer.ensureLauncherProfiles();
    }

    public static Chulo open() {
        return open(ChuloPaths.defaultPaths());
    }

    public static Chulo open(ChuloPaths paths) {
        try {
            return new Chulo(paths);
        } catch (IOException e) {
            throw new ChuloException("No se pudo preparar " + paths.root() + ": " + e.getMessage(), e);
        }
    }

    public ChuloPaths paths() {
        return paths;
    }

    public Settings settings() {
        return settings;
    }

    public void saveSettings() {
        settingsStore.save(settings);
    }

    public Downloader downloader() {
        return downloader;
    }

    public VersionService versions() {
        return versions;
    }

    public AssetService assets() {
        return assets;
    }

    public JavaService javaService() {
        return javaService;
    }

    public InstallService installer() {
        return installer;
    }

    public ProfileStore profileStore() {
        return profileStore;
    }

    public ProfileService profiles() {
        return profileService;
    }

    public ProfileImporter importer() {
        return importer;
    }

    /** Report of the one-shot legacy {@code .chulo} migration, if any. */
    public LegacyMigration.Report legacyMigration() {
        return legacyMigration;
    }

    /**
     * {@code true} cuando {@code launcher_profiles.json} se creó en esta
     * ejecución porque faltaba (arranque sobre una carpeta de juego vacía).
     */
    public boolean createdLauncherProfiles() {
        return createdLauncherProfiles;
    }

    public AccountStore accountStore() {
        return accountStore;
    }

    public AuthService authService() {
        return authService;
    }

    public AuthlibInjector authlibInjector() {
        return authlibInjector;
    }

    @Override
    public void close() {
        downloader.close();
    }
}
