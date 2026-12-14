// SPDX-License-Identifier: GPL-3.0-or-later

plugins {
    // Permite a Gradle descargar toolchains JDK automáticamente (p. ej. si el
    // sistema solo trae un JRE). Se guardan en la caché de Gradle, no en el sistema.
    id("org.gradle.toolchains.foojay-resolver-convention") version "1.0.0"
}

rootProject.name = "papichulo-launcher"

include("core", "ui", "cli")