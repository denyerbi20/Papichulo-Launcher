// SPDX-License-Identifier: GPL-3.0-or-later

package dev.chulo.core.profile;

import dev.chulo.core.auth.Account;
import dev.chulo.core.auth.AccountStore;
import dev.chulo.core.auth.AuthException;
import dev.chulo.core.auth.AuthService;
import dev.chulo.core.auth.AuthlibInjector;
import dev.chulo.core.auth.LoginRequest;
import dev.chulo.core.auth.OfflineAuthProvider;
import dev.chulo.core.auth.Session;
import dev.chulo.core.assets.AssetService;
import dev.chulo.core.config.ChuloPaths;
import dev.chulo.core.config.Settings;
import dev.chulo.core.install.InstallService;
import dev.chulo.core.install.InstalledVersion;
import dev.chulo.core.java.JavaRuntime;
import dev.chulo.core.java.JavaService;
import dev.chulo.core.launch.GameLauncher;
import dev.chulo.core.launch.LaunchPlan;
import dev.chulo.core.launch.LaunchPlanner;
import dev.chulo.core.launch.NativeExtractor;
import dev.chulo.core.util.ProgressListener;
import dev.chulo.core.util.Slugs;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.function.Consumer;

/** Create, install and launch legacy profiles over the shared game directory. */
public final class ProfileService {
    private final ChuloPaths paths;
    private final ProfileStore store;
    private final InstallService installer;
    private final JavaService javaService;
    private final AssetService assets;
    private final Settings settings;
    private final AuthService authService;
    private final AccountStore accountStore;
    private final AuthlibInjector authlibInjector;
    private final String launcherVersion;

    public ProfileService(ChuloPaths paths, ProfileStore store, InstallService installer,
                           JavaService javaService, AssetService assets, Settings settings,
                           AuthService authService, AccountStore accountStore,
                           AuthlibInjector authlibInjector, String launcherVersion) {
        this.paths = paths;
        this.store = store;
        this.installer = installer;
        this.javaService = javaService;
        this.assets = assets;
        this.settings = settings;
        this.authService = authService;
        this.accountStore = accountStore;
        this.authlibInjector = authlibInjector;
        this.launcherVersion = launcherVersion;
    }

    public Profile create(ProfileRequest request) {
        if (request == null) {
            throw new ProfileException("Faltan datos del perfil");
        }
        if (request.name() == null || request.name().isBlank()) {
            throw new ProfileException("El perfil necesita un nombre");
        }
        if (request.versionId() == null || request.versionId().isBlank()) {
            throw new ProfileException("El perfil necesita una versión de Minecraft");
        }
        String id = Slugs.stableId(request.name(), request.name(), request.versionId());
        int counter = 2;
        while (store.exists(id)) {
            id = Slugs.stableId(request.name(), request.name(), request.versionId()) + "-" + counter;
            counter++;
        }

        Profile profile = new Profile();
        profile.id = id;
        profile.name = request.name().trim();
        profile.versionId = request.versionId().trim();
        profile.loader = new Profile.Loader(
                request.loaderType() == null || request.loaderType().isBlank()
                        ? "vanilla" : request.loaderType().toLowerCase(Locale.ROOT),
                null);
        profile.memory = new Profile.MemorySettings(
                Math.max(0, request.memoryMinMiB()),
                request.memoryMaxMiB() > 0 ? request.memoryMaxMiB() : settings.defaultMaxMemoryMiB);
        profile.resolution = request.resolution();
        profile.account = request.account() == null || request.account().isBlank()
                ? "Jugador" : request.account();
        // New profiles start disconnected; they only become authenticated after
        // an explicit login from the UI (which sets sessionActive and accountRef).
        profile.sessionActive = false;
        if (request.javaPath() != null && !request.javaPath().isBlank()) {
            profile.java.path = request.javaPath();
        }
        profile.createdAt = Instant.now().toString();
        store.save(profile);
        return profile;
    }

    public List<Profile> list() {
        return store.list();
    }

    public Optional<Profile> find(String idOrName) {
        return store.find(idOrName);
    }

