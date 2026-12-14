// SPDX-License-Identifier: GPL-3.0-or-later

package dev.chulo.core.auth;

import dev.chulo.core.config.ChuloPaths;
import dev.chulo.core.util.Downloader;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AuthlibInjectorTest {
    @TempDir
    Path temp;

    @Test
    void jarLivesInCacheAndAgentPointsToElyApi() {
        ChuloPaths paths = new ChuloPaths(temp);
        AuthlibInjector injector = new AuthlibInjector(paths, null);

        assertEquals(paths.cacheDir().resolve("authlib-injector.jar"), injector.jarPath());

        String agent = injector.javaAgentArgument(injector.jarPath());
        assertTrue(agent.startsWith("-javaagent:"));
        assertTrue(agent.endsWith("=" + AuthlibInjector.ELY_API_URL));
    }

    @Test
    @Tag("network")
    void downloadsLatestReleaseAndReusesTheCachedJar() throws Exception {
        ChuloPaths paths = new ChuloPaths(temp);
        try (Downloader downloader = new Downloader("chulo-test", 2)) {
            AuthlibInjector injector = new AuthlibInjector(paths, downloader);
            Path jar = injector.ensure(null);

            assertTrue(Files.isRegularFile(jar), "el JAR debe existir");
            assertTrue(Files.size(jar) > 100_000, "el JAR no debe ser una página de error");
            // A second call must reuse the validated file instead of downloading it again.
            assertEquals(jar, injector.ensure(null));
        }
    }
}
