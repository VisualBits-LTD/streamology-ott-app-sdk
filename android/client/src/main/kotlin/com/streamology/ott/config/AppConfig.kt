package com.streamology.ott.config

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * Typed view of `app.config.json` (schema: app.config.schema.json; it permits no secrets). The app
 * itself reads the generated [BrandConfig]; this parser exists so tooling and tests can load the
 * source file and prove the generated constants match it.
 */
@Serializable
data class AppConfig(
    val appName: String,
    val appId: String,
    val version: String,
    val proxy: Proxy,
    val branding: Branding,
    val features: FeatureFlags = FeatureFlags(),
    val support: Support? = null,
    val diagnostics: Boolean = false,
) {
    @Serializable data class Proxy(val baseUrl: String, val timeoutSeconds: Int = 15)

    @Serializable
    data class Branding(
        val primaryColor: String,
        val accentColor: String? = null,
        val backgroundColor: String? = null,
        val logo: String? = null,
        val splash: String? = null,
    )

    @Serializable
    data class FeatureFlags(
        val liveStreams: Boolean = true,
        val clips: Boolean = true,
        val mediaFiles: Boolean = true,
        val tagRails: Boolean = true,
        val search: Boolean = true,
    )

    @Serializable data class Support(val url: String? = null)

    companion object {
        private val json = Json { ignoreUnknownKeys = false }
        fun parse(text: String): AppConfig = json.decodeFromString(serializer(), text)
    }
}
