// SPDX-License-Identifier: GPL-3.0-or-later

package dev.chulo.core.launch;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.Instant;
import java.util.function.Consumer;

/** Ejecuta el proceso del juego, guarda el log y lo reenvía a la consola. */
public final class GameLauncher {
    private GameLauncher() {
    }

    public static int run(LaunchPlan plan, Path logFile, Consumer<String> output)
            throws IOException, InterruptedException {
        return run(plan, logFile, output, null);
    }

    /**
     * Ejecuta el juego y entrega el proceso recién arrancado a {@code onStart}; así la UI puede
     * guardarlo y detenerlo. {@code onStart} puede ser {@code null}.
     */
    public static int run(LaunchPlan plan, Path logFile, Consumer<String> output,
                          Consumer<Process> onStart)
            throws IOException, InterruptedException {
        if (logFile != null && logFile.getParent() != null) {
            Files.createDirectories(logFile.getParent());
        }
        ProcessBuilder builder = new ProcessBuilder(plan.command())
                .directory(plan.gameDir().toFile())
                .redirectErrorStream(true);
        Process process = builder.start();
        if (onStart != null) {
            onStart.accept(process);
        }

        Consumer<String> sink = output == null ? line -> {
        } : output;
        try (BufferedWriter log = logFile == null ? null : Files.newBufferedWriter(logFile,
                StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING, StandardOpenOption.WRITE);
             BufferedReader reader = new BufferedReader(new InputStreamReader(
                     process.getInputStream(), StandardCharsets.UTF_8))) {
            writeLine(log, "# " + Instant.now() + " " + plan.preview());
            String line;
            while ((line = reader.readLine()) != null) {
                writeLine(log, line);
                sink.accept(line);
            }
        }
        int exit = process.waitFor();
        if (logFile != null) {
            try (BufferedWriter log = Files.newBufferedWriter(logFile,
                    StandardOpenOption.APPEND, StandardOpenOption.WRITE)) {
                writeLine(log, "# Proceso terminado con código " + exit);
            }
        }
        return exit;
    }

    private static void writeLine(BufferedWriter writer, String line) throws IOException {
        if (writer != null) {
            writer.write(line == null ? "" : line);
            writer.newLine();
            writer.flush();
        }
    }
}
