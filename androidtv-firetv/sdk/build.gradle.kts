plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.kotlin.serialization)
}

dependencies {
    api(project(":generated"))
    implementation(libs.kotlinx.serialization.json)
    testImplementation(libs.junit)
    testImplementation(libs.okhttp.mockwebserver)
}

tasks.test {
    // Shared fixtures live at the repo root so every template tests against the same JSON.
    systemProperty("fixtures.dir", rootDir.resolve("../fixtures/mock-proxy").canonicalPath)
    systemProperty("config.example", rootDir.resolve("../examples/config/androidtv-firetv.app.config.json").canonicalPath)
    testLogging { events("passed", "failed", "skipped"); showStandardStreams = false }
}
