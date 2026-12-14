// SPDX-License-Identifier: GPL-3.0-or-later

package dev.chulo.ui;

/**
 * Lanzador de la aplicación.
 *
 * <p>No extiende {@link javafx.application.Application}: una clase main que
 * hereda de Application y se ejecuta con JavaFX en el classpath (distribución
 * no modular) provoca un error del lanzador de Java. Esta clase delega en
 * {@link LauncherApp}.</p>
 */
public final class Main {
    private Main() {
    }

    public static void main(String[] args) {
        LauncherApp.main(args);
    }
}