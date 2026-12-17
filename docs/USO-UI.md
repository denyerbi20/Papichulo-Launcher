# Uso de la interfaz

`chulo-launcher` es la interfaz gráfica JavaFX del launcher. Permite gestionar perfiles de
lanzamiento, cuentas, versiones, mods y la ejecución del juego.

## Requisitos

- **JDK 25** (el wrapper fija la toolchain).
- Entorno gráfico (X11, Wayland con XWayland, Windows o macOS).
- Conexión a los servidores de Mojang la primera vez que se instala una versión.

## Compilación y arranque

```bash
./gradlew build
./gradlew :ui:installDist
export CHULO_MINECRAFT=/tmp/chulo-datos  # opcional, aísla los datos
./ui/build/install/chulo-launcher/bin/chulo-launcher
```

En Windows el lanzador es `ui\build\install\chulo-launcher\bin\chulo-launcher.bat`.

## Flujo principal

1. **Elegir o crear un perfil.** El panel derecho muestra el perfil activo. Si no hay ninguno,
   pulsa «Conectar»: se crea un perfil con el nombre de usuario y la última versión `release`
   del manifiesto.
2. **Elegir la cuenta.** El selector de tipo de cuenta ofrece:
   - **NoPremium**: solo nombre de usuario.
   - **Ely.by**: usuario y contraseña de Ely.by.
   - **Premium (Microsoft)**: pendiente; muestra un aviso.
3. **Conectar.** La cuenta se guarda en `accounts.json` y queda encadenada al perfil mediante
   una referencia ligera. Si «Iniciar Sesión Automática» está activo, la sesión se restaura al
   cargar un perfil, al cambiar de perfil, al guardar el editor y al reiniciar el launcher. Al
   desmarcar la casilla se cierra la sesión y deja de restaurarse. Para que esto funcione,
   el usuario debe haber iniciado sesión primero con la cuenta seleccionada (offline, Ely.by o
   Premium). Solo después de eso, al activar la casilla, se restaura la cuenta del perfil;
   si el perfil no tiene cuenta registrada, se muestra el formulario de login. El último perfil
   también se recuerda (`lastProfileId`) y se restaura tras reiniciar.
   El botón **Desconectar** no solo cierra la sesión: persiste el perfil como desconectado en
   `launcher_profiles.json` (borra `accountRef`, marca `sessionActive` como `false` y deja el
   usuario en «Jugador»). Un perfil desconectado no se restaura automáticamente ni al reiniciar;
   hay que pulsar «Conectar» de nuevo. Los perfiles creados por versiones anteriores (sin el campo
   `sessionActive`) se leen como desconectados y su entrada se reescribe al cargarlo.
4. **Jugar.** Con un perfil seleccionado, el botón de juego resuelve la versión, descarga lo
   que falte, muestra el progreso en la pestaña «Consola» y lanza el juego.

## Pestañas

- **Info**: resumen del perfil y del entorno.
- **Consola**: salida del lanzador y del juego.
- **Editor de Perfiles**: nombre, versión, memoria, resolución, ubicación de Java y argumentos
  JVM. La ruta del `.minecraft` global se muestra en modo lectura. El botón de carpeta de
  «Ubicación de Java» abre un `FileChooser` con filtros `java` / `java.exe`, permitiendo
  seleccionar directamente el ejecutable (por ejemplo `/usr/lib/jvm/java-25-openjdk-amd64/bin/java`).
- **Versiones**: manifiesto real de Mojang y versiones locales detectadas en
  `<.minecraft>/versions`. El selector de versión es editable para escribir un ID manual
  (por ejemplo, una versión de Forge o Fabric instalada a mano).
- **Mods**: añadir, activar, desactivar y borrar `.jar` en `<.minecraft>/mods` (global).
- **Mi Personaje**: información de la cuenta y del personaje.

## Panel lateral

- Selector de perfil y botón de juego.
- Estado de la cuenta (desconectado o conectado) y tipo de proveedor.
- Casilla «Iniciar Sesión Automática».

## Cuentas

- **NoPremium**: genera un UUID estable a partir del nombre y no contacta con la red.
- **Ely.by**: autenticación Yggdrasil contra `authserver.ely.by`. Las cuentas con 2FA todavía
  no pueden iniciar sesión con usuario y contraseña directos. El lanzador resuelve el último
  release de `authlib-injector` mediante su API oficial, lo descarga con verificación SHA-256 y
  añade el `-javaagent` solo para sesiones Ely.by.
- **Premium (Microsoft)**: pendiente de implementación.

## Datos y límites

- Todo vive en una única raíz de Minecraft (por defecto `~/.minecraft`), aislable con
  `CHULO_MINECRAFT`.
- Los perfiles se guardan en `launcher_profiles.json`; el juego, las librerías, los assets, los
  mods y los nativos comparten esa misma raíz.
- Los loaders y los mods se instalan manualmente; el launcher solo los lanza.
- Al arrancar, el launcher prepara la carpeta de juego: crea la raíz y un
  `launcher_profiles.json` mínimo si faltan. Por eso se puede ejecutar el instalador de
  Forge/Fabric/NeoForge/Quilt sobre una carpeta vacía o recién borrada, sin instalar antes la
  versión vanilla. El archivo nunca se sobrescribe si ya existe; la pestaña Consola avisa cuando
  se acaba de crear.
- Si existe el antiguo `~/.chulo`, al arrancar se copian sus datos a `~/.minecraft` una sola vez
  y la carpeta original se conserva como respaldo. La Consola avisa de la migración.
- La raíz de Minecraft se muestra en modo lectura; no se edita desde la interfaz.
- En el editor de perfil, cada perfil tiene campos mínimo/máximo de memoria RAM (MiB) que se
  aplican con `-Xms`/`-Xmx` al juego: por defecto 512–2048 MiB, pero pueden configurarse
  individualmente (ejemplo: 4096 MiB = 4 GB).
