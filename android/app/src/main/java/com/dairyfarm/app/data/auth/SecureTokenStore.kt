package com.dairyfarm.app.data.auth

import android.content.Context
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import com.squareup.moshi.Moshi

/**
 * Keystore-backed encrypted storage for session tokens and cached identity.
 * Never logs token values.
 */
class SecureTokenStore(
    context: Context,
    private val moshi: Moshi,
) {
    private val prefs = EncryptedSharedPreferences.create(
        context,
        "dairyfarm_secure_session",
        MasterKey.Builder(context)
            .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
            .build(),
        EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
        EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
    )

    fun saveSession(session: SessionSnapshot) {
        prefs.edit()
            .putString(KEY_ACCESS, session.accessToken)
            .putString(KEY_REFRESH, session.refreshToken)
            .putString(KEY_USER_JSON, moshi.adapter(UserDto::class.java).toJson(session.user))
            .putString(KEY_FARM_JSON, moshi.adapter(FarmDto::class.java).toJson(session.farm))
            .putString(
                KEY_MEMBERSHIP_JSON,
                moshi.adapter(MembershipDto::class.java).toJson(session.membership),
            )
            .apply()
    }

    fun readSession(): SessionSnapshot? {
        val access = prefs.getString(KEY_ACCESS, null) ?: return null
        val refresh = prefs.getString(KEY_REFRESH, null) ?: return null
        val userJson = prefs.getString(KEY_USER_JSON, null) ?: return null
        val farmJson = prefs.getString(KEY_FARM_JSON, null) ?: return null
        val membershipJson = prefs.getString(KEY_MEMBERSHIP_JSON, null) ?: return null
        val user = moshi.adapter(UserDto::class.java).fromJson(userJson) ?: return null
        val farm = moshi.adapter(FarmDto::class.java).fromJson(farmJson) ?: return null
        val membership =
            moshi.adapter(MembershipDto::class.java).fromJson(membershipJson) ?: return null
        return SessionSnapshot(access, refresh, user, farm, membership)
    }

    fun updateTokens(accessToken: String, refreshToken: String) {
        prefs.edit()
            .putString(KEY_ACCESS, accessToken)
            .putString(KEY_REFRESH, refreshToken)
            .apply()
    }

    fun clear() {
        prefs.edit().clear().apply()
    }

    companion object {
        private const val KEY_ACCESS = "access_token"
        private const val KEY_REFRESH = "refresh_token"
        private const val KEY_USER_JSON = "user_json"
        private const val KEY_FARM_JSON = "farm_json"
        private const val KEY_MEMBERSHIP_JSON = "membership_json"
    }
}
