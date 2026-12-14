// SPDX-License-Identifier: GPL-3.0-or-later

package dev.chulo.ui;

import org.junit.jupiter.api.Test;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The launcher logo is a module resource: {@link WindowIcons} loads it by
 * classpath, so it must stay in {@code src/main/resources} to travel inside the
 * jar and the distributions.
 */
class IconResourceTest {

    @Test
    void launcherIconIsPackagedAndDecodable() throws IOException {
        try (InputStream in = getClass().getResourceAsStream("/dev/chulo/ui/icon.png")) {
            assertNotNull(in, "falta dev/chulo/ui/icon.png en los recursos");
            BufferedImage image = ImageIO.read(in);
            assertNotNull(image, "icon.png no es una imagen PNG válida");
            assertEquals(1024, image.getWidth());
            assertEquals(1024, image.getHeight());
            assertTrue(image.getColorModel().hasAlpha(), "el icono debe conservar la transparencia");
        }
    }
}
