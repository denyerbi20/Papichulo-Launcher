// SPDX-License-Identifier: GPL-3.0-or-later

package dev.chulo.ui;

import dev.chulo.core.Chulo;
import dev.chulo.core.ChuloException;
import javafx.application.Application;
import javafx.fxml.FXMLLoader;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.stage.Stage;

import java.io.IOException;
import java.nio.file.Path;

/**
 * Punto de entrada de la UI JavaFX (Chulo).
 */
public final class LauncherApp extends Application {

    private Chulo chulo;

    @Override
    public void init() {
        try {
            // Usar directorio de datos por defecto (~/.chulo)
            this.chulo = Chulo.open();
        } catch (ChuloException e) {
            System.err.println("Error inicializando Chulo core: " + e.getMessage());
            e.printStackTrace();
            System.exit(1);
        }
    }

    @Override
    public void start(Stage primaryStage) throws IOException {
        FXMLLoader loader = new FXMLLoader(getClass().getResource("/dev/chulo/ui/launcher.fxml"));
        Parent root = loader.load();

        LauncherController controller = loader.getController();
        controller.setChulo(chulo);
        controller.initializeAsync();

        Scene scene = new Scene(root, 920, 520);
        scene.getStylesheets().add(getClass().getResource("/dev/chulo/ui/legacy-launcher.css").toExternalForm());

        primaryStage.setTitle("Papichulo Launcher");
        primaryStage.setScene(scene);
        WindowIcons.applyTo(primaryStage);
        primaryStage.setMinWidth(720);
        primaryStage.setMinHeight(420);
        primaryStage.show();
    }

    @Override
    public void stop() {
        if (chulo != null) {
            chulo.close();
        }
    }

    public static void main(String[] args) {
        launch(args);
    }
}