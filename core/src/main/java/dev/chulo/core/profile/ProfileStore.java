// SPDX-License-Identifier: GPL-3.0-or-later

package dev.chulo.core.profile;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import dev.chulo.core.config.ChuloPaths;
import dev.chulo.core.util.AtomicFiles;
import dev.chulo.core.util.Json;
import dev.chulo.core.version.VersionService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Profile store backed by {@code launcher_profiles.json} inside the Minecraft
 * root. Unknown top-level keys, settings, the selected profile and unknown
 * fields of every profile entry are preserved on writes.
 *
 * <p>The legacy fields map as follows: {@code lastVersionId} is the exact
 * launchable version id, {@code javaArgs} holds {@code -Xms}/{@code -Xmx} plus
 * the custom JVM arguments, {@code javaDir} is the Java executable,
 * {@code resolution} is {@code {width,height}}, {@code created}/{@code lastUsed}
 * keep the timestamps and the {@code chulo} object stores our own metadata
 * ({@code formatVersion}, {@code loader}, {@code account}, {@code accountRef},
 * {@code sessionActive} and {@code gameArgs}).</p>
 */
public final class ProfileStore {
    private static final Logger LOG = LoggerFactory.getLogger(ProfileStore.class);
    private static final String CHULO_KEY = "chulo";
    private static final Pattern MEMORY = Pattern.compile("^-Xm([xs])(\\d+)([kKmMgGtT]?)$");

    private final ChuloPaths paths;

    public ProfileStore(ChuloPaths paths) {
        this.paths = paths;
    }

    public List<Profile> list() {
        JsonObject root = readRoot();
        JsonObject profiles = profilesObject(root, false);
        if (profiles == null) {
            return List.of();
        }
        List<Profile> result = new ArrayList<>();
        boolean migrated = false;
        for (Map.Entry<String, JsonElement> entry : profiles.entrySet()) {
            if (!entry.getValue().isJsonObject()) {
                LOG.warn("Profile ignored {}: not an object", entry.getKey());
                continue;
            }
            try {
                Profile profile = readEntry(entry.getKey(), entry.getValue().getAsJsonObject());
                if (profile.migrated) {
                    migrated = true;
                }
                result.add(profile);
            } catch (ProfileException e) {
                LOG.warn("Profile ignored {}: {}", entry.getKey(), e.getMessage());
            }
        }
        if (migrated) {
            persistMigrated(root, result);
        }
        result.sort(Comparator.comparing(profile -> profile.name == null ? "" : profile.name));
        return result;
    }

    public Optional<Profile> find(String idOrName) {
        if (idOrName == null || idOrName.isBlank()) {
            return Optional.empty();
        }
        for (Profile profile : list()) {
            if (idOrName.equals(profile.id)) {
                return Optional.of(profile);
            }
        }
        List<Profile> matches = list().stream()
                .filter(profile -> profile.name != null
                        && profile.name.equalsIgnoreCase(idOrName))
                .toList();
        if (matches.size() > 1) {
            throw new ProfileException("Hay varios perfiles llamados '" + idOrName
                    + "'; usa el identificador del perfil");
        }
        return matches.stream().findFirst();
    }

    public Profile load(String id) {
        requireValidId(id);
        JsonObject root = readRoot();
        JsonObject profiles = profilesObject(root, false);
        if (profiles == null || !profiles.has(id) || !profiles.get(id).isJsonObject()) {
            throw new ProfileException("No existe el perfil '" + id + "'");
        }
        Profile profile = readEntry(id, profiles.getAsJsonObject(id));
        if (profile.migrated) {
            profiles.add(id, toEntry(profile, profiles.getAsJsonObject(id)));
            writeRoot(root);
        }
        return profile;
    }

    public void save(Profile profile) {
        if (profile == null) {
            throw new ProfileException("Perfil nulo");
        }
        profile.normalize();
        validate(profile);
        JsonObject root = readRoot();
        JsonObject profiles = profilesObject(root, true);
        JsonObject existing = profiles.has(profile.id) && profiles.get(profile.id).isJsonObject()
                ? profiles.getAsJsonObject(profile.id) : null;
        profiles.add(profile.id, toEntry(profile, existing));
        writeRoot(root);
    }

