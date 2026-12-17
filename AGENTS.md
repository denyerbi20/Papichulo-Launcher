# Papichulo-Launcher - AGENTS.md

## Proyecto

Launcher no-premium de Minecraft, de código abierto (GPL-3.0-or-later). El proyecto activo es
`Papichulo-Launcher/`, un proyecto Gradle con tres módulos (`core`, `ui`, `cli`). La aplicación
de escritorio es la UI **JavaFX**; `core` concentra la lógica (perfiles, cuentas, versiones,
instalación, loaders y lanzamiento) y `cli` ofrece una herramienta de línea de comandos.

El árbol `Papichulo-Launcher/` es la raíz Gradle autónoma. En `LauncherFenix/` quedan el
prototipo original C++/Qt6 (`prototipo.cpp`, `Software/`, `CMakeLists.txt`) y recursos de
referencia histórica (`screen.jpg`, `build/`). `fenix/` ya no existe.

> **Rebranding aplicado:** todo el proyecto pasó de «fenix» a «chulo». Ya no debe quedar ninguna
> referencia a `fenix`, `Fenix`, `FENIX` ni `fenix-launcher` dentro de `Papichulo-Launcher/`.

## Estructura clave

```
Papichulo-Launcher/            # Raíz Gradle activa
├─ core/                       # Lógica sin UI
│   └─ src/main/java/dev/chulo/core/
│       ├─ Chulo.java          # Punto de entrada del núcleo (rutas, ajustes, servicios)
│       ├─ ChuloException.java
│       ├─ config/             # ChuloPaths, Settings, SettingsStore
│       ├─ auth/               # AuthProvider, Offline, Ely.by, Account, Session
│       ├─ version/            # Manifiesto Mojang, VersionResolver, reglas por SO
│       ├─ assets/             # Índice de assets y objetos por SHA-1
│       ├─ java/               # Detección y descarga de runtimes
│       ├─ install/            # Instalación vanilla, librerías
│       ├─ launch/             # LaunchPlanner, GameLauncher, nativos
│       ├─ profile/            # Profile, ProfileService, ProfileStore
│       ├─ imports/            # Importación de perfiles antiguos
│       ├─ migrate/            # Migración única desde ~/.chulo
│       └─ util/               # Descargas, hashes, JSON, slugs, progreso
├─ ui/                         # UI JavaFX
│   ├─ src/main/java/dev/chulo/ui/
│   │   ├─ Main.java           # Envoltorio de lanzamiento (mainClass)
│   │   ├─ LauncherApp.java    # Application JavaFX
│   │   └─ LauncherController.java
│   └─ src/main/resources/dev/chulo/ui/
│       ├─ launcher.fxml       # Layout (6 pestañas + panel derecho)
│       ├─ legacy-launcher.css # Tema
│       └─ icon.png            # Logotipo: icono de todas las ventanas
├─ cli/                        # CLI
│   └─ src/main/java/dev/chulo/cli/
│       ├─ Main.java           # mainClass
│       ├─ Cli.java            # Subcomandos
│       └─ Args.java, ConsoleProgress.java, CliException.java
├─ docs/                       # USO-CLI, USO-UI, DECISIONES, DECISIONES-PENDIENTES, DELEGACION
├─ gradle/                     # Wrapper + version catalog
├─ README.md, CHANGELOG.md, CONTRIBUTING.md, CODE_OF_CONDUCT.md, SECURITY.md
└─ .github/                    # CI y plantillas
```

## Comandos de desarrollo

```bash
cd Papichulo-Launcher

# Tests del núcleo (las pruebas de red quedan excluidas por etiqueta)
./gradlew :core:test

# Pruebas que sí contactan con Mojang
./gradlew :core:networkTest

# Compilación rápida
./gradlew :ui:compileJava :cli:compileJava

# Distribución
./gradlew :ui:installDist
./ui/build/install/chulo-launcher/bin/chulo-launcher

# Un solo JAR ejecutable (se copia a ../MiLauncher/Papichulo-Launcher.jar)
./gradlew :ui:bundleLauncherJar
java -jar ../MiLauncher/Papichulo-Launcher.jar

./gradlew :cli:installDist
./cli/build/install/chulo/bin/chulo doctor
```

Aislar los datos durante pruebas:

```bash
export CHULO_MINECRAFT=/tmp/chulo-datos
```

## Arquitectura actual

- **Entry point UI**: `Main` → `LauncherApp` (JavaFX, escena aprox. 920×520). `Main` **no**
  extiende `Application`; es el `mainClass` para evitar el fallo de JavaFX en classpath.
