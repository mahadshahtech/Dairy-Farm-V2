package com.dairyfarm.app.data.local

import android.content.Context
import android.util.Base64
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import java.nio.charset.StandardCharsets
import java.security.SecureRandom

/**
 * Per-farm Room DB passphrase, wrapped by Android Keystore via EncryptedSharedPreferences.
 *
 * Stored value is URL-safe Base64 of 32 random bytes. Callers use [getOrCreatePassphraseUtf8]
 * as the UTF-8 bytes for both SQLCipher ATTACH KEY and [SupportOpenHelperFactory].
 */
class FarmDbPassphraseStore(context: Context) {
    private val prefs = EncryptedSharedPreferences.create(
        context.applicationContext,
        PREFS_NAME,
        MasterKey.Builder(context.applicationContext)
            .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
            .build(),
        EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
        EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
    )

    /** UTF-8 bytes of the Base64 passphrase string (no quotes). */
    fun getOrCreatePassphraseUtf8(farmId: String): ByteArray {
        val key = prefKey(farmId)
        val existing = prefs.getString(key, null)
        if (existing != null) {
            return existing.toByteArray(StandardCharsets.UTF_8)
        }
        val bytes = ByteArray(32)
        SecureRandom().nextBytes(bytes)
        val encoded = Base64.encodeToString(bytes, Base64.NO_WRAP or Base64.URL_SAFE)
        prefs.edit().putString(key, encoded).apply()
        return encoded.toByteArray(StandardCharsets.UTF_8)
    }

    fun clearPassphrase(farmId: String) {
        prefs.edit().remove(prefKey(farmId)).apply()
    }

    private fun prefKey(farmId: String): String = "db_pass_$farmId"

    companion object {
        private const val PREFS_NAME = "dairyfarm_secure_db_keys"
    }
}
