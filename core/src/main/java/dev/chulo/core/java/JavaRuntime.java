// SPDX-License-Identifier: GPL-3.0-or-later

package dev.chulo.core.java;

import java.nio.file.Path;

/** Una instalación de Java utilizable para lanzar Minecraft. */
public record JavaRuntime(Path executable, int majorVersion, String version, String vendor, boolean managed) {
    public String display() {
        return "Java " + majorVersion + " (" + version + ", " + vendor + ")" + (managed ? " [gestionado]" : "");
    }
}
