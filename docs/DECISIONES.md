# Decisiones de arquitectura

> Actualizado el 2026-12-17. Este documento recoge las decisiones vigentes del proyecto. Los
> análisis históricos del launcher original se retiraron del repositorio.

## 1. Decisiones

| ID | Decisión | Consecuencia |
|---|---|---|
| D-01 | Licencia **GPL-3.0-or-later** | `LICENSE` con el texto canónico; SPDX `GPL-3.0-or-later` en los archivos propios |
| D-02 | Nombre **Papichulo-Launcher**, binarios `chulo-launcher` y `chulo` | Sin logo ni recursos de terceros; aviso de no afiliación |
| D-03 | **Offline + Ely.by**; Premium Microsoft pendiente | `AuthProvider` en `core`; cuentas en `accounts.json` |
| D-04 | **Java 25 + Gradle (Kotlin DSL) + JavaFX**, módulos `core`/`ui`/`cli` | Reescritura limpia, sin reutilizar bytecode ajeno |
| D-05 | **Carpeta de juego preparada al arrancar**: `.minecraft` + `launcher_profiles.json` mínimo | El usuario puede instalar un loader en una carpeta vacía; nunca se sobrescribe el archivo existente |
| D-06 | **Raíz única `.minecraft`** con perfiles en `launcher_profiles.json` | Sin carpetas aisladas por perfil; se preservan campos desconocidos y se migra `.chulo` copiando sin borrar el original |

Nota sobre la licencia: se usa el identificador SPDX `GPL-3.0-or-later`, que permite adoptar
versiones futuras de la GPL. El texto de `LICENSE` es el de la GPL-3.0 canónica.

## 2. Módulos

```
papichulo-launcher/
├── core/    # lógica pura, sin JavaFX; testeable con JUnit 5
├── ui/      # interfaz JavaFX; depende de core
└── cli/     # línea de comandos; depende de core
```

- Gradle multiproyecto con Kotlin DSL, *version catalog* (`gradle/libs.versions.toml`) y
  *toolchain* Java 25.
- `core` no depende de `ui` ni de `cli`. `ui` y `cli` no comparten estado global.
- Dependencias mínimas: JavaFX (UI), Gson (JSON), SLF4J + backend simple (log) y JUnit 5
  (pruebas).

## 3. Paquetes de `core`

```
dev.chulo.core
├── auth        AuthProvider, OfflineAuthProvider, ElyAuthProvider, Session, Account
├── version     manifiesto v2, resolución de librerías, reglas por SO/arquitectura
├── assets      índice, objects por SHA-1, virtual para versiones antiguas
├── java        detección y provisión de runtimes
├── launch      construcción de JVM args, game args y classpath; ProcessBuilder
├── profile     modelo de perfil, almacén en launcher_profiles.json
├── imports     importación de perfiles de otros launchers
├── migrate     migración única desde el antiguo ~/.chulo
├── config      settings.json, rutas de datos
└── util        hashes, descargas, reintentos, errores
```

## 4. Autenticación

```java
public interface AuthProvider {
    String id();                       // "offline", "elyby", "microsoft"
    boolean isAvailable();
    Session login(LoginRequest request) throws AuthException;
    Account loginFull(LoginRequest request) throws AuthException;
    Account refreshFull(Account account) throws AuthException;
    void logout(Session session);
}
```

- `OfflineAuthProvider` genera un UUID estable a partir del nombre y no contacta con la red.
- `ElyAuthProvider` implementa Yggdrasil contra `authserver.ely.by` y usa `authlib-injector` al
  lanzar.
- `Account` nunca guarda contraseñas; solo tokens y metadatos. `accounts.json` se escribe con
  permisos `0600`.
- Microsoft se añadirá como proveedor cuando exista un `client_id` de Azure propio.

## 5. Red, descargas y verificación

- `java.net.http.HttpClient` con timeouts, reintentos con retroceso y `User-Agent` identificable.
- Verificación SHA-1 del manifiesto de Mojang y SHA-256/512 para artefactos propios.
- Descargas concurrentes con *virtual threads* y límite configurable; cancelación limpia.
- Nunca se ejecuta un JAR descargado como actualización: las actualizaciones del launcher irán
  por release firmada o checksum.

## 6. Almacenamiento

