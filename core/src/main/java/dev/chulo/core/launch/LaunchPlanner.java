// SPDX-License-Identifier: GPL-3.0-or-later

package dev.chulo.core.launch;

import com.google.gson.JsonObject;
import dev.chulo.core.ChuloException;
import dev.chulo.core.auth.Session;
import dev.chulo.core.install.InstalledVersion;
import dev.chulo.core.instance.Instance;
import dev.chulo.core.java.JavaRuntime;
import dev.chulo.core.version.ArgumentEvaluator;
import dev.chulo.core.version.Environment;
import dev.chulo.core.version.VersionDetails;

import java.io.File;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Construye JVM args, game args y classpath para versiones viejas y modernas. */
public final class LaunchPlanner {
    private LaunchPlanner() {
    }

    public static LaunchPlan plan(InstalledVersion installed, Instance instance, Session session,
                                  JavaRuntime java, Path gameDir, Path assetsDir, Path nativesDir,
                                  String launcherVersion) {
        return plan(installed, instance, session, java, gameDir, assetsDir, nativesDir,
                launcherVersion, List.of());
    }

    public static LaunchPlan plan(InstalledVersion installed, Instance instance, Session session,
                                  JavaRuntime java, Path gameDir, Path assetsDir, Path nativesDir,
                                  String launcherVersion, List<String> extraJvmArgs) {
        VersionDetails details = installed.details();
        Map<String, Boolean> features = new LinkedHashMap<>();
        boolean customResolution = instance.resolution != null
                && instance.resolution.width > 0 && instance.resolution.height > 0;
        features.put("has_custom_resolution", customResolution);
        Environment environment = Environment.current(features);

        List<Path> classpathPaths = installed.classpath().stream()
                .map(path -> path.toAbsolutePath().normalize())
                .distinct()
                .toList();
        String classpath = joinClasspath(classpathPaths);

        Map<String, String> variables = new LinkedHashMap<>();
        variables.put("auth_player_name", session.username());
        variables.put("auth_uuid", session.undashedUuid());
        variables.put("auth_access_token", session.accessToken());
        variables.put("user_type", session.userType());
        variables.put("version_name", details.id());
        variables.put("version_type", details.type() == null ? "release" : details.type());
        variables.put("game_directory", gameDir.toAbsolutePath().toString());
        variables.put("assets_root", assetsDir.toAbsolutePath().toString());
        variables.put("assets_index_name", installed.assetIndex().id());
        variables.put("user_properties", "{}");
        variables.put("clientid", "");
        variables.put("auth_xuid", session.xuid());
        variables.put("launcher_name", "chulo");
        variables.put("launcher_version", launcherVersion);
        variables.put("natives_directory", nativesDir.toAbsolutePath().toString());
        variables.put("classpath", classpath);
        variables.put("library_directory", installed.librariesRoot().toAbsolutePath().toString());
        if (customResolution) {
            variables.put("resolution_width", Integer.toString(instance.resolution.width));
            variables.put("resolution_height", Integer.toString(instance.resolution.height));
        }

        List<String> command = new ArrayList<>();
        command.add(java.executable().toString());
        if (instance.memory.minMiB > 0) {
            command.add("-Xms" + instance.memory.minMiB + "M");
        }
        if (instance.memory.maxMiB > 0) {
            command.add("-Xmx" + instance.memory.maxMiB + "M");
        }

        boolean modern = details.arguments() != null;
        if (modern) {
            JsonObject arguments = details.arguments().getAsJsonObject();
            if (arguments.has("jvm")) {
                command.addAll(ArgumentEvaluator.evaluate(arguments.get("jvm"), environment, variables));
            }
        } else {
            command.add("-Djava.library.path=" + nativesDir.toAbsolutePath());
        }
        addBrandFlags(command, launcherVersion);
        if (extraJvmArgs != null) {
            command.addAll(extraJvmArgs);
        }
        if (installed.loggingConfig() != null) {
            command.add("-Dlog4j.configurationFile=" + installed.loggingConfig().toAbsolutePath());
        }
        for (String argument : instance.jvmArgs.isEmpty()
                ? Instance.DEFAULT_JVM_ARGS : instance.jvmArgs) {
            command.add(ArgumentEvaluator.substitute(argument, variables));
        }
        if (!hasClasspathArgument(command)) {
            command.add("-cp");
            command.add(classpath);
        }

        command.add(details.mainClass());

        List<String> gameArguments = new ArrayList<>();
        if (modern) {
            JsonObject arguments = details.arguments().getAsJsonObject();
            if (arguments.has("game")) {
                gameArguments.addAll(ArgumentEvaluator.evaluate(arguments.get("game"), environment, variables));
            }
        } else {
            gameArguments.addAll(ArgumentEvaluator.legacy(details.minecraftArguments(), variables));
        }
        if (gameArguments.isEmpty()) {
            throw new ChuloException("La versión " + details.id() + " no tiene argumentos de juego");
        }
        for (String argument : instance.gameArgs) {
            gameArguments.add(ArgumentEvaluator.substitute(argument, variables));
        }
        if (customResolution) {
            if (!gameArguments.contains("--width")) {
                gameArguments.add("--width");
                gameArguments.add(Integer.toString(instance.resolution.width));
            }
            if (!gameArguments.contains("--height")) {
                gameArguments.add("--height");
                gameArguments.add(Integer.toString(instance.resolution.height));
            }
        }
        command.addAll(gameArguments);

        return new LaunchPlan(command, gameDir, nativesDir, java.executable(), details.mainClass(),
                classpathPaths, details.id());
    }

    private static void addBrandFlags(List<String> command, String launcherVersion) {
        if (command.stream().noneMatch(argument -> argument.startsWith("-Dminecraft.launcher.brand="))) {
            command.add("-Dminecraft.launcher.brand=chulo");
        }
        if (command.stream().noneMatch(argument -> argument.startsWith("-Dminecraft.launcher.version="))) {
            command.add("-Dminecraft.launcher.version=" + launcherVersion);
        }
    }

    private static boolean hasClasspathArgument(List<String> command) {
        for (String argument : command) {
            if ("-cp".equals(argument) || "-classpath".equals(argument)) {
                return true;
            }
        }
        return false;
    }

    private static String joinClasspath(List<Path> paths) {
        StringBuilder builder = new StringBuilder();
        for (Path path : paths) {
            if (!builder.isEmpty()) {
                builder.append(File.pathSeparator);
            }
            builder.append(path);
        }
        return builder.toString();
    }
}
