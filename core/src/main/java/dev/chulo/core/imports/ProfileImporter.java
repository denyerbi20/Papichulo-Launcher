// SPDX-License-Identifier: GPL-3.0-or-later

package dev.chulo.core.imports;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.chulo.core.config.ChuloPaths;
import dev.chulo.core.profile.Profile;
import dev.chulo.core.profile.ProfileException;
import dev.chulo.core.profile.ProfileStore;
import dev.chulo.core.util.Slugs;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.Charset;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * Importa {@code launcher_profiles.json} y la carpeta {@code mods/} del launcher antiguo.
 * Nunca migra contraseñas, {@code clientToken}, {@code IPEstado} ni binarios.
 */
public final class ProfileImporter {
    private static final Logger LOG = LoggerFactory.getLogger(ProfileImporter.class);
    private static final long MAX_JSON_BYTES = 16L * 1024 * 1024;
    private static final Pattern MC_VERSION = Pattern.compile("^(\\d+\\.\\d+(?:\\.\\d+)?)");
    private static final Pattern LOADER_FOUR = Pattern.compile("\\b(\\d+\\.\\d+\\.\\d+\\.\\d+)\\b");
    private static final Pattern LOADER_ANY = Pattern.compile("\\b(\\d+\\.\\d+(?:\\.\\d+)*)\\b");
    private static final Pattern MEMORY = Pattern.compile("^-Xm([xs])(\\d+)([kKmMgGtT]?)$");

    private final ChuloPaths paths;
    private final ProfileStore store;

    public ProfileImporter(ChuloPaths paths, ProfileStore store) {
        this.paths = paths;
        this.store = store;
    }

    public ImportReport scan(Path source) {
        Path profilesFile;
        Path workDir;
        if (source == null) {
            throw new ImportException("Indica la carpeta .minecraft o el launcher_profiles.json");
        }
        if (Files.isDirectory(source)) {
            workDir = source.toAbsolutePath().normalize();
            profilesFile = workDir.resolve("launcher_profiles.json");
        } else {
            profilesFile = source.toAbsolutePath().normalize();
            workDir = profilesFile.getParent();
        }
        if (!Files.isRegularFile(profilesFile)) {
            throw new ImportException("No existe " + profilesFile);
        }
        Path modsFile = workDir.resolve("launcher_mods.json");
        List<String> warnings = new ArrayList<>();
        JsonObject root;
        try {
            if (Files.size(profilesFile) > MAX_JSON_BYTES) {
                throw new ImportException("launcher_profiles.json es demasiado grande");
            }
            root = JsonParser.parseString(readText(profilesFile)).getAsJsonObject();
        } catch (IOException | IllegalStateException e) {
            throw new ImportException("JSON de perfiles inválido: " + e.getMessage(), e);
        }
        if (!root.has("profiles") || !root.get("profiles").isJsonObject()) {
            throw new ImportException("launcher_profiles.json no contiene el objeto 'profiles'");
        }

        List<ImportedProfile> profiles = new ArrayList<>();
        Set<String> usedIds = new LinkedHashSet<>();
        for (Map.Entry<String, JsonElement> entry : root.getAsJsonObject("profiles").entrySet()) {
            String key = entry.getKey();
            if (!entry.getValue().isJsonObject()) {
                warnings.add("Perfil '" + key + "' omitido: no es un objeto");
                continue;
            }
            try {
                ImportedProfile profile = convert(key, entry.getValue().getAsJsonObject(), workDir, warnings);
                if (profile == null) {
                    continue;
                }
                Profile candidate = profile.profile();
                boolean exists = store.exists(candidate.id);
                if (!exists) {
                    int counter = 2;
                    while (usedIds.contains(candidate.id) || store.exists(candidate.id)) {
                        candidate.id = Slugs.stableId(profile.profile().name,
                                profile.profile().name, profile.profile().versionId) + "-" + counter;
                        counter++;
                    }
                    usedIds.add(candidate.id);
                } else {
                    usedIds.add(candidate.id);
                }
                profiles.add(new ImportedProfile(profile.key(), candidate, profile.sourceGameDir(),
                        profile.externalGameDir(), exists, profile.mods()));
            } catch (RuntimeException e) {
                warnings.add("Perfil '" + key + "' omitido: " + e.getMessage());
            }
        }
        return new ImportReport(workDir, profilesFile, modsFile, profiles, warnings);
    }

