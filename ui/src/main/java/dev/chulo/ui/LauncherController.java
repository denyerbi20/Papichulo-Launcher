// SPDX-License-Identifier: GPL-3.0-or-later

package dev.chulo.ui;

import dev.chulo.core.Chulo;
import dev.chulo.core.ChuloException;
import dev.chulo.core.auth.Account;
import dev.chulo.core.auth.AccountStore;
import dev.chulo.core.auth.AuthException;
import dev.chulo.core.auth.AuthService;
import dev.chulo.core.auth.LoginRequest;
import dev.chulo.core.auth.Session;
import dev.chulo.core.profile.ProfileRequest;
import dev.chulo.core.profile.Profile;
import dev.chulo.core.profile.ProfileService;
import dev.chulo.core.launch.LaunchPlan;
import dev.chulo.core.util.ProgressEvent;
import dev.chulo.core.util.ProgressListener;
import dev.chulo.core.version.VersionService;
import dev.chulo.core.version.VersionSummary;
import javafx.application.Platform;
import javafx.beans.property.SimpleStringProperty;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.collections.transformation.FilteredList;
import javafx.concurrent.Task;
import javafx.fxml.FXML;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.*;
import javafx.scene.input.MouseButton;
import javafx.scene.input.MouseEvent;
import javafx.scene.layout.*;
import javafx.stage.FileChooser;
import javafx.stage.Window;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;
import java.util.stream.Collectors;

/**
 * Controlador principal de la UI del Launcher.
 * Replica la lógica de prototipo.cpp integrando chulo.core.
 */
public class LauncherController {

    // ===== Inyección de Chulo core =====
    private Chulo chulo;
    private ProfileService profileService;
    private VersionService versionService;
    private dev.chulo.core.install.InstallService installer;
    private dev.chulo.core.profile.ProfileStore profileStore;
    private AuthService authService;
    private AccountStore accountStore;

    // ===== Componentes FXML (Izquierda) =====
    @FXML private TabPane tabWidget;
    @FXML private TextArea consoleText;
    @FXML private TableView<Profile> tableProfiles;
    @FXML private TableColumn<Profile, String> colProfileName;
    @FXML private TableColumn<Profile, String> colUser;
    @FXML private TableColumn<Profile, String> colVersion;
    @FXML private TableColumn<Profile, String> colModLoader;
    @FXML private TableColumn<Profile, String> colAccountType;

    // ===== Componentes FXML (Pestaña Versiones) =====
    @FXML private TableView<VersionSummary> tableVersions;
    @FXML private TableColumn<VersionSummary, String> colVerId;
    @FXML private TableColumn<VersionSummary, String> colVerType;
    @FXML private TableColumn<VersionSummary, String> colVerDate;
    @FXML private TableColumn<VersionSummary, String> colVerStatus;
    @FXML private CheckBox chkShowSnapshots;
    @FXML private CheckBox chkShowOld;
    @FXML private Button btnRefreshVersions;
    @FXML private Button btnInstallVersion;
    @FXML private Label lblVersionsStatus;

    // ===== Componentes FXML (Pestaña Mods) =====
    @FXML private TableView<ModEntry> tableMods;
    @FXML private TableColumn<ModEntry, String> colModName;
    @FXML private TableColumn<ModEntry, String> colModState;
    @FXML private TableColumn<ModEntry, String> colModSize;
    @FXML private Button btnAddMod;
    @FXML private Button btnToggleMod;
    @FXML private Button btnDeleteMod;
    @FXML private Button btnRefreshMods;
    @FXML private Label lblModsStatus;

    // ===== Componentes FXML (Derecha - Panel Perfil) =====
    @FXML private Label lblPerfil;
    @FXML private ComboBox<Profile> comboPerfiles;
    @FXML private Label lblVersionStatic;
    @FXML private Label lblEstadoStatic;
    @FXML private Button btnNuevoPerfil;
    @FXML private Button btnEditarPerfil;

    // ===== Componentes FXML (Derecha - Panel Play / StackedWidget) =====
    @FXML private StackPane stackedPlayWidget;
    @FXML private VBox pageLogin;
    @FXML private VBox pageConnected;
    @FXML private ComboBox<String> comboAccountType;
    @FXML private TextField txtUser;
    @FXML private PasswordField txtPass;
    @FXML private CheckBox chkAutoLogin;
    @FXML private Button btnRegister;
    @FXML private Button btnConnect;
    @FXML private Label lblWelcomeUser;
    @FXML private Button btnDisconnect;
    @FXML private Button btnPlayGame;

    // ===== Estado interno =====
    private Profile currentProfile;      // perfil seleccionado en comboPerfiles
    private Session currentSession;       // sesión activa (null = no conectado)
    private ContextMenu profileContextMenu; // menú contextual activo de tableProfiles
    private Profile sessionProfile;      // perfil al que pertenece currentSession
    private int sessionGeneration;        // evita aplicar restauraciones antiguas

    private List<VersionSummary> availableVersions = List.of();
    private List<VersionSummary> allVersions = List.of();
    private List<VersionSummary> localVersions = List.of();

    private static final String ACCOUNT_OFFLINE = "NoPremium";
    private static final String ACCOUNT_ELYBY = "Ely.by";
    private static final String ACCOUNT_PREMIUM = "Premium (Microsoft)";

    // ============================================================
    // Inicialización
    // ============================================================
    public void setChulo(Chulo chulo) {
        this.chulo = chulo;
        this.profileService = chulo.profiles();
        this.versionService = chulo.versions();
        this.installer = chulo.installer();
        this.profileStore = chulo.profileStore();
        this.authService = chulo.authService();
        this.accountStore = chulo.accountStore();
    }

    public void initializeAsync() {
        setupTableColumns();
        setupProfileCombo();
        setupComboAccountType();
        setupVersionsTab();
        setupModsTab();
        // Restore the persisted auto-login flag before wiring its listener so the
        // initial state does not trigger a spurious session restore.
        chkAutoLogin.setSelected(chulo.settings().autoLogin);
        setupEventHandlers();
        // Mostrar solo la página de login al arrancar (evita solapamiento en el StackPane)
        stackedPlayWidget.getChildren().setAll(pageLogin);
        tabWidget.getSelectionModel().selectFirst();
        loadProfilesAsync();
        loadVersionsAsync();
        if (chulo.createdLauncherProfiles()) {
            logConsole("[OK] launcher_profiles.json creado en " + chulo.paths().gameDirectory()
                    + ". Ya puedes instalar Forge/Fabric/NeoForge sin instalar antes la versión vanilla.");
        }
        var migration = chulo.legacyMigration();
        if (migration != null && migration.migrated()) {
            logConsole("[OK] Datos migrados desde " + migration.source() + ": "
                    + migration.profilesCopied() + " perfiles y " + migration.filesCopied()
                    + " archivos. La carpeta original se conserva como respaldo.");
        }
    }

    /**
     * Shows profile names (not {@link Profile#toString()}) in the combo and
     * keeps the "Perfil:" label from being squeezed to an ellipsis.
     */
    private void setupProfileCombo() {
        lblPerfil.setMinWidth(Region.USE_PREF_SIZE);
        comboPerfiles.setMinWidth(0);
        comboPerfiles.setPrefWidth(150);
        comboPerfiles.setMaxWidth(Double.MAX_VALUE);
        comboPerfiles.setCellFactory(lv -> profileListCell());
        comboPerfiles.setButtonCell(profileListCell());
    }

    private static ListCell<Profile> profileListCell() {
        return new ListCell<>() {
            @Override
            protected void updateItem(Profile profile, boolean empty) {
                super.updateItem(profile, empty);
                setText(empty || profile == null ? "" : profile.name);
            }
        };
    }

    private static boolean versionAllowed(VersionSummary version, boolean snapshots,
                                          boolean alpha, boolean beta) {
        String type = version.type() == null ? "" : version.type().toLowerCase();
        return switch (type) {
            case "release", "local" -> true;
            case "snapshot" -> snapshots;
            case "old_alpha" -> alpha;
            case "old_beta" -> beta;
            default -> false;
        };
    }

    private void setupTableColumns() {
        tableProfiles.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);
        colProfileName.setCellValueFactory(d -> new SimpleStringProperty(d.getValue().name));
        colUser.setCellValueFactory(d -> new SimpleStringProperty(d.getValue().account));
        colVersion.setCellValueFactory(d -> new SimpleStringProperty(d.getValue().versionId));
        colModLoader.setCellValueFactory(d -> new SimpleStringProperty(d.getValue().loaderDisplay()));
        colAccountType.setCellValueFactory(d -> new SimpleStringProperty(
                accountTypeLabel(d.getValue().accountRef == null ? null : d.getValue().accountRef.provider)
        ));