    public boolean exists(String id) {
        if (!isValidId(id)) {
            return false;
        }
        JsonObject root = readRoot();
        JsonObject profiles = profilesObject(root, false);
        return profiles != null && profiles.has(id) && profiles.get(id).isJsonObject();
    }

    /**
     * Removes the profile from {@code launcher_profiles.json} and keeps a copy
     * of the previous file under {@code backup/profiles}. Game data is shared
     * globally and is never touched.
     */
    public Path delete(String id) {
        requireValidId(id);
        JsonObject root = readRoot();
        JsonObject profiles = profilesObject(root, false);
        if (profiles == null || !profiles.has(id) || !profiles.get(id).isJsonObject()) {
            throw new ProfileException("No existe el perfil '" + id + "'");
        }
        Path backupDir = uniqueBackupDir(id);
        try {
            Files.createDirectories(backupDir);
            Path source = paths.launcherProfilesFile();
            if (Files.isRegularFile(source)) {
                Files.copy(source, backupDir.resolve(source.getFileName()));
            }
        } catch (IOException e) {
            throw new ProfileException("No se pudo crear la copia de seguridad del perfil "
                    + id + ": " + e.getMessage(), e);
        }
        profiles.remove(id);
        writeRoot(root);
        return backupDir;
    }

    public static void validate(Profile profile) {
        if (profile.formatVersion != Profile.CURRENT_FORMAT) {
            throw new ProfileException("Formato de perfil no soportado: " + profile.formatVersion);
        }
        if (!isValidId(profile.id)) {
            throw new ProfileException("Identificador de perfil inválido: " + profile.id);
        }
        if (profile.name == null || profile.name.isBlank()) {
            throw new ProfileException("El perfil no tiene nombre");
        }
        if (profile.name.length() > 128) {
            throw new ProfileException("El nombre del perfil es demasiado largo");
        }
        if (profile.versionId == null || profile.versionId.isBlank()) {
            throw new ProfileException("El perfil no tiene versión de Minecraft");
        }
        if (!VersionService.isSafeVersionId(profile.versionId)) {
            throw new ProfileException("Identificador de versión inválido: " + profile.versionId);
        }
        if (profile.memory == null || profile.memory.maxMiB <= 0
                || profile.memory.minMiB < 0
                || profile.memory.minMiB > profile.memory.maxMiB) {
            throw new ProfileException("Memoria de perfil inválida");
        }
        if (profile.resolution != null
                && (profile.resolution.width <= 0 || profile.resolution.height <= 0)) {
            throw new ProfileException("Resolución de perfil inválida");
        }
        String loader = profile.loader == null || profile.loader.type == null
                ? "vanilla" : profile.loader.type.toLowerCase(Locale.ROOT);
        if (!List.of("vanilla", "forge", "neoforge", "fabric", "quilt").contains(loader)) {
            throw new ProfileException("Cargador desconocido: " + loader);
        }
    }

    private Profile readEntry(String id, JsonObject entry) {
        String name = string(entry, "name");
        if (name == null || name.isBlank()) {
            name = id;
        }
        String versionId = string(entry, "lastVersionId");
        if (versionId == null || versionId.isBlank()) {
            throw new ProfileException("Perfil sin lastVersionId");
        }
        Profile profile = new Profile();
        profile.id = id;
        profile.name = name;
        profile.versionId = versionId;
        profile.createdAt = nonBlank(string(entry, "created"));
        profile.lastPlayed = nonBlank(string(entry, "lastUsed"));

        JsonObject chulo = object(entry, CHULO_KEY);
        readLoader(profile, entry, chulo);
        readJava(profile, string(entry, "javaArgs"), string(entry, "javaDir"));
        readResolution(profile, object(entry, "resolution"));

        String account = null;
        if (chulo != null) {
            Integer format = intValue(chulo, "formatVersion");
            if (format != null && format > 0) {
                profile.formatVersion = format;
            }
            account = nonBlank(string(chulo, "account"));
            profile.sessionActive = booleanValue(chulo, "sessionActive");
            profile.gameArgs = stringList(chulo.get("gameArgs"));
            JsonObject accountRef = object(chulo, "accountRef");
            if (accountRef != null) {
                profile.accountRef = new Profile.AccountRef(
                        string(accountRef, "provider"),
                        string(accountRef, "uuid"),
                        string(accountRef, "name"));
                if (!profile.accountRef.isValid()) {
                    profile.accountRef = null;
                }
            }
        }
        if (account == null) {
            account = "Jugador";
            JsonObject authentication = object(entry, "authentication");
            if (authentication != null) {
                String username = string(authentication, "username");
                if (username != null && !username.isBlank()) {
                    account = username;
                }
            }
        }
        profile.account = account;
        profile.normalize();
        validate(profile);
        return profile;
    }