- **UI**: `LauncherController` sobre `launcher.fxml` (`fx:controller="dev.chulo.ui.LauncherController"`).
  - Izquierda: `TabPane` con 6 pestañas (Info, Consola, Editor de Perfiles, Versiones, Mods,
    Mi Personaje).
  - Derecha: panel lateral fijo (~260 px) con perfil activo y botón de juego.
  - Login/conectado mediante `StackPane` (`pageLogin` / `pageConnected`).
- **Perfiles**: `ProfileService` + `ProfileStore` sobre `launcher_profiles.json` (formato legacy
  + bloque `chulo`). Los perfiles son configuraciones de lanzamiento; el juego, librerías, assets
  y mods viven en la misma raíz `.minecraft`.
- **Cuentas**: `AuthService` con proveedores `offline` y `elyby`; las cuentas se guardan en
  `<raíz>/accounts.json` (`AccountStore`, permisos `0600`) y el perfil las referencia con
  `Profile.accountRef`. Si se pulsa «Conectar» sin perfil, se crea uno con el nombre de usuario
  y la última `release` del manifiesto.
- **Versiones**: `VersionService` lee el manifiesto real de Mojang y detecta versiones locales;
  `VersionResolver` fusiona `inheritsFrom`; `InstallService` descarga el padre vanilla y usa las
  librerías del loader ya instaladas.
- **Lanzamiento**: `LaunchPlanner` construye JVM args, game args y classpath;
  `GameLauncher` ejecuta el proceso.

## Dónde se guardan los datos

Todo vive bajo una única raíz de Minecraft (por defecto `~/.minecraft`), aislable con
`CHULO_MINECRAFT` (`CHULO_HOME` es un alias depreciado) o `--data-dir`:

- `launcher_profiles.json`: perfiles (formato legacy + bloque `chulo`), conservando campos
  desconocidos y `settings`/`version`/`selectedProfile`.
- `settings.json`, `accounts.json`, `cache/{java,manifests}/`, `backup/` y `logs/`.
- `versions/`, `libraries/`, `assets/`, `mods/` y `natives/<versión>/`.

`ChuloPaths` resuelve todas las rutas desde `root()`. `Settings.gameDirectory` ya no existe: la
raíz de Minecraft es la raíz de datos. Al arrancar con la ruta por defecto, si existe `~/.chulo`,
`LegacyMigration` copia sus datos una sola vez a `~/.minecraft` sin modificar `.chulo`; el
marcador `legacy-migration.json` la hace idempotente.

## Loaders y mods

- **No se automatiza la instalación** de loaders ni de mods. El usuario instala
  Forge/Fabric/NeoForge/Quilt y los `.jar` a mano; el launcher solo **lanza** esa instalación.
- **`launcher_profiles.json`**: `InstallService.ensureLauncherProfiles()` crea un JSON mínimo
  (`profiles`, `settings`, `version: 3`) si falta, para que los instaladores detecten la carpeta.
  Se invoca **al arrancar** (desde el constructor de `Chulo`) y no solo al instalar, así que en
  un `.minecraft` vacío o recién borrado el usuario puede ejecutar directamente el instalador de
  Forge/Fabric/NeoForge/Quilt sin instalar antes la versión vanilla. Nunca sobrescribe un archivo
  existente; `Chulo.createdLauncherProfiles()` informa de si se acaba de crear para que la UI lo
  anuncie en la pestaña Consola.
- **Selección de versión**: `VersionService.localVersions()` detecta
  `<raíz>/versions/<id>/<id>.json`; la UI las muestra como tipo `local` y las une al
  manifiesto sin duplicar IDs. El `ComboBox` es editable para escribir un ID manual
  (p. ej. `1.20.1-forge-47.2.0`).
- **Herencia** (`inheritsFrom`): `VersionResolver` resuelve la cadena, detecta ciclos y fusiona
  `mainClass`, `libraries` (padre + hijo, deduplicando por coordenada completa
  `grupo:artefacto:versión` para conservar variantes por SO; si el hijo repite un artefacto
  que el padre declara una sola vez, gana el hijo),
  `arguments` (`jvm`/`game` concatenados), `minecraftArguments`, `assetIndex`, `client`,
  `javaVersion` y `logging`. Devuelve el ID raíz que aporta el cliente.
- **Descargas**: solo se completa el **padre vanilla** (cliente, librerías vanilla y assets).
  Las librerías del loader se verifican en `<raíz>/libraries` y nunca se descargan; si
  falta una, se lanza un error claro que pide reinstalar el loader.
