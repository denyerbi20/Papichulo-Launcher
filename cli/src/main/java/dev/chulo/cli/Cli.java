// SPDX-License-Identifier: GPL-3.0-or-later

package dev.chulo.cli;

import dev.chulo.core.Chulo;
import dev.chulo.core.ChuloException;
import dev.chulo.core.auth.Session;
import dev.chulo.core.config.ChuloPaths;
import dev.chulo.core.imports.ImportReport;
import dev.chulo.core.imports.ImportResult;
import dev.chulo.core.imports.ImportedProfile;
import dev.chulo.core.instance.CreateRequest;
import dev.chulo.core.instance.Instance;
import dev.chulo.core.java.JavaRuntime;
import dev.chulo.core.launch.LaunchPlan;
import dev.chulo.core.version.Environment;
import dev.chulo.core.version.Library;
import dev.chulo.core.version.VersionDetails;
import dev.chulo.core.version.VersionSummary;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** Implementación de los subcomandos. */
final class Cli {
    private static final String DEFAULT_MINECRAFT = System.getProperty("user.home") + "/.minecraft";
    int run(String[] argv) {
        List<String> args = new ArrayList<>(List.of(argv));
        Path dataDir = null;
        boolean verbose = false;
        boolean help = false;
        boolean version = false;
        List<String> cleaned = new ArrayList<>();
        for (int i = 0; i < args.size(); i++) {
            String token = args.get(i);
            if ("--data-dir".equals(token) || "--home".equals(token)) {
                if (i + 1 >= args.size()) {
                    System.err.println("error: falta el valor de " + token);
                    return 2;
                }
                dataDir = Path.of(args.get(++i));
            } else if (token.startsWith("--data-dir=")) {
                dataDir = Path.of(token.substring("--data-dir=".length()));
            } else if ("--verbose".equals(token)) {
                verbose = true;
            } else if ("--help".equals(token) || "-h".equals(token)) {
                help = true;
            } else if ("--version".equals(token)) {
                version = true;
            } else {
                cleaned.add(token);
            }
        }
        System.setProperty("org.slf4j.simpleLogger.defaultLogLevel", verbose ? "info" : "warn");
        if (version) {
            System.out.println("chulo " + Chulo.VERSION);
            return 0;
        }
        if (help || cleaned.isEmpty()) {
            usage();
            return cleaned.isEmpty() && !help ? 2 : 0;
        }

        ChuloPaths paths = dataDir == null ? ChuloPaths.defaultPaths() : new ChuloPaths(dataDir);
        String command = cleaned.get(0);
        Args parsed = Args.parse(cleaned.subList(1, cleaned.size()), flagsFor(command));
        try (Chulo chulo = Chulo.open(paths)) {
            switch (command) {
                case "list" -> list(chulo, parsed);
                case "versions" -> versions(chulo, parsed);
                case "create" -> create(chulo, parsed);
                case "install" -> install(chulo, parsed);
                case "resolve" -> resolve(chulo, parsed);
                case "plan" -> plan(chulo, parsed);
                case "launch" -> {
                    return launch(chulo, parsed);
                }
                case "import" -> importProfiles(chulo, parsed);
                case "doctor" -> {
                    return doctor(chulo);
                }
                case "help" -> usage();
                default -> throw new CliException("Comando desconocido: " + command);
            }
            return 0;
        } catch (CliException e) {
            System.err.println("error: " + e.getMessage());
            return 2;
        } catch (ChuloException e) {
            System.err.println("error: " + e.getMessage());
            if (verbose) {
                e.printStackTrace(System.err);
            }
            return 1;
        } catch (IOException | InterruptedException e) {
            System.err.println("error: " + e.getMessage());
            if (verbose) {
                e.printStackTrace(System.err);
            }
            if (e instanceof InterruptedException) {
                Thread.currentThread().interrupt();
            }
            return 1;
        }
    }

    private static final Set<String> COMMON_FLAGS = Set.of("help", "verbose");

    private static Set<String> flagsFor(String command) {
        return switch (command) {
            case "import" -> Set.of("apply", "copy-mods", "help");
            case "plan", "launch" -> Set.of("offline", "no-java-download", "help");
            default -> Set.of("help");
        };
    }

