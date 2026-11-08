package com.dairyfarm.core.designsystem

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat

enum class ThemeMode {
    Light,
    Dark,
    System,
}

private val LightColors = lightColorScheme(
    primary = DairyFarmColors.ForestGreen,
    onPrimary = Color.White,
    primaryContainer = DairyFarmColors.SoftMint,
    onPrimaryContainer = DairyFarmColors.ForestGreen,
    secondary = DairyFarmColors.Sage,
    onSecondary = Color.White,
    secondaryContainer = DairyFarmColors.SoftSage,
    onSecondaryContainer = DairyFarmColors.ForestGreen,
    tertiary = DairyFarmColors.MilkBlue,
    onTertiary = Color.White,
    background = DairyFarmColors.WarmIvory,
    onBackground = DairyFarmColors.Charcoal,
    surface = Color.White,
    onSurface = DairyFarmColors.Charcoal,
    surfaceVariant = DairyFarmColors.Cream,
    onSurfaceVariant = DairyFarmColors.SoilBrown,
    outline = DairyFarmColors.OutlineLight,
    error = DairyFarmColors.ExpenseRed,
    onError = Color.White,
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFF7DCF9A),
    onPrimary = DairyFarmColors.Charcoal,
    primaryContainer = Color(0xFF234833),
    onPrimaryContainer = DairyFarmColors.SoftMint,
    secondary = Color(0xFFA8C5AE),
    onSecondary = DairyFarmColors.Charcoal,
    secondaryContainer = Color(0xFF2A3D30),
    onSecondaryContainer = DairyFarmColors.SoftMint,
    tertiary = Color(0xFF7EB6D6),
    onTertiary = DairyFarmColors.Charcoal,
    background = DairyFarmColors.NightSurface,
    onBackground = DairyFarmColors.Cream,
    surface = DairyFarmColors.NightCard,
    onSurface = DairyFarmColors.Cream,
    surfaceVariant = Color(0xFF24302A),
    onSurfaceVariant = Color(0xFFC9D5CD),
    outline = DairyFarmColors.OutlineDark,
    error = Color(0xFFFF8A80),
    onError = DairyFarmColors.Charcoal,
)

data class DairyFarmExtendedColors(
    val revenue: Color,
    val expense: Color,
    val profit: Color,
    val milk: Color,
    val creamSurface: Color,
    val sage: Color,
)

val LocalDairyFarmExtendedColors = staticCompositionLocalOf {
    DairyFarmExtendedColors(
        revenue = DairyFarmColors.RevenueGreen,
        expense = DairyFarmColors.ExpenseRed,
        profit = DairyFarmColors.ProfitAmber,
        milk = DairyFarmColors.MilkBlue,
        creamSurface = DairyFarmColors.Cream,
        sage = DairyFarmColors.Sage,
    )
}

private val LightExtended = DairyFarmExtendedColors(
    revenue = DairyFarmColors.RevenueGreen,
    expense = DairyFarmColors.ExpenseCoral,
    profit = DairyFarmColors.ForestGreen,
    milk = DairyFarmColors.MilkBlue,
    creamSurface = DairyFarmColors.Cream,
    sage = DairyFarmColors.Sage,
)

private val DarkExtended = DairyFarmExtendedColors(
    revenue = Color(0xFF7DCF9A),
    expense = Color(0xFFFF8A80),
    profit = Color(0xFFFFB74D),
    milk = Color(0xFF7EB6D6),
    creamSurface = Color(0xFF24302A),
    sage = Color(0xFFA8C5AE),
)

@Composable
fun DairyFarmTheme(
    /** Default Light for new installs; System/Dark remain available in More → Appearance. */
    themeMode: ThemeMode = ThemeMode.Light,
    content: @Composable () -> Unit,
) {
    val dark = when (themeMode) {
        ThemeMode.Light -> false
        ThemeMode.Dark -> true
        ThemeMode.System -> isSystemInDarkTheme()
    }

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window ?: return@SideEffect
            window.statusBarColor = Color.Transparent.toArgb()
            window.navigationBarColor = Color.Transparent.toArgb()
            WindowCompat.getInsetsController(window, view).apply {
                isAppearanceLightStatusBars = !dark
                isAppearanceLightNavigationBars = !dark
            }
        }
    }

    CompositionLocalProvider(
        LocalDairyFarmExtendedColors provides if (dark) DarkExtended else LightExtended,
    ) {
        MaterialTheme(
            colorScheme = if (dark) DarkColors else LightColors,
            typography = DairyFarmTypography,
            content = content,
        )
    }
}

object DairyFarmThemeTokens {
    val extended: DairyFarmExtendedColors
        @Composable
        get() = LocalDairyFarmExtendedColors.current
}