- **Nativos**: `LibraryResolver` añade al classpath el artefacto de las librerías antiguas que
  declaran a la vez un JAR principal y un clasificador de nativos (por ejemplo
  `com.mojang:text2speech`); solo el clasificador se extrae en la carpeta de nativos.
- **Mods**: la pestaña opera sobre `<raíz>/mods` (global): añadir, activar/desactivar, borrar.

## Cuentas

- **Cimiento común**: `Session` incluye `userType` (`legacy`/`mojang`/`msa`) y `xuid`;
  `LaunchPlanner` los usa en `--userType`/`--xuid`. `Account` (record) + `AccountStore` guardan
  solo tokens (`accessToken`, `refreshToken`, `clientToken`), `expiresAt`, `userType` y `xuid`;
  **nunca** contraseñas.
- **Offline**: `OfflineAuthProvider` genera un UUID estable a partir del nombre y no contacta con
  la red.
- **Ely.by**: `ElyAuthProvider` implementa Yggdrasil contra `https://authserver.ely.by`
  (`userType = mojang`). Verificado en uso real: el login funciona y el juego entra con la sesión
  del usuario y su skin (lo que confirma también `authlib-injector`). Las cuentas con **2FA**
  no pueden iniciar sesión con usuario y contraseña directos: falta el OAuth web. `AuthlibInjector`
  consulta la API oficial (`https://authlib-injector.yushi.moe/artifact/latest.json`) para
  resolver la URL y el SHA-256 del release actual (el asset cambia de nombre por versión), con
  la API de GitHub como respaldo; descarga a `<raíz>/cache/authlib-injector.jar` y añade el
  `-javaagent` solo en sesiones Ely.by.
- **Auto-login**: el flag `Settings.autoLogin` se persiste en `settings.json` y se restaura al
  arrancar. La casilla solo restaura cuentas con las que el usuario ya inició sesión antes y que
  siguen guardadas en `accounts.json`; además, el proveedor de `Profile.accountRef` debe coincidir
  con el tipo de cuenta seleccionado (offline, Ely.by o Microsoft) y el perfil debe tener
  `Profile.sessionActive = true`. Si no hay autenticación previa, marcar la casilla solo persiste
  el flag y no crea ninguna sesión. Al desmarcarla se cierra la sesión y no se restaura.
  `Settings.lastProfileId` recuerda el último perfil y `syncAccountTypeWithProfile()` alinea el
  selector con el proveedor del perfil al cargarlo.
- **Desconectar**: además de cerrar la sesión en memoria, `handleDisconnect()` persiste el perfil
  como desconectado: `sessionActive = false`, `accountRef = null` y `account = "Jugador"`. Así el
  auto-login no puede restaurar la cuenta al reiniciar ni al volver a seleccionar el perfil. Las
  entradas sin `sessionActive` se leen como desconectadas y `ProfileStore` las reescribe como
  perfil desconectado si aún guardaban un `accountRef`.
- **UI**: el selector ofrece `NoPremium`, `Ely.by` y `Premium (Microsoft)`; Premium solo avisa de
  que llegará más adelante. «Registrarse» abre la web del proveedor.

## Editor de perfil

- Sección **Java** con dos casillas: **Ubicación de Java** y **Argumentos Java**.
  - Ubicación: `TextField` + botón de carpeta. El botón abre un `FileChooser` para elegir el
    **ejecutable** (`bin/java` o `bin/java.exe`), no la carpeta; el filtro principal es
    «Ejecutable de Java». Desactivada → `Profile.java.path = null` (JavaService detecta/descarga).
    Activada → se persiste la ruta del ejecutable y se valida que exista.
  - Argumentos: `TextArea`; desactivada → `jvmArgs` vacío y `LaunchPlanner` aplica
    `Profile.DEFAULT_JVM_ARGS`; activada → se separa por espacios y se guarda en `jvmArgs`.
- Memoria RAM del juego: campos `Mínima:` y `Máxima:` en MiB, siempre editables e independientes
  de la casilla de argumentos. Se guardan en `Profile.memory` y `LaunchPlanner` los aplica como
  `-Xms`/`-Xmx` (por ejemplo, `4096` = 4 GB). Los valores por defecto son 512/2048 MiB.
- El campo `Ubicación:` del editor muestra la ruta del `.minecraft` global (solo lectura), no
  `java.path`.
- `Launcher Reset` restablece casillas, ruta de Java, argumentos por defecto y memoria (512/2048).

## Convenciones y gotchas

