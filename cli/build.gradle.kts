// SPDX-License-Identifier: GPL-3.0-or-later

plugins {
    application
}

dependencies {
    implementation(project(":core"))
    runtimeOnly(libs.slf4j.simple)

    testImplementation(platform(libs.junit.bom))
    testImplementation(libs.junit.jupiter)
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

application {
    mainClass.set("dev.chulo.cli.Main")
    applicationName = "chulo"
}
