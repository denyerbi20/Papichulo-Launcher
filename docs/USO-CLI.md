# Uso de la CLI

`chulo` es la herramienta de línea de comandos del proyecto. Sirve para inspeccionar versiones,
instalar vanilla, crear perfiles y lanzar el juego en modo offline.

## Requisitos

- **JDK 25** para compilar y ejecutar la CLI (el wrapper fija la toolchain).
- Conexión a los servidores oficiales de Mojang para descargar manifiestos, librerías y assets.
- Un runtime de Java compatible con cada versión de Minecraft: 8 para 1.8.9/1.12.2, 21 para
  1.21.x, 25 para la última. La CLI detecta los Java locales y, si falta, puede descargar el
  runtime oficial de Mojang.

## Compilación

```bash
./gradlew build
./gradlew :cli:installDist
```

El ejecutable queda en `cli/build/install/chulo/bin/chulo` (Linux/macOS) o
`cli\build\install\chulo\bin\chulo.bat` (Windows).

## Directorio de datos

Por defecto se usa `~/.minecraft`. Se puede aislar con la variable de entorno `CHULO_MINECRAFT`
(alias depreciado: `CHULO_HOME`) o con la opción global `--data-dir RUTA`:

```bash
CHULO_MINECRAFT=/tmp/chulo-datos ./cli/build/install/chulo/bin/chulo doctor
./cli/build/install/chulo/bin/chulo --data-dir /tmp/chulo-datos list
```

Estructura del directorio de datos:

```
launcher_profiles.json perfiles (formato legacy + bloque chulo)
settings.json          ajustes (RAM por defecto, descarga de Java, ...)
accounts.json          cuentas persistentes
versions/              versiones instaladas (vanilla y loaders)
libraries/             librerías de Minecraft y de los loaders
assets/                índices y objetos por SHA-1
mods/                  mods globales
natives/<versión>/     nativos extraídos por versión
cache/java/            runtimes descargados
cache/manifests/       manifiesto version_manifest_v2
backup/                copias previas a operaciones destructivas
logs/                  registros de lanzamiento
```

Los datos de juego, los mods y los perfiles comparten la misma raíz; los perfiles son solo
configuraciones de lanzamiento y no tienen carpetas aisladas. Si al arrancar con la ruta por
defecto existe el antiguo `~/.chulo`, su contenido se copia una vez y la carpeta original se
conserva intacta como respaldo (`legacy-migration.json` marca la migración como completada).

## Comandos

```bash
chulo [--data-dir RUTA] [--verbose] <comando> [opciones]
```

| Comando | Descripción |
|---|---|
| `list` | Lista los perfiles con versión, cargador, RAM y cuenta. |
| `versions [--type release] [--limit N]` | Lista versiones del manifiesto de Mojang. |
| `create <nombre> --mc <versión>` | Crea un perfil. |
| `install <versión>` | Instala vanilla (cliente, librerías, assets y logging). |
| `resolve <versión>` | Muestra metadatos de una versión sin instalar nada. |
| `plan <perfil>` | Instala lo que falte y muestra el comando de lanzamiento. |
| `launch <perfil>` | Instala lo que falte, lanza el juego y espera su salida. |
| `import [ruta] [--apply] [--copy-mods]` | Importa perfiles antiguos; por defecto simula. |
| `doctor` | Comprueba rutas, Java, manifiesto y espacio libre. |
| `help` | Muestra la ayuda. |

### `create`

```bash
chulo create MiMundo --mc 1.21.4 --ram 4096 --min-ram 512 \
  --java /ruta/a/java --resolution 1280x720 --account Jugador
```

Opciones:

- `--mc <versión>`: versión de Minecraft (obligatoria).
- `--ram <MiB>`: memoria máxima; por defecto la de `settings.json`.
- `--min-ram <MiB>`: memoria inicial; por defecto 512.
- `--java <ruta>`: ejecutable de Java para este perfil.
- `--resolution <Ancho>x<Alto>`: resolución de la ventana.
- `--account <nombre>`: nombre de la cuenta offline.
- `--loader vanilla`: cargador declarado; los loaders reales se instalan a mano.

### `install` y `resolve`

```bash
chulo resolve 1.21.4
chulo install 1.21.4
```

`resolve` no escribe nada. `install` verifica SHA-1 de todo lo descargado y reutiliza la caché en
ejecuciones posteriores. Acepta versiones antiguas (formato de librerías con campo `natives`) y
modernas (JAR nativos clasificados en el classpath).

### `plan` y `launch`

```bash
chulo plan MiMundo
chulo launch MiMundo --account OtroJugador --no-java-download
```

- `--account <nombre>`: sustituye la cuenta guardada por una cuenta offline.
- `--no-java-download`: no descarga runtimes; falla si no hay un Java local compatible.

`plan` imprime Java, directorio del juego, directorio de nativos, tamaño del classpath y el
comando completo. `launch` ejecuta ese comando y devuelve el código de salida del juego.

### `import`

```bash
chulo import ~/.minecraft
chulo import ~/.minecraft --apply --copy-mods
```

Sin `--apply` solo muestra lo que haría. Con `--apply` crea los perfiles y una copia de seguridad
previa. `--copy-mods` copia los mods detectados.

### `doctor`

```bash
chulo doctor
```

Comprueba que el directorio de datos sea escribible, qué Java locales se detectan, si el
manifiesto de Mojang es accesible, el espacio libre y cuántos perfiles válidos hay. Devuelve
código 1 si alguna comprobación crítica falla.

## Códigos de salida

- `0`: éxito.
- `1`: error de ejecución (red, hash, Java, juego).
- `2`: uso incorrecto de la CLI (opciones o argumentos inválidos).

## Interfaz gráfica

`chulo-launcher` es la interfaz JavaFX. Necesita un entorno gráfico; en servidores o sesiones
sin pantalla usa la CLI. Consulta [USO-UI.md](USO-UI.md).

## Límites conocidos

- Premium Microsoft aún no está implementado.
- Las cuentas Ely.by con 2FA no pueden iniciar sesión con usuario y contraseña directos.
- Los loaders y los mods se instalan manualmente.
- El narrador de versiones modernas puede avisar de que falta `libflite.so` del sistema; es un
  error no fatal y el juego continúa.
