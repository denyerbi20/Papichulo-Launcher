// SPDX-License-Identifier: GPL-3.0-or-later

package dev.chulo.core.launch;

import java.nio.file.Path;
import java.util.List;

/** Línea de lanzamiento lista para ejecutar. */
public record LaunchPlan(List<String> command, Path gameDir, Path nativesDir, Path javaExecutable,
                         String mainClass, List<Path> classpath, String versionId) {
    public LaunchPlan {
        command = List.copyOf(command);
        classpath = List.copyOf(classpath);
    }

    public String preview() {
        StringBuilder builder = new StringBuilder();
        for (String argument : command) {
            if (!builder.isEmpty()) {
                builder.append(' ');
            }
            if (argument.contains(" ")) {
                builder.append('"').append(argument).append('"');
            } else {
                builder.append(argument);
            }
        }
        return builder.toString();
    }
}
