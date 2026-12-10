plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.kotlin.serialization)
}

kotlin { jvmToolchain(17) }

dependencies {
    api(project(":generated"))
    implementation(libs.kotlinx.coroutines.core)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.okhttp)

    testImplementation(libs.junit)
    testImplementation(libs.okhttp.mockwebserver)
    testImplementation(libs.kotlinx.coroutines.core)
}

tasks.test {
    // Integration tests serve the shared fixtures through MockWebServer; no emulator needed.
    systemProperty("fixtures.dir", rootProject.projectDir.resolve("../fixtures/mock-proxy").canonicalPath)
    systemProperty("examples.dir", rootProject.projectDir.resolve("../examples/config").canonicalPath)
    testLogging { events("passed", "failed", "skipped"); showStandardStreams = false }
}