    private static void readLoader(Profile profile, JsonObject entry, JsonObject chulo) {
        JsonObject loader = chulo == null ? null : object(chulo, "loader");
        String type = loader == null ? null : nonBlank(string(loader, "type"));
        if (type != null) {
            profile.loader = new Profile.Loader(type, nonBlank(string(loader, "version")));
            return;
        }
        String versionId = profile.versionId.toLowerCase(Locale.ROOT);
        String forgeId = string(entry, "forgeLastVersionId");
        boolean forge = booleanValue(entry, "useForge")
                || (forgeId != null && !forgeId.isBlank())
                || versionId.contains("forge");
        if (forge && !versionId.contains("neoforge")) {
            profile.loader = new Profile.Loader("forge", loaderVersion(forgeId));
        } else if (versionId.contains("neoforge")) {
            profile.loader = new Profile.Loader("neoforge", null);
        } else if (versionId.contains("fabric")) {
            profile.loader = new Profile.Loader("fabric", null);
        } else if (versionId.contains("quilt")) {
            profile.loader = new Profile.Loader("quilt", null);
        } else {
            profile.loader = new Profile.Loader("vanilla", null);
        }
    }

    private static void readJava(Profile profile, String javaArgs, String javaDir) {
        if (profile.java == null) {
            profile.java = new Profile.JavaSettings();
        }
        profile.java.path = nonBlank(javaDir);
        profile.jvmArgs = new ArrayList<>();
        profile.memory = new Profile.MemorySettings(512, 2048);
        if (javaArgs == null || javaArgs.isBlank()) {
            return;
        }
        for (String token : javaArgs.trim().split("\\s+")) {
            Matcher matcher = MEMORY.matcher(token);
            if (matcher.matches()) {
                int mib = toMiB(matcher.group(2), matcher.group(3));
                if ("x".equals(matcher.group(1))) {
                    profile.memory.maxMiB = mib;
                } else {
                    profile.memory.minMiB = mib;
                }
            } else if (!token.isBlank()) {
                profile.jvmArgs.add(token);
            }
        }
        if (profile.memory.maxMiB <= 0) {
            profile.memory.maxMiB = 2048;
        }
        if (profile.memory.minMiB > profile.memory.maxMiB) {
            profile.memory.minMiB = Math.max(0, profile.memory.maxMiB);
        }
    }

    private static void readResolution(Profile profile, JsonObject resolution) {
        if (resolution == null) {
            return;
        }
        Integer width = intValue(resolution, "width");
        Integer height = intValue(resolution, "height");
        if (width != null && height != null && width > 0 && height > 0) {
            profile.resolution = new Profile.Resolution(width, height);
        }
    }