- **Toolchain**: Java 25, JavaFX 25.0.5.1, Gradle 9.9, plugin OpenJFX 0.1.0, JUnit 5.11,
  Gson 2.11, SLF4J 2.0.16. Cada módulo activa su toolchain Java 25.
- **Distribución no modular**: una clase que extiende `javafx.application.Application` falla al
  lanzarse con JavaFX en el classpath; `Main` no extiende `Application` y es el `mainClass`.
- **JAR único** (`:ui:fatJar`, copiado por `:ui:bundleLauncherJar`): fusiona los jars de
  `runtimeClasspath` y descarta `META-INF/MANIFEST.MF`, las firmas y `**/module-info.class`;
  las nativas de JavaFX quedan en la raíz del jar y se extraen al arrancar. El jar resultante es
  de una sola plataforma; para otra hay que regenerarlo allí.
- **FXML**: la lógica vive en `LauncherController`; los `@FXML` se inyectan y se configuran en
  `initializeAsync()`.
- **Tema**: colores y estilos centralizados en `legacy-launcher.css`.
- **Cuentas por perfil**: `Profile.accountRef` referencia una cuenta de `accounts.json` y solo
  existe mientras `Profile.sessionActive` sea `true` (ambos se limpian al desconectar o al leer
  una entrada antigua sin el flag); `Profile.account` es el nombre visible (compatibilidad) y
  `"Jugador"` significa «sin cuenta».
- **`Dialog` de JavaFX**: `close()` reinicia el resultado a `null` (`setResultAndClose(null, true)`);
  `setResult(x); close();` pierde `x`. En el editor de perfil el valor aceptado se pasa por un
  contenedor (`Profile[]`) y el diálogo se cierra con `hide()`.
- **Validación de formularios**: los errores del editor se muestran con una `Alert` modal; no
  basta con escribir en la pestaña Consola.
- **Selección tras recargar**: no se puede seleccionar en un `ComboBox`/`TableView` un objeto que
  aún no está en su lista; `loadProfilesAsync(selectId)` selecciona el perfil después de recargar.
- **Seguridad de versiones**: `VersionService.isSafeVersionId` valida IDs; las rutas de librerías
  se normalizan y deben quedar dentro de `libraries/`.
- **Cabeceras SPDX**: los archivos propios llevan `// SPDX-License-Identifier: GPL-3.0-or-later`.
- **Icono de ventana**: `WindowIcons` carga `dev/chulo/ui/icon.png` de los recursos; cada `Stage`
  y cada `Dialog`/`Alert` debe recibirlo (`applyTo(...)`) porque JavaFX no hereda los iconos, y
  los diálogos deben llevar `initOwner(...)` para no abrirse detrás de la ventana principal.
- **Abrir carpetas y enlaces**: `openGameFolder()` y `openWeb()` lanzan
  `xdg-open`/`gio open`/`open`/`explorer.exe` con `ProcessBuilder`. No usar
  `java.awt.Desktop.open()` ni `Desktop.browse()` en la UI JavaFX: inicializan el puente
  AWT/GTK, pueden bloquear el hilo gráfico y dejar el lanzador congelado.

## Cambios recientes (2026-12-17)

- **Raíz única `.minecraft`**: perfiles, ajustes, cuentas, caché, backups, logs y datos de juego
  viven juntos en `~/.minecraft`. `Settings.gameDirectory` y `CHULO_HOME` desaparecen como
  configuración principal; se usa `CHULO_MINECRAFT` (o `--data-dir`).
- **Perfiles en `launcher_profiles.json`** (formato legacy + bloque `chulo`): `ProfileStore`
  conserva campos desconocidos y escribe de forma atómica; borrar un perfil guarda una copia en
  `backup/profiles/`. `Instance*` pasó a `Profile*` y `mcVersion` a `versionId`.
- **Lanzamiento sin aislamiento**: juego, librerías, assets y mods son globales; nativos en
  `natives/<versión>/` y logs en `logs/chulo-launch-*.log`.
- **Migración desde `.chulo`**: al arrancar con la ruta por defecto, copia datos y perfiles una
  sola vez sin tocar `.chulo`; el marcador `legacy-migration.json` evita repetirla o resucitar
  perfiles borrados.
- El selector de «Ubicación de Java» usa un `FileChooser` para elegir el ejecutable `java`/`java.exe`.
- `authlib-injector` se resuelve por la API oficial del proyecto (con respaldo en GitHub) y se
  verifica su SHA-256 antes de usarlo.
- «Iniciar Sesión Automática» persiste en `settings.json`, restaura solo cuentas ya autenticadas
  con `Profile.sessionActive = true` y cuyo proveedor coincide con el tipo de cuenta
  seleccionado, y sincroniza el selector al cargar un perfil. Sin login previo, marcar la casilla
  no inicia sesión.
