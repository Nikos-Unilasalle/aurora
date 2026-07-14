package com.aurora.irc.data

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey

/**
 * Keystore-backed encrypted storage for the one secret Aurora holds: the SASL
 * password. Kept out of the plaintext DataStore. Falls back to an in-memory
 * value if the crypto provider is unavailable, so a broken keystore never
 * crashes the app (the password just won't persist across restarts).
 */
object SecureStore {

    private const val FILE = "aurora_secure"
    private const val KEY_SASL_PASSWORD = "sasl_password"

    @Volatile private var prefs: SharedPreferences? = null
    @Volatile private var memoryFallback: String = ""

    fun initialize(context: Context) {
        if (prefs != null) return
        prefs = runCatching {
            val masterKey = MasterKey.Builder(context.applicationContext)
                .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
                .build()
            EncryptedSharedPreferences.create(
                context.applicationContext,
                FILE,
                masterKey,
                EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
            )
        }.getOrNull()
    }

    fun saslPassword(): String =
        prefs?.getString(KEY_SASL_PASSWORD, null) ?: memoryFallback

    fun setSaslPassword(value: String) {
        memoryFallback = value
        prefs?.edit()?.putString(KEY_SASL_PASSWORD, value)?.apply()
    }
}