    private JsonObject toEntry(Profile profile, JsonObject existing) {
        JsonObject entry = existing == null ? new JsonObject() : existing.deepCopy();
        entry.addProperty("name", profile.name);
        entry.addProperty("lastVersionId", profile.versionId);
        String javaPath = profile.java == null ? null : nonBlank(profile.java.path);
        if (javaPath != null) {
            entry.addProperty("javaDir", javaPath);
        } else {
            entry.remove("javaDir");
        }
        entry.addProperty("javaArgs", javaArgs(profile));
        if (profile.resolution != null
                && profile.resolution.width > 0 && profile.resolution.height > 0) {
            JsonObject resolution = new JsonObject();
            resolution.addProperty("width", profile.resolution.width);
            resolution.addProperty("height", profile.resolution.height);
            entry.add("resolution", resolution);
        } else {
            entry.remove("resolution");
        }
        if (nonBlank(profile.createdAt) != null) {
            entry.addProperty("created", profile.createdAt);
        }
        if (nonBlank(profile.lastPlayed) != null) {
            entry.addProperty("lastUsed", profile.lastPlayed);
        }

        JsonObject chulo = existing == null ? null : object(existing, CHULO_KEY);
        JsonObject metadata = chulo == null ? new JsonObject() : chulo.deepCopy();
        metadata.addProperty("formatVersion", profile.formatVersion);
        JsonObject loader = object(metadata, "loader");
        loader = loader == null ? new JsonObject() : loader.deepCopy();
        String loaderType = profile.loader == null || profile.loader.type == null
                ? "vanilla" : profile.loader.type;
        loader.addProperty("type", loaderType);
        if (profile.loader != null && nonBlank(profile.loader.version) != null) {
            loader.addProperty("version", profile.loader.version);
        } else {
            loader.remove("version");
        }
        metadata.add("loader", loader);
        metadata.addProperty("account", profile.account == null || profile.account.isBlank()
                ? "Jugador" : profile.account);
        if (profile.accountRef != null && profile.accountRef.isValid()) {
            JsonObject accountRef = new JsonObject();
            accountRef.addProperty("provider", profile.accountRef.provider);
            accountRef.addProperty("uuid", profile.accountRef.uuid);
            accountRef.addProperty("name", profile.accountRef.name);
            metadata.add("accountRef", accountRef);
        } else {
            metadata.remove("accountRef");
        }
        metadata.addProperty("sessionActive", profile.sessionActive);
        JsonArray gameArgs = new JsonArray();
        if (profile.gameArgs != null) {
            for (String argument : profile.gameArgs) {
                if (argument != null) {
                    gameArgs.add(argument);
                }
            }
        }
        metadata.add("gameArgs", gameArgs);
        entry.add(CHULO_KEY, metadata);
        return entry;
    }

    private static String javaArgs(Profile profile) {
        StringBuilder builder = new StringBuilder();
        if (profile.memory != null) {
            if (profile.memory.minMiB > 0) {
                builder.append("-Xms").append(profile.memory.minMiB).append('M');
            }
            if (profile.memory.maxMiB > 0) {
                if (!builder.isEmpty()) {
                    builder.append(' ');
                }
                builder.append("-Xmx").append(profile.memory.maxMiB).append('M');
            }
        }
        if (profile.jvmArgs != null) {
            for (String argument : profile.jvmArgs) {
                if (argument != null && !argument.isBlank()) {
                    if (!builder.isEmpty()) {
                        builder.append(' ');
                    }
                    builder.append(argument.trim());
                }
            }
        }
        return builder.toString();
    }

    private void persistMigrated(JsonObject root, List<Profile> profiles) {
        JsonObject entries = profilesObject(root, true);
        for (Profile profile : profiles) {
            if (!profile.migrated) {
                continue;
            }
            JsonObject existing = entries.has(profile.id) && entries.get(profile.id).isJsonObject()
                    ? entries.getAsJsonObject(profile.id) : null;
            entries.add(profile.id, toEntry(profile, existing));
            profile.migrated = false;
        }
        try {
            writeRoot(root);
        } catch (ProfileException e) {
            LOG.warn("No se pudieron persistir los perfiles migrados: {}", e.getMessage());
        }
    }

    private JsonObject readRoot() {
        Path file = paths.launcherProfilesFile();
        if (!Files.isRegularFile(file)) {
            return emptyRoot();
        }
        try {
            String text = Files.readString(file, StandardCharsets.UTF_8);
            if (text.isBlank()) {
                return emptyRoot();
            }
            JsonElement parsed = Json.GSON.fromJson(text, JsonElement.class);
            if (parsed == null || !parsed.isJsonObject()) {
                throw new ProfileException("launcher_profiles.json no contiene un objeto JSON");
            }
            return parsed.getAsJsonObject();
        } catch (IOException | JsonParseException | IllegalStateException e) {
            throw new ProfileException("No se pudo leer launcher_profiles.json: " + e.getMessage(), e);
        }
    }

    private void writeRoot(JsonObject root) {
        try {
            AtomicFiles.writeString(paths.launcherProfilesFile(),
                    Json.GSON.toJson(root) + System.lineSeparator());
        } catch (IOException e) {
            throw new ProfileException("No se pudo guardar launcher_profiles.json: " + e.getMessage(), e);
        }
    }