    /** Guarda cambios de un perfil existente (nombre, RAM, Java, resolución, etc.). */
    public Profile update(Profile profile) {
        if (profile == null || profile.id == null || !store.exists(profile.id)) {
            throw new ProfileException("El perfil que se quiere actualizar no existe");
        }
        store.save(profile);
        return profile;
    }

    /**
     * Backs up {@code launcher_profiles.json} and removes the profile entry.
     * Returns the backup directory.
     */
    public Path delete(Profile profile) {
        if (profile == null || profile.id == null) {
            throw new ProfileException("Perfil nulo");
        }
        return store.delete(profile.id);
    }

    public InstalledVersion install(Profile profile, ProgressListener listener) {
        return installer.install(profile.versionId, listener);
    }

    public LaunchPlan plan(Profile profile, Session session, ProgressListener listener) {
        Session effective = session != null ? session : sessionFor(profile);
        List<String> extraJvmArgs = List.of();
        if ("elyby".equals(effective.provider())) {
            java.nio.file.Path injectorJar = authlibInjector.ensure(listener);
            extraJvmArgs = List.of(authlibInjector.javaAgentArgument(injectorJar));
        }

        InstalledVersion installed = installer.install(profile.versionId, listener);
        String profileJava = profile.java == null ? null : profile.java.path;
        JavaRuntime java = javaService.ensure(installed.details(), profileJava, listener);

        Path gameDir = paths.gameDirectory();
        try {
            Files.createDirectories(gameDir);
        } catch (IOException e) {
            throw new ProfileException("No se pudo crear el directorio de juego: " + e.getMessage(), e);
        }

        Path assetsDir = assets.prepare(installed.assetIndex(), installed.assetsRoot(), gameDir, listener);
        Path nativesDir = paths.nativesDir(profile.versionId);
        NativeExtractor.extract(installed, nativesDir, listener);

        return LaunchPlanner.plan(installed, profile, effective, java, gameDir, assetsDir, nativesDir,
                launcherVersion, extraJvmArgs);
    }

    public int launch(Profile profile, Session session, ProgressListener listener,
                      Consumer<String> output) throws IOException, InterruptedException {
        return launch(profile, session, listener, output, null);
    }

    /**
     * Lanza el juego y entrega el proceso a {@code onStart} para poder detenerlo desde la UI.
     */
    public int launch(Profile profile, Session session, ProgressListener listener,
                      Consumer<String> output, Consumer<Process> onStart)
            throws IOException, InterruptedException {
        LaunchPlan plan = plan(profile, session, listener);
        String stamp = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss")
                .withZone(java.time.ZoneOffset.UTC).format(Instant.now());
        Path logFile = paths.logsDir().resolve("chulo-launch-" + stamp + ".log");
        profile.lastPlayed = Instant.now().toString();
        store.save(profile);
        listener.message("juego", "Iniciando " + plan.mainClass());
        return GameLauncher.run(plan, logFile, output, onStart);
    }

    public Session sessionFor(Profile profile) {
        // 1. Solo un perfil con sesión activa puede reutilizar su cuenta
        //    encadenada. Tras «Desconectar» la referencia se borra y no se
        //    restaura nada sin un login explícito.
        if (profile.sessionActive && profile.accountRef != null && profile.accountRef.isValid()) {
            Optional<Account> account = accountStore.findByProviderAndUuid(
                    profile.accountRef.provider, profile.accountRef.uuid);
            if (account.isPresent()) {
                return authService.sessionFor(account.get());
            }
            if (!"offline".equals(profile.accountRef.provider)) {
                throw new AuthException("La cuenta " + profile.accountRef.name
                        + " ya no está guardada; vuelve a iniciar sesión.");
            }
        }
        // 2. Fallback: cuenta offline por nombre (compatibilidad con perfiles antiguos)
        if (profile.account != null && !profile.account.isBlank() && !"Jugador".equals(profile.account)) {
            return new OfflineAuthProvider().login(new LoginRequest(profile.account));
        }
        // 3. Por defecto: cuenta offline genérica
        return new OfflineAuthProvider().login(new LoginRequest("Jugador"));
    }
}
