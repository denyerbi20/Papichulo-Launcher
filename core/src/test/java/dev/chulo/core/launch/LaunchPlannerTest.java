// SPDX-License-Identifier: GPL-3.0-or-later

package dev.chulo.core.launch;

import com.google.gson.JsonParser;
import dev.chulo.core.assets.AssetIndex;
import dev.chulo.core.auth.LoginRequest;
import dev.chulo.core.auth.OfflineAuthProvider;
import dev.chulo.core.auth.Session;
import dev.chulo.core.install.InstalledVersion;
import dev.chulo.core.install.ResolvedLibrary;
import dev.chulo.core.instance.Instance;
import dev.chulo.core.java.JavaRuntime;
import dev.chulo.core.version.DownloadInfo;
import dev.chulo.core.version.Library;
import dev.chulo.core.version.VersionDetails;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LaunchPlannerTest {
    /** Platform-independent Java executable used as input for the launch plan. */
    private static final Path JAVA_EXE = Path.of("/usr", "bin", "java");

    @TempDir
    Path temp;

    @Test
    void legacyVersionGetsClasspathLibrariesAndCustomResolution() throws IOException {
        VersionDetails details = details("1.8.9");
        InstalledVersion installed = installed(details, "1.8.9", List.of(
                library("org.example:lib:1.0", "org/example/lib/1.0/lib-1.0.jar", false),
                library("org.lwjgl:lwjgl:2.9.4:natives-linux",
                        "org/lwjgl/lwjgl/2.9.4/lwjgl-2.9.4-natives-linux.jar", true)));
        Instance instance = instance("1.8.9", 1024, 2048, new Instance.Resolution(1280, 720));
        instance.jvmArgs = List.of("-XX:+UseG1GC");
        instance.gameArgs = List.of("--fullscreen");

        Session session = new OfflineAuthProvider().login(new LoginRequest("Steve"));
        Path gameDir = temp.resolve("game");
        Path assetsDir = temp.resolve("assets/virtual/1.8");
        Path nativesDir = temp.resolve("natives");

        LaunchPlan plan = LaunchPlanner.plan(installed, instance, session,
                new JavaRuntime(JAVA_EXE, 8, "1.8.0_402", "OpenJDK", false),
                gameDir, assetsDir, nativesDir, "test");

        assertEquals(JAVA_EXE.toString(), plan.command().get(0));
        assertTrue(plan.command().contains("-Xmx2048M"));
        assertTrue(plan.command().contains("-Xms1024M"));
        assertTrue(plan.command().contains("-XX:+UseG1GC"));
        assertTrue(plan.command().contains("-Djava.library.path=" + nativesDir.toAbsolutePath()));
        assertTrue(plan.command().contains("net.minecraft.client.main.Main"));
        int classpathIndex = plan.command().indexOf("-cp");
        assertTrue(classpathIndex > 0);
        assertTrue(plan.command().get(classpathIndex + 1).contains("lib-1.0.jar"));
        assertTrue(plan.command().contains("--fullscreen"));
        assertTrue(plan.command().contains("--width"));
        assertTrue(plan.command().contains("1280"));
        assertTrue(plan.command().contains("--height"));
        assertTrue(plan.command().contains("720"));
        assertTrue(plan.command().contains("--username"));
        assertTrue(plan.command().contains("Steve"));
        assertTrue(plan.command().contains("--accessToken"));
        assertTrue(plan.command().contains("0"));
        assertFalse(plan.command().stream().anyMatch(argument -> argument.contains("${")));
        assertEquals(2, plan.classpath().size());
    }

    @Test
    void emptyJvmArgsFallBackToDefaults() throws IOException {
        VersionDetails details = details("1.21.4");
        InstalledVersion installed = installed(details, "1.21.4", List.of());
        Instance instance = instance("1.21.4", 512, 2048, null);

        LaunchPlan plan = LaunchPlanner.plan(installed, instance,
                new OfflineAuthProvider().login(new LoginRequest("Alex")),
                new JavaRuntime(JAVA_EXE, 21, "21.0.5", "Temurin", false),
                temp.resolve("game"), temp.resolve("assets"), temp.resolve("natives"), "test");

        assertTrue(plan.command().containsAll(Instance.DEFAULT_JVM_ARGS));
    }

    @Test
    void modernVersionUsesArgumentsAndLoggingConfig() throws IOException {
        VersionDetails details = details("1.21.4");
        InstalledVersion installed = installed(details, "1.21.4", List.of(
                library("org.example:modern:2.0", "org/example/modern/2.0/modern-2.0.jar", false),
                library("org.lwjgl:lwjgl:3.3.3:natives-linux",
                        "org/lwjgl/lwjgl/3.3.3/lwjgl-3.3.3-natives-linux.jar", true)));
        Path logging = temp.resolve("assets/log_configs/client-1.12.xml");
        installed = new InstalledVersion(installed.details(), installed.versionDir(), installed.clientJar(),
                installed.libraries(), installed.librariesRoot(), installed.assetsRoot(),
                installed.assetIndex(), logging);
        Instance instance = instance("1.21.4", 512, 4096, new Instance.Resolution(1920, 1080));

        LaunchPlan plan = LaunchPlanner.plan(installed, instance,
                new OfflineAuthProvider().login(new LoginRequest("Alex")),
                new JavaRuntime(JAVA_EXE, 21, "21.0.5", "Temurin", false),
                temp.resolve("game"), temp.resolve("assets"), temp.resolve("natives"), "test");

        assertTrue(plan.command().contains("-Dlog4j.configurationFile=" + logging.toAbsolutePath()));
        assertTrue(plan.command().contains("-Djna.tmpdir=" + temp.resolve("natives").toAbsolutePath()));
        assertTrue(plan.command().contains("--width"));
        assertTrue(plan.command().contains("1920"));
        assertTrue(plan.command().contains("--height"));
        assertTrue(plan.command().contains("1080"));
        // El manifiesto moderno ya incluye -cp ${classpath}; no debe duplicarse.
        assertEquals(1, plan.command().stream().filter("-cp"::equals).count());
        // Los flags de marca vienen del manifiesto y no se añaden dos veces.
        assertEquals(1, plan.command().stream()
                .filter(argument -> argument.startsWith("-Dminecraft.launcher.brand=")).count());
        assertEquals(1, plan.command().stream()
                .filter(argument -> argument.startsWith("-Dminecraft.launcher.version=")).count());
        assertFalse(plan.command().stream().anyMatch(argument -> argument.contains("${")));
    }

    @Test
    void modernVersionWithoutResolutionOmitsWidthAndHeight() throws IOException {
        VersionDetails details = details("1.21.4");
        InstalledVersion installed = installed(details, "1.21.4", List.of());
        Instance instance = instance("1.21.4", 512, 2048, null);
        LaunchPlan plan = LaunchPlanner.plan(installed, instance,
                new OfflineAuthProvider().login(new LoginRequest("Alex")),
                new JavaRuntime(JAVA_EXE, 21, "21.0.5", "Temurin", false),
                temp.resolve("game"), temp.resolve("assets"), temp.resolve("natives"), "test");

        assertFalse(plan.command().contains("--width"));
        assertFalse(plan.command().contains("--height"));
        assertFalse(plan.command().stream().anyMatch(argument -> argument.contains("${resolution")));
    }

    @Test
    void sessionUserTypeAndXuidReachGameArguments() throws IOException {
        VersionDetails details = details("1.21.4");
        InstalledVersion installed = installed(details, "1.21.4", List.of());
        Instance instance = instance("1.21.4", 512, 2048, null);
        Session ely = new Session("Steve", "uuid-1", "access-1", "elyby", "mojang", "123456789");

        LaunchPlan plan = LaunchPlanner.plan(installed, instance, ely,
                new JavaRuntime(JAVA_EXE, 21, "21.0.5", "Temurin", false),
                temp.resolve("game"), temp.resolve("assets"), temp.resolve("natives"), "test");

        int userType = plan.command().indexOf("--userType");
        assertTrue(userType > 0);
        assertEquals("mojang", plan.command().get(userType + 1));
        int xuid = plan.command().indexOf("--xuid");
        assertTrue(xuid > 0);
        assertEquals("123456789", plan.command().get(xuid + 1));
    }

    @Test
    void extraJvmArgumentsAreInjected() throws IOException {
        VersionDetails details = details("1.21.4");
        InstalledVersion installed = installed(details, "1.21.4", List.of());
        Instance instance = instance("1.21.4", 512, 2048, null);

        LaunchPlan plan = LaunchPlanner.plan(installed, instance,
                new OfflineAuthProvider().login(new LoginRequest("Alex")),
                new JavaRuntime(JAVA_EXE, 21, "21.0.5", "Temurin", false),
                temp.resolve("game"), temp.resolve("assets"), temp.resolve("natives"), "test",
                List.of("-javaagent:/tmp/authlib-injector.jar=https://example.invalid"));

        assertTrue(plan.command().contains(
                "-javaagent:/tmp/authlib-injector.jar=https://example.invalid"));
    }

    private InstalledVersion installed(VersionDetails details, String version,
                                       List<ResolvedLibrary> libraries) {
        return new InstalledVersion(details,
                temp.resolve("versions").resolve(version),
                temp.resolve("versions").resolve(version).resolve(version + ".jar"),
                libraries,
                temp.resolve("libraries"),
                temp.resolve("assets"),
                new AssetIndex("test", false, false, Map.of()),
                null);
    }

    private static ResolvedLibrary library(String name, String path, boolean nativeJar) {
        Library library = Library.parse(JsonParser.parseString(
                "{\"name\":\"" + name + "\"}").getAsJsonObject());
        DownloadInfo info = new DownloadInfo(path, "1111111111111111111111111111111111111111", 1,
                "https://example.invalid/" + path);
        return new ResolvedLibrary(library, info, nativeJar, null);
    }

    private static Instance instance(String mcVersion, int min, int max,
                                     Instance.Resolution resolution) {
        Instance instance = new Instance();
        instance.id = "prueba-12345678";
        instance.name = "Prueba";
        instance.mcVersion = mcVersion;
        instance.memory = new Instance.MemorySettings(min, max);
        instance.resolution = resolution;
        return instance;
    }

    private static VersionDetails details(String version) throws IOException {
        try (InputStream in = LaunchPlannerTest.class.getResourceAsStream("/versions/" + version + ".json")) {
            if (in == null) {
                throw new IOException("Falta el recurso de " + version);
            }
            return VersionDetails.parse(JsonParser.parseString(
                    new String(in.readAllBytes(), StandardCharsets.UTF_8)).getAsJsonObject());
        }
    }
}
