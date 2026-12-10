pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
    }
}

rootProject.name = "androidtv-firetv"

// :generated and :sdk are plain JVM modules, so contract/integration tests run with only a JDK.
include(":generated", ":sdk")

// :app needs the Android SDK. It is included when an SDK is configured (ANDROID_HOME,
// ANDROID_SDK_ROOT or sdk.dir in local.properties), unless -PskipApp=true is passed.
val localProps = java.util.Properties().apply {
    val f = file("local.properties")
    if (f.exists()) f.inputStream().use { load(it) }
}
val hasAndroidSdk = listOf(
    localProps.getProperty("sdk.dir"),
    System.getenv("ANDROID_HOME"),
    System.getenv("ANDROID_SDK_ROOT"),
).any { !it.isNullOrBlank() && file(it).isDirectory }
if (hasAndroidSdk && providers.gradleProperty("skipApp").orNull != "true") {
    include(":app")
}
