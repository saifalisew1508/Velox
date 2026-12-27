package com.saif.downloader

import android.animation.ValueAnimator
import android.app.ActivityManager
import android.database.ContentObserver
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.HapticFeedbackConstants
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.lifecycle.compose.LifecycleResumeEffect

internal data class MotionPolicy(val enabled: Boolean, val liveGlass: Boolean)

internal val LocalMotion = compositionLocalOf { MotionPolicy(false, false) }

@Composable
internal fun rememberMotionPolicy(powerSaving: Boolean): MotionPolicy {
    val context = LocalContext.current
    val view = LocalView.current
    val limited = remember(context) {
        Build.VERSION.SDK_INT < 33 || context.getSystemService(ActivityManager::class.java).isLowRamDevice
    }
    var enabled by remember { mutableStateOf(ValueAnimator.areAnimatorsEnabled()) }
    LifecycleResumeEffect(context) {
        val resolver = context.contentResolver
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) {
                enabled = ValueAnimator.areAnimatorsEnabled()
            }
        }
        resolver.registerContentObserver(
            Settings.Global.getUriFor(Settings.Global.ANIMATOR_DURATION_SCALE), false, observer,
        )
        enabled = ValueAnimator.areAnimatorsEnabled()
        onPauseOrDispose { resolver.unregisterContentObserver(observer) }
    }
    return MotionPolicy(
        enabled = enabled && !powerSaving,
        liveGlass = !limited && !powerSaving && view.isHardwareAccelerated,
    )
}

// View respects the user's touch-feedback setting. Only call at gesture milestones.
@Composable
internal fun rememberTick(): () -> Unit {
    val view = LocalView.current
    return remember(view) {
        { view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK); Unit }
    }
}