    private static JsonObject emptyRoot() {
        JsonObject root = new JsonObject();
        root.add("profiles", new JsonObject());
        JsonObject settings = new JsonObject();
        settings.addProperty("enableSnapshots", false);
        settings.addProperty("keepLauncherOpen", false);
        settings.addProperty("showGameLog", false);
        settings.addProperty("showMenu", false);
        settings.addProperty("soundOn", false);
        root.add("settings", settings);
        root.addProperty("version", 3);
        return root;
    }

    private static JsonObject profilesObject(JsonObject root, boolean create) {
        if (root.has("profiles") && root.get("profiles").isJsonObject()) {
            return root.getAsJsonObject("profiles");
        }
        if (!create) {
            return null;
        }
        JsonObject profiles = new JsonObject();
        root.add("profiles", profiles);
        return profiles;
    }

    private Path uniqueBackupDir(String id) {
        String stamp = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss")
                .withZone(ZoneOffset.UTC).format(Instant.now());
        String safe = id.replaceAll("[^A-Za-z0-9._-]", "_");
        Path parent = paths.backupDir().resolve("profiles");
        Path target = parent.resolve(stamp + "-" + safe);
        int counter = 2;
        while (Files.exists(target)) {
            target = parent.resolve(stamp + "-" + safe + "-" + counter);
            counter++;
        }
        return target;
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

    private static String loaderVersion(String forgeId) {
        if (forgeId == null || forgeId.isBlank()) {
            return null;
        }
        Matcher matcher = Pattern.compile("\\b(\\d+\\.\\d+\\.\\d+\\.\\d+)\\b").matcher(forgeId);
        return matcher.find() ? matcher.group(1) : null;
    }

    private static void requireValidId(String id) {
        if (!isValidId(id)) {
            throw new ProfileException("Identificador de perfil inseguro: " + id);
        }
    }

    /**
     * Profile ids are keys in {@code launcher_profiles.json}, not folder names,
     * so legacy keys with spaces or accented characters are accepted. Path
     * separators and control characters are still rejected.
     */
    public static boolean isValidId(String id) {
        if (id == null || id.isBlank() || id.length() > 128) {
            return false;
        }
        if (".".equals(id) || "..".equals(id)) {
            return false;
        }
        if (id.indexOf('/') >= 0 || id.indexOf('\\') >= 0) {
            return false;
        }
        for (int i = 0; i < id.length(); i++) {
            char c = id.charAt(i);
            if (c < 0x20 || c == 0x7f) {
                return false;
            }
        }
        return true;
    }

    private static JsonObject object(JsonObject object, String key) {
        if (object == null || !object.has(key) || !object.get(key).isJsonObject()) {
            return null;
        }
        return object.getAsJsonObject(key);
    }

    private static String string(JsonObject object, String key) {
        if (object == null || !object.has(key) || object.get(key).isJsonNull()) {
            return null;
        }
        JsonElement value = object.get(key);
        if (!value.isJsonPrimitive()) {
            return null;
        }
        return value.getAsString();
    }

    private static String nonBlank(String value) {
        return value == null || value.isBlank() ? null : value;
    }

    private static Integer intValue(JsonObject object, String key) {
        if (object == null || !object.has(key) || object.get(key).isJsonNull()) {
            return null;
        }
        try {
            return object.get(key).getAsInt();
        } catch (RuntimeException e) {
            return null;
        }
    }

    private static boolean booleanValue(JsonObject object, String key) {
        if (object == null || !object.has(key) || object.get(key).isJsonNull()) {
            return false;
        }
        try {
            JsonElement value = object.get(key);
            if (value.isJsonPrimitive() && value.getAsJsonPrimitive().isBoolean()) {
                return value.getAsBoolean();
            }
            return Boolean.parseBoolean(value.getAsString());
        } catch (RuntimeException e) {
            return false;
        }
    }

    private static List<String> stringList(JsonElement element) {
        List<String> result = new ArrayList<>();
        if (element == null || !element.isJsonArray()) {
            return result;
        }
        for (JsonElement item : element.getAsJsonArray()) {
            if (item != null && item.isJsonPrimitive()) {
                result.add(item.getAsString());
            }
        }
        return result;
    }
}
