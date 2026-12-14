# Contribuir a Papichulo-Launcher

Gracias por tu interés en el proyecto. Estas pautas buscan que las contribuciones sean fáciles
de revisar y de mantener.

## Antes de empezar

- Busca si ya existe un issue o una pull request relacionada.
- Para cambios grandes (nuevas funciones, refactorizaciones amplias o cambios de arquitectura),
  abre primero un issue para acordar el enfoque.
- Para errores pequeños, una pull request directa es suficiente.
- Las tareas pendientes ya repartidas, con su alcance y criterios de aceptación, están en
  [docs/DELEGACION.md](docs/DELEGACION.md).

## Entorno de desarrollo

- **JDK 25** (el toolchain está fijado en `build.gradle.kts`).
- Gradle se ejecuta con el wrapper incluido; no hace falta instalarlo aparte.

```bash
./gradlew build          # compila y ejecuta los tests (sin red)
./gradlew :core:test     # tests del núcleo
./gradlew :ui:run        # ejecuta la interfaz JavaFX
```

Las pruebas que contactan con servicios de Mojang están etiquetadas como `network` y se ejecutan
aparte:

```bash
./gradlew :core:networkTest
```

## Estilo

- El código, los comentarios, las variables y las rutas se escriben en **inglés**.
- La documentación puede escribirse en **español**.
- Mantén las cabeceras SPDX existentes (`GPL-3.0-or-later`) en los archivos nuevos.
- Sigue las convenciones y la estructura de los módulos existentes.
- No mezcles cambios de comportamiento con cambios de formato.

## Pull requests

- Un cambio por pull request, con una descripción clara del problema y de la solución.
- Añade o actualiza tests cuando corresponda.
- Verifica que `./gradlew build` pasa antes de enviar.
- No incluyas tokens, credenciales, rutas personales ni archivos generados.

## Commits

- Mensajes claros y en imperativo.
- Evita commits con archivos de build, logs o configuraciones locales.

## Seguridad

No publiques vulnerabilidades en issues públicos. Consulta
[SECURITY.md](SECURITY.md) para el procedimiento de reporte.
