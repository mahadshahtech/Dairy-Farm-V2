package com.dairyfarm.app

import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.view.View
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.core.view.WindowCompat
import com.dairyfarm.app.data.auth.AuthRepository
import com.dairyfarm.app.data.prefs.ThemePreferences
import com.dairyfarm.app.ui.DairyFarmRoot
import com.dairyfarm.core.designsystem.DairyFarmTheme
import com.dairyfarm.core.designsystem.ThemeMode
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    @Inject
    lateinit var authRepository: AuthRepository

    @Inject
    lateinit var themePreferences: ThemePreferences

    override fun onCreate(savedInstanceState: Bundle?) {
        val splash = installSplashScreen()
        super.onCreate(savedInstanceState)
        applyEdgeToEdge(themePreferences.getThemeMode())

        var keepSplash = true
        splash.setKeepOnScreenCondition { keepSplash }

        setContent {
            var themeMode by remember { mutableStateOf(themePreferences.getThemeMode()) }
            var pendingInviteToken by remember { mutableStateOf(extractInviteToken(intent)) }
            LaunchedEffect(Unit) { keepSplash = false }
            LaunchedEffect(themeMode) { applyEdgeToEdge(themeMode) }
            DairyFarmTheme(themeMode = themeMode) {
                DairyFarmRoot(
                    authRepository = authRepository,
                    themeMode = themeMode,
                    onThemeModeChange = {
                        themeMode = it
                        themePreferences.setThemeMode(it)
                        applyEdgeToEdge(it)
                    },
                    pendingInviteToken = pendingInviteToken,
                    onConsumeInviteToken = { pendingInviteToken = null },
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        applyEdgeToEdge(themePreferences.getThemeMode())
    }

    /**
     * Pin light/dark system bar icon contrast to the in-app theme (not DayNight XML),
     * so ivory screens never get white status icons.
     */
    private fun applyEdgeToEdge(themeMode: ThemeMode) {
        val dark = when (themeMode) {
            ThemeMode.Light -> false
            ThemeMode.Dark -> true
            ThemeMode.System ->
                (resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK) ==
                    android.content.res.Configuration.UI_MODE_NIGHT_YES
        }
        val transparent = Color.TRANSPARENT
        if (dark) {
            enableEdgeToEdge(
                statusBarStyle = SystemBarStyle.dark(transparent),
                navigationBarStyle = SystemBarStyle.dark(transparent),
            )
        } else {
            enableEdgeToEdge(
                statusBarStyle = SystemBarStyle.light(transparent, transparent),
                navigationBarStyle = SystemBarStyle.light(transparent, transparent),
            )
        }
        // Reinforce after enableEdgeToEdge — some OEMs reset contrast from DayNight XML.
        WindowCompat.getInsetsController(window, window.decorView).apply {
            isAppearanceLightStatusBars = !dark
            isAppearanceLightNavigationBars = !dark
        }
        @Suppress("DEPRECATION")
        val decor = window.decorView
        var flags = decor.systemUiVisibility
        flags = if (dark) {
            flags and View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR.inv()
        } else {
            flags or View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR
        }
        decor.systemUiVisibility = flags
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
    }

    private fun extractInviteToken(intent: Intent?): String? {
        val data: Uri = intent?.data ?: return null
        if (data.scheme != "dairyfarm" || data.host != "invite") return null
        if (data.path?.startsWith("/accept") != true) return null
        return data.getQueryParameter("token")
    }
}
