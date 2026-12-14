// SPDX-License-Identifier: GPL-3.0-or-later

package dev.chulo.core.install;

import dev.chulo.core.version.DownloadInfo;
import dev.chulo.core.version.Environment;
import dev.chulo.core.version.Library;
import dev.chulo.core.version.NativeClassifier;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Resuelve librerías por reglas, arquitectura y clasificadores de nativos. */
public final class LibraryResolver {
    private LibraryResolver() {
    }

    public static ResolvedLibraries resolve(List<Library> libraries, Environment environment) {
        List<Candidate> candidates = new ArrayList<>();
        Map<String, Set<String>> explicitArches = new HashMap<>();
        for (Library library : libraries) {
            if (!library.allows(environment)) {
                continue;
            }
            if (library.nativeJar()) {
                // Old-format libraries (for example com.mojang:text2speech)
                // declare both the real artifact and a natives classifier. The
                // artifact belongs on the classpath; only the classifier is
                // extracted next to the game.
                String nativeClassifier = library.natives().get(environment.os().mojangName());
                if (nativeClassifier != null && NativeClassifier.matches(nativeClassifier, environment)) {
                    DownloadInfo nativeDownload = library.classifiers().get(nativeClassifier);
                    if (nativeDownload != null && nativeDownload.hasUrl()) {
                        candidates.add(new Candidate(library, nativeDownload, true, nativeClassifier, null));
                    }
                }
                DownloadInfo artifact = library.artifact();
                if (artifact != null && artifact.hasUrl()) {
                    candidates.add(new Candidate(library, artifact, false, null, null));
                }
                continue;
            }
            DownloadInfo download = library.download(environment);
            if (download == null || !download.hasUrl()) {
                continue;
            }
            String classifier = library.classifier();
            String arch = NativeClassifier.architecture(classifier);
            if (arch != null) {
                explicitArches.computeIfAbsent(artifactKey(library), key -> new HashSet<>()).add(arch);
            }
            candidates.add(new Candidate(library, download, false, classifier, arch));
        }

        List<ResolvedLibrary> classpath = new ArrayList<>();
        List<ResolvedLibrary> natives = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (Candidate candidate : candidates) {
            // Si existe una variante explícita para esta arquitectura, el JAR
            // genérico del mismo artefacto es el de otra plataforma.
            if (!candidate.extract && candidate.arch == null
                    && explicitArches.getOrDefault(artifactKey(candidate.library), Set.of())
                    .contains(environment.arch())) {
                continue;
            }
            String relative = candidate.download.path() != null && !candidate.download.path().isBlank()
                    ? candidate.download.path() : candidate.library.fallbackPath(candidate.download);
            if (!seen.add(relative)) {
                continue;
            }
            ResolvedLibrary resolved = new ResolvedLibrary(candidate.library, candidate.download,
                    candidate.extract, candidate.classifier);
            if (candidate.extract) {
                natives.add(resolved);
            } else {
                classpath.add(resolved);
            }
        }
        return new ResolvedLibraries(classpath, natives);
    }

    private static String artifactKey(Library library) {
        return String.valueOf(library.groupId()) + ":" + library.artifactId() + ":"
                + library.version();
    }

    private record Candidate(Library library, DownloadInfo download, boolean extract,
                             String classifier, String arch) {
    }
}
