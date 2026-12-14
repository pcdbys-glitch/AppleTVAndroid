package cc.ysmao.appletv

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey

/**
 * Encrypted storage for CMS cookies and APP session credentials.
 * Existing installations are migrated from the legacy cms_session preferences.
 */
object CmsSessionStore {
    @Volatile private var cached: SharedPreferences? = null

    fun get(context: Context): SharedPreferences {
        cached?.let { return it }
        synchronized(this) {
            cached?.let { return it }
            val app = context.applicationContext
            val encrypted = EncryptedSharedPreferences.create(
                app,
                "cms_session_secure",
                MasterKey.Builder(app)
                    .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
                    .build(),
                EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
            )
            migrateLegacy(app, encrypted)
            cached = encrypted
            return encrypted
        }
    }

    private fun migrateLegacy(context: Context, encrypted: SharedPreferences) {
        val legacy = context.getSharedPreferences("cms_session", Context.MODE_PRIVATE)
        if (legacy.getBoolean("_secure_migrated_v1", false)) return
        val values = legacy.all
        if (values.isNotEmpty()) {
            val editor = encrypted.edit()
            values.forEach { (key, value) ->
                when (value) {
                    is String -> editor.putString(key, value)
                    is Boolean -> editor.putBoolean(key, value)
                    is Int -> editor.putInt(key, value)
                    is Long -> editor.putLong(key, value)
                    is Float -> editor.putFloat(key, value)
                    is Set<*> -> editor.putStringSet(key, value.filterIsInstance<String>().toSet())
                }
            }
            check(editor.commit()) { "Unable to migrate encrypted CMS session data" }
        }
        check(legacy.edit().clear().putBoolean("_secure_migrated_v1", true).commit()) {
            "Unable to clear legacy CMS session data"
        }
    }
}
