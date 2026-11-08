package com.dairyfarm.app.data.prefs

import android.content.Context
import com.dairyfarm.core.designsystem.ThemeMode
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class ThemePreferences @Inject constructor(
    @ApplicationContext context: Context,
) {
    private val prefs = context.getSharedPreferences("dairyfarm_prefs", Context.MODE_PRIVATE)

    fun getThemeMode(): ThemeMode {
        // Light-first for new installs; existing users keep their saved preference.
        val raw = prefs.getString(KEY_THEME, ThemeMode.Light.name) ?: ThemeMode.Light.name
        return runCatching { ThemeMode.valueOf(raw) }.getOrDefault(ThemeMode.Light)
    }

    fun setThemeMode(mode: ThemeMode) {
        prefs.edit().putString(KEY_THEME, mode.name).apply()
    }

    companion object {
        private const val KEY_THEME = "theme_mode"
    }
}
