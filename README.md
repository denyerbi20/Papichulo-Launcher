# Papichulo-Launcher

Launcher de Minecraft de código abierto con interfaz **JavaFX**, escrito en Java 25.
Gestiona perfiles de lanzamiento, un único `.minecraft` global y cuentas offline y Ely.by.

> No afiliado a Mojang Studios ni a Microsoft. Minecraft es una marca de Mojang Studios.

## Estado

| Función | Estado |
|---|---|
| Cuentas offline (NoPremium) | Implementado |
| Cuentas Ely.by (Yggdrasil) | Implementado y probado (login y skin); 2FA pendiente |
| Cuentas Premium Microsoft | Pendiente |
| Instalación de versiones vanilla | Implementado; probado desde un `.minecraft` vacío |
| Loaders (Forge/Fabric/NeoForge/Quilt) | Instalación manual; Forge 1.12.2 probado hasta el menú |
| Mods | Gestión manual en el `.minecraft` global |
| Interfaz JavaFX | Implementada |
| Distribución en un único JAR | Implementada (`:ui:bundleLauncherJar`) |

## Requisitos

- **JDK 25**. El proyecto fija un toolchain de Java 25; si no está instalado, Gradle puede
  descargarlo automáticamente mediante Foojay.
- Linux, Windows o macOS con soporte para JavaFX.
- Conexión a Internet para el manifiesto de Mojang, los assets y las librerías.

## Compilación y ejecución

```bash
# Compilar y ejecutar los tests (las pruebas de red están excluidas)
./gradlew build

# Interfaz gráfica
./gradlew :ui:installDist
./ui/build/install/chulo-launcher/bin/chulo-launcher

# Un solo JAR ejecutable (copia a ../MiLauncher/Papichulo-Launcher.jar)
./gradlew :ui:bundleLauncherJar
java -jar ../MiLauncher/Papichulo-Launcher.jar

# Línea de comandos
./gradlew :cli:installDist
./cli/build/install/chulo/bin/chulo doctor
```

Para aislar los datos durante las pruebas:

```bash
export CHULO_HOME=/tmp/chulo-datos
./ui/build/install/chulo-launcher/bin/chulo-launcher
```

## Dónde se guardan los datos

- **`CHULO_HOME`** (por defecto `~/.chulo`): perfiles (`instances/`), cuentas
  (`accounts.json`), ajustes (`settings.json`), caché y logs.
- **`.minecraft` global** (`Settings.gameDirectory`, por defecto `~/.minecraft`):
  `versions/`, `libraries/`, `assets/` y `mods/`.

Los perfiles son configuraciones de lanzamiento; el juego y sus dependencias viven en el
`.minecraft` global.

## Estructura del repositorio

```
core/     lógica del launcher (sin interfaz)
ui/       interfaz JavaFX
cli/      línea de comandos
docs/     documentación
gradle/   wrapper y catálogo de versiones
```

## Documentación

- [Uso de la CLI](docs/USO-CLI.md)
- [Uso de la interfaz](docs/USO-UI.md)
- [Decisiones de arquitectura](docs/DECISIONES.md)
- [Decisiones pendientes](docs/DECISIONES-PENDIENTES.md)
- [Tareas delegadas](docs/DELEGACION.md)

## Contribuir

Lee [CONTRIBUTING.md](CONTRIBUTING.md) y el [Código de conducta](CODE_OF_CONDUCT.md).
Para vulnerabilidades, consulta [SECURITY.md](SECURITY.md).

## Licencia

GPL-3.0-or-later. Consulta [LICENSE](LICENSE).