    private void list(Chulo chulo, Args args) {
        args.validate(Set.of(), COMMON_FLAGS);
        List<Instance> instances = chulo.instances().list();
        if (instances.isEmpty()) {
            System.out.println("No hay instancias. Crea una con: chulo create MiMundo --mc 1.21.4");
            return;
        }
        System.out.printf("%-28s %-24s %-12s %-14s %-10s %s%n",
                "ID", "NOMBRE", "VERSIÓN", "CARGADOR", "RAM", "CUENTA");
        for (Instance instance : instances) {
            System.out.printf("%-28s %-24s %-12s %-14s %-10s %s%n",
                    instance.id,
                    truncate(instance.name, 24),
                    instance.mcVersion,
                    truncate(instance.loaderDisplay(), 14),
                    instance.memory.maxMiB + "M",
                    instance.account == null ? "-" : instance.account);
        }
    }

    private void versions(Chulo chulo, Args args) {
        args.validate(Set.of("type", "limit"), COMMON_FLAGS);
        String type = args.option("type", "release");
        int limit = intOption(args, "limit", 25);
        List<VersionSummary> versions = chulo.versions().versions().stream()
                .filter(version -> type == null || type.isBlank() || type.equalsIgnoreCase(version.type()))
                .limit(Math.max(1, limit))
                .toList();
        for (VersionSummary version : versions) {
            System.out.printf("%-16s %-9s %s%n", version.id(), version.type(),
                    version.releaseTime() == null ? "" : version.releaseTime());
        }
        System.out.println("Total mostradas: " + versions.size());
    }

    private void create(Chulo chulo, Args args) {
        args.validate(Set.of("mc", "ram", "min-ram", "java", "resolution", "account", "loader"),
                COMMON_FLAGS);
        String name = String.join(" ", args.positionals()).trim();
        if (name.isBlank()) {
            throw new CliException("Uso: chulo create <nombre> --mc <versión> [--ram 2048]");
        }
        String mc = args.option("mc");
        if (mc == null || mc.isBlank()) {
            throw new CliException("Falta --mc <versión>");
        }
        int ram = intOption(args, "ram", chulo.settings().defaultMaxMemoryMiB);
        int minRam = intOption(args, "min-ram", 512);
        Instance.Resolution resolution = resolution(args.option("resolution"));
        CreateRequest request = new CreateRequest(name, mc, minRam, ram, args.option("java"),
                resolution, args.option("account", "Jugador"), args.option("loader", "vanilla"));
        Instance instance = chulo.instances().create(request);
        System.out.println("Instancia creada: " + instance.id);
        System.out.println("  Minecraft " + instance.mcVersion + ", " + instance.memory.maxMiB + " MiB");
    }

    private void install(Chulo chulo, Args args) {
        args.validate(Set.of(), COMMON_FLAGS);
        String version = one(args, "Uso: chulo install <versión>");
        chulo.installer().install(version, new ConsoleProgress());
        System.out.println("Versión instalada en " + chulo.paths().versionDir(version));
    }

    private void resolve(Chulo chulo, Args args) {
        args.validate(Set.of(), COMMON_FLAGS);
        String version = one(args, "Uso: chulo resolve <versión>");
        VersionDetails details = chulo.versions().details(version);
        Environment environment = Environment.current();
        List<Library> libraries = details.libraries().stream()
                .filter(library -> library.allows(environment))
                .toList();
        System.out.println("Versión:        " + details.id() + " (" + details.type() + ")");
        System.out.println("Main class:     " + details.mainClass());
        System.out.println("Java requerido: " + details.javaVersionOrDefault().majorVersion()
                + " (" + details.javaVersionOrDefault().component() + ")");
        System.out.println("Cliente:        " + (details.client() == null ? "no"
                : details.client().size() + " bytes, SHA-1 " + details.client().sha1()));
        System.out.println("Assets:         " + (details.assetIndex() == null ? "no"
                : details.assetIndex().id() + ", " + details.assetIndex().totalSize() + " bytes"));
        System.out.println("Librerías:      " + details.libraries().size()
                + " totales, " + libraries.size() + " aplicables a " + environment.os().mojangName()
                + "/" + environment.arch());
        if (details.inheritsFrom() != null) {
            System.out.println("Hereda de:      " + details.inheritsFrom() + " (no soportado)");
        }
    }

