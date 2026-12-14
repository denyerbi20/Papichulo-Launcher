// SPDX-License-Identifier: GPL-3.0-or-later

package dev.chulo.core.java;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/** Detecta instalaciones locales de Java y su versión mayor. */
public final class JavaDetector {
    private static final Logger LOG = LoggerFactory.getLogger(JavaDetector.class);
    private static final Pattern VERSION_PATTERN = Pattern.compile("version \"([^\"]+)\"");
    private static final String EXE = isWindows() ? "java.exe" : "java";

    private JavaDetector() {
    }

    public static List<JavaRuntime> detect(Path managedRoot, String configuredPath) {
        Map<String, JavaRuntime> found = new LinkedHashMap<>();
        for (Path candidate : candidates(managedRoot, configuredPath)) {
            if (candidate == null || !Files.isRegularFile(candidate)) {
                continue;
            }
            Path normalized = candidate.toAbsolutePath().normalize();
            String key = realKey(normalized);
            if (found.containsKey(key)) {
                continue;
            }
            JavaRuntime runtime = probe(normalized, managedRoot);
            if (runtime != null) {
                found.put(key, runtime);
            }
        }
        return new ArrayList<>(found.values());
    }

    private static String realKey(Path path) {
        try {
            return path.toRealPath().toString();
        } catch (IOException e) {
            return path.toString();
        }
    }

    public static JavaRuntime probe(Path executable, Path managedRoot) {
        try {
            Process process = new ProcessBuilder(executable.toString(), "-version")
                    .redirectErrorStream(true)
                    .start();
            String output = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
            if (!process.waitFor(15, TimeUnit.SECONDS)) {
                process.destroyForcibly();
                return null;
            }
            if (process.exitValue() != 0) {
                return null;
            }
            String version = parseVersion(output);
            if (version == null) {
                return null;
            }
            int major = majorOf(version);
            if (major <= 0) {
                return null;
            }
            boolean managed = managedRoot != null
                    && executable.toAbsolutePath().normalize().startsWith(managedRoot.toAbsolutePath().normalize());
            return new JavaRuntime(executable, major, version, vendorOf(output), managed);
        } catch (IOException | InterruptedException e) {
            if (e instanceof InterruptedException) {
                Thread.currentThread().interrupt();
            }
            LOG.debug("No se pudo probar {}: {}", executable, e.getMessage());
            return null;
        }
    }

    public static String parseVersion(String output) {
        if (output == null) {
            return null;
        }
        Matcher matcher = VERSION_PATTERN.matcher(output);
        if (matcher.find()) {
            return matcher.group(1);
        }
        return null;
    }

