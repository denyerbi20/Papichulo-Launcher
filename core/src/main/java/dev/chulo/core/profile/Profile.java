// SPDX-License-Identifier: GPL-3.0-or-later

package dev.chulo.core.profile;

import java.util.ArrayList;
import java.util.List;

/**
 * Launch profile persisted inside {@code launcher_profiles.json}. The legacy
 * fields ({@code lastVersionId}, {@code javaArgs}, {@code javaDir},
 * {@code resolution}) and the {@code chulo} block map to these fields.
 */
public final class Profile {
    public static final int CURRENT_FORMAT = 1;

    /**
     * JVM arguments applied when a profile has no custom {@link #jvmArgs}.
     * Kept here so the UI can show the same defaults the launcher uses.
     */
    public static final List<String> DEFAULT_JVM_ARGS = List.of(
            "-XX:+UnlockExperimentalVMOptions",
            "-XX:+UseG1GC",
            "-XX:G1NewSizePercent=20",
            "-XX:G1ReservePercent=20",
            "-XX:MaxGCPauseMillis=50",
            "-XX:G1HeapRegionSize=32M",
            "-XX:+IgnoreUnrecognizedVMOptions",
            "-Dorg.lwjgl.opengl.Display.allowSoftwareOpenGL=true"
    );

    public int formatVersion = CURRENT_FORMAT;
    public String id;
    public String name;
    public String versionId;
    public Loader loader = new Loader();
    public JavaSettings java = new JavaSettings();
    public MemorySettings memory = new MemorySettings();
    public List<String> jvmArgs = new ArrayList<>();
    public List<String> gameArgs = new ArrayList<>();
    public Resolution resolution;
    public String account = "Jugador";
    /** Referencia a la cuenta en el almacén global (provider + uuid + nombre visible). */
    public AccountRef accountRef;
    /**
     * Marca persistente de sesión autenticada. Solo vale {@code true} mientras el
     * usuario haya iniciado sesión explícitamente y no haya pulsado «Desconectar»;
     * el auto-login nunca restaura un perfil con la sesión inactiva. Los perfiles
     * antiguos no tienen este campo, por lo que se leen como desconectados.
     */
    public boolean sessionActive;
    public String createdAt;
    public String lastPlayed;
    /**
     * Transient marker used by {@link ProfileStore} to rewrite legacy entries
     * whose {@code accountRef} was dropped while reading them as disconnected.
     */
    public transient boolean migrated;

    public Profile() {
    }

    public void normalize() {
        if (loader == null) {
            loader = new Loader();
        }
        if (java == null) {
            java = new JavaSettings();
        }
        if (memory == null) {
            memory = new MemorySettings();
        }
        if (jvmArgs == null) {
            jvmArgs = new ArrayList<>();
        }
        if (gameArgs == null) {
            gameArgs = new ArrayList<>();
        }
        if (loader.type == null || loader.type.isBlank()) {
            loader.type = "vanilla";
        }
        if (account == null || account.isBlank()) {
            account = "Jugador";
        }
        // A profile that is not authenticated must not keep a chained account:
        // otherwise auto-login would restore an account the user disconnected.
        // Legacy entries have no sessionActive field (false); when they still
        // carry an accountRef it is treated as a disconnected profile.
        if (!sessionActive || (accountRef != null && !accountRef.isValid())) {
            if (accountRef != null) {
                account = "Jugador";
                migrated = true;
            }
            accountRef = null;
        }
        if (formatVersion <= 0) {
            formatVersion = CURRENT_FORMAT;
        }
    }

    public boolean isVanilla() {
        return loader == null || loader.type == null || "vanilla".equalsIgnoreCase(loader.type);
    }

    public String loaderDisplay() {
        if (isVanilla()) {
            return "vanilla";
        }
        return loader.type + (loader.version == null || loader.version.isBlank() ? "" : " " + loader.version);
    }

    public static final class Loader {
        public String type = "vanilla";
        public String version;

        public Loader() {
        }

        public Loader(String type, String version) {
            this.type = type;
            this.version = version;
        }
    }

    public static final class JavaSettings {
        public String path;
        public Integer major;

        public JavaSettings() {
        }
    }

    public static final class MemorySettings {
        public int minMiB = 512;
        public int maxMiB = 2048;

        public MemorySettings() {
        }

        public MemorySettings(int minMiB, int maxMiB) {
            this.minMiB = minMiB;
            this.maxMiB = maxMiB;
        }
    }

    public static final class Resolution {
        public int width;
        public int height;

        public Resolution() {
        }

        public Resolution(int width, int height) {
            this.width = width;
            this.height = height;
        }
    }

    /**
     * Referencia ligera a una cuenta del almacén global ({@link dev.chulo.core.auth.AccountStore}).
     * Permite que varios perfiles compartan la misma cuenta sin duplicar tokens.
     */
    public static final class AccountRef {
        public String provider;
        public String uuid;
        public String name;

        public AccountRef() {
        }

        public AccountRef(String provider, String uuid, String name) {
            this.provider = provider;
            this.uuid = uuid;
            this.name = name;
        }

        public boolean isValid() {
            return provider != null && !provider.isBlank()
                    && uuid != null && !uuid.isBlank()
                    && name != null && !name.isBlank();
        }
    }
}
