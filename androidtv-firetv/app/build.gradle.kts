import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
}

// appId / version come from app.config.json via tools/gen-config.py (brand.properties).
val brand = Properties().apply { file("brand.properties").inputStream().use { load(it) } }

android {
    namespace = "live.streamology.ott.tv"
    compileSdk = 35

    defaultConfig {
        applicationId = brand.getProperty("appId")
        // API 23: Fire OS 6+ and Android TV 6+. Fire OS 5 (API 22) is not supported (EncryptedSharedPreferences).
        minSdk = 23
        targetSdk = 34
        versionCode = brand.getProperty("versionCode").toInt()
        versionName = brand.getProperty("versionName")
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            // Signing is never configured here; the customer signs with their own keystore.
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    buildFeatures { compose = true }
}

dependencies {
    implementation(project(":sdk"))
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.foundation)
    implementation(libs.compose.ui)
    implementation(libs.compose.material3)
    implementation(libs.tv.material)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.security.crypto)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.media3.exoplayer)
    implementation(libs.media3.exoplayer.hls)
    implementation(libs.media3.ui)
    implementation(libs.coil.compose)
}
