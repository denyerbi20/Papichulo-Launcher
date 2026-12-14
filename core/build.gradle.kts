// SPDX-License-Identifier: GPL-3.0-or-later

dependencies {
    api(libs.gson)
    implementation(libs.slf4j.api)

    testImplementation(platform(libs.junit.bom))
    testImplementation(libs.junit.jupiter)
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

tasks.test {
    useJUnitPlatform {
        excludeTags("network")
    }
}

tasks.register<Test>("networkTest") {
    description = "Pruebas que contactan con los servicios públicos de Mojang."
    group = "verification"
    testClassesDirs = sourceSets.test.get().output.classesDirs
    classpath = sourceSets.test.get().runtimeClasspath
    useJUnitPlatform {
        includeTags("network")
    }
    shouldRunAfter(tasks.test)
}
