package live.streamology.ott.tv

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey

/**
 * Keeps the viewer token in Keystore-backed encrypted preferences, plus the diagnostics toggle.
 * Only the short-lived viewer token is stored; the password is never persisted.
 */
class SessionStore(context: Context) {
    private val secure: SharedPreferences = EncryptedSharedPreferences.create(
        context,
        "viewer_session",
        MasterKey.Builder(context).setKeyScheme(MasterKey.KeyScheme.AES256_GCM).build(),
        EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
        EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
    )
    private val plain: SharedPreferences = context.getSharedPreferences("settings", Context.MODE_PRIVATE)

    /** The token while it is still valid, else null (expired tokens are dropped). */
    fun token(): String? {
        val token = secure.getString(KEY_TOKEN, null) ?: return null
        if (System.currentTimeMillis() >= secure.getLong(KEY_EXPIRES, 0L)) {
            clear()
            return null
        }
        return token
    }

    fun save(token: String, expiresInSeconds: Int) {
        // Refresh a minute early so a request never races the proxy's expiry.
        val ttl = maxOf(expiresInSeconds - 60, 30) * 1000L
        secure.edit().putString(KEY_TOKEN, token).putLong(KEY_EXPIRES, System.currentTimeMillis() + ttl).apply()
    }

    fun clear() {
        secure.edit().remove(KEY_TOKEN).remove(KEY_EXPIRES).apply()
    }

    var diagnostics: Boolean
        get() = plain.getBoolean(KEY_DIAGNOSTICS, BrandConfig.DIAGNOSTICS_DEFAULT)
        set(value) = plain.edit().putBoolean(KEY_DIAGNOSTICS, value).apply()

    private companion object {
        const val KEY_TOKEN = "token"
        const val KEY_EXPIRES = "expires_at"
        const val KEY_DIAGNOSTICS = "diagnostics"
    }
}
