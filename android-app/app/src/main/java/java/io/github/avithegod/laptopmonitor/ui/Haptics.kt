package io.github.avithegod.laptopmonitor.ui

import android.os.Build
import android.view.HapticFeedbackConstants
import android.view.View
import androidx.compose.runtime.compositionLocalOf

/**
 * Small wrapper around the platform haptic engine. It respects the system
 * haptic setting; the app-level switch is an additional opt-out.
 */
class AppHaptics(private val view: View, private val enabled: Boolean) {

    private fun fire(constant: Int) {
        if (enabled) view.performHapticFeedback(constant)
    }

    fun tick() = fire(
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            HapticFeedbackConstants.CLOCK_TICK
        } else {
            HapticFeedbackConstants.VIRTUAL_KEY
        }
    )

    fun toggle() = fire(HapticFeedbackConstants.CONTEXT_CLICK)

    fun confirm() = fire(
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            HapticFeedbackConstants.CONFIRM
        } else {
            HapticFeedbackConstants.LONG_PRESS
        }
    )

    fun reject() = fire(
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            HapticFeedbackConstants.REJECT
        } else {
            HapticFeedbackConstants.LONG_PRESS
        }
    )
}

val LocalAppHaptics = compositionLocalOf<AppHaptics?> { null }
