# Política de seguridad

## Versiones soportadas

Solo se da soporte de seguridad a la rama `main` y a la última versión publicada.

## Reportar una vulnerabilidad

**No abras un issue público para vulnerabilidades de seguridad.**

Usa la función **Report a vulnerability** de GitHub (Security Advisories) del repositorio. Si no
está disponible, contacta con los mantenedores por un canal privado.

Incluye, cuando sea posible:

- Descripción del problema y su impacto.
- Pasos para reproducirlo.
- Versión o commit afectado.
- Entorno (sistema operativo, versión de Java, etc.).
- Prueba de concepto o evidencia, sin datos sensibles.

## Alcance

Se consideran vulnerabilidades, entre otras:

- Ejecución de código o comandos no previstos.
- Fugas de tokens, credenciales o rutas privadas.
- Validación insuficiente de rutas, versiones o manifiestos descargados.
- Permisos incorrectos sobre archivos de cuentas o ajustes.

## Buenas prácticas del proyecto

- Las cuentas se guardan en `accounts.json` con permisos `0600` y nunca incluyen contraseñas.
- Los tokens no deben aparecer en logs ni en la consola.
- Las rutas de librerías y versiones se normalizan y validan antes de usarse.

## Divulgación

Se pedirá a quien reporte que no divulgue el problema hasta que exista una corrección o una
decisión consensuada sobre los plazos.