    public static int majorOf(String version) {
        if (version == null || version.isBlank()) {
            return -1;
        }
        String cleaned = version.startsWith("\"") ? version.substring(1) : version;
        String[] parts = cleaned.split("[.\\-_+]");
        try {
            if (parts.length >= 2 && "1".equals(parts[0])) {
                return Integer.parseInt(parts[1]);
            }
            return Integer.parseInt(parts[0]);
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    public static Path resolveExecutable(String configured) {
        if (configured == null || configured.isBlank()) {
            return null;
        }
        Path path = Path.of(configured);
        if (Files.isDirectory(path)) {
            Path candidate = path.resolve("bin").resolve(EXE);
            return Files.isRegularFile(candidate) ? candidate : null;
        }
        if (Files.isRegularFile(path)) {
            return path;
        }
        String pathEnv = System.getenv("PATH");
        if (pathEnv != null) {
            for (String entry : pathEnv.split(java.io.File.pathSeparator)) {
                Path candidate = Path.of(entry).resolve(configured);
                if (Files.isRegularFile(candidate)) {
                    return candidate;
                }
            }
        }
        return null;
    }

    private static List<Path> candidates(Path managedRoot, String configuredPath) {
        List<Path> candidates = new ArrayList<>();
        Path configured = resolveExecutable(configuredPath);
        if (configured != null) {
            candidates.add(configured);
        }
        addHome(candidates, System.getProperty("java.home"));
        addHome(candidates, System.getenv("JAVA_HOME"));

        String pathEnv = System.getenv("PATH");
        if (pathEnv != null) {
            for (String entry : pathEnv.split(java.io.File.pathSeparator)) {
                candidates.add(Path.of(entry).resolve(EXE));
            }
        }
        addChildren(candidates, Path.of(System.getProperty("user.home"), ".jdks"));
        addHomes(candidates, Path.of("/usr/lib/jvm"));
        addHomes(candidates, Path.of("/usr/lib64/jvm"));
        addHomes(candidates, Path.of("/usr/java"));
        addHomes(candidates, Path.of("/opt/java"));
        addMacHomes(candidates, Path.of("/Library/Java/JavaVirtualMachines"));
        addMacHomes(candidates, Path.of(System.getProperty("user.home"), "Library/Java/JavaVirtualMachines"));

        String programFiles = System.getenv("ProgramFiles");
        if (programFiles != null) {
            addHomes(candidates, Path.of(programFiles, "Java"));
            addHomes(candidates, Path.of(programFiles, "Eclipse Adoptium"));
            addHomes(candidates, Path.of(programFiles, "Microsoft"));
            addHomes(candidates, Path.of(programFiles, "Amazon Corretto"));
        }
        String localAppData = System.getenv("LOCALAPPDATA");
        if (localAppData != null) {
            addHomes(candidates, Path.of(localAppData, "Programs", "Eclipse Adoptium"));
        }

        if (managedRoot != null && Files.isDirectory(managedRoot)) {
            try (Stream<Path> stream = Files.walk(managedRoot, 5)) {
                stream.filter(Files::isRegularFile)
                        .filter(path -> path.getFileName().toString().equals(EXE))
                        .filter(path -> path.getParent() != null && "bin".equals(path.getParent().getFileName().toString()))
                        .forEach(candidates::add);
            } catch (IOException e) {
                LOG.debug("No se pudo recorrer {}: {}", managedRoot, e.getMessage());
            }
        }
        return candidates;
    }

    private static void addHome(List<Path> candidates, String home) {
        if (home != null && !home.isBlank()) {
            candidates.add(Path.of(home, "bin", EXE));
        }
    }

    private static void addChildren(List<Path> candidates, Path root) {
        if (!Files.isDirectory(root)) {
            return;
        }
        try (Stream<Path> stream = Files.list(root)) {
            stream.filter(Files::isDirectory).forEach(dir -> candidates.add(dir.resolve("bin").resolve(EXE)));
        } catch (IOException e) {
            LOG.debug("No se pudo listar {}: {}", root, e.getMessage());
        }
    }

    private static void addHomes(List<Path> candidates, Path root) {
        addChildren(candidates, root);
    }

    private static void addMacHomes(List<Path> candidates, Path root) {
        if (!Files.isDirectory(root)) {
            return;
        }
        try (Stream<Path> stream = Files.list(root)) {
            stream.filter(Files::isDirectory)
                    .forEach(dir -> candidates.add(dir.resolve("Contents").resolve("Home").resolve("bin").resolve(EXE)));
        } catch (IOException e) {
            LOG.debug("No se pudo listar {}: {}", root, e.getMessage());
        }
    }

    private static String vendorOf(String output) {
        String lower = output.toLowerCase(Locale.ROOT);
        if (lower.contains("graalvm")) {
            return "GraalVM";
        }
        if (lower.contains("adoptium") || lower.contains("temurin")) {
            return "Eclipse Temurin";
        }
        if (lower.contains("corretto")) {
            return "Amazon Corretto";
        }
        if (lower.contains("microsoft")) {
            return "Microsoft";
        }
        if (lower.contains("openjdk")) {
            return "OpenJDK";
        }
        if (lower.contains("java(tm)")) {
            return "Oracle";
        }
        return "desconocido";
    }

    private static boolean isWindows() {
        return System.getProperty("os.name", "").toLowerCase(Locale.ROOT).contains("win");
    }
}
