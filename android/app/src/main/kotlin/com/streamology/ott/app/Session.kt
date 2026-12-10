package com.streamology.ott.app

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * The viewer's short-lived proxy token (from POST /auth/login). This is a viewer credential, never
 * the Console app token. It is kept in app-private storage and dropped on any 401.
 */
class SessionStore(context: Context) {
    private val prefs = context.getSharedPreferences("session", Context.MODE_PRIVATE)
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
}
