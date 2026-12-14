// SPDX-License-Identifier: GPL-3.0-or-later

package dev.chulo.cli;

/** Entrada de la CLI. */
public final class Main {
    private Main() {
    }

    public static void main(String[] args) {
        int code;
        try {
            code = new Cli().run(args);
        } catch (RuntimeException e) {
            System.err.println("error inesperado: " + e.getMessage());
            e.printStackTrace(System.err);
            code = 1;
        }
        System.exit(code);
    }
}