```
~/.minecraft/
├── launcher_profiles.json
├── settings.json
├── accounts.json
├── versions/
├── libraries/
├── assets/
├── mods/
├── natives/<versión>/
├── cache/{java,manifests}/
├── backup/
└── logs/
```

Todo (perfiles, ajustes, cuentas, caché, backups, logs y datos de juego) vive bajo una única
raíz de Minecraft, por defecto `~/.minecraft`, aislable con `CHULO_MINECRAFT` (`CHULO_HOME` se
acepta como alias depreciado) o `--data-dir`.

- Los perfiles se guardan en `launcher_profiles.json` (formato legacy + bloque `chulo`),
  conservando `settings`, `version`, `selectedProfile`, perfiles y campos desconocidos.
- Mapeo legacy: `lastVersionId` es el ID exacto de versión lanzable, `javaArgs` contiene
  `-Xms`/`-Xmx` y los argumentos JVM, `javaDir` la ruta de Java y `resolution` el tamaño de
  ventana; `chulo` agrupa `formatVersion`, `loader`, `account`, `accountRef`, `sessionActive` y
  `gameArgs`. Nunca se guardan tokens en `launcher_profiles.json`.
- Los IDs de perfil son claves del JSON: se admiten claves legacy con espacios o acentos y se
  rechazan separadores de ruta y caracteres de control.
- Los nativos se extraen en `natives/<versión>/`, los logs de lanzamiento en
  `logs/chulo-launch-*.log` y los mods en `mods/`. Los perfiles son configuraciones de
  lanzamiento; no tienen datos de juego aislados.
- Borrar un perfil mueve una copia de `launcher_profiles.json` a
  `backup/profiles/<timestamp>-<id>/` y nunca toca los datos de juego globales.
- Migración desde `.chulo`: una sola vez, copiando archivos y perfiles sin sobrescribir el
  destino; `.chulo` permanece intacto como respaldo y `legacy-migration.json` garantiza la
  idempotencia.
- Escritura atómica (fichero temporal + `ATOMIC_MOVE`) y copia previa en operaciones destructivas.

## 7. Concurrencia y errores

- Tareas de descarga e instalación en *virtual threads* con `ExecutorService` acotado.
- Progreso por tarea y por fase, sin bloquear el hilo de JavaFX.
- Errores de dominio (`ChuloException`, `VersionNotFoundException`, `HashMismatchException`,
  `JavaNotFoundException`) con mensaje para el usuario y causa técnica en el log.
- El proceso del juego se registra; al cerrar la UI se pregunta si terminarlo.

## 8. UI y CLI

- JavaFX con FXML y CSS; las operaciones largas se ejecutan fuera del hilo de interfaz.
- Pantallas del MVP: perfiles, versiones, mods, consola, editor de perfil y panel de cuenta.
- CLI con `install`, `launch`, `list`, `import`, `doctor`, `resolve`, `plan`, `create` y
  `versions`.
- `doctor` comprueba Java, rutas, permisos, conectividad y estado de los perfiles.

## 9. Qué no se porta

| Elemento | Motivo |
|---|---|
| Bootstrap, descompresión LZMA y carga reflectiva | Código derivado de Mojang y superficie de actualización insegura |
| Endpoints propios de terceros para credenciales | Riesgo de filtración de contraseñas |
| Cuentas de marca con contraseña | Se sustituyen por offline, Ely.by y Microsoft |
| Servicios de skins y galerías web de terceros | Dependencia externa y de marca |
| Manifiestos de loaders por HTTP privado | Sin garantía de integridad |
| Formatos antiguos como formato activo | Se sustituyen por `launcher_profiles.json`; los perfiles legacy solo se leen para importar o migrar |

## 10. Riesgos y mitigaciones

| Riesgo | Mitigación |
|---|---|
| Cambios en el manifiesto o en las URLs de Mojang | Aislar en `core.version`; pruebas con manifiestos de ejemplo |
| Licencia de dependencias | Revisar compatibilidad GPL-3.0 en cada PR; evitar librerías propietarias |
| Límites de descarga o bloqueo de IP | Reintentos, caché local y espejos oficiales |
| Rutas y permisos en Windows | Pruebas en CI con `windows-latest`; rutas con `Path` |
| Runtimes de Java | Preferir componentes oficiales de Mojang; Adoptium como alternativa |
| Mods incompatibles | No prometer soporte de modpacks en el MVP |
| Datos de usuario mal migrados | Simulación por defecto, copia previa y validación estricta |
