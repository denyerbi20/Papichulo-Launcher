# Tareas delegadas

> Actualizado el 2026-12-13. La base del launcher está terminada y verificada por el autor;
> este documento reparte lo que queda para que los colaboradores puedan tomarlo sin depender de
> él. Cada tarea indica objetivo, contexto, archivos, restricciones, criterios de aceptación y
> riesgos.

## 0. Punto de partida

Lo que ya está hecho y no hay que rehacer:

| Área | Estado |
|---|---|
| Perfiles, cuentas offline, versiones locales, mods, importación | Implementado y probado |
| Instalación vanilla desde un `.minecraft` vacío | Probado (cliente, librerías, assets) |
| Lanzamiento con Forge 1.12.2 | Probado 4 veces hasta el menú del juego |
| Cuentas Ely.by sin 2FA | Probado: login, sesión y skin en el juego |
| UI JavaFX, icono, apertura de carpetas y enlaces | Implementado |
| Distribución en un único JAR | Implementado (`./gradlew :ui:bundleLauncherJar`) |

Lo que se delega: **T-01** (Ely.by con 2FA, prioridad alta), **T-02** (Premium Microsoft),
**T-03** (pruebas de Fabric/NeoForge/Quilt) y **T-04** (pestaña de skins, solo diseño).

El estado formal de cada pendiente vive en [DECISIONES-PENDIENTES.md](DECISIONES-PENDIENTES.md);
este documento añade el **cómo**.

---

## T-01 — Ely.by con 2FA mediante OAuth web

**Prioridad:** alta. Es la única cuenta que hoy rechaza a usuarios con 2FA activo.
**Coste estimado:** 4-8 h más pruebas, condicionado a un trámite externo (ver 1.2).

### 1.1 El problema, con precisión

El launcher inicia sesión con **Yggdrasil**, el protocolo clásico de Mojang, implementado en
`core/src/main/java/dev/chulo/core/auth/ElyAuthProvider.java`. La petición es:

```json
POST https://authserver.ely.by/auth/authenticate
{
  "username": "usuario",
  "password": "contraseña",
  "clientToken": "…",
  "agent": { "name": "Minecraft", "version": 1 }
}
```

El protocolo **no define ningún campo para un segundo factor**. Cuando la cuenta tiene 2FA
activo, el servidor no puede completar la autenticación y responde con el error genérico:

```
ForbiddenOperationException — "Invalid credentials. Invalid username or password."
```

`ElyAuthProvider` (líneas 99-103) lo propaga y la UI muestra `Ely.by: Invalid credentials…`, que
para el usuario es indistinguible de «contraseña incorrecta». **No es un bug de credenciales: es
una limitación del protocolo.**

### 1.2 Antes de escribir código: confirmar la vía de autorización

- [ ] Averiguar en la documentación oficial de Ely.by si existe un **proveedor OAuth público**
      para aplicaciones de terceros (endpoint de autorización, endpoint de token, scopes).
- [ ] Si existe: registrar una aplicación y decidir dónde vive el `client_id`
      (constante en `core` o recurso de configuración; nunca un secreto en el repositorio si se
      puede usar **PKCE** sin secreto).
- [ ] Si **no** existe OAuth público, detener la implementación y proponer alternativas en un
      issue (por ejemplo, pegar un token manualmente) antes de invertir horas.

> No inventar URLs ni parámetros: si algo no está confirmado en la documentación, dejarlo como
> `TODO` con el enlace consultado. Preferimos un pendiente honesto a un endpoint inventado.

### 1.3 Flujo esperado (authorization code)

1. Generar un `state` aleatorio (y un `code_verifier`/`code_challenge` si se usa PKCE).
2. Arrancar un **servidor HTTP local efímero** en `127.0.0.1`, **puerto 0** (el sistema elige),
   con `com.sun.net.httpserver.HttpServer`; una sola petición y cierre garantizado en `finally`.
3. Abrir el navegador en la URL de autorización con `client_id`, `redirect_uri`
   (`http://127.0.0.1:<puerto>/callback`), `scope`, `state` y el challenge.
4. El usuario se identifica **en la web de Ely.by**, donde sí puede introducir el código 2FA.
5. Ely.by redirige al callback con `code` y `state`. Validar `state` (si no coincide, abortar).
6. Responder al navegador con un HTML mínimo: «Ya puedes cerrar esta ventana».
7. Canjear `code` por tokens (`access_token`, `refresh_token`, caducidad).
8. Obtener el perfil (`uuid`, `name`) y construir un `Account` con `provider = "elyby"`.
9. Guardar el `refresh_token` en `Account.refreshToken` (campo ya existente y hoy sin uso).

### 1.4 Restricciones y convenciones del proyecto

- **Nunca** guardar la contraseña. `accounts.json` se escribe con permisos `0600` y solo lleva
  tokens; no añadir campos de credenciales.
- **No bloquear el hilo de JavaFX**: usar `Task`/`CompletableFuture` como el resto de la UI.
- Abrir el navegador reutilizando el patrón de `openWeb()` en `LauncherController`
  (`xdg-open`/`gio open`/`open`/`rundll32`). **No usar `java.awt.Desktop`**: inicializa el puente
  AWT/GTK y congela la interfaz (ver `AGENTS.md`).
- Errores al usuario en español; código, comentarios y variables en inglés.
- Cabecera `// SPDX-License-Identifier: GPL-3.0-or-later` en archivos nuevos.
- **Compatibilidad**: las cuentas Ely.by ya guardadas y `refreshFull()` (Yggdrasil) deben seguir
  funcionando; no romper el auto-login ni los perfiles existentes.
