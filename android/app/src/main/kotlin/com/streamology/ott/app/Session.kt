package com.streamology.ott.app

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * The viewer's short-lived proxy token (from POST /auth/login). This is a viewer credential, never
 * the app token. It is kept in Keystore-backed encrypted preferences and dropped on any 401.
 */
class SessionStore(context: Context) {
    private val prefs: SharedPreferences = openEncrypted(context)
    private var expiresAtMillis: Long = prefs.getLong("expires_at", 0)
    private var stored: String? = prefs.getString("token", null)

    var signedIn by mutableStateOf(valid())
        private set

    val token: String? get() = if (valid()) stored else null

    private fun valid() = stored != null && System.currentTimeMillis() < expiresAtMillis

    fun save(token: String, expiresInSeconds: Long) {
        stored = token
        expiresAtMillis = System.currentTimeMillis() + expiresInSeconds * 1000
        prefs.edit().putString("token", token).putLong("expires_at", expiresAtMillis).apply()
        signedIn = true
    }

    fun clear() {
        stored = null
        prefs.edit().clear().apply()
        signedIn = false
    }

    private companion object {
        const val FILE = "viewer_session"

        fun openEncrypted(context: Context): SharedPreferences {
            fun create() = EncryptedSharedPreferences.create(
                context,
                FILE,
                MasterKey.Builder(context).setKeyScheme(MasterKey.KeyScheme.AES256_GCM).build(),
                EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
            )
            return try {
                create()
            } catch (e: Exception) {
                // A restored backup or lost Keystore key makes the file unreadable. The token is
                // short-lived, so discard it and make the viewer sign in again.
                context.deleteSharedPreferences(FILE)
                create()
            }
        }
    }
}