    private void plan(Chulo chulo, Args args) throws IOException, InterruptedException {
        args.validate(Set.of("account"), Set.of("offline", "no-java-download", "help", "verbose"));
        String name = one(args, "Uso: chulo plan <instancia> [--account nombre]");
        Instance instance = chulo.instances().find(name)
                .orElseThrow(() -> new CliException("No existe la instancia '" + name + "'"));
        boolean downloads = !args.flag("no-java-download");
        boolean previous = chulo.settings().downloadJava;
        chulo.settings().downloadJava = downloads;
        try {
            Session session = args.option("account") == null
                    ? chulo.instances().sessionFor(instance)
                    : new dev.chulo.core.auth.OfflineAuthProvider()
                    .login(new dev.chulo.core.auth.LoginRequest(args.option("account")));
            LaunchPlan plan = chulo.instances().plan(instance, session, new ConsoleProgress());
            System.out.println("Java:      " + plan.javaExecutable());
            System.out.println("Juego:     " + plan.gameDir());
            System.out.println("Nativos:   " + plan.nativesDir());
            System.out.println("Classpath: " + plan.classpath().size() + " entradas");
            System.out.println("Comando:");
            System.out.println("  " + plan.preview());
        } finally {
            chulo.settings().downloadJava = previous;
        }
    }

    private int launch(Chulo chulo, Args args) throws IOException, InterruptedException {
        args.validate(Set.of("account"), Set.of("offline", "no-java-download", "help", "verbose"));
        String name = one(args, "Uso: chulo launch <instancia> [--account nombre]");
        Instance instance = chulo.instances().find(name)
                .orElseThrow(() -> new CliException("No existe la instancia '" + name + "'"));
        boolean previous = chulo.settings().downloadJava;
        chulo.settings().downloadJava = !args.flag("no-java-download");
        try {
            Session session = args.option("account") == null
                    ? chulo.instances().sessionFor(instance)
                    : new dev.chulo.core.auth.OfflineAuthProvider()
                    .login(new dev.chulo.core.auth.LoginRequest(args.option("account")));
            int exit = chulo.instances().launch(instance, session, new ConsoleProgress(), System.out::println);
            System.out.println("El juego terminó con código " + exit);
            return exit;
        } finally {
            chulo.settings().downloadJava = previous;
        }
    }

    private void importProfiles(Chulo chulo, Args args) {
        args.validate(Set.of(), COMMON_FLAGS);
        Path source = args.positionals().isEmpty() ? Path.of(DEFAULT_MINECRAFT)
                : Path.of(String.join(" ", args.positionals()));
        ImportReport report = chulo.importer().scan(source);
        System.out.println("Directorio: " + report.workDir());
        System.out.println("Perfiles:   " + report.profiles().size()
                + " | mods detectados: " + report.modCount());
        for (ImportedProfile profile : report.profiles()) {
            Instance instance = profile.instance();
            System.out.printf("- %s [%s]%s%n", instance.name, instance.id,
                    profile.alreadyExists() ? " (ya existe)" : "");
            System.out.println("  Minecraft " + instance.mcVersion + ", " + instance.loaderDisplay()
                    + ", " + instance.memory.maxMiB + " MiB, cuenta " + instance.account);
            if (instance.resolution != null) {
                System.out.println("  Resolución " + instance.resolution.width + "x" + instance.resolution.height);
            }
            if (instance.java.path != null) {
                System.out.println("  Java " + instance.java.path);
            }
            if (profile.externalGameDir()) {
                System.out.println("  AVISO: gameDir externo no se copia: " + profile.sourceGameDir());
            }
            if (!profile.mods().isEmpty()) {
                long disabled = profile.mods().stream().filter(mod -> !mod.enabled()).count();
                System.out.println("  Mods: " + profile.mods().size() + " (" + disabled + " desactivados)");
            }
        }
        for (String warning : report.warnings()) {
            System.out.println("AVISO: " + warning);
        }
        if (!args.flag("apply")) {
            System.out.println("Simulación: no se ha escrito nada. Usa --apply para crear las instancias.");
            return;
        }
        ImportResult result = chulo.importer().apply(report, args.flag("copy-mods"));
        System.out.println("Creadas: " + result.created() + " | omitidas: " + result.skipped()
                + " | mods copiados: " + result.modsCopied());
        System.out.println("Copia de seguridad: " + result.backupDir());
        for (String warning : result.warnings()) {
            System.out.println("AVISO: " + warning);
        }
    }

