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

rootProject.name = "streamology-ott-android"

include(":generated", ":client")

// The Android app module needs an Android SDK. The JVM modules (generated client, wrapper and the
// integration tests) must stay buildable without one, so :app is only included when an SDK is found.
val sdkFromLocalProperties = file("local.properties").takeIf { it.exists() }
    ?.readLines()?.any { it.startsWith("sdk.dir=") } == true
if (System.getenv("ANDROID_HOME") != null || System.getenv("ANDROID_SDK_ROOT") != null || sdkFromLocalProperties) {
    include(":app")
} else {
    println("Android SDK not found (ANDROID_HOME / local.properties): skipping :app. JVM modules only.")
}
