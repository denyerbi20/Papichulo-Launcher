// SPDX-License-Identifier: GPL-3.0-or-later

package dev.chulo.core.version;

/**
 * Resultado de resolver una versión con posible herencia ({@code inheritsFrom}).
 *
 * @param versionId     ID solicitado (la versión que se va a lanzar).
 * @param details       Detalles efectivos: padre y hijo ya fusionados.
 * @param baseVersionId ID de la versión vanilla raíz que aporta el cliente.
 * @param hasInheritance {@code true} si la cadena tiene más de una versión.
 */
public record ResolvedVersion(String versionId, VersionDetails details,
                              String baseVersionId, boolean hasInheritance) {
}