- `authlib-injector` no cambia: el token obtenido se sigue usando igual al lanzar.

### 1.5 Dónde tocar

| Archivo | Qué |
|---|---|
| `core/.../auth/ElyAuthProvider.java` | Punto de partida; documenta hoy la limitación |
| `core/.../auth/AuthProvider.java` | Interfaz común (`login`, `loginFull`, `refreshFull`) |
| `core/.../auth/AuthService.java` | Registro de proveedores |
| `core/.../auth/Account.java` | `refreshToken` ya existe, sin uso |
| `ui/.../LauncherController.java` | Formulario de login, mensajes en Consola y `Alert` |
| `docs/USO-UI.md`, `AGENTS.md`, `DECISIONES-PENDIENTES.md` | Documentación del cambio |

### 1.6 Pruebas exigidas

- Sin red: inyectar el transporte como ya hace `JsonPoster` (hay pruebas de `ElyAuthProvider`).
- Casos: `state` inválido, usuario cancela, timeout del callback, `code` caducado, error del
  servidor de tokens, respuesta sin perfil.
- Verificar que el servidor local **siempre** se cierra y libera el puerto, incluso con excepción.

### 1.7 Criterios de aceptación

- [ ] Una cuenta con 2FA completa el login y el juego entra con su skin.
- [ ] Cancelar en el navegador produce un error claro y no deja procesos ni puertos abiertos.
- [ ] `accounts.json` no contiene contraseñas; el token se refresca sin volver a pedir login.
- [ ] `./gradlew :core:test :ui:compileJava :cli:compileJava` en verde, con pruebas nuevas.
- [ ] Documentado en `AGENTS.md` (sección «Cuentas»), `docs/USO-UI.md` y `P-02`.

---

## T-02 — Cuenta Premium Microsoft

**Prioridad:** media. **Estado:** ya delegada; ver `P-01` en
[DECISIONES-PENDIENTES.md](DECISIONES-PENDIENTES.md).

Resumen del alcance: Device Code Flow contra Microsoft, cadena Xbox Live → XSTS → Minecraft,
verificación de posesión del juego y perfil, tokens en `accounts.json`, y refresco. Requiere
registrar una aplicación pública en Azure y decidir dónde vive el `client_id`.

Diferencias con T-01 que conviene tener presentes: aquí **no hay redirección al navegador**; se
muestra un código en pantalla y el launcher consulta en bucle hasta que el usuario autoriza.
Las restricciones de seguridad son las mismas: cero contraseñas almacenadas.

---

## T-03 — Pruebas de Fabric, NeoForge y Quilt

**Prioridad:** media. **Estado:** Forge 1.12.2 cubierto; el resto delegado (`P-03`).

Procedimiento por loader:

1. Usar una raíz temporal con `CHULO_MINECRAFT=/tmp/chulo-datos` o `--data-dir /tmp/chulo-datos`.
2. Instalar el loader **manualmente** (el launcher no automatiza instalaciones, solo lanza).
3. Crear el perfil en la UI apuntando al ID local (p. ej. `1.20.1-forge-47.2.0`).
4. Lanzar y comprobar que se llega al menú; revisar la pestaña **Consola** y el código de salida.
5. Repetir con un mod simple para validar `mods/`.
6. Anotar el resultado (versión, loader, sistema) en `P-03`.

Señal de alarma típica: `NoClassDefFoundError` o cierre con código 1 poco después de arrancar
suele indicar problemas de classpath o de nativos; el historial de Forge 1.12.2 está documentado
en `AGENTS.md` (LWJGL y `text2speech`).

---

## T-04 — Pestaña «Mi Personaje» (skins)

**Prioridad:** baja. **Estado:** no empezar todavía.

Hoy es un marcador de posición (`<Label text="Personaje / Skins (próximamente)"/>` en
`launcher.fxml`). Antes de implementar hace falta una decisión de diseño: de qué proveedor se
leen las skins (Ely.by, Mojang o ambos), si se permite subirlas, y cómo se relaciona con la
sesión activa. Depende de T-01 y T-02 para tener una sesión utilizable en todos los casos.

---

## Cómo trabajar en este repositorio

```bash
./gradlew build                    # compila y ejecuta tests (sin red)
./gradlew :core:test               # solo el núcleo
./gradlew :ui:run                  # interfaz JavaFX
./gradlew :ui:bundleLauncherJar    # JAR único en ../MiLauncher/
```

- Pruebas que tocan la red: etiqueta `network`, se ejecutan aparte con `./gradlew :core:networkTest`.
- No versionar `build/`, `.gradle/` ni `bin/` (ya están en `.gitignore`).
- Un cambio de comportamiento por pull request; no mezclar con reformateos.
- El CI (`.github/workflows/ci.yml`) compila en Ubuntu y Windows; el JAR único se genera en
  `assemble`, así que un fallo ahí rompe el build.

### Estado del repositorio

- Repositorio git activo, rama principal **`main`**. El CI compila en Ubuntu y Windows en cada
  push a `main` y en cada pull request.
- `MiLauncher/` (fuera del repositorio) contiene el JAR entregado; no forma parte del código y
  está ignorado. Se regenera con `./gradlew :ui:bundleLauncherJar`.
- Antes de abrir una pull request, `./gradlew build` debe estar en verde.

## Dudas

Antes de invertir tiempo en una tarea, abre un issue con la pregunta concreta. Las decisiones que
cambien arquitectura o seguridad (por ejemplo, cómo se guarda un `client_id`) deben acordarse
antes de implementarlas.
