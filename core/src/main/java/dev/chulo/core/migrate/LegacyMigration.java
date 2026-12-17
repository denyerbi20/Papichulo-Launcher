// SPDX-License-Identifier: GPL-3.0-or-later

package dev.chulo.core.migrate;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.chulo.core.config.ChuloPaths;
import dev.chulo.core.profile.Profile;
import dev.chulo.core.profile.ProfileException;
import dev.chulo.core.profile.ProfileStore;
import dev.chulo.core.util.AtomicFiles;
import dev.chulo.core.util.Json;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.PosixFilePermissions;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

/**
 * One-shot migration from the legacy {@code ~/.chulo} layout into the single
 * Minecraft root. Data is copied, never moved, so {@code .chulo} stays intact
 * as a backup. Existing destination files are never overwritten.
 *
 * <p>A marker file in the destination root makes the migration idempotent:
 * running it again does nothing, so deleted profiles are not resurrected from
 * the preserved legacy folder.</p>
 */
public final class LegacyMigration {
    private static final Logger LOG = LoggerFactory.getLogger(LegacyMigration.class);
    private static final String MARKER_NAME = "legacy-migration.json";

    private LegacyMigration() {
    }

    public record Report(boolean migrated, boolean alreadyDone, int profilesCopied,
                         int profilesSkipped, int filesCopied, Path source,
                         List<String> warnings) {
        public Report {
            warnings = warnings == null ? List.of() : List.copyOf(warnings);
        }
    }

    public static Report migrate(ChuloPaths paths) {
        Path legacy = paths.legacyHome();
        if (legacy == null) {
            return new Report(false, false, 0, 0, 0, null, List.of());
        }
        return migrate(paths, legacy);
    }

    public static Report migrate(ChuloPaths paths, Path legacyHome) {
        if (legacyHome == null) {
            return new Report(false, false, 0, 0, 0, null, List.of());
        }
        Path source = legacyHome.toAbsolutePath().normalize();
        Path marker = paths.root().resolve(MARKER_NAME);
        if (Files.isRegularFile(marker)) {
            return new Report(false, true, 0, 0, 0, source, List.of());
        }
        if (!Files.isDirectory(source)) {
            return new Report(false, false, 0, 0, 0, source, List.of());
        }
        if (source.equals(paths.root())) {
            return new Report(false, false, 0, 0, 0, source, List.of());
        }

        List<String> warnings = new ArrayList<>();
        int filesCopied = 0;
        filesCopied += copyFileIfMissing(source.resolve("settings.json"), paths.settingsFile(), warnings);
        filesCopied += copyFileIfMissing(source.resolve("accounts.json"), paths.accountsFile(), warnings);
        if (Files.isRegularFile(paths.accountsFile())) {
            restrictAccountsPermissions(paths.accountsFile(), warnings);
        }
        filesCopied += copyTreeIfMissing(source.resolve("cache"), paths.cacheDir(), warnings);
        filesCopied += copyTreeIfMissing(source.resolve("backup"), paths.backupDir(), warnings);
        filesCopied += copyTreeIfMissing(source.resolve("logs"), paths.logsDir(), warnings);

        ProfileStore store = new ProfileStore(paths);
        int profilesCopied = 0;
        int profilesSkipped = 0;
        Path instances = source.resolve("instances");
        if (Files.isDirectory(instances)) {
            List<Path> dirs;
            try (Stream<Path> stream = Files.list(instances)) {
                dirs = stream.filter(Files::isDirectory).sorted().toList();
            } catch (IOException e) {
                warnings.add("No se pudo listar " + instances + ": " + e.getMessage());
                dirs = List.of();
            }
            for (Path dir : dirs) {
                String folderId = dir.getFileName().toString();
                Path file = dir.resolve("instance.json");
                if (Files.isRegularFile(file)) {
                    try {
                        Profile profile = readLegacyProfile(file, folderId);
                        if (store.exists(profile.id)) {
                            profilesSkipped++;
                        } else {
                            store.save(profile);
                            profilesCopied++;
                        }
                    } catch (RuntimeException e) {
                        warnings.add("Perfil ignorado en " + file + ": " + e.getMessage());
                    }
                }
                // Keep old per-profile logs/mods when present; natives are
                // extracted again per version, so they are not copied.
                filesCopied += copyTreeIfMissing(dir.resolve("logs"),
                        paths.logsDir().resolve("legacy").resolve(folderId), warnings);
                filesCopied += copyTreeIfMissing(dir.resolve("mods"), paths.modsDir(), warnings);
            }
        }

        writeMarker(marker, source, profilesCopied, profilesSkipped, filesCopied, warnings);
        LOG.info("Legacy migration from {}: {} profiles, {} files, {} warnings",
                source, profilesCopied, filesCopied, warnings.size());
        return new Report(true, false, profilesCopied, profilesSkipped, filesCopied, source, warnings);
    }

