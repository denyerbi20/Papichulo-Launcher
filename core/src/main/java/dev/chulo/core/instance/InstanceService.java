// SPDX-License-Identifier: GPL-3.0-or-later

package dev.chulo.core.instance;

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

/** Creación, instalación y lanzamiento de instancias aisladas. */
public final class InstanceService {
    private final ChuloPaths paths;
    private final InstanceStore store;
    private final InstallService installer;
    private final JavaService javaService;
    private final AssetService assets;
    private final Settings settings;
    private final AuthService authService;
    private final AccountStore accountStore;
    private final AuthlibInjector authlibInjector;
    private final String launcherVersion;

    public InstanceService(ChuloPaths paths, InstanceStore store, InstallService installer,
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

    public Instance create(CreateRequest request) {
        if (request == null) {
            throw new InstanceException("Faltan datos de la instancia");
        }
        if (request.name() == null || request.name().isBlank()) {
            throw new InstanceException("La instancia necesita un nombre");
        }
        if (request.mcVersion() == null || request.mcVersion().isBlank()) {
            throw new InstanceException("La instancia necesita una versión de Minecraft");
        }
        String id = Slugs.stableId(request.name(), request.name(), request.mcVersion());
        int counter = 2;
        while (store.exists(id)) {
            id = Slugs.stableId(request.name(), request.name(), request.mcVersion()) + "-" + counter;
            counter++;
        }

        Instance instance = new Instance();
        instance.id = id;
        instance.name = request.name().trim();
        instance.mcVersion = request.mcVersion().trim();
        instance.loader = new Instance.Loader(
                request.loaderType() == null || request.loaderType().isBlank()
                        ? "vanilla" : request.loaderType().toLowerCase(Locale.ROOT),
                null);
        instance.memory = new Instance.MemorySettings(
                Math.max(0, request.memoryMinMiB()),
                request.memoryMaxMiB() > 0 ? request.memoryMaxMiB() : settings.defaultMaxMemoryMiB);
        instance.resolution = request.resolution();
        instance.account = request.account() == null || request.account().isBlank()
                ? "Jugador" : request.account();
        // New profiles start disconnected; they only become authenticated after
        // an explicit login from the UI (which sets sessionActive and accountRef).
        instance.sessionActive = false;
        if (request.javaPath() != null && !request.javaPath().isBlank()) {
            instance.java.path = request.javaPath();
        }
        instance.createdAt = Instant.now().toString();
        store.save(instance);
        return instance;
    }

    public List<Instance> list() {
        return store.list();
    }

    public Optional<Instance> find(String idOrName) {
        return store.find(idOrName);
    }

    /** Guarda cambios de una instancia existente (nombre, RAM, Java, resolución, etc.). */
    public Instance update(Instance instance) {
        if (instance == null || instance.id == null || !store.exists(instance.id)) {
            throw new InstanceException("La instancia que se quiere actualizar no existe");
        }
        store.save(instance);
        return instance;
    }

    /**
     * Mueve una instancia a la copia de seguridad en vez de borrarla directamente.
     * Devuelve la ruta de la copia.
     */
    public Path delete(Instance instance) {
        if (instance == null || instance.id == null) {
            throw new InstanceException("Instancia nula");
        }
        return store.delete(instance.id);
    }

    public InstalledVersion install(Instance instance, ProgressListener listener) {
        return installer.install(instance.mcVersion, listener);
    }

    public LaunchPlan plan(Instance instance, Session session, ProgressListener listener) {
        Session effective = session != null ? session : sessionFor(instance);
        List<String> extraJvmArgs = List.of();
        if ("elyby".equals(effective.provider())) {
            java.nio.file.Path injectorJar = authlibInjector.ensure(listener);
            extraJvmArgs = List.of(authlibInjector.javaAgentArgument(injectorJar));
        }

        InstalledVersion installed = installer.install(instance.mcVersion, listener);
        String instanceJava = instance.java == null ? null : instance.java.path;
        JavaRuntime java = javaService.ensure(installed.details(), instanceJava, listener);

        Path instanceDir = store.directory(instance.id);
        Path gameDir = store.gameDirectory(instance.id);
        try {
            Files.createDirectories(gameDir);
        } catch (IOException e) {
            throw new InstanceException("No se pudo crear el directorio de juego: " + e.getMessage(), e);
        }

        Path assetsDir = assets.prepare(installed.assetIndex(), installed.assetsRoot(), gameDir, listener);
        Path nativesDir = instanceDir.resolve("natives");
        NativeExtractor.extract(installed, nativesDir, listener);

        return LaunchPlanner.plan(installed, instance, effective, java, gameDir, assetsDir, nativesDir,
                launcherVersion, extraJvmArgs);
    }

    public int launch(Instance instance, Session session, ProgressListener listener,
                      Consumer<String> output) throws IOException, InterruptedException {
        return launch(instance, session, listener, output, null);
    }

    /**
     * Lanza el juego y entrega el proceso a {@code onStart} para poder detenerlo desde la UI.
     */
    public int launch(Instance instance, Session session, ProgressListener listener,
                      Consumer<String> output, Consumer<Process> onStart)
            throws IOException, InterruptedException {
        LaunchPlan plan = plan(instance, session, listener);
        Path logFile = store.directory(instance.id)
                .resolve("logs")
                .resolve("launch-" + DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss")
                        .withZone(java.time.ZoneOffset.UTC).format(Instant.now()) + ".log");
        instance.lastPlayed = Instant.now().toString();
        store.save(instance);
        listener.message("juego", "Iniciando " + plan.mainClass());
        return GameLauncher.run(plan, logFile, output, onStart);
    }

    public Session sessionFor(Instance instance) {
        // 1. Solo un perfil con sesión activa puede reutilizar su cuenta
        //    encadenada. Tras «Desconectar» la referencia se borra y no se
        //    restaura nada sin un login explícito.
        if (instance.sessionActive && instance.accountRef != null && instance.accountRef.isValid()) {
            Optional<Account> account = accountStore.findByProviderAndUuid(
                    instance.accountRef.provider, instance.accountRef.uuid);
            if (account.isPresent()) {
                return authService.sessionFor(account.get());
            }
            if (!"offline".equals(instance.accountRef.provider)) {
                throw new AuthException("La cuenta " + instance.accountRef.name
                        + " ya no está guardada; vuelve a iniciar sesión.");
            }
        }
        // 2. Fallback: cuenta offline por nombre (compatibilidad con perfiles antiguos)
        if (instance.account != null && !instance.account.isBlank() && !"Jugador".equals(instance.account)) {
            return new OfflineAuthProvider().login(new LoginRequest(instance.account));
        }
        // 3. Por defecto: cuenta offline genérica
        return new OfflineAuthProvider().login(new LoginRequest("Jugador"));
    }
}
