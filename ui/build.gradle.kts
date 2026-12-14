// SPDX-License-Identifier: GPL-3.0-or-later

plugins {
    application
    id("org.openjfx.javafxplugin") version "0.1.0"
}

dependencies {
    implementation(project(":core"))
    implementation(libs.gson)
    implementation(libs.slf4j.api)
    runtimeOnly(libs.slf4j.simple)

    // JavaFX modules
    implementation(libs.javafx.controls)
    implementation(libs.javafx.fxml)
    implementation(libs.javafx.graphics)

    testImplementation(platform(libs.junit.bom))
    testImplementation(libs.junit.jupiter)
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

javafx {
    version = "25.0.5.1"
    modules = listOf("javafx.controls", "javafx.fxml", "javafx.graphics")
}

application {
    mainClass.set("dev.chulo.ui.Main")
    applicationName = "chulo-launcher"
}

tasks.withType<JavaCompile>().configureEach {
    options.encoding = "UTF-8"
    options.compilerArgs.addAll(listOf("-Xlint:all", "-Xlint:-serial"))
}

tasks.named<Test>("test") {
    useJUnitPlatform()
}

// ============================================================
// Distribución en un único JAR ejecutable
// ============================================================

/**
 * Single runnable jar: the UI, the core, Gson, SLF4J and the JavaFX jars
 * (including the native libraries, which JavaFX extracts from the classpath at
 * startup) merged into one file. `Main` does not extend `Application`, so
 * `java -jar` never needs `--module-path`.
 *
 * Note: the JavaFX jars are platform specific, so this jar targets the
 * platform of the machine that builds it (Linux x86_64 here).
 */
val fatJar by tasks.registering(Jar::class) {
    group = "distribution"
    description = "Un solo JAR ejecutable con la UI, el núcleo y JavaFX"
    archiveClassifier.set("all")
    duplicatesStrategy = DuplicatesStrategy.EXCLUDE
    manifest {
        attributes(
            "Main-Class" to "dev.chulo.ui.Main",
            "Implementation-Title" to "Papichulo Launcher",
            "Implementation-Version" to project.version.toString(),
        )
    }
    from(sourceSets.main.get().output)
    dependsOn(configurations.runtimeClasspath)
    from({
        configurations.runtimeClasspath.get()
            .filter { it.name.endsWith(".jar") }
            .map { zipTree(it) }
    }) {
        // Each dependency ships its own manifest/module descriptor; keeping them
        // would either break the merger or make the jar modular on the module path.
        exclude("META-INF/MANIFEST.MF")
        exclude("META-INF/*.SF", "META-INF/*.DSA", "META-INF/*.RSA")
        exclude("**/module-info.class")
    }
}

tasks.named("assemble") {
    dependsOn(fatJar)
}

/**
 * Copies the single jar into `MiLauncher/` (sibling of this Gradle project) so
 * the folder is ready to run with `java -jar`. Override the destination with
 * `-PjarDir=/some/path`.
 */
val bundleLauncherJar by tasks.registering(Copy::class) {
    group = "distribution"
    description = "Copia el JAR único a MiLauncher/ listo para jugar"
    from(fatJar)
    into(rootProject.layout.projectDirectory.dir(
        providers.gradleProperty("jarDir").getOrElse("../MiLauncher")))
    rename { "Papichulo-Launcher.jar" }
    doLast {
        logger.lifecycle("JAR listo en {}", destinationDir.absolutePath)
    }
}