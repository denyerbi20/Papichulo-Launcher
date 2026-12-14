// SPDX-License-Identifier: GPL-3.0-or-later

package dev.chulo.ui;

import javafx.scene.control.Dialog;
import javafx.scene.image.Image;
import javafx.stage.Stage;
import javafx.stage.Window;

import java.io.InputStream;
import java.util.List;

/**
 * Launcher logo used as the window icon.
 *
 * <p>JavaFX keeps one icon list per {@link Stage}, so every window has to be
 * set explicitly: the main window, the profile editor dialog and the alerts.
 * The image lives in the module resources ({@code icon.png}) so it travels
 * inside the jar and in the generated distributions.</p>
 */
final class WindowIcons {
    /** Resource path of the launcher logo (PNG, 1024x1024, transparent). */
    private static final String ICON_RESOURCE = "/dev/chulo/ui/icon.png";

    private static List<Image> cached;

    private WindowIcons() {
    }

    /** Lazily loads the icon once; an empty list means the resource is missing. */
    private static synchronized List<Image> images() {
        if (cached == null) {
            try (InputStream in = WindowIcons.class.getResourceAsStream(ICON_RESOURCE)) {
                cached = in == null ? List.of() : List.of(new Image(in));
            } catch (Exception e) {
                // A missing or corrupt icon must never prevent the launcher from
                // starting: the window simply keeps the default decoration.
                cached = List.of();
            }
        }
        return cached;
    }

    /** Applies the logo to a window (main stage, secondary stage...). */
    static void applyTo(Window window) {
        List<Image> icons = images();
        if (window instanceof Stage stage && !icons.isEmpty()) {
            stage.getIcons().setAll(icons);
        }
    }

    /**
     * Applies the logo to a dialog. The dialog window only exists once it is
     * shown, so the icons are set from an {@code onShown} hook.
     */
    static void applyTo(Dialog<?> dialog) {
        if (images().isEmpty()) {
            return;
        }
        dialog.setOnShown(e -> {
            if (dialog.getDialogPane().getScene() != null) {
                applyTo(dialog.getDialogPane().getScene().getWindow());
            }
        });
    }
}