- «Desconectar» persiste el perfil como desconectado en su entrada de `launcher_profiles.json`
  (`sessionActive = false`, `accountRef = null`, `account = "Jugador"`). Antes solo cerraba la
  sesión en memoria y el auto-login restauraba la cuenta al reiniciar o al volver a seleccionar
  el perfil. Los perfiles antiguos sin `sessionActive` se leen como desconectados y su entrada se
  reescribe al cargarlo.
- El editor de perfil permite configurar la memoria RAM (mínima/máxima en MiB), aplicada como
  `-Xms`/`-Xmx`; por ejemplo, 4096 MiB = 4 GB.
- «Abrir Carpeta Juego» usa el gestor de archivos predeterminado del sistema (`xdg-open`, `open`
  o `explorer.exe`) en lugar de `Desktop.open()`, que congelaba la UI JavaFX bajo LXQt/GTK.
- Al arrancar se crea `.minecraft/` y `launcher_profiles.json` si faltan, de modo que se puede
  instalar Forge/Fabric/NeoForge/Quilt en una carpeta vacía sin instalar antes la versión
  vanilla; la Consola avisa cuando el archivo se acaba de crear.
- La fusión de versiones conserva las variantes de un artefacto por sistema operativo (LWJGL) y
  `LibraryResolver` añade al classpath los JAR principales de librerías con nativos
  (`com.mojang:text2speech`), evitando los cierres de Forge 1.12.2 por `OpenGLException` y
  `Narrator`.
- `chulo plan` y `chulo launch` aceptan las banderas `--offline` y `--no-java-download`.

## Estado y pendientes

Implementado y verificado en uso real: perfiles, cuentas offline y Ely.by (login con una cuenta
real; el juego entra con la sesión y carga la skin del usuario), versiones locales, fusión de
loaders, instalación vanilla, lanzamiento configurable, importación de perfiles antiguos, gestión
de mods y UI JavaFX.

Dos flujos están probados de extremo a extremo **partiendo de un `.minecraft` vacío**:

- **Instalación**: el launcher descarga cliente, librerías y assets, y crea la versión local.
- **Lanzamiento con Forge 1.12.2** (perfil `forge`, `1.12.2-forge-14.23.5.2859`): el cliente
  arranca hasta el menú, lo que valida `inheritsFrom`, la fusión de librerías del loader, los
  nativos, los argumentos y la sesión Ely.by.

Pendiente:

1. **Premium Microsoft** (Device Code Flow + XBL/XSTS/Minecraft) con un `client_id` de Azure
   propio. Delegado a otro colaborador.
2. **Ely.by con 2FA** (OAuth web de Ely.by): el login directo con usuario y contraseña no admite
   cuentas con 2FA y falta el flujo OAuth web. El login sin 2FA está verificado en uso real.
3. **Prueba con Fabric/NeoForge/Quilt**: Forge 1.12.2 ya está cubierto; los demás loaders quedan
   delegados a los colaboradores.
4. Exponer en el editor de perfil los argumentos de juego (hoy solo se editan los JVM y la RAM).
5. La raíz de Minecraft se muestra en solo lectura en la UI; cambiarla requiere editar
   `CHULO_MINECRAFT` o `--data-dir`.

El reparto de tareas para colaboradores (alcance, archivos, restricciones y criterios de
aceptación) está en `docs/DELEGACION.md`: T-01 Ely.by con 2FA, T-02 Premium Microsoft,
T-03 pruebas de Fabric/NeoForge/Quilt y T-04 pestaña de skins.

## Repositorio

- El repositorio vive en `Papichulo-Launcher/` (raíz Gradle) y está pensado para ser público y
  abierto. Rama principal: `main`.
- El CI de GitHub Actions compila en Ubuntu y Windows en cada push a `main` y en cada pull
  request; el JAR único se construye en `assemble`, así que un fallo ahí rompe el build.
- `MiLauncher/` queda fuera del repositorio y está ignorado: el JAR entregado no se versiona,
  se regenera con `./gradlew :ui:bundleLauncherJar`.
- Antes de cada commit, `./gradlew build` debe estar en verde. No se versionan `build/`,
  `.gradle/` ni `bin/` (están en `.gitignore`).
- `.gitattributes` fija los saltos de línea: `gradlew` en LF y `gradlew.bat` en CRLF. Si eso
  cambia, el CI falla con `bad interpreter` en Linux y la consola de Windows se rompe.
