# Decisiones pendientes

> Actualizado el 2026-12-13. Las decisiones bloqueantes están resueltas; esta lista recoge lo que
> queda abierto o pendiente de validación.

## Resueltas

### D-01 — Licencia: GPL-3.0-or-later

- `LICENSE` contiene el texto canónico de la GPL-3.0.
- Cabeceras SPDX en los archivos propios: `GPL-3.0-or-later`.

### D-02 — Marca: Papichulo-Launcher

- Nombre del repositorio: **Papichulo-Launcher**.
- Binarios: `chulo-launcher` (UI) y `chulo` (CLI).
- Aviso de no afiliación con Mojang Studios ni Microsoft.
- Sin logo, iconos, textos ni recursos gráficos de terceros.

### D-03 — Autenticación: offline + Ely.by

- `AuthProvider` en `core`; proveedores `offline` y `elyby` registrados.
- `OfflineAuthProvider` no contacta con la red.
- `ElyAuthProvider` implementa Yggdrasil y `authlib-injector`.
- Premium Microsoft queda pendiente de un `client_id` de Azure propio.

### D-04 — Stack: Java 25 + Gradle KTS + JavaFX

- Módulos `core`, `ui` y `cli`; pruebas con JUnit 5.
- Detalles en [DECISIONES.md](DECISIONES.md).

## Pendientes

### P-01 — Premium Microsoft

- Implementar Device Code Flow, cadena Xbox Live/XSTS/Minecraft y perfil.
- Requiere registrar una aplicación pública en Azure y decidir dónde vive el `client_id`.
- Verificar posesión de Minecraft antes de guardar la cuenta.

### P-02 — Ely.by con 2FA

- El login directo con usuario y contraseña falla en cuentas con 2FA: Yggdrasil no admite un
  segundo factor y el servidor responde con el error genérico «Invalid credentials».
- Falta el flujo OAuth web de Ely.by. El encargo completo (flujo, archivos, restricciones,
  pruebas y criterios de aceptación) está en [DELEGACION.md](DELEGACION.md), tarea **T-01**.

### P-03 — Pruebas de extremo a extremo

- **Forge 1.12.2: cubierto.** Cuatro ciclos completos **desde un `.minecraft` borrado**: el
  launcher descargó cliente, librerías y assets, creó la versión local y el perfil `forge`
  (`1.12.2-forge-14.23.5.2859`) arrancó hasta el menú del juego. Valida `inheritsFrom`, la fusión
  de librerías, los nativos, los argumentos y la instalación desde cero.
- **Fabric/NeoForge/Quilt:** pendiente; delegado a los colaboradores.
- **Cuenta Ely.by: cubierto.** El login funciona y el juego entra con la sesión del usuario y su
  skin, lo que confirma de paso `authlib-injector`. Queda el caso de las cuentas con 2FA, que
  necesitan el OAuth web de Ely.by.

### P-04 — Editor de perfil

- Exponer memoria y argumentos de juego que aún no son editables.
- Permitir ajustar el `.minecraft` global desde la interfaz; hoy se lee de `settings.json`.

### P-05 — Formatos de importación

- Confirmar campos nulos, codificación en Windows y variantes de `launcher_profiles.json`.
- Decidir si se copia el `gameDir` externo o solo se referencia.

## Riesgos aceptados

- Los análisis del launcher original eran estáticos; no hubo observación dinámica de tráfico.
- La disponibilidad de los servicios de Mojang y de los proveedores de cuentas puede cambiar.
- Los loaders y los mods se instalan manualmente; el launcher no garantiza su compatibilidad.