    private static Profile readLegacyProfile(Path file, String folderId) {
        try {
            String text = Files.readString(file, StandardCharsets.UTF_8);
            JsonElement parsed = JsonParser.parseString(text);
            if (!parsed.isJsonObject()) {
                throw new ProfileException("instance.json no contiene un objeto JSON");
            }
            JsonObject object = parsed.getAsJsonObject();
            // Old files used "mcVersion"; rename it before deserializing.
            if (!object.has("versionId") && object.has("mcVersion")) {
                object.add("versionId", object.get("mcVersion"));
                object.remove("mcVersion");
            }
            Profile profile = Json.GSON.fromJson(object, Profile.class);
            if (profile == null) {
                throw new ProfileException("instance.json vacío");
            }
            if (profile.id == null || profile.id.isBlank()) {
                profile.id = folderId;
            }
            profile.normalize();
            ProfileStore.validate(profile);
            return profile;
        } catch (IOException e) {
            throw new ProfileException("No se pudo leer " + file + ": " + e.getMessage(), e);
        }
    }

    private static int copyFileIfMissing(Path source, Path target, List<String> warnings) {
        if (!Files.isRegularFile(source)) {
            return 0;
        }
        if (Files.exists(target)) {
            return 0;
        }
        try {
            if (target.getParent() != null) {
                Files.createDirectories(target.getParent());
            }
            copyWithAttributes(source, target);
            return 1;
        } catch (IOException e) {
            warnings.add("No se pudo copiar " + source + ": " + e.getMessage());
            return 0;
        }
    }

    private static int copyTreeIfMissing(Path source, Path target, List<String> warnings) {
        if (!Files.isDirectory(source)) {
            return 0;
        }
        int copied = 0;
        try (Stream<Path> stream = Files.walk(source)) {
            for (Path path : stream.sorted().toList()) {
                Path relative = source.relativize(path);
                Path destination = target.resolve(relative);
                if (Files.isDirectory(path)) {
                    try {
                        Files.createDirectories(destination);
                    } catch (IOException e) {
                        warnings.add("No se pudo crear " + destination + ": " + e.getMessage());
                    }
                } else if (Files.isRegularFile(path) && !Files.exists(destination)) {
                    try {
                        Files.createDirectories(destination.getParent());
                        copyWithAttributes(path, destination);
                        copied++;
                    } catch (IOException e) {
                        warnings.add("No se pudo copiar " + path + ": " + e.getMessage());
                    }
                }
            }
        } catch (IOException e) {
            warnings.add("No se pudo recorrer " + source + ": " + e.getMessage());
        }
        return copied;
    }

    private static void copyWithAttributes(Path source, Path target) throws IOException {
        try {
            Files.copy(source, target, StandardCopyOption.COPY_ATTRIBUTES);
        } catch (UnsupportedOperationException | IOException e) {
            if (Files.exists(target)) {
                throw e;
            }
            Files.copy(source, target);
        }
    }

    private static void restrictAccountsPermissions(Path file, List<String> warnings) {
        try {
            Files.setPosixFilePermissions(file, PosixFilePermissions.fromString("rw-------"));
        } catch (UnsupportedOperationException | IOException ignored) {
            // Non-POSIX filesystem: nothing else to do.
        }
    }

    private static void writeMarker(Path marker, Path source, int profilesCopied,
                                    int profilesSkipped, int filesCopied, List<String> warnings) {
        JsonObject object = new JsonObject();
        object.addProperty("source", source.toString());
        object.addProperty("migratedAt", Instant.now().toString());
        object.addProperty("profilesCopied", profilesCopied);
        object.addProperty("profilesSkipped", profilesSkipped);
        object.addProperty("filesCopied", filesCopied);
        if (!warnings.isEmpty()) {
            var array = new com.google.gson.JsonArray();
            for (String warning : warnings) {
                array.add(warning);
            }
            object.add("warnings", array);
        }
        try {
            AtomicFiles.writeString(marker, Json.GSON.toJson(object) + System.lineSeparator());
        } catch (IOException e) {
            LOG.warn("No se pudo escribir el marcador de migración {}: {}", marker, e.getMessage());
        }
    }
}
