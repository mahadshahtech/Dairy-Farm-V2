package com.dairyfarm.app.data.sync

import android.content.Context
import android.os.Build
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class DeviceIdentity @Inject constructor(
    @ApplicationContext context: Context,
) {
    private val prefs = context.getSharedPreferences("dairyfarm_device", Context.MODE_PRIVATE)

    val deviceId: String by lazy {
        val existing = prefs.getString(KEY_ID, null)
        if (!existing.isNullOrBlank()) return@lazy existing
        val created = UUID.randomUUID().toString()
        prefs.edit().putString(KEY_ID, created).apply()
        created
    }

    val label: String
        get() = prefs.getString(KEY_LABEL, null)
            ?: "${Build.MANUFACTURER} ${Build.MODEL}".trim().take(120)

    companion object {
        private const val KEY_ID = "device_id"
        private const val KEY_LABEL = "device_label"
    }
}