    public ImportResult apply(ImportReport report, boolean copyMods) {
        if (report == null) {
            throw new ImportException("Informe de importación vacío");
        }
        List<String> warnings = new ArrayList<>(report.warnings());
        Path backup = uniqueBackupDir();
        try {
            Files.createDirectories(backup);
            copyIfExists(report.profilesFile(), backup.resolve(report.profilesFile().getFileName()));
            copyIfExists(report.modsFile(), backup.resolve(report.modsFile().getFileName()));
        } catch (IOException e) {
            throw new ImportException("No se pudo crear la copia de seguridad: " + e.getMessage(), e);
        }

        int created = 0;
        int skipped = 0;
        int modsCopied = 0;
        for (ImportedProfile profile : report.profiles()) {
            if (store.exists(profile.profile().id)) {
                skipped++;
                continue;
            }
            try {
                store.save(profile.profile());
                created++;
            } catch (ProfileException e) {
                warnings.add("No se pudo crear '" + profile.profile().name + "': " + e.getMessage());
                skipped++;
                continue;
            }
            if (copyMods && !profile.mods().isEmpty()) {
                Path modsDir = paths.modsDir();
                for (ImportedMod mod : profile.mods()) {
                    if (mod.source() == null) {
                        continue;
                    }
                    String targetName = mod.enabled() ? mod.fileName() : mod.fileName() + ".mdoff";
                    Path target = modsDir.resolve(targetName);
                    try {
                        Files.createDirectories(modsDir);
                        if (!Files.exists(target)) {
                            Files.copy(mod.source(), target);
                            modsCopied++;
                        }
                    } catch (IOException e) {
                        warnings.add("No se pudo copiar el mod " + targetName + ": " + e.getMessage());
                    }
                }
            }
        }
        return new ImportResult(created, skipped, modsCopied, backup, warnings);
    }

    private ImportedProfile convert(String key, JsonObject profile, Path workDir, List<String> warnings) {
        String name = string(profile, "name");
        if (name == null || name.isBlank()) {
            if (key.length() >= 1 && key.length() <= 31) {
                name = key;
            } else {
                warnings.add("Perfil '" + key + "' omitido: nombre vacío");
                return null;
            }
        }
        String lastVersionId = string(profile, "lastVersionId");
        if (lastVersionId == null || lastVersionId.isBlank()) {
            warnings.add("Perfil '" + name + "' omitido: sin lastVersionId");
            return null;
        }
        // Keep the exact launchable version id (for example
        // "1.12.2-forge-14.23.5.2859"); never normalize to the base version.
        String versionId = lastVersionId.trim();
        if (versionId.isEmpty()) {
            warnings.add("Perfil '" + name + "' omitido: versión no reconocida '" + lastVersionId + "'");
            return null;
        }

        String forgeId = string(profile, "forgeLastVersionId");
        boolean useForge = booleanValue(profile, "useForge");
        boolean forge = useForge || (forgeId != null && !forgeId.isBlank());
        Profile.Loader loader = forge
                ? new Profile.Loader("forge", loaderVersion(forgeId, versionId))
                : new Profile.Loader("vanilla", null);

        String gameDir = string(profile, "gameDir");
        boolean external = gameDir != null && !gameDir.isBlank() && !isInside(workDir, gameDir);

        List<String> jvmArgs = new ArrayList<>();
        Profile.MemorySettings memory = parseMemory(string(profile, "javaArgs"), jvmArgs);

        Profile.JavaSettings java = new Profile.JavaSettings();
        String javaDir = string(profile, "javaDir");
        if (javaDir != null && !javaDir.isBlank()) {
            if (Files.isRegularFile(Path.of(javaDir))) {
                java.path = javaDir;
            } else {
                warnings.add("Java de '" + name + "' no existe en este sistema: " + javaDir);
            }
        }

        Profile.Resolution resolution = null;
        if (profile.has("resolution") && profile.get("resolution").isJsonObject()) {
            JsonObject value = profile.getAsJsonObject("resolution");
            int width = intValue(value, "width");
            int height = intValue(value, "height");
            if (width > 0 && height > 0) {
                resolution = new Profile.Resolution(width, height);
            }
        }

        String account = "Jugador";
        if (profile.has("authentication") && profile.get("authentication").isJsonObject()) {
            String username = string(profile.getAsJsonObject("authentication"), "username");
            if (username != null && !username.isBlank()) {
                account = username;
            }
        }

        Profile converted = new Profile();
        converted.id = Slugs.stableId(name, name, gameDir == null ? "" : gameDir, lastVersionId);
        converted.name = name;
        converted.versionId = versionId;
        converted.loader = loader;
        converted.java = java;
        converted.memory = memory;
        converted.jvmArgs = jvmArgs;
        converted.resolution = resolution;
        converted.account = account;
        converted.createdAt = Instant.now().toString();
        ProfileStore.validate(converted);

        List<ImportedMod> mods = collectMods(workDir, normalizeMcVersion(lastVersionId), lastVersionId);
        return new ImportedProfile(key, converted, gameDir, external, false, mods);
    }

    private static Profile.MemorySettings parseMemory(String javaArgs, List<String> remaining) {
        int min = 512;
        int max = 2048;
        if (javaArgs == null || javaArgs.isBlank()) {
            return new Profile.MemorySettings(min, max);
        }
        for (String token : javaArgs.trim().split("\\s+")) {
            Matcher matcher = MEMORY.matcher(token);
            if (matcher.matches()) {
                int mib = toMiB(matcher.group(2), matcher.group(3));
                if ("x".equals(matcher.group(1))) {
                    max = mib;
                } else {
                    min = mib;
                }
            } else if (!token.isBlank()) {
                remaining.add(token);
            }
        }
        if (max <= 0) {
            max = 2048;
        }
        if (min > max) {
            min = Math.max(0, max);
        }
        return new Profile.MemorySettings(min, max);
    }

