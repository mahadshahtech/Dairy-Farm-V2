package com.dairyfarm.core.designsystem

import android.content.Context
import android.provider.Settings
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext

/** True when system animator duration scale is 0 (reduced / disabled motion). */
fun Context.isReducedMotionPreferred(): Boolean {
    return try {
        Settings.Global.getFloat(
            contentResolver,
            Settings.Global.ANIMATOR_DURATION_SCALE,
            1f,
        ) == 0f
    } catch (_: Exception) {
        false
    }
}

@Composable
fun rememberReducedMotion(): Boolean {
    val context = LocalContext.current
    return remember(context) { context.isReducedMotionPreferred() }
}

fun dairyEnterMillis(reduced: Boolean, normal: Int = 180): Int = if (reduced) 0 else normal

fun <T> dairyTween(reduced: Boolean, duration: Int = 180) =
    tween<T>(durationMillis = dairyEnterMillis(reduced, duration))
