// SPDX-License-Identifier: GPL-3.0-or-later

package dev.chulo.cli;

/** Error de uso de la CLI. */
final class CliException extends RuntimeException {
    CliException(String message) {
        super(message);
    }
}
