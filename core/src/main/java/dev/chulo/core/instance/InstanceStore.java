// SPDX-License-Identifier: GPL-3.0-or-later

package dev.chulo.core.instance;

import com.google.gson.JsonParseException;
import dev.chulo.core.config.ChuloPaths;
import dev.chulo.core.util.AtomicFiles;
import dev.chulo.core.util.Json;
import dev.chulo.core.util.Slugs;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.stream.Stream;

/** Almacén en disco de {@code instances/<id>/instance.json}. */
public final class InstanceStore {
    private static final Logger LOG = LoggerFactory.getLogger(InstanceStore.class);

    private final ChuloPaths paths;

    public InstanceStore(ChuloPaths paths) {
        this.paths = paths;
    }

    public List<Instance> list() {
        Path root = paths.instancesDir();
        if (!Files.isDirectory(root)) {
            return List.of();
        }
        List<Instance> instances = new ArrayList<>();
        try (Stream<Path> stream = Files.list(root)) {
            stream.filter(Files::isDirectory)
                    .map(dir -> dir.resolve("instance.json"))
                    .filter(Files::isRegularFile)
                    .forEach(file -> {
                        try {
                            instances.add(read(file));
                        } catch (InstanceException e) {
                            LOG.warn("Instancia ignorada {}: {}", file, e.getMessage());
                        }
                    });
        } catch (IOException e) {
            throw new InstanceException("No se pudo listar las instancias: " + e.getMessage(), e);
        }
        instances.sort(Comparator.comparing(instance -> instance.name == null ? "" : instance.name));
        return instances;
    }

    public Optional<Instance> find(String idOrName) {
        if (idOrName == null || idOrName.isBlank()) {
            return Optional.empty();
        }
        if (Slugs.isSafeId(idOrName) && Files.isRegularFile(file(idOrName))) {
            return Optional.of(load(idOrName));
        }
        List<Instance> matches = list().stream()
                .filter(instance -> instance.name != null
                        && instance.name.equalsIgnoreCase(idOrName))
                .toList();
        if (matches.size() > 1) {
            throw new InstanceException("Hay varias instancias llamadas '" + idOrName
                    + "'; usa el identificador de la carpeta");
        }
        return matches.stream().findFirst();
    }

    public Instance load(String id) {
        requireSafeId(id);
        Path file = file(id);
        if (!Files.isRegularFile(file)) {
            throw new InstanceException("No existe la instancia '" + id + "'");
        }
        return read(file);
    }

    public void save(Instance instance) {
        if (instance == null) {
            throw new InstanceException("Instancia nula");
        }
        instance.normalize();
        validate(instance);
        try {
            Files.createDirectories(directory(instance.id));
            AtomicFiles.writeString(file(instance.id), Json.GSON.toJson(instance) + System.lineSeparator());
        } catch (IOException e) {
            throw new InstanceException("No se pudo guardar la instancia " + instance.id + ": " + e.getMessage(), e);
        }
    }

    public boolean exists(String id) {
        return id != null && Slugs.isSafeId(id) && Files.isRegularFile(file(id));
    }

    /**
     * Mueve la carpeta de la instancia a {@code backup/instances}. No borra datos de forma
     * irreversible y devuelve la ruta de la copia.
     */
    public Path delete(String id) {
        requireSafeId(id);
        Path directory = directory(id);
        if (!Files.isDirectory(directory)) {
            throw new InstanceException("No existe la instancia '" + id + "'");
        }
        String stamp = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss")
                .withZone(ZoneOffset.UTC).format(Instant.now());
        Path parent = paths.backupDir().resolve("instances");
        Path target = parent.resolve(stamp + "-" + id);
        int counter = 2;
        while (Files.exists(target)) {
            target = parent.resolve(stamp + "-" + id + "-" + counter);
            counter++;
        }
        try {
            Files.createDirectories(parent);
            try {
                Files.move(directory, target, StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException e) {
                Files.move(directory, target);
            }
            return target;
        } catch (IOException e) {
            throw new InstanceException("No se pudo mover la instancia " + id
                    + " a la copia de seguridad: " + e.getMessage(), e);
        }
    }

    public Path directory(String id) {
        requireSafeId(id);
        return paths.instanceDir(id);
    }

    public Path file(String id) {
        requireSafeId(id);
        return directory(id).resolve("instance.json");
    }

    /**
     * Directorio de juego global compartido por todos los perfiles. Los perfiles
     * son configuraciones de lanzamiento, no aislamientos de datos de juego.
     */
    public Path gameDirectory(String id) {
        return paths.gameDirectory();
    }

    public static void validate(Instance instance) {
        if (instance.formatVersion != Instance.CURRENT_FORMAT) {
            throw new InstanceException("Formato de instancia no soportado: " + instance.formatVersion);
        }
        if (!Slugs.isSafeId(instance.id)) {
            throw new InstanceException("Identificador de instancia inválido: " + instance.id);
        }
        if (instance.name == null || instance.name.isBlank()) {
            throw new InstanceException("La instancia no tiene nombre");
        }
        if (instance.name.length() > 128) {
            throw new InstanceException("El nombre de la instancia es demasiado largo");
        }
        if (instance.mcVersion == null || instance.mcVersion.isBlank()) {
            throw new InstanceException("La instancia no tiene versión de Minecraft");
        }
        if (instance.memory == null || instance.memory.maxMiB <= 0
                || instance.memory.minMiB < 0
                || instance.memory.minMiB > instance.memory.maxMiB) {
            throw new InstanceException("Memoria de instancia inválida");
        }
        if (instance.resolution != null
                && (instance.resolution.width <= 0 || instance.resolution.height <= 0)) {
            throw new InstanceException("Resolución de instancia inválida");
        }
        String loader = instance.loader == null || instance.loader.type == null
                ? "vanilla" : instance.loader.type.toLowerCase(Locale.ROOT);
        if (!List.of("vanilla", "forge", "neoforge", "fabric", "quilt").contains(loader)) {
            throw new InstanceException("Cargador desconocido: " + loader);
        }
    }

    private Instance read(Path file) {
        try {
            String json = Files.readString(file, StandardCharsets.UTF_8);
            Instance instance = Json.GSON.fromJson(json, Instance.class);
            if (instance == null) {
                throw new InstanceException("instance.json vacío: " + file);
            }
            instance.normalize();
            validate(instance);
            if (instance.migrated) {
                // Legacy profile: it kept an accountRef without an active
                // session. Persist the disconnected state so the file no longer
                // advertises an account the user is not using.
                instance.migrated = false;
                try {
                    save(instance);
                } catch (InstanceException e) {
                    LOG.warn("No se pudo migrar {}: {}", file, e.getMessage());
                }
            }
            return instance;
        } catch (IOException | JsonParseException | IllegalStateException e) {
            throw new InstanceException("No se pudo leer " + file + ": " + e.getMessage(), e);
        }
    }

    private static void requireSafeId(String id) {
        if (!Slugs.isSafeId(id)) {
            throw new InstanceException("Identificador de instancia inseguro: " + id);
        }
    }
}
