// SPDX-License-Identifier: GPL-3.0-or-later

package dev.chulo.core.launch;

import dev.chulo.core.ChuloException;
import dev.chulo.core.install.InstalledVersion;
import dev.chulo.core.install.ResolvedLibrary;
import dev.chulo.core.util.ProgressEvent;
import dev.chulo.core.util.ProgressListener;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Comparator;
import java.util.Enumeration;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/** Extrae los JAR de nativos con protección contra zip-slip. */
public final class NativeExtractor {
    private NativeExtractor() {
    }

    public static void extract(InstalledVersion installed, Path target, ProgressListener listener) {
        List<ResolvedLibrary> natives = installed.nativeLibraries();
        try {
            deleteRecursively(target);
            Files.createDirectories(target);
        } catch (IOException e) {
            throw new ChuloException("No se pudo limpiar el directorio de nativos " + target + ": "
                    + e.getMessage(), e);
        }
        int total = natives.size();
        int done = 0;
        for (ResolvedLibrary library : natives) {
            Path jar = installed.pathOf(library);
            if (!Files.isRegularFile(jar)) {
                throw new ChuloException("Falta el JAR de nativos " + jar);
            }
            try (ZipFile zip = new ZipFile(jar.toFile())) {
                Enumeration<? extends ZipEntry> entries = zip.entries();
                while (entries.hasMoreElements()) {
                    ZipEntry entry = entries.nextElement();
                    if (entry.isDirectory()) {
                        continue;
                    }
                    String name = entry.getName();
                    if (name.startsWith("META-INF/") || isExcluded(name, library.library().extractExclude())) {
                        continue;
                    }
                    Path destination = target.resolve(name).normalize();
                    if (!destination.startsWith(target.normalize())) {
                        throw new ChuloException("Entrada de nativo fuera del directorio: " + name);
                    }
                    Files.createDirectories(destination.getParent());
                    try (InputStream in = zip.getInputStream(entry)) {
                        Files.copy(in, destination, StandardCopyOption.REPLACE_EXISTING);
                    }
                }
            } catch (IOException e) {
                throw new ChuloException("No se pudo extraer " + jar + ": " + e.getMessage(), e);
            }
            done++;
            listener.onProgress(new ProgressEvent("nativos", jar.getFileName().toString(), done, total));
        }
    }

    private static boolean isExcluded(String name, List<String> excludes) {
        for (String exclude : excludes) {
            if (exclude != null && !exclude.isBlank() && name.startsWith(exclude)) {
                return true;
            }
        }
        return false;
    }

    private static void deleteRecursively(Path root) throws IOException {
        if (!Files.exists(root)) {
            return;
        }
        try (var stream = Files.walk(root)) {
            for (Path path : stream.sorted(Comparator.reverseOrder()).toList()) {
                Files.deleteIfExists(path);
            }
        }
    }
}