    private int doctor(Chulo chulo) {
        boolean ok = true;
        System.out.println("Chulo " + Chulo.VERSION + " - diagnóstico");
        System.out.println("Datos:   " + chulo.paths().home());
        try {
            Files.createDirectories(chulo.paths().home());
            Path probe = Files.createTempFile(chulo.paths().home(), ".doctor", ".tmp");
            Files.deleteIfExists(probe);
            System.out.println("[OK]    directorio de datos escribible");
        } catch (IOException e) {
            ok = false;
            System.out.println("[FALLO] directorio de datos no escribible: " + e.getMessage());
        }

        List<JavaRuntime> runtimes = chulo.javaService().detect();
        if (runtimes.isEmpty()) {
            System.out.println("[AVISO] no se detectó ningún Java local"
                    + (chulo.settings().downloadJava ? "; se descargará al lanzar" : ""));
        } else {
            for (JavaRuntime runtime : runtimes) {
                System.out.println("[OK]    " + runtime.display() + " -> " + runtime.executable());
            }
        }

        try {
            String latest = chulo.versions().latestRelease();
            System.out.println("[OK]    manifiesto accesible; última release: " + latest);
        } catch (ChuloException e) {
            ok = false;
            System.out.println("[FALLO] manifiesto no accesible: " + e.getMessage());
        }

        try {
            long usable = Files.getFileStore(chulo.paths().home()).getUsableSpace();
            System.out.println("[OK]    espacio libre: " + (usable / (1024 * 1024)) + " MiB");
        } catch (IOException e) {
            System.out.println("[AVISO] no se pudo consultar el espacio libre: " + e.getMessage());
        }

        List<Instance> instances = chulo.instances().list();
        System.out.println("[OK]    " + instances.size() + " instancias válidas");
        System.out.println(ok ? "Diagnóstico completado." : "Diagnóstico con fallos.");
        return ok ? 0 : 1;
    }

    private static String one(Args args, String usage) {
        if (args.positionals().isEmpty()) {
            throw new CliException(usage);
        }
        return String.join(" ", args.positionals());
    }

    private static int intOption(Args args, String name, int defaultValue) {
        String value = args.option(name);
        if (value == null) {
            return defaultValue;
        }
        try {
            int parsed = Integer.parseInt(value);
            if (parsed <= 0) {
                throw new CliException("--" + name + " debe ser positivo");
            }
            return parsed;
        } catch (NumberFormatException e) {
            throw new CliException("--" + name + " no es un número: " + value);
        }
    }

    private static Instance.Resolution resolution(String value) {
        if (value == null) {
            return null;
        }
        String[] parts = value.toLowerCase(Locale.ROOT).split("x");
        if (parts.length != 2) {
            throw new CliException("--resolution debe tener el formato Ancho x Alto, por ejemplo 1280x720");
        }
        try {
            int width = Integer.parseInt(parts[0].trim());
            int height = Integer.parseInt(parts[1].trim());
            if (width <= 0 || height <= 0) {
                throw new CliException("--resolution debe ser positiva");
            }
            return new Instance.Resolution(width, height);
        } catch (NumberFormatException e) {
            throw new CliException("--resolution no es válida: " + value);
        }
    }

    private static String truncate(String text, int max) {
        if (text == null) {
            return "";
        }
        return text.length() <= max ? text : text.substring(0, max - 1) + "…";
    }

    private static void usage() {
        System.out.println("""
                chulo - launcher de Minecraft de código abierto

                Uso: chulo [--data-dir RUTA] [--verbose] <comando> [opciones]

                Comandos:
                  list                          Lista las instancias
                  versions [--type release]     Lista versiones de Minecraft
                  create <nombre> --mc <ver>    Crea una instancia aislada
                  install <ver>                 Instala una versión vanilla en la caché
                  resolve <ver>                 Muestra metadatos de una versión sin instalar
                  plan <instancia>              Instala y muestra la línea de lanzamiento
                  launch <instancia>            Instala y lanza el juego
                  import [ruta] [--apply]       Importa perfiles antiguos (simulación por defecto)
                  doctor                        Comprueba Java, rutas, red y datos

                Opciones de create:
                  --ram MIB  --min-ram MIB  --java RUTA  --resolution 1280x720
                  --account NOMBRE  --loader vanilla

                Opciones de launch/plan:
                  --account NOMBRE  --no-java-download

                Opciones de import:
                  --apply       Escribe las instancias (antes hace copia de seguridad)
                  --copy-mods   Copia los mods asignados a cada instancia
                """);
    }
}