    private static int toMiB(String number, String unit) {
        try {
            long value = Long.parseLong(number);
            switch (unit.toLowerCase(Locale.ROOT)) {
                case "k" -> value = Math.max(1, value / 1024);
                case "g" -> value = value * 1024;
                case "t" -> value = value * 1024 * 1024;
                default -> {
                }
            }
            return (int) Math.min(Integer.MAX_VALUE, Math.max(1, value));
        } catch (NumberFormatException e) {
            return 1;
        }
    }

    private static List<ImportedMod> collectMods(Path workDir, String versionId, String lastVersionId) {
        List<ImportedMod> mods = new ArrayList<>();
        Path root = workDir.resolve("mods");
        scanModDirectory(root, "", mods);
        Set<String> scannedParents = new HashSet<>();
        scannedParents.add("");
        for (String parent : List.of(versionId, lastVersionId)) {
            if (parent == null || parent.isBlank() || !scannedParents.add(parent)) {
                continue;
            }
            scanModDirectory(root.resolve(parent), parent, mods);
        }
        return mods;
    }

    private static void scanModDirectory(Path directory, String parent, List<ImportedMod> mods) {
        if (!Files.isDirectory(directory)) {
            return;
        }
        try (Stream<Path> stream = Files.list(directory)) {
            stream.filter(Files::isRegularFile)
                    .forEach(file -> {
                        String name = file.getFileName().toString();
                        boolean disabled = name.endsWith(".mdoff");
                        boolean enabled = name.endsWith(".jar");
                        if (!disabled && !enabled) {
                            return;
                        }
                        String fileName = disabled ? name.substring(0, name.length() - ".mdoff".length()) : name;
                        mods.add(new ImportedMod(fileName, parent, !disabled, file));
                    });
        } catch (IOException e) {
            LOG.warn("No se pudo leer {}: {}", directory, e.getMessage());
        }
    }

    private static String normalizeMcVersion(String lastVersionId) {
        Matcher matcher = MC_VERSION.matcher(lastVersionId);
        return matcher.find() ? matcher.group(1) : null;
    }

    private static String loaderVersion(String forgeId, String versionId) {
        if (forgeId == null || forgeId.isBlank()) {
            return null;
        }
        Matcher four = LOADER_FOUR.matcher(forgeId);
        if (four.find()) {
            return four.group(1);
        }
        Matcher any = LOADER_ANY.matcher(forgeId);
        String last = null;
        while (any.find()) {
            last = any.group(1);
        }
        return last == null || last.equals(versionId) ? null : last;
    }

    private static boolean isInside(Path root, String candidate) {
        try {
            Path path = Path.of(candidate).toAbsolutePath().normalize();
            return path.startsWith(root.toAbsolutePath().normalize());
        } catch (RuntimeException e) {
            return false;
        }
    }

    private Path uniqueBackupDir() {
        String stamp = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss")
                .withZone(ZoneOffset.UTC).format(Instant.now());
        Path dir = paths.backupDir().resolve(stamp);
        int counter = 2;
        while (Files.exists(dir)) {
            dir = paths.backupDir().resolve(stamp + "-" + counter);
            counter++;
        }
        return dir;
    }

    private static void copyIfExists(Path source, Path target) throws IOException {
        if (source != null && Files.isRegularFile(source)) {
            Files.createDirectories(target.getParent());
            Files.copy(source, target, StandardCopyOption.REPLACE_EXISTING);
        }
    }

    private static String readText(Path file) throws IOException {
        byte[] bytes = Files.readAllBytes(file);
        try {
            String text = StandardCharsets.UTF_8.newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT)
                    .decode(ByteBuffer.wrap(bytes))
                    .toString();
            return stripBom(text);
        } catch (CharacterCodingException e) {
            Charset fallback = Charset.defaultCharset();
            if (StandardCharsets.UTF_8.equals(fallback)) {
                fallback = Charset.forName("windows-1252");
            }
            return stripBom(new String(bytes, fallback));
        }
    }

    private static String stripBom(String text) {
        return text.startsWith("\uFEFF") ? text.substring(1) : text;
    }

    private static boolean booleanValue(JsonObject object, String key) {
        if (!object.has(key) || object.get(key).isJsonNull()) {
            return false;
        }
        JsonElement value = object.get(key);
        if (value.isJsonPrimitive()) {
            if (value.getAsJsonPrimitive().isBoolean()) {
                return value.getAsBoolean();
            }
            return Boolean.parseBoolean(value.getAsString());
        }
        return false;
    }

    private static String string(JsonObject object, String key) {
        return object.has(key) && !object.get(key).isJsonNull() ? object.get(key).getAsString() : null;
    }

    private static int intValue(JsonObject object, String key) {
        if (!object.has(key) || object.get(key).isJsonNull()) {
            return 0;
        }
        try {
            return object.get(key).getAsInt();
        } catch (RuntimeException e) {
            return 0;
        }
    }
}
