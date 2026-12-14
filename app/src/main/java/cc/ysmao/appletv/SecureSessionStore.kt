package cc.ysmao.appletv

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Encrypts CMS cookies and APP session tokens with a non-exportable Android Keystore key.
 * Migrates the corresponding values from the legacy plaintext cms_session preferences.
 */
internal object SecureSessionStore {
    private const val PREFS = "cms_session_secure"
    private const val KEY_ALIAS = "ysmao.cms.session.aes.v1"
    private const val TRANSFORMATION = "AES/GCM/NoPadding"
    private const val TAG_BITS = 128

    @Synchronized
    fun get(context: Context, name: String): String? {
        val app = context.applicationContext
        val securePrefs = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val encrypted = securePrefs.getString(name, null)
        if (!encrypted.isNullOrBlank()) {
            return try {
                decrypt(encrypted)
            } catch (_: Exception) {
                // A corrupted ciphertext or invalidated Keystore key must not leave
                // stale credentials that fail on every request. Clear both related
                // credentials and the legacy copies; the app will require sign-in.
                remove(app, "session_token", "cookies")
                resetKey()
                null
            }
        }
        val legacy = app.getSharedPreferences("cms_session", Context.MODE_PRIVATE)
        val oldValue = legacy.getString(name, null)
        if (!oldValue.isNullOrBlank()) {
            put(app, name, oldValue)
            check(legacy.edit().remove(name).commit()) { "Unable to clear legacy session credential" }
            return oldValue
        }
        return null
    }

    @Synchronized
    fun put(context: Context, name: String, value: String?) {
        val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (value.isNullOrEmpty()) {
            prefs.edit().remove(name).apply()
            return
        }
        check(prefs.edit().putString(name, encrypt(value)).commit()) { "Unable to persist encrypted session credential" }
    }

    @Synchronized
    fun remove(context: Context, vararg names: String) {
        val app = context.applicationContext
        val secure = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
        val legacy = app.getSharedPreferences("cms_session", Context.MODE_PRIVATE).edit()
        names.forEach { secure.remove(it); legacy.remove(it) }
        check(secure.commit() && legacy.commit()) { "Unable to clear session credentials" }
    }

    @Synchronized
    fun clear(context: Context) {
        val app = context.applicationContext
        app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().clear().apply()
        app.getSharedPreferences("cms_session", Context.MODE_PRIVATE).edit().clear().apply()
    }

    private fun resetKey() {
        runCatching {
            KeyStore.getInstance("AndroidKeyStore").apply { load(null) }.deleteEntry(KEY_ALIAS)
        }
    }

    private fun encrypt(value: String): String {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
        return Base64.encodeToString(cipher.iv + cipher.doFinal(value.toByteArray(Charsets.UTF_8)), Base64.NO_WRAP)
    }

    private fun decrypt(value: String): String {
        val packed = Base64.decode(value, Base64.NO_WRAP)
        require(packed.size > 12 + TAG_BITS / 8) { "Invalid encrypted session value" }
        val iv = packed.copyOfRange(0, 12)
        val ciphertext = packed.copyOfRange(12, packed.size)
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), GCMParameterSpec(TAG_BITS, iv))
        return String(cipher.doFinal(ciphertext), Charsets.UTF_8)
    }

    private fun getOrCreateKey(): SecretKey {
        val keyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (keyStore.getKey(KEY_ALIAS, null) as? SecretKey)?.let { return it }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        generator.init(
            KeyGenParameterSpec.Builder(
                KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .setRandomizedEncryptionRequired(true)
                .build()
        )
        return generator.generateKey()
    }
}