        // Context menu (right click): a single popup is kept, so right-clicking
        // while it is open closes it instead of stacking another one.
        tableProfiles.addEventFilter(MouseEvent.MOUSE_PRESSED, e -> {
            if (e.getButton() != MouseButton.SECONDARY) {
                return;
            }
            if (profileContextMenu != null && profileContextMenu.isShowing()) {
                hideProfileContextMenu();
                e.consume();
                return;
            }
            TableRow<Profile> row = rowUnder(e);
            if (row != null && !row.isEmpty()) {
                showContextMenu(row.getItem(), e.getScreenX(), e.getScreenY());
                e.consume();
            }
        });

        // Close the context menu on any click outside it. Clicks over the popup
        // belong to the popup's own window, so they are not filtered here.
        tabWidget.sceneProperty().addListener((obs, oldScene, scene) -> {
            if (scene == null) {
                return;
            }
            scene.addEventFilter(MouseEvent.MOUSE_PRESSED, e -> {
                if (profileContextMenu == null || !profileContextMenu.isShowing()) {
                    return;
                }
                if (e.getButton() == MouseButton.SECONDARY) {
                    // Right-clicking anywhere else only dismisses the menu.
                    hideProfileContextMenu();
                    e.consume();
                } else if (e.getButton() == MouseButton.PRIMARY) {
                    // Left click outside the menu dismisses it; the click still
                    // reaches its target.
                    hideProfileContextMenu();
                }
            });
        });
    }

    /** Resolves the {@link TableRow} that owns the event target, if any. */
    @SuppressWarnings("unchecked")
    private TableRow<Profile> rowUnder(MouseEvent e) {
        Node node = e.getPickResult().getIntersectedNode();
        while (node != null && !(node instanceof TableRow)) {
            node = node.getParent();
        }
        return node instanceof TableRow ? (TableRow<Profile>) node : null;
    }

    private void setupComboAccountType() {
        comboAccountType.setItems(FXCollections.observableArrayList(
                ACCOUNT_OFFLINE, ACCOUNT_ELYBY, ACCOUNT_PREMIUM));
        comboAccountType.getSelectionModel().selectedItemProperty().addListener((obs, old, val) -> {
            boolean needsPassword = ACCOUNT_ELYBY.equals(val);
            txtPass.setDisable(!needsPassword);
            if (!needsPassword) {
                txtPass.clear();
            }
        });
        comboAccountType.getSelectionModel().select(ACCOUNT_OFFLINE);
    }

    /** UI label for an account provider id. */
    private static String accountTypeLabel(String provider) {
        if (provider == null) {
            return ACCOUNT_OFFLINE;
        }
        return switch (provider) {
            case "elyby" -> ACCOUNT_ELYBY;
            case "microsoft" -> ACCOUNT_PREMIUM;
            default -> ACCOUNT_OFFLINE;
        };
    }

    /** Provider id for a UI label. */
    private static String providerId(String label) {
        if (ACCOUNT_ELYBY.equals(label)) {
            return "elyby";
        }
        if (ACCOUNT_PREMIUM.equals(label)) {
            return "microsoft";
        }
        return "offline";
    }

    private void setupEventHandlers() {
        // Combo perfiles lateral
        comboPerfiles.getSelectionModel().selectedItemProperty().addListener((obs, old, profile) -> {
            if (profile != null) {
                currentProfile = profile;
                persistLastProfile(profile);
                updateSideProfileInfo(profile);
                syncAccountTypeWithProfile(profile);
                applySessionForProfile(profile, providerId(comboAccountType.getValue()));
                loadModsAsync(profile);
            }
        });

        // The auto-login checkbox decides whether a profile's chained account
        // is restored automatically or the login form is shown. The choice is
        // persisted so the session survives launcher restarts and profile edits.
        chkAutoLogin.selectedProperty().addListener((obs, old, enabled) -> {
            chulo.settings().autoLogin = enabled;
            chulo.saveSettings();
            if (currentProfile != null) {
                applySessionForProfile(currentProfile, providerId(comboAccountType.getValue()));
            }
        });

        // Botones panel perfil
        btnNuevoPerfil.setOnAction(e -> showProfileEditorDialog(null));
        btnEditarPerfil.setOnAction(e -> {
            if (currentProfile != null) showProfileEditorDialog(currentProfile);
        });

        // Login / Connect
        btnConnect.setOnAction(e -> handleConnect());
        btnDisconnect.setOnAction(e -> handleDisconnect());

        // Launch
        btnPlayGame.setOnAction(e -> handleLaunch());

        // Registro: abre la web del proveedor seleccionado
        btnRegister.setOnAction(e -> {
            String type = comboAccountType.getValue();
            if (ACCOUNT_ELYBY.equals(type)) {
                openWeb("https://ely.by/register");
            } else if (ACCOUNT_PREMIUM.equals(type)) {
                openWeb("https://www.minecraft.net/es-es/store/minecraft");
            } else {
                logConsole("[INFO] Las cuentas NoPremium no requieren registro.");
            }
        });
    }

    // ============================================================
    // Carga de datos asíncrona
    // ============================================================
    private void loadProfilesAsync() {
        loadProfilesAsync(null);
    }

    /**
     * Reloads the profile list. When {@code selectId} is given, that profile is
     * selected once the list is in place (selecting a not yet loaded item is a
     * no-op in JavaFX).
     */
    private void loadProfilesAsync(String selectId) {
        runAsync(() -> profileService.list(), profiles -> {
            ObservableList<Profile> obs = FXCollections.observableArrayList(profiles);
            tableProfiles.setItems(obs);
            comboPerfiles.setItems(obs);

            if (selectId != null) {
                obs.stream()
                        .filter(p -> selectId.equals(p.id))
                        .findFirst()
                        .ifPresent(p -> comboPerfiles.getSelectionModel().select(p));
            } else if (!obs.isEmpty()) {
                // Prefer the profile used last time so auto-login restores the
                // right account after a restart.
                String last = chulo.settings().lastProfileId;
                Profile preferred = last == null ? null : obs.stream()
                        .filter(p -> last.equals(p.id))
                        .findFirst()
                        .orElse(null);
                comboPerfiles.getSelectionModel().select(preferred != null ? preferred : obs.get(0));
            }
            logConsole("[OK] Perfiles cargados: " + obs.size());
        }, e -> logConsole("[ERROR] Cargando perfiles: " + e.getMessage()));
    }

    /**
     * Remembers the selected profile so a restart can restore the same account.
     */
    private void persistLastProfile(Profile profile) {
        if (profile == null || profile.id == null) {
            return;
        }
        if (!profile.id.equals(chulo.settings().lastProfileId)) {
            chulo.settings().lastProfileId = profile.id;
            chulo.saveSettings();
        }
    }

    private void loadVersionsAsync() {
        lblVersionsStatus.setText("Cargando versiones...");
        runAsync(() -> new VersionData(versionService.versions(), versionService.localVersions()), data -> {
            this.allVersions = data.manifest();
            this.localVersions = data.local();
            // El editor de perfil ofrece releases y snapshots ordenados
            this.availableVersions = data.manifest().stream()
                    .filter(v -> v.type() != null
                            && ("release".equalsIgnoreCase(v.type()) || "snapshot".equalsIgnoreCase(v.type())))
                    .sorted(Comparator.comparing(VersionSummary::releaseTime,
                            Comparator.nullsLast(Comparator.reverseOrder())))
                    .toList();
            applyVersionFilter();
            logConsole("[OK] Versiones cargadas: " + data.manifest().size() + " del manifiesto, "
                    + data.local().size() + " locales");
        }, e -> {
            lblVersionsStatus.setText("Error al cargar versiones: " + e.getMessage());
            logConsole("[ERROR] Cargando versiones: " + e.getMessage());
        });
    }

    /** Resultado combinado del manifiesto y de las versiones locales. */
    private record VersionData(List<VersionSummary> manifest, List<VersionSummary> local) {
    }

    /** Manifiesto + versiones locales (incluidos loaders instalados a mano), sin duplicar IDs. */
    private List<VersionSummary> combinedVersions() {
        List<VersionSummary> combined = new java.util.ArrayList<>(allVersions);
        java.util.Set<String> ids = new java.util.HashSet<>();
        for (VersionSummary version : allVersions) {
            ids.add(version.id());
        }
        for (VersionSummary local : localVersions) {
            if (ids.add(local.id())) {
                // Mark local versions so the UI can show them and always list them.
                combined.add(new VersionSummary(local.id(), "local", null, null, null, 0));
            }
        }
        return combined;
    }

    // ============================================================
    // Pestaña Versiones: filtros, tabla e instalación
    // ============================================================
    private void setupVersionsTab() {
        tableVersions.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);
        colVerId.setCellValueFactory(d -> new SimpleStringProperty(d.getValue().id()));
        colVerType.setCellValueFactory(d -> new SimpleStringProperty(d.getValue().type()));
        colVerDate.setCellValueFactory(d -> new SimpleStringProperty(
                d.getValue().releaseTime() == null ? "" : d.getValue().releaseTime()));
        colVerStatus.setCellValueFactory(d -> new SimpleStringProperty(
                isVersionInstalled(d.getValue().id()) ? "Instalada" : ""));

        chkShowSnapshots.setSelected(false);
        chkShowOld.setSelected(false);
        chkShowSnapshots.setOnAction(e -> applyVersionFilter());
        chkShowOld.setOnAction(e -> applyVersionFilter());

        btnRefreshVersions.setOnAction(e -> loadVersionsAsync());
        btnInstallVersion.setOnAction(e -> installSelectedVersion());

        // Doble clic = instalar
        tableVersions.setRowFactory(tv -> {
            TableRow<VersionSummary> row = new TableRow<>();
            row.setOnMouseClicked(e -> {
                if (e.getClickCount() == 2 && !row.isEmpty()) {
                    installVersion(row.getItem());
                }
            });
            return row;
        });
    }

    private void applyVersionFilter() {
        if (allVersions == null) return;
        boolean showSnapshots = chkShowSnapshots.isSelected();
        boolean showOld = chkShowOld.isSelected();

        List<VersionSummary> source = combinedVersions();
        List<VersionSummary> filtered = source.stream()
                .filter(v -> {
                    String type = v.type() == null ? "" : v.type().toLowerCase();
                    return switch (type) {
                        case "release", "local" -> true;
                        case "snapshot" -> showSnapshots;
                        case "old_beta", "old_alpha" -> showOld;
                        default -> false;
                    };
                })
                .sorted(Comparator.comparing(VersionSummary::releaseTime,
                        Comparator.nullsLast(Comparator.reverseOrder())))
                .toList();

        tableVersions.setItems(FXCollections.observableArrayList(filtered));
        lblVersionsStatus.setText("Mostrando " + filtered.size() + " de " + source.size() + " versiones");
    }

    private boolean isVersionInstalled(String id) {
        try {
            return versionService.isLocal(id)
                    || java.nio.file.Files.isRegularFile(chulo.paths().clientJar(id));
        } catch (RuntimeException e) {
            return false;
        }
    }

    private void installSelectedVersion() {
        VersionSummary selected = tableVersions.getSelectionModel().getSelectedItem();
        if (selected == null) {
            logConsole("[ERROR] Selecciona una versión en la tabla.");
            return;
        }
        installVersion(selected);
    }

    private void installVersion(VersionSummary version) {
        btnInstallVersion.setDisable(true);
        lblVersionsStatus.setText("Instalando " + version.id() + "...");
        logConsole("[INFO] Instalando versión " + version.id() + " (" + version.type() + ")...");

        runAsync(() -> {
            return installer.install(version.id(), new ConsoleProgressListener(this::logConsole));
        }, installed -> {
            btnInstallVersion.setDisable(false);
            lblVersionsStatus.setText("Versión " + version.id() + " instalada en " + installed.versionDir());
            logConsole("[OK] Versión instalada: " + version.id());
            tableVersions.refresh();
        }, e -> {
            btnInstallVersion.setDisable(false);
            lblVersionsStatus.setText("Error instalando " + version.id());
            logConsole("[ERROR] Instalando " + version.id() + ": " + e.getMessage());
        });
    }

    // ============================================================
    // Pestaña Mods: listar, añadir, activar/desactivar y eliminar
    // ============================================================
    private void setupModsTab() {
        tableMods.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);
        colModName.setCellValueFactory(d -> new SimpleStringProperty(d.getValue().name()));
        colModState.setCellValueFactory(d -> new SimpleStringProperty(
                d.getValue().enabled() ? "Activado" : "Desactivado"));
        colModSize.setCellValueFactory(d -> new SimpleStringProperty(humanSize(d.getValue().size())));

        btnAddMod.setOnAction(e -> addMods());
        btnToggleMod.setOnAction(e -> toggleSelectedMod());
        btnDeleteMod.setOnAction(e -> deleteSelectedMod());
        btnRefreshMods.setOnAction(e -> {
            if (currentProfile != null) loadModsAsync(currentProfile);
        });
        lblModsStatus.setText("Selecciona un perfil para ver sus mods.");
    }

    private Path modsDir() {
        return chulo.paths().modsDir();
    }

    private void loadModsAsync(Profile profile) {
        Path dir = modsDir();
        lblModsStatus.setText("Cargando mods de " + profile.name + "...");
        runAsync(() -> listMods(dir), mods -> {
            tableMods.setItems(FXCollections.observableArrayList(mods));
            lblModsStatus.setText("Mods en '" + profile.name + "': " + mods.size());
        }, e -> {
            lblModsStatus.setText("Error al leer mods: " + e.getMessage());
            logConsole("[ERROR] Leyendo mods: " + e.getMessage());
        });
    }

    private static List<ModEntry> listMods(Path dir) throws java.io.IOException {
        if (!Files.isDirectory(dir)) {
            return List.of();
        }
        try (var stream = Files.list(dir)) {
            return stream.filter(Files::isRegularFile)
                    .map(p -> {
                        String name = p.getFileName().toString();
                        boolean disabled = name.endsWith(".mdoff");
                        boolean enabled = name.endsWith(".jar") && !disabled;
                        if (!enabled && !disabled) {
                            return null;
                        }
                        String display = disabled
                                ? name.substring(0, name.length() - ".mdoff".length()) : name;
                        long size = 0;
                        try {
                            size = Files.size(p);
                        } catch (java.io.IOException ignored) {
                            // tamaño desconocido
                        }
                        return new ModEntry(display, enabled, size, p);
                    })
                    .filter(java.util.Objects::nonNull)
                    .sorted(Comparator.comparing(ModEntry::name, String.CASE_INSENSITIVE_ORDER))
                    .collect(Collectors.toList());
        }
    }

    private void addMods() {
        if (currentProfile == null) {
            logConsole("[ERROR] Selecciona un perfil antes de añadir mods.");
            return;
        }
        FileChooser chooser = new FileChooser();
        chooser.setTitle("Añadir mods (.jar)");
        chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter("Mods (*.jar)", "*.jar"));
        List<File> files = chooser.showOpenMultipleDialog(tableMods.getScene().getWindow());
        if (files == null || files.isEmpty()) {
            return;
        }
        Path dir = modsDir();
        Profile target = currentProfile;
        runAsync(() -> {
            Files.createDirectories(dir);
            int copied = 0;
            for (File f : files) {
                Path dest = dir.resolve(f.getName()).normalize();
                if (!dest.startsWith(dir.normalize())) {
                    continue;
                }
                Files.copy(f.toPath(), dest, StandardCopyOption.REPLACE_EXISTING);
                copied++;
            }
            return copied;
        }, copied -> {
            logConsole("[OK] " + copied + " mod(s) añadidos a '" + target.name + "'");
            loadModsAsync(target);
        }, e -> logConsole("[ERROR] Añadiendo mods: " + e.getMessage()));
    }

    private void toggleSelectedMod() {
        ModEntry sel = tableMods.getSelectionModel().getSelectedItem();
        if (sel == null) {
            logConsole("[ERROR] Selecciona un mod en la tabla.");
            return;
        }
        Profile target = currentProfile;
        runAsync(() -> {
            Path src = sel.path();
            Path dst;
            if (sel.enabled()) {
                dst = src.resolveSibling(src.getFileName().toString() + ".mdoff");
            } else {
                String n = src.getFileName().toString();
                if (!n.endsWith(".mdoff")) {
                    throw new IllegalStateException("Nombre inesperado: " + n);
                }
                dst = src.resolveSibling(n.substring(0, n.length() - ".mdoff".length()));
            }
            Files.move(src, dst, StandardCopyOption.REPLACE_EXISTING);
            return !sel.enabled();
        }, nowEnabled -> {
            logConsole("[OK] Mod '" + sel.name() + "' " + (nowEnabled ? "activado" : "desactivado"));
            if (target != null) loadModsAsync(target);
        }, e -> logConsole("[ERROR] Cambiando estado del mod: " + e.getMessage()));
    }

    private void deleteSelectedMod() {
        ModEntry sel = tableMods.getSelectionModel().getSelectedItem();
        if (sel == null) {
            logConsole("[ERROR] Selecciona un mod en la tabla.");
            return;
        }
        Alert alert = createThemedConfirm(
                "Eliminar mod",
                "Eliminar: " + sel.name(),
                "¿Seguro que quieres eliminar este mod?");
        alert.showAndWait().filter(b -> b == ButtonType.OK).ifPresent(b -> {
            Profile target = currentProfile;
            runAsync(() -> {
                Files.deleteIfExists(sel.path());
                return true;
            }, ok -> {
                logConsole("[OK] Mod eliminado: " + sel.name());
                if (target != null) loadModsAsync(target);
            }, e -> logConsole("[ERROR] Eliminando mod: " + e.getMessage()));
        });
    }

    private static String humanSize(long bytes) {
        if (bytes <= 0) {
            return "0 B";
        }
        if (bytes < 1024) {
            return bytes + " B";
        }
        if (bytes < 1024 * 1024) {
            return String.format("%.1f KB", bytes / 1024.0);
        }
        return String.format("%.1f MB", bytes / (1024.0 * 1024.0));
    }

    /** Entrada de mod en la tabla. */
    public record ModEntry(String name, boolean enabled, long size, Path path) {
    }

    // ============================================================
    // Helpers UI
    // ============================================================
    private void updateSideProfileInfo(Profile profile) {
        lblVersionStatic.setText("Versión: " + profile.versionId + " (" + profile.loaderDisplay() + ")");
        boolean isConnected = currentSession != null && sessionProfile != null && sessionProfile.id.equals(profile.id);
        lblEstadoStatic.setText("Estado: " + (isConnected ? "Conectado" : "Desconectado"));
    }

    /**
     * Keeps the account-type selector aligned with the selected profile so
     * auto-login restores the right provider after a restart (offline, Ely.by
     * or Microsoft).
     */
    private void syncAccountTypeWithProfile(Profile profile) {
        if (profile != null && profile.accountRef != null && profile.accountRef.isValid()) {
            comboAccountType.getSelectionModel().select(accountTypeLabel(profile.accountRef.provider));
        }
    }

    private void updateStackedWidgetForProfile(Profile profile) {
        boolean isConnected = currentSession != null && sessionProfile != null && sessionProfile.id.equals(profile.id);
        if (isConnected) {
            lblWelcomeUser.setText("Bienvenido, " + profile.account + "!");
            stackedPlayWidget.getChildren().setAll(pageConnected);
        } else {
            txtUser.setText(profile.account.equals("Jugador") ? "" : profile.account);
            txtPass.clear();
            String provider = profile.accountRef == null ? "offline" : profile.accountRef.provider;
            comboAccountType.getSelectionModel().select(accountTypeLabel(provider));
            stackedPlayWidget.getChildren().setAll(pageLogin);
        }
    }

    /**
     * Auto-login only restores accounts the user explicitly logged in with and
     * that are still stored in {@code accounts.json}. A profile that was never
     * authenticated (or that only has a display name) must show the login form.
     */
    private static boolean hasChainedAccount(Profile profile, String selectedProvider) {
        return profile != null && profile.sessionActive
                && profile.accountRef != null && profile.accountRef.isValid()
                && profile.accountRef.provider != null
                && profile.accountRef.provider.equals(selectedProvider);
    }

    /**
     * Resolves the session to show for the given profile. When "Iniciar Sesión
     * Automática" is enabled and the profile has a previously authenticated
     * account, that account is restored without asking for credentials;
     * otherwise the login form is shown every time the profile is loaded or
     * switched to.
     */
    private void applySessionForProfile(Profile profile, String selectedProvider) {
        if (profile == null) {
            return;
        }
        int generation = ++sessionGeneration;
        if (!chkAutoLogin.isSelected() || !hasChainedAccount(profile, selectedProvider)) {
            currentSession = null;
            sessionProfile = null;
            updateStackedWidgetForProfile(profile);
            updateSideProfileInfo(profile);
            return;
        }
        runAsync(() -> restoreSession(profile), session -> {
            if (generation != sessionGeneration || currentProfile == null
                    || !currentProfile.id.equals(profile.id)) {
                return;
            }
            currentSession = session;
            sessionProfile = profile;
            updateStackedWidgetForProfile(profile);
            updateSideProfileInfo(profile);
            logConsole("[OK] Sesión automática: " + session.username() + " ("
                    + accountTypeLabel(session.provider()) + ")");
        }, e -> {
            if (generation != sessionGeneration) {
                return;
            }
            currentSession = null;
            sessionProfile = null;
            updateStackedWidgetForProfile(profile);
            updateSideProfileInfo(profile);
            logConsole("[WARN] No se pudo restaurar la cuenta de '" + profile.name
                    + "': " + e.getMessage());
        });
    }

    /** Restores a session from the chained account reference. */
    private Session restoreSession(Profile profile) {
        Account account = accountStore.findByProviderAndUuid(
                        profile.accountRef.provider, profile.accountRef.uuid)
                .orElseThrow(() -> new AuthException("La cuenta " + profile.accountRef.name
                        + " ya no está guardada; vuelve a iniciar sesión."));
        return authService.sessionFor(account);
    }

    private void logConsole(String msg) {
        Platform.runLater(() -> consoleText.appendText(msg + "\n"));
    }

    // ============================================================
    // Acciones: Conectar / Desconectar
    // ============================================================
    /**
     * Logs in with the selected provider. The account is persisted globally in
     * {@code accounts.json} and chained to the selected profile through an
     * {@link Profile.AccountRef}; when there is no profile at all, a default
     * one is created from the username and the latest release.
     */
    private void handleConnect() {
        String typeLabel = comboAccountType.getValue();
        if (ACCOUNT_PREMIUM.equals(typeLabel)) {
            showAlert(null, Alert.AlertType.INFORMATION, "Premium no disponible",
                    "La autenticación Microsoft Premium llegará en una próxima versión. "
                            + "Usa NoPremium o Ely.by por ahora.");
            return;
        }
        boolean ely = ACCOUNT_ELYBY.equals(typeLabel);

        String user = txtUser.getText().trim();
        if (user.isEmpty()) {
            showAlert(null, Alert.AlertType.WARNING, "Falta el usuario",
                    "Introduce un nombre de usuario para conectar.");
            return;
        }
        if (!ely && !user.matches("[A-Za-z0-9_]{1,16}")) {
            showAlert(null, Alert.AlertType.WARNING, "Usuario no válido",
                    "Usa entre 1 y 16 caracteres: letras, números o guion bajo.");
            return;
        }
        String password = txtPass.getText() == null ? "" : txtPass.getText();
        if (ely && password.isBlank()) {
            showAlert(null, Alert.AlertType.WARNING, "Falta la contraseña",
                    "Introduce la contraseña de tu cuenta Ely.by.");
            return;
        }

        String provider = providerId(typeLabel);
        Profile selected = currentProfile;

        runAsync(() -> {
            Account account = authService.login(provider, new LoginRequest(user, password));
            boolean created = false;
            Profile profile = selected;
            if (profile == null) {
                // No profile yet: create a default one chained to this account.
                String version = versionService.latestRelease();
                profile = profileService.create(new ProfileRequest(
                        account.username(), version, 512, 2048, null, null,
                        account.username(), "vanilla"));
                created = true;
            }

            // Persist the account reference on the profile (accounts live in the
            // global store; the profile only keeps a lightweight reference).
            Profile persisted = copyProfile(profile);
            persisted.account = account.username();
            persisted.accountRef = new Profile.AccountRef(
                    account.provider(), account.uuid(), account.username());
            // The profile is authenticated only while the user keeps the session
            // open; «Desconectar» clears this flag and the account reference.
            persisted.sessionActive = true;
            persisted.lastPlayed = java.time.Instant.now().toString();
            profileService.update(persisted);
            return new LoginResult(account.toSession(), profile, persisted.accountRef,
                    persisted.lastPlayed, created);
        }, result -> {
            Profile profile = result.profile();
            profile.account = result.session().username();
            profile.accountRef = result.accountRef();
            profile.sessionActive = true;
            profile.lastPlayed = result.lastPlayed();

            if (!comboPerfiles.getItems().contains(profile)) {
                comboPerfiles.getItems().add(profile);
            }
            currentProfile = profile;
            comboPerfiles.getSelectionModel().select(profile);

            currentSession = result.session();
            sessionProfile = profile;
            updateStackedWidgetForProfile(profile);
            updateSideProfileInfo(profile);
            tableProfiles.refresh();
            if (result.created()) {
                logConsole("[OK] Perfil creado automáticamente: " + profile.name
                        + " (" + profile.versionId + ")");
            }
            logConsole("[OK] Sesión iniciada: " + result.session().username()
                    + " (" + accountTypeLabel(result.session().provider()) + ")");
        }, e -> showAlert(null, Alert.AlertType.ERROR, "No se pudo conectar", e.getMessage()));
    }

    /** Result of a successful connect action. */
    private record LoginResult(Session session, Profile profile, Profile.AccountRef accountRef,
                               String lastPlayed, boolean created) {
    }

    private void handleDisconnect() {
        if (currentProfile == null || sessionProfile == null
                || !sessionProfile.id.equals(currentProfile.id)) {
            logConsole("[INFO] No hay una sesión activa que cerrar.");
            return;
        }
        Profile profile = currentProfile;
        // Persist the disconnected state: the profile JSON must not keep the
        // account reference, or the next start (or profile switch) would
        // restore the account through auto-login without asking for credentials.
        Profile updated = copyProfile(profile);
        updated.sessionActive = false;
        updated.accountRef = null;
        updated.account = "Jugador";
        try {
            profileService.update(updated);
        } catch (RuntimeException e) {
            showAlert(null, Alert.AlertType.ERROR, "No se pudo desconectar", e.getMessage());
            return;
        }
        profile.sessionActive = false;
        profile.accountRef = null;
        profile.account = "Jugador";
        currentSession = null;
        sessionProfile = null;
        updateStackedWidgetForProfile(profile);
        updateSideProfileInfo(profile);
        tableProfiles.refresh();
        logConsole("[OK] Sesión cerrada; el perfil quedó marcado como desconectado.");
    }

    // ============================================================
    // Acción: Iniciar Juego
    // ============================================================
    private void handleLaunch() {
        if (currentProfile == null) {
            logConsole("[ERROR] No hay perfil seleccionado.");
            return;
        }
        if (currentSession == null || sessionProfile == null || !sessionProfile.id.equals(currentProfile.id)) {
            logConsole("[ERROR] Debes iniciar sesión primero.");
            return;
        }

        logConsole("[INFO] Preparando lanzamiento: " + currentProfile.name + " (" + currentProfile.versionId + ")...");
        btnPlayGame.setDisable(true);

        runAsync(() -> {
            // Planificar lanzamiento (descarga librerías, assets, natives, Java si falta)
            LaunchPlan plan = profileService.plan(currentProfile, currentSession, new ConsoleProgressListener(this::logConsole));
            return plan;
        }, plan -> {
            logConsole("[OK] Plan de lanzamiento listo. Java: " + plan.javaExecutable());
            logConsole("[INFO] Iniciando juego...");

            // Lanzar en background
            Task<Integer> launchTask = new Task<>() {
                @Override
                protected Integer call() throws Exception {
                    return profileService.launch(currentProfile, currentSession,
                            new ConsoleProgressListener(LauncherController.this::logConsole),
                            LauncherController.this::logConsole);
                }
            };
            launchTask.setOnSucceeded(e -> {
                int exitCode = launchTask.getValue();
                logConsole("[INFO] Juego terminado con código: " + exitCode);
                Platform.runLater(() -> btnPlayGame.setDisable(false));
            });
            launchTask.setOnFailed(e -> {
                logConsole("[ERROR] Fallo al lanzar: " + launchTask.getException().getMessage());
                Platform.runLater(() -> btnPlayGame.setDisable(false));
            });
            new Thread(launchTask).start();
        }, e -> {
            logConsole("[ERROR] Preparando lanzamiento: " + e.getMessage());
            Platform.runLater(() -> btnPlayGame.setDisable(false));
        });
    }

    // ============================================================
    // Diálogo Editor de Perfil (Nuevo / Editar)
    // ============================================================
    private void showProfileEditorDialog(Profile profileToEdit) {
        Dialog<Profile> dialog = new Dialog<>();
        dialog.setTitle("Editor de Perfil");
        dialog.setHeaderText(null);
        // Logo in the dialog title bar and a proper owner so it never opens
        // behind the main window.
        Window owner = ownerWindow();
        if (owner != null) {
            dialog.initOwner(owner);
        }
        WindowIcons.applyTo(dialog);
        dialog.getDialogPane().getStylesheets().add(
                getClass().getResource("/dev/chulo/ui/legacy-launcher.css").toExternalForm());
        // A hidden cancel ButtonType enables the window close button (X) and
        // Esc to dismiss the dialog instead of leaving it stuck open.
        dialog.getDialogPane().getButtonTypes().add(ButtonType.CANCEL);
        Node cancelNode = dialog.getDialogPane().lookupButton(ButtonType.CANCEL);
        if (cancelNode != null) {
            cancelNode.setVisible(false);
            cancelNode.setManaged(false);
        }
        // The accepted profile is passed through this holder instead of the
        // Dialog result: close()/hide() and the close-request handler make the
        // result unreliable across JavaFX versions.
        Profile[] accepted = new Profile[1];

        // --- Controles de Información de Perfil ---
        TextField txtName = new TextField(profileToEdit != null ? profileToEdit.name : "Nuevo Perfil");
        // "Ubicación" is the shared global game directory (.minecraft): profiles
        // are launch configurations, not isolated game data.
        TextField txtGameDir = new TextField(chulo.paths().gameDirectory().toString());
        txtGameDir.setEditable(false);
        TextField txtResX = new TextField(profileToEdit != null && profileToEdit.resolution != null
                ? String.valueOf(profileToEdit.resolution.width) : "854");
        TextField txtResY = new TextField(profileToEdit != null && profileToEdit.resolution != null
                ? String.valueOf(profileToEdit.resolution.height) : "480");

        GridPane gridInfo = new GridPane();
        gridInfo.setHgap(10);
        gridInfo.setVgap(8);
        gridInfo.addRow(0, new Label("Nombre de Perfil:"), txtName);
        gridInfo.addRow(1, new Label("Ubicación:"), txtGameDir);
        HBox resBox = new HBox(4, txtResX, new Label("x"), txtResY);
        gridInfo.addRow(2, new Label("Resolución:"), resBox);

        // --- Controles de Selección de Versión ---
        CheckBox chkSnapshots = new CheckBox("Habilitar versiones de prueba (\"snapshots\")");
        CheckBox chkAlpha = new CheckBox("Habilitar versiones antiguas \"Alpha\" (2010)");
        CheckBox chkBeta = new CheckBox("Habilitar versiones antiguas \"Beta\" (2010-2011)");
        CheckBox chkSkins = new CheckBox("Activar sistema de skins/capas (Nuevo)");
        chkSkins.setSelected(true);

        ComboBox<VersionSummary> comboVersion = new ComboBox<>();
        comboVersion.setMaxWidth(Double.MAX_VALUE);
        comboVersion.setCellFactory(lv -> new ListCell<>() {
            @Override protected void updateItem(VersionSummary v, boolean empty) {
                super.updateItem(v, empty);
                setText(empty || v == null ? "" : v.id() + " (" + v.type() + ")");
            }
        });
        comboVersion.setButtonCell(new ListCell<>() {
            @Override protected void updateItem(VersionSummary v, boolean empty) {
                super.updateItem(v, empty);
                setText(empty || v == null ? "" : v.id() + " (" + v.type() + ")");
            }
        });

        // Releases are always listed; snapshots/alpha/beta only while their
        // checkbox is enabled. A FilteredList keeps the back list untouched so
        // the combo selection survives predicate changes.
        List<VersionSummary> source = combinedVersions();
        if (source.isEmpty()) {
            source = availableVersions;
        }
        ObservableList<VersionSummary> baseVersions = FXCollections.observableArrayList(
                source.stream()
                        .sorted(Comparator.comparing(VersionSummary::releaseTime,
                                Comparator.nullsLast(Comparator.reverseOrder())))
                        .toList());
        FilteredList<VersionSummary> filteredVersions = new FilteredList<>(baseVersions, v -> true);
        comboVersion.setItems(filteredVersions);
        // Editable so a loader ID can be typed manually (e.g. 1.20.1-forge-47.2.0).
        comboVersion.setEditable(true);
        comboVersion.setConverter(new javafx.util.StringConverter<>() {
            @Override public String toString(VersionSummary v) {
                return v == null ? "" : v.id();
            }
            @Override public VersionSummary fromString(String text) {
                if (text == null || text.isBlank()) {
                    return null;
                }
                String id = text.trim();
                return filteredVersions.stream()
                        .filter(v -> v.id().equals(id))
                        .findFirst().orElse(null);
            }
        });

        // Remember the last explicitly chosen version so toggling a filter does
        // not silently jump to the first item of the list.
        String[] lastSelection = {profileToEdit != null ? profileToEdit.versionId : null};
        comboVersion.valueProperty().addListener((obs, oldV, newV) -> {
            if (newV != null) {
                lastSelection[0] = newV.id();
            }
        });
        Runnable applyVersionFilter = () -> {
            // Capture the wanted version before the predicate change: the combo
            // skin may reset its value to the first visible item.
            String targetId = lastSelection[0];
            filteredVersions.setPredicate(v -> versionAllowed(v,
                    chkSnapshots.isSelected(), chkAlpha.isSelected(), chkBeta.isSelected()));
            VersionSummary target = targetId == null ? null : filteredVersions.stream()
                    .filter(v -> v.id().equals(targetId))
                    .findFirst().orElse(null);
            if (target != null) {
                // The combo skin resets its value to the first visible item in
                // the following pulse; restore the wanted version afterwards.
                final VersionSummary wanted = target;
                Platform.runLater(() -> Platform.runLater(() -> {
                    // Clear and re-set so the button cell re-renders even when
                    // the value object itself did not change.
                    comboVersion.setValue(null);
                    comboVersion.setValue(wanted);
                }));
            } else if (!filteredVersions.isEmpty()) {
                comboVersion.getSelectionModel().selectFirst();
                lastSelection[0] = comboVersion.getValue() == null
                        ? null : comboVersion.getValue().id();
            } else {
                comboVersion.getSelectionModel().clearSelection();
            }
        };
        chkSnapshots.setOnAction(e -> applyVersionFilter.run());
        chkAlpha.setOnAction(e -> applyVersionFilter.run());
        chkBeta.setOnAction(e -> applyVersionFilter.run());

        if (profileToEdit != null) {
            VersionSummary current = baseVersions.stream()
                    .filter(v -> v.id().equals(profileToEdit.versionId))
                    .findFirst().orElse(null);
            // Enable the option matching the edited version so it is listed.
            if (current != null && current.type() != null) {
                switch (current.type().toLowerCase()) {
                    case "snapshot" -> chkSnapshots.setSelected(true);
                    case "old_alpha" -> chkAlpha.setSelected(true);
                    case "old_beta" -> chkBeta.setSelected(true);
                    default -> { }
                }
            }
            applyVersionFilter.run();
            if (current != null) {
                comboVersion.setValue(current);
            } else {
                // Local/loader version not in the manifest: show its ID so it is kept.
                comboVersion.getEditor().setText(profileToEdit.versionId);
            }
        } else {
            applyVersionFilter.run();
        }

        HBox versionSelect = new HBox(8, new Label("Jugar a la versión:"), comboVersion);
        HBox.setHgrow(comboVersion, Priority.ALWAYS);
        versionSelect.setAlignment(Pos.CENTER_LEFT);

        // --- Controles de la sección Java ---
        // Default executable advertised by the running launcher, used as the
        // visible value while the custom Java location is disabled.
        String defaultJavaPath = System.getProperty("java.home") + File.separator + "bin"
                + File.separator + (isWindows() ? "java.exe" : "java");
        boolean customJava = profileToEdit != null && profileToEdit.java != null
                && profileToEdit.java.path != null && !profileToEdit.java.path.isBlank();
        boolean customArgs = profileToEdit != null && profileToEdit.jvmArgs != null
                && !profileToEdit.jvmArgs.isEmpty();

        CheckBox chkCustomJava = new CheckBox("Ubicación de Java");
        CheckBox chkCustomArgs = new CheckBox("Argumentos Java");

        TextField txtJavaPath = new TextField(customJava
                ? profileToEdit.java.path : defaultJavaPath);

        // Folder icon drawn as an SVG path so no external image is needed.
        javafx.scene.shape.SVGPath folderIcon = new javafx.scene.shape.SVGPath();
        folderIcon.setContent("M2 4 L8 4 L10 6 L20 6 A2 2 0 0 1 22 8 "
                + "L22 18 A2 2 0 0 1 20 20 L2 20 A2 2 0 0 1 0 18 "
                + "L0 6 A2 2 0 0 1 2 4 Z");
        folderIcon.getStyleClass().add("folder-icon");
        Button btnJavaBrowse = new Button();
        btnJavaBrowse.setGraphic(folderIcon);
        btnJavaBrowse.setMinWidth(Region.USE_PREF_SIZE);
        btnJavaBrowse.setTooltip(new Tooltip("Buscar el ejecutable de Java (bin/java)"));
        btnJavaBrowse.setOnAction(e -> chooseJavaLocation(dialog, txtJavaPath));

        HBox javaPathRow = new HBox(8, txtJavaPath, btnJavaBrowse);
        HBox.setHgrow(txtJavaPath, Priority.ALWAYS);
        javaPathRow.setAlignment(Pos.CENTER_LEFT);

        TextArea txtJvmArgs = new TextArea(customArgs
                ? String.join(" ", profileToEdit.jvmArgs)
                : String.join(" ", Profile.DEFAULT_JVM_ARGS));
        txtJvmArgs.setWrapText(true);
        txtJvmArgs.setPrefRowCount(3);

        // RAM is a first-class setting: it feeds -Xms/-Xmx in the launch plan.
        int defaultMinRam = profileToEdit != null && profileToEdit.memory != null
                ? profileToEdit.memory.minMiB : 512;
        int defaultMaxRam = profileToEdit != null && profileToEdit.memory != null
                ? profileToEdit.memory.maxMiB : chulo.settings().defaultMaxMemoryMiB;
        TextField txtRamMin = new TextField(String.valueOf(defaultMinRam));
        TextField txtRamMax = new TextField(String.valueOf(defaultMaxRam));
        txtRamMin.setPrefColumnCount(6);
        txtRamMax.setPrefColumnCount(6);
        HBox ramRow = new HBox(8, new Label("Mínima:"), txtRamMin,
                new Label("Máxima:"), txtRamMax, new Label("MiB (4096 = 4 GB)"));
        ramRow.setAlignment(Pos.CENTER_LEFT);

        chkCustomJava.setSelected(customJava);
        chkCustomArgs.setSelected(customArgs);
        // Disabled controls keep showing the value that would be used, but the
        // stored profile falls back to the automatic/detected defaults.
        txtJavaPath.disableProperty().bind(chkCustomJava.selectedProperty().not());
        btnJavaBrowse.disableProperty().bind(chkCustomJava.selectedProperty().not());
        txtJvmArgs.disableProperty().bind(chkCustomArgs.selectedProperty().not());

        Label ramHint = new Label("La memoria máxima se aplica al juego con -Xmx "
                + "(por ejemplo, 4096 MiB = 4 GB).");
        ramHint.getStyleClass().add("label-hint");

        VBox javaBox = new VBox(6,
                new Label("Ubicación de Java:"), javaPathRow,
                new Label("Argumentos Java (JVM):"), txtJvmArgs,
                new Label("Memoria RAM del juego:"), ramRow, ramHint);
        javaBox.setFillWidth(true);

        Label javaHeader = new Label("Ubicación de Java y Argumentos Java");
        javaHeader.setMinWidth(Region.USE_PREF_SIZE);
        HBox javaHeaderRow = new HBox(10, javaHeader, chkCustomJava, chkCustomArgs);
        javaHeaderRow.setAlignment(Pos.CENTER_LEFT);

        // --- Contenedor con "grupos" ---
        VBox content = new VBox(10);
        content.setPadding(new Insets(12));
        content.getChildren().addAll(
                sectionLabel("Información de Perfil"), gridInfo,
                new Separator(),
                sectionLabel("Seleccionar Versión"),
                chkSnapshots, chkAlpha, chkBeta, versionSelect, chkSkins,
                new Separator(),
                sectionLabel("Java"),
                javaHeaderRow, javaBox
        );

        // --- Botones exactos: Cancelar, Launcher Reset, Abrir Carpeta Juego, Guardar ---
        Button btnCancel = new Button("Cancelar");
        Button btnReset = new Button("Launcher Reset");
        btnReset.getStyleClass().add("button-danger");
        Button btnFolder = new Button("Abrir Carpeta Juego");
        Button btnSave = new Button("Guardar");
        btnSave.setDefaultButton(true);
        // Prevent the dialog from truncating the button captions.
        for (Button b : new Button[]{btnCancel, btnReset, btnFolder, btnSave}) {
            b.setMinWidth(Region.USE_PREF_SIZE);
        }

        btnCancel.setOnAction(e -> dialog.hide());
        btnReset.setOnAction(e -> {
            txtName.setText("Nuevo Perfil");
            txtGameDir.setText(chulo.paths().gameDirectory().toString());
            txtResX.setText("854");
            txtResY.setText("480");
            chkSnapshots.setSelected(false);
            chkAlpha.setSelected(false);
            chkBeta.setSelected(false);
            chkSkins.setSelected(true);
            comboVersion.getSelectionModel().clearSelection();
            comboVersion.getEditor().clear();
            chkCustomJava.setSelected(false);
            txtJavaPath.setText(defaultJavaPath);
            chkCustomArgs.setSelected(false);
            txtJvmArgs.setText(String.join(" ", Profile.DEFAULT_JVM_ARGS));
            txtRamMin.setText("512");
            txtRamMax.setText(String.valueOf(chulo.settings().defaultMaxMemoryMiB));
            logConsole("[INFO] Formulario de perfil restablecido (Launcher Reset)");
        });
        btnFolder.setOnAction(e -> openGameFolder(txtGameDir.getText()));
        btnSave.setOnAction(e -> {
            Profile built;
            try {
                built = buildProfileFromForm(profileToEdit, txtName, txtResX, txtResY, comboVersion,
                        chkCustomJava, txtJavaPath, chkCustomArgs, txtJvmArgs, txtRamMin, txtRamMax);
            } catch (IllegalArgumentException ex) {
                // Validation failures must be visible: logging to the console
                // tab left the dialog open with no feedback.
                showAlert(dialog, Alert.AlertType.WARNING, "Perfil no válido", ex.getMessage());
                return;
            }
            // Remember the accepted profile and dismiss the dialog. The result
            // is read from the holder, not from Dialog.getResult().
            accepted[0] = built;
            dialog.hide();
        });

        HBox buttons = new HBox(8, btnCancel, btnReset, btnFolder, btnSave);
        buttons.setAlignment(Pos.CENTER_LEFT);
        content.getChildren().addAll(new Separator(), buttons);

        dialog.getDialogPane().setContent(content);
        dialog.getDialogPane().setPrefWidth(640);

        dialog.showAndWait();
        Profile inst = accepted[0];
        if (inst == null) {
            return; // cancelled or closed
        }
        runAsync(() -> {
                if (profileToEdit != null) {
                    Profile toUpdate = copyProfile(profileToEdit);
                    toUpdate.name = inst.name;
                    toUpdate.versionId = inst.versionId;
                    toUpdate.loader = inst.loader;
                    toUpdate.resolution = inst.resolution;
                    toUpdate.java = inst.java;
                    toUpdate.memory = inst.memory;
                    toUpdate.jvmArgs = inst.jvmArgs;
                    return profileService.update(toUpdate);
                } else {
                    Profile created = profileService.create(new ProfileRequest(
                            inst.name, inst.versionId, inst.memory.minMiB, inst.memory.maxMiB,
                            inst.java.path, inst.resolution,
                            inst.account, inst.loader == null ? "vanilla" : inst.loader.type
                    ));
                    if (inst.jvmArgs != null && !inst.jvmArgs.isEmpty()) {
                        created.jvmArgs = inst.jvmArgs;
                        return profileService.update(created);
                    }
                    return created;
                }
            }, saved -> {
                // Select the saved profile only after the reloaded list is in
                // place; selecting before that is a no-op in JavaFX.
                loadProfilesAsync(saved.id);
                logConsole("[OK] Perfil " + (profileToEdit == null ? "creado" : "actualizado") + ": " + saved.name);
            }, e -> {
                showAlert(null, Alert.AlertType.ERROR, "No se pudo guardar el perfil", e.getMessage());
            });
    }

    /** Minimal modal alert helper used from dialogs and the main window. */
    private void showAlert(javafx.scene.control.Dialog<?> owner, Alert.AlertType type,
                           String title, String message) {
        Alert alert = new Alert(type);
        alert.setTitle(title);
        alert.setHeaderText(null);
        alert.setContentText(message == null || message.isBlank() ? "Error desconocido" : message);
        applyLauncherTheme(alert);
        alert.getDialogPane().setMinWidth(Region.USE_PREF_SIZE);
        if (owner != null && owner.getDialogPane().getScene() != null
                && owner.getDialogPane().getScene().getWindow() != null) {
            alert.initOwner(owner.getDialogPane().getScene().getWindow());
            alert.initModality(javafx.stage.Modality.WINDOW_MODAL);
        } else if (ownerWindow() != null) {
            alert.initOwner(ownerWindow());
        }
        WindowIcons.applyTo(alert);
        logConsole((type == Alert.AlertType.ERROR ? "[ERROR] " : "[WARN] ")
                + title + (message == null || message.isBlank() ? "" : ": " + message));
        alert.showAndWait();
    }

    /**
     * Builds a confirmation alert styled like the launcher. The default JavaFX
     * alert shows a huge white icon ahead of the header text, which clashes
     * with the red theme; removing the graphic and styling the header panel
     * keeps the dialog compact and consistent.
     */
    private Alert createThemedConfirm(String title, String header, String content) {
        Alert alert = new Alert(Alert.AlertType.CONFIRMATION);
        alert.setTitle(title);
        alert.setHeaderText(header);
        alert.setContentText(content);
        applyLauncherTheme(alert);
        alert.getDialogPane().setMinWidth(Region.USE_PREF_SIZE);
        // Own the alert by the launcher so it inherits the window icon and stays
        // on top of the window that opened it.
        Window owner = ownerWindow();
        if (owner != null) {
            alert.initOwner(owner);
        }
        WindowIcons.applyTo(alert);
        return alert;
    }

    /** Window that owns the dialogs and alerts: the main launcher stage. */
    private Window ownerWindow() {
        return tabWidget.getScene() == null ? null : tabWidget.getScene().getWindow();
    }

    /** Applies the launcher stylesheet and drops the default alert graphic. */
    private void applyLauncherTheme(Alert alert) {
        alert.setGraphic(null);
        alert.getDialogPane().getStyleClass().add("chulo-dialog");
        alert.getDialogPane().getStylesheets().add(
                getClass().getResource("/dev/chulo/ui/legacy-launcher.css").toExternalForm());
    }

    private static Label sectionLabel(String text) {
        Label label = new Label(text);
        label.getStyleClass().add("label-section-title");
        return label;
    }

    private Profile buildProfileFromForm(Profile profileToEdit, TextField txtName,
                                           TextField txtResX, TextField txtResY,
                                           ComboBox<VersionSummary> comboVersion,
                                           CheckBox chkCustomJava, TextField txtJavaPath,
                                           CheckBox chkCustomArgs, TextArea txtJvmArgs,
                                           TextField txtRamMin, TextField txtRamMax) {
        String name = txtName.getText().trim();
        if (name.isEmpty()) {
            throw new IllegalArgumentException("El nombre del perfil no puede estar vacío.");
        }
        int width;
        int height;
        try {
            width = Integer.parseInt(txtResX.getText().trim());
            height = Integer.parseInt(txtResY.getText().trim());
            if (width <= 0 || height <= 0) {
                throw new NumberFormatException();
            }
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("Resolución no válida (usa, por ejemplo, 854 x 480).");
        }
        VersionSummary ver = comboVersion.getValue();
        String typed = comboVersion.getEditor() == null ? null : comboVersion.getEditor().getText();
        String versionId;
        if (typed != null && !typed.isBlank()) {
            versionId = typed.trim();
        } else if (ver != null) {
            versionId = ver.id();
        } else {
            versionId = profileToEdit != null ? profileToEdit.versionId : null;
        }
        if (versionId == null || versionId.isBlank()) {
            throw new IllegalArgumentException("Selecciona una versión de Minecraft o escribe su ID.");
        }
        if (!VersionService.isSafeVersionId(versionId)) {
            throw new IllegalArgumentException("El ID de versión contiene caracteres no válidos: " + versionId);
        }

        // Custom Java location: only persisted while the checkbox is enabled;
        // when disabled the field is null so the launcher auto-detects/downloads.
        Profile.JavaSettings javaSettings = new Profile.JavaSettings();
        if (chkCustomJava.isSelected()) {
            String javaPath = txtJavaPath.getText() == null ? "" : txtJavaPath.getText().trim();
            if (javaPath.isEmpty()) {
                throw new IllegalArgumentException("Indica la ubicación de Java o desactiva la casilla "
                        + "\"Ubicación de Java\".");
            }
            if (!Files.exists(Path.of(javaPath))) {
                throw new IllegalArgumentException("La ruta de Java no existe: " + javaPath);
            }
            javaSettings.path = javaPath;
        }

        // Custom JVM arguments: only persisted while the checkbox is enabled;
        // when disabled the list stays empty and the launcher applies its defaults.
        List<String> jvmArgs = new java.util.ArrayList<>();
        if (chkCustomArgs.isSelected()) {
            String text = txtJvmArgs.getText() == null ? "" : txtJvmArgs.getText().trim();
            if (!text.isEmpty()) {
                for (String token : text.split("\\s+")) {
                    if (!token.isBlank()) {
                        jvmArgs.add(token);
                    }
                }
            }
        }

        int minRam;
        int maxRam;
        try {
            minRam = Integer.parseInt(txtRamMin.getText().trim());
            maxRam = Integer.parseInt(txtRamMax.getText().trim());
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("Memoria RAM no válida: usa un número entero de MiB "
                    + "(4096 = 4 GB).");
        }
        if (minRam < 0 || maxRam <= 0) {
            throw new IllegalArgumentException("La memoria mínima no puede ser negativa y la máxima "
                    + "debe ser mayor que 0.");
        }
        if (maxRam < minRam) {
            throw new IllegalArgumentException("La memoria máxima (" + maxRam
                    + " MiB) no puede ser menor que la mínima (" + minRam + " MiB).");
        }

        Profile inst = new Profile();
        if (profileToEdit != null) {
            inst.id = profileToEdit.id;
            inst.createdAt = profileToEdit.createdAt;
        } else {
            inst.id = java.util.UUID.randomUUID().toString();
            inst.createdAt = java.time.Instant.now().toString();
        }
        inst.name = name;
        inst.versionId = versionId;
        inst.loader = new Profile.Loader(inferLoaderType(versionId), "");
        // The account/session state is not edited here: it is carried over from
        // the stored profile (copyProfile) only when saving an existing one.
        inst.account = profileToEdit != null ? profileToEdit.account : "Jugador";
        inst.memory = new Profile.MemorySettings(minRam, maxRam);
        inst.resolution = new Profile.Resolution(width, height);
        inst.java = javaSettings;
        inst.jvmArgs = jvmArgs;
        inst.normalize();
        return inst;
    }

    /** Opens a file picker to select the Java executable and writes it into {@code target}. */
    private void chooseJavaLocation(Dialog<?> dialog, TextField target) {
        FileChooser chooser = new FileChooser();
        chooser.setTitle("Seleccionar ejecutable de Java");
        chooser.getExtensionFilters().addAll(
                new FileChooser.ExtensionFilter("Ejecutable de Java (java)", "java"),
                new FileChooser.ExtensionFilter("Ejecutable de Java (java.exe)", "java.exe"),
                new FileChooser.ExtensionFilter("Todos los archivos", "*"));

        File current = new File(target.getText() == null ? "" : target.getText().trim());
        File initial = current.isDirectory() ? current : current.getParentFile();
        // A stored Java home opens directly in its "bin" folder.
        if (initial != null) {
            File bin = new File(initial, "bin");
            if (bin.isDirectory()) {
                initial = bin;
            }
        }
        if (initial != null && initial.isDirectory()) {
            chooser.setInitialDirectory(initial);
        }
        // Preselect the current executable so the dialog opens on it.
        if (current.isFile()) {
            chooser.setInitialFileName(current.getName());
        }

        java.io.File selected = chooser.showOpenDialog(
                dialog.getDialogPane().getScene() == null ? null
                        : dialog.getDialogPane().getScene().getWindow());
        if (selected != null) {
            target.setText(selected.getAbsolutePath());
        }
    }

    private static boolean isWindows() {
        return System.getProperty("os.name", "").toLowerCase(java.util.Locale.ROOT).contains("win");
    }

    /** Infiere el tipo de loader a partir del ID de versión (solo informativo). */
    private static String inferLoaderType(String versionId) {
        String lower = versionId == null ? "" : versionId.toLowerCase(java.util.Locale.ROOT);
        if (lower.contains("neoforge")) {
            return "neoforge";
        }
        if (lower.contains("forge")) {
            return "forge";
        }
        if (lower.contains("fabric")) {
            return "fabric";
        }
        if (lower.contains("quilt")) {
            return "quilt";
        }
        return "vanilla";
    }

    /**
     * Opens a URL in the user's default browser through the desktop's own
     * helper. {@code java.awt.Desktop.browse()} is avoided for the same reason
     * as in {@link #openGameFolder(String)}: it pulls the AWT/GTK bridge into
     * the JavaFX thread and can freeze the launcher.
     */
    private void openWeb(String url) {
        if (url == null || url.isBlank()) {
            logConsole("[ERROR] URL vacía.");
            return;
        }
        List<List<String>> commands = new java.util.ArrayList<>();
        String os = System.getProperty("os.name", "").toLowerCase(java.util.Locale.ROOT);
        if (os.contains("win")) {
            commands.add(List.of("rundll32", "url.dll,FileProtocolHandler", url));
        } else if (os.contains("mac")) {
            commands.add(List.of("open", url));
        } else {
            commands.add(List.of("xdg-open", url));
            commands.add(List.of("gio", "open", url));
        }

        for (List<String> command : commands) {
            try {
                new ProcessBuilder(command)
                        .redirectOutput(ProcessBuilder.Redirect.DISCARD)
                        .redirectError(ProcessBuilder.Redirect.DISCARD)
                        .start();
                return;
            } catch (java.io.IOException ignored) {
                // Try the next helper.
            }
        }
        logConsole("[ERROR] No se pudo abrir el navegador. Abre manualmente: " + url);
    }

    /**
     * Opens the shared game directory ({@code .minecraft}) with the operating
     * system's default file manager. {@code java.awt.Desktop.open()} is not
     * used here: it relies on the AWT/GTK bridge and can block the JavaFX
     * thread, which is why the button used to freeze the launcher.
     */
    private void openGameFolder(String path) {
        if (path == null || path.isBlank()) {
            logConsole("[ERROR] La carpeta de juego está vacía.");
            return;
        }
        Path dir;
        try {
            dir = Path.of(path).toAbsolutePath().normalize();
        } catch (RuntimeException e) {
            logConsole("[ERROR] Ruta de juego no válida: " + path);
            return;
        }
        if (!Files.isDirectory(dir)) {
            logConsole("[ERROR] La carpeta no existe: " + dir);
            return;
        }

        // Prefer the desktop's own opener so the user's file manager (Nautilus,
        // Dolphin, Thunar, Explorer, Finder...) handles the window.
        List<List<String>> commands = new java.util.ArrayList<>();
        String os = System.getProperty("os.name", "").toLowerCase(java.util.Locale.ROOT);
        if (os.contains("win")) {
            commands.add(List.of("explorer.exe", dir.toString()));
        } else if (os.contains("mac")) {
            commands.add(List.of("open", dir.toString()));
        } else {
            commands.add(List.of("xdg-open", dir.toString()));
            commands.add(List.of("gio", "open", dir.toString()));
        }

        for (List<String> command : commands) {
            try {
                new ProcessBuilder(command)
                        .redirectOutput(ProcessBuilder.Redirect.DISCARD)
                        .redirectError(ProcessBuilder.Redirect.DISCARD)
                        .start();
                logConsole("[OK] Abriendo carpeta de juego con " + command.get(0) + ": " + dir);
                return;
            } catch (java.io.IOException ignored) {
                // Try the next helper (for example gio when xdg-open is missing).
            }
        }
        logConsole("[ERROR] No se pudo abrir el gestor de archivos. Abre manualmente: " + dir);
    }

    // ============================================================
    // Menú contextual (clic derecho en tabla)
    // ============================================================
    private void showContextMenu(Profile profile, double screenX, double screenY) {
        // Rebuild the menu for the clicked row and keep a single instance, so
        // repeated right-clicks never stack multiple popups.
        hideProfileContextMenu();
        ContextMenu menu = new ContextMenu();
        MenuItem editItem = new MenuItem("Editar perfil");
        MenuItem deleteItem = new MenuItem("Eliminar perfil");
        editItem.setOnAction(e -> {
            hideProfileContextMenu();
            showProfileEditorDialog(profile);
        });
        deleteItem.setOnAction(e -> {
            hideProfileContextMenu();
            confirmDelete(profile);
        });
        menu.getItems().addAll(editItem, deleteItem);
        // Right-clicking over the menu itself also dismisses it (otherwise the
        // popup swallows the click and the menu stays open).
        menu.addEventFilter(MouseEvent.MOUSE_PRESSED, e -> {
            if (e.getButton() == MouseButton.SECONDARY) {
                hideProfileContextMenu();
                e.consume();
            }
        });
        // Menus are anchored to the table; autoHide is left on as a fallback.
        menu.show(tableProfiles, screenX, screenY);
        profileContextMenu = menu;
    }

    /** Hides the profile context menu if it is currently shown. */
    private void hideProfileContextMenu() {
        if (profileContextMenu != null) {
            profileContextMenu.hide();
            profileContextMenu = null;
        }
    }

    private void confirmDelete(Profile profile) {
        Alert alert = createThemedConfirm(
                "Confirmar eliminación",
                "Eliminar perfil: " + profile.name,
                "¿Desea confirmar la eliminación del perfil? (Se moverá a backup)");

        alert.showAndWait().filter(btn -> btn == ButtonType.OK).ifPresent(btn -> {
            runAsync(() -> {
                profileService.delete(profile);
                return true;
            }, ok -> {
                // Si borrábamos el perfil actual, limpiar sesión
                if (sessionProfile != null && sessionProfile.id.equals(profile.id)) {
                    currentSession = null;
                    sessionProfile = null;
                }
                loadProfilesAsync();
                logConsole("[OK] Perfil eliminado (backup): " + profile.name);
            }, e -> logConsole("[ERROR] Eliminando perfil: " + e.getMessage()));
        });
    }

    // ============================================================
    // Utilidades
    // ============================================================
    private Profile copyProfile(Profile src) {
        Profile dst = new Profile();
        dst.id = src.id;
        dst.name = src.name;
        dst.versionId = src.versionId;
        dst.loader = new Profile.Loader(src.loader.type, src.loader.version);
        dst.java = new Profile.JavaSettings();
        if (src.java != null) {
            dst.java.path = src.java.path;
            dst.java.major = src.java.major;
        }
        dst.memory = src.memory == null ? new Profile.MemorySettings()
                : new Profile.MemorySettings(src.memory.minMiB, src.memory.maxMiB);
        dst.jvmArgs = new java.util.ArrayList<>(src.jvmArgs);
        dst.gameArgs = new java.util.ArrayList<>(src.gameArgs);
        dst.resolution = src.resolution;
        dst.account = src.account;
        dst.sessionActive = src.sessionActive;
        if (src.accountRef != null) {
            dst.accountRef = new Profile.AccountRef(
                    src.accountRef.provider, src.accountRef.uuid, src.accountRef.name);
        }
        dst.createdAt = src.createdAt;
        dst.lastPlayed = src.lastPlayed;
        dst.formatVersion = src.formatVersion;
        return dst;
    }

    private <T> void runAsync(java.util.concurrent.Callable<T> task, Consumer<T> onSuccess, Consumer<Throwable> onError) {
        CompletableFuture.supplyAsync(() -> {
            try { return task.call(); } catch (Exception e) { throw new RuntimeException(e); }
        }).thenAcceptAsync(onSuccess, Platform::runLater)
          .exceptionallyAsync(e -> { onError.accept(e.getCause() != null ? e.getCause() : e); return null; }, Platform::runLater);
    }

    // ============================================================
    // ProgressListener para consola
    // ============================================================
    private static class ConsoleProgressListener implements ProgressListener {
        private final Consumer<String> logger;
        ConsoleProgressListener(Consumer<String> logger) { this.logger = logger; }
        @Override public void onProgress(ProgressEvent event) {
            String phase = event.phase().isEmpty() ? "" : "[" + event.phase().toUpperCase() + "] ";
            int pct = event.percent();
            String msg = pct >= 0
                    ? String.format("%s%s: %d%% (%d/%d)", phase, event.message(), pct, event.completed(), event.total())
                    : phase + event.message();
            logger.accept(msg);
        }
    }
}