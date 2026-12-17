# Changelog

Todos los cambios relevantes de este proyecto se documentan en este archivo.

El formato está basado en [Keep a Changelog](https://keepachangelog.com/es-ES/1.1.0/) y el
proyecto sigue [Versionado Semántico](https://semver.org/lang/es/).

## [Unreleased]

### Añadido

- **Raíz única `.minecraft`**: perfiles, ajustes, cuentas, caché, backups, logs y datos de juego
  viven en `~/.minecraft` (aislable con `CHULO_MINECRAFT` o `--data-dir`). Los perfiles se
  guardan en `launcher_profiles.json` (formato legacy + bloque `chulo`), conservando campos
  desconocidos. Los datos del antiguo `~/.chulo` se migran una sola vez copiándolos sin borrar el
  original; `legacy-migration.json` garantiza la idempotencia.
- Distribución en un **único JAR ejecutable** (`./gradlew :ui:bundleLauncherJar`): fusiona la UI,
  el núcleo, Gson, SLF4J y los jars de JavaFX (con sus librerías nativas, que JavaFX extrae del
  classpath) en `Papichulo-Launcher.jar`, copiado a `MiLauncher/`. Como `Main` no extiende
  `Application`, `java -jar` funciona sin `--module-path` ni carpeta `lib/`. El jar es específico
  de la plataforma que lo compila (las nativas de JavaFX son de Linux x86_64).
- El launcher muestra su logotipo (`icon.png`) en la barra de título y el conmutador de tareas
  de la ventana principal, del editor de perfil y de los avisos de confirmación/error. El
  archivo vive en los recursos de la UI (`ui/src/main/resources/dev/chulo/ui/icon.png`) y viaja
  dentro del jar y de los paquetes generados.
- El launcher prepara la carpeta de juego **al arrancar**: si falta, crea `.minecraft/` y un
  `launcher_profiles.json` mínimo (`profiles`, `settings`, `version: 3`). Así se puede ejecutar
  el instalador de Forge/Fabric/NeoForge/Quilt sobre una carpeta vacía o recién borrada sin
  instalar antes la versión vanilla; los instaladores abortaban con «There is no
  launcher_profiles.json». Nunca se sobrescribe un archivo existente y la Consola avisa cuando
  se crea.

### Corregido

- El selector de «Ubicación de Java» ahora abre un `FileChooser` para elegir el ejecutable
  (`bin/java` o `bin/java.exe`) en lugar de una carpeta, por lo que ya se puede seleccionar el
  binario directamente.
- La descarga de `authlib-injector` para Ely.by ya no devuelve 404: se resuelve el asset real del
  último release mediante la API oficial (con respaldo en GitHub) y se verifica su SHA-256.
- «Iniciar Sesión Automática» se persiste en `settings.json`, de modo que la sesión se restaura
  tras reiniciar el launcher y al guardar cambios de perfil mientras la casilla esté activa. El
  último perfil también se recuerda. Solo se restauran cuentas con las que el usuario ya inició
  sesión (offline, Ely.by o Premium) y que siguen guardadas en `accounts.json`; un perfil que
  nunca inició sesión muestra el formulario de login.
- El botón «Desconectar» ahora persiste el estado del perfil en su entrada de
  `launcher_profiles.json`: elimina
  `accountRef`, marca `sessionActive` como `false` y deja el usuario en «Jugador». Antes solo
  cerraba la sesión en memoria, por lo que el auto-login restauraba la cuenta al reiniciar o al
  volver a seleccionar el perfil aunque el usuario se hubiera desconectado. Los perfiles
  antiguos sin `sessionActive` se leen como desconectados hasta que se inicie sesión de nuevo.
- Al fusionar versiones con `inheritsFrom` ya no se pierden las variantes de un mismo artefacto
  por sistema operativo (por ejemplo LWJGL 2.9.4 en Linux/Windows y 2.9.2 en macOS). Antes, un
  perfil Forge 1.12.2 fallaba al arrancar con `NoClassDefFoundError:
  org/lwjgl/opengl/OpenGLException` porque el classpath quedaba sin LWJGL.
- Las librerías antiguas que declaran a la vez un artefacto y un clasificador de nativos
  (`com.mojang:text2speech`, entre otras) ya añaden el artefacto al classpath y solo extraen
  los nativos. Sin este cambio, Forge 1.12.2 cerraba el cliente al arrancar con
  `ClassNotFoundException: com.mojang.text2speech.Narrator`.
- El botón «Abrir Carpeta Juego» ahora abre el `.minecraft` global con el gestor de archivos
  predeterminado del sistema (`xdg-open` en Linux, `open` en macOS, `explorer.exe` en Windows),
  sin usar `java.awt.Desktop.open()`. Este último recurría al puente AWT/GTK y congelaba el
  lanzador sin abrir nada.
- Los enlaces externos («Registrarse» y la tienda de Minecraft) se abren con `xdg-open`/`open`/
  `rundll32` en lugar de `java.awt.Desktop.browse()`, por el mismo riesgo de bloqueo del hilo
  gráfico.
- El editor de perfil permite ajustar la memoria RAM del juego (mínima y máxima en MiB), que se
  aplica con `-Xms`/`-Xmx`; antes siempre se guardaba 2048 MiB. Por ejemplo, 4096 MiB = 4 GB.

### Pendiente

- Autenticación Premium Microsoft (Device Code Flow + Xbox Live/XSTS/Minecraft).
- Soporte de 2FA para Ely.by.
- Pruebas de extremo a extremo con loaders y descargas grandes.

## [0.1.0] - 2026-12-13

### Añadido

- Núcleo Gradle con módulos `core`, `ui` y `cli`.
- Interfaz JavaFX con perfiles, consola, versiones, mods y editor de personaje.
- Perfiles de lanzamiento persistidos en `CHULO_HOME/instances`.
- Un único `.minecraft` global para versiones, librerías, assets y mods.
- Detección de versiones locales y fusión de versiones con `inheritsFrom`.
- Instalación de versiones vanilla (cliente, librerías y assets).
- Lanzamiento del juego con argumentos JVM y de juego configurables.
- Cuentas offline y persistencia de cuentas en `accounts.json` con permisos `0600`.
- Cuentas Ely.by mediante Yggdrasil y descarga automática de `authlib-injector`.
- Importación de perfiles antiguos.
- Pruebas unitarias del núcleo y flujo de integración continua.

### Limitaciones conocidas

- Premium Microsoft aún no está implementado.
- Las cuentas Ely.by con 2FA no pueden iniciar sesión con usuario y contraseña directos.
- La instalación de loaders y mods es manual.
