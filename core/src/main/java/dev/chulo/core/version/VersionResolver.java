// SPDX-License-Identifier: GPL-3.0-or-later

package dev.chulo.core.version;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import dev.chulo.core.ChuloException;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Resuelve versiones con {@code inheritsFrom} (loaders instalados manualmente)
 * fusionando el padre vanilla con el hijo (Forge/Fabric/NeoForge/Quilt).
 *
 * <p>El hijo sobrescribe los valores que declara; las librerías se combinan
 * (padre primero y luego hijo, deduplicando por artefacto) y los argumentos se
 * concatenan. Detecta ciclos de herencia.</p>
 */
public final class VersionResolver {
    private final VersionService versions;

    public VersionResolver(VersionService versions) {
        this.versions = versions;
    }

    public ResolvedVersion resolve(String versionId) {
        if (!VersionService.isSafeVersionId(versionId)) {
            throw new ChuloException("Identificador de versión no válido: " + versionId);
        }
        Set<String> chain = new LinkedHashSet<>();
        Chain resolved = resolveChain(versionId, chain);
        return new ResolvedVersion(versionId, resolved.details(), resolved.clientOwner(),
                resolved.inherited());
    }

    private Chain resolveChain(String id, Set<String> chain) {
        if (!chain.add(id)) {
            throw new ChuloException("Ciclo de herencia de versiones: " + String.join(" -> ", chain)
                    + " -> " + id);
        }
        VersionDetails child;
        try {
            child = versions.details(id);
        } catch (RuntimeException e) {
            chain.remove(id);
            if (chain.isEmpty()) {
                throw e;
            }
            throw new ChuloException("No se pudo cargar la versión padre '" + id
                    + "' requerida por '" + String.join(" <- ", chain) + "': " + e.getMessage(), e);
        }

        Chain result;
        String inherits = child.inheritsFrom();
        if (inherits == null || inherits.isBlank()) {
            result = new Chain(child, child.id() == null ? id : child.id(), false);
        } else {
            Chain parent = resolveChain(inherits, chain);
            VersionDetails merged = merge(parent.details(), child);
            String owner = child.client() != null ? (child.id() == null ? id : child.id())
                    : parent.clientOwner();
            result = new Chain(merged, owner, true);
        }
        chain.remove(id);
        return result;
    }

    private static VersionDetails merge(VersionDetails parent, VersionDetails child) {
        String id = child.id() != null ? child.id() : parent.id();
        String type = firstNonBlank(child.type(), parent.type());
        String mainClass = firstNonBlank(child.mainClass(), parent.mainClass());
        DownloadInfo client = child.client() != null ? child.client() : parent.client();
        AssetIndexInfo assetIndex = child.assetIndex() != null ? child.assetIndex() : parent.assetIndex();
        JavaVersionInfo javaVersion = child.javaVersion() != null ? child.javaVersion() : parent.javaVersion();
        List<Library> libraries = mergeLibraries(parent.libraries(), child.libraries());
        JsonElement arguments = mergeArguments(parent.arguments(), child.arguments());
        String minecraftArguments = child.minecraftArguments() != null
                ? child.minecraftArguments() : parent.minecraftArguments();
        LoggingClient logging = child.logging() != null ? child.logging() : parent.logging();
        return new VersionDetails(id, type, mainClass, null, client, assetIndex, javaVersion,
                libraries, arguments, minecraftArguments, logging);
    }

    /**
     * Combina las librerías del padre y del hijo.
     *
     * <p>Se deduplican por coordenada completa ({@code grupo:artefacto:versión}),
     * de modo que se conservan las variantes del mismo artefacto declaradas para
     * sistemas operativos distintos (el manifiesto vanilla incluye LWJGL 2.9.4
     * para Linux/Windows y 2.9.2 para macOS). Además, si el hijo repite un
     * artefacto que el padre declara una sola vez, la entrada del hijo reemplaza
     * a la del padre, conservando el resto del orden original.</p>
     */
    private static List<Library> mergeLibraries(List<Library> parent, List<Library> child) {
        Map<String, Long> parentVersions = countByGroupArtifact(parent);
        Set<String> overridden = new LinkedHashSet<>();
        for (Map.Entry<String, Long> entry : countByGroupArtifact(child).entrySet()) {
            // A single parent artifact is replaced by the child; distinct
            // platform variants of the same artifact are preserved.
            if (parentVersions.getOrDefault(entry.getKey(), 0L) == 1L) {
                overridden.add(entry.getKey());
            }
        }

        Map<String, Library> merged = new LinkedHashMap<>();
        for (Library library : parent) {
            if (overridden.contains(groupArtifactKey(library))) {
                continue;
            }
            merged.put(libraryKey(library), library);
        }
        for (Library library : child) {
            merged.put(libraryKey(library), library);
        }
        return new ArrayList<>(merged.values());
    }

    private static Map<String, Long> countByGroupArtifact(List<Library> libraries) {
        Map<String, Long> counts = new LinkedHashMap<>();
        for (Library library : libraries) {
            counts.merge(groupArtifactKey(library), 1L, Long::sum);
        }
        return counts;
    }

    private static String groupArtifactKey(Library library) {
        String group = library.groupId();
        String artifact = library.artifactId();
        if (group != null && artifact != null) {
            return group + ":" + artifact;
        }
        return String.valueOf(library.name());
    }

    private static String libraryKey(Library library) {
        String name = library.name();
        if (name != null && !name.isBlank()) {
            return name;
        }
        return String.valueOf(library.groupId()) + ':' + library.artifactId() + ':'
                + library.version() + ':' + library.classifier();
    }

    private static JsonElement mergeArguments(JsonElement parent, JsonElement child) {
        if (parent == null && child == null) {
            return null;
        }
        JsonArray jvm = new JsonArray();
        JsonArray game = new JsonArray();
        appendArguments(jvm, parent, "jvm");
        appendArguments(jvm, child, "jvm");
        appendArguments(game, parent, "game");
        appendArguments(game, child, "game");
        if (jvm.isEmpty() && game.isEmpty()) {
            return null;
        }
        JsonObject merged = new JsonObject();
        if (!jvm.isEmpty()) {
            merged.add("jvm", jvm);
        }
        if (!game.isEmpty()) {
            merged.add("game", game);
        }
        return merged;
    }

    private static void appendArguments(JsonArray target, JsonElement arguments, String key) {
        if (arguments == null || !arguments.isJsonObject()) {
            return;
        }
        JsonObject object = arguments.getAsJsonObject();
        if (!object.has(key) || !object.get(key).isJsonArray()) {
            return;
        }
        for (JsonElement entry : object.getAsJsonArray(key)) {
            target.add(entry.deepCopy());
        }
    }

    private static String firstNonBlank(String preferred, String fallback) {
        return preferred != null && !preferred.isBlank() ? preferred : fallback;
    }

    private record Chain(VersionDetails details, String clientOwner, boolean inherited) {
    }
}
