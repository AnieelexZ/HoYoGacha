package com.hoyogacha.app.ui.components

import android.os.Build
import android.view.View
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalView
import androidx.core.view.HapticFeedbackConstantsCompat
import androidx.core.view.ViewCompat

/**
 * Semantic tactile feedback levels used across interactive UI surfaces.
 *
 * All effects route through [ViewCompat.performHapticFeedback] so they automatically
 * honor the user's system touch-feedback setting without requiring the VIBRATE permission.
 */
enum class AppHapticEffect {
    /** Light crisp tick for navigation tabs, segmented controls, filter chips, and toggles. */
    TICK,

    /** Standard tactile click for buttons, icon actions, preference rows, and clickable cards. */
    TAP,

    /** Affirmative feedback for primary submit, sync, save, and download confirmations. */
    CONFIRM,

    /** Distinct tactile cue for destructive confirmations (delete account, remove role, logout). */
    DESTRUCTIVE
}

internal fun resolveHapticConstant(
    effect: AppHapticEffect,
    sdkInt: Int = Build.VERSION.SDK_INT
): Int = when (effect) {
    AppHapticEffect.TICK -> HapticFeedbackConstantsCompat.CLOCK_TICK
    AppHapticEffect.TAP -> HapticFeedbackConstantsCompat.VIRTUAL_KEY
    AppHapticEffect.CONFIRM -> if (sdkInt >= Build.VERSION_CODES.R) {
        HapticFeedbackConstantsCompat.CONFIRM
    } else {
        HapticFeedbackConstantsCompat.VIRTUAL_KEY
    }

    AppHapticEffect.DESTRUCTIVE -> if (sdkInt >= Build.VERSION_CODES.R) {
        HapticFeedbackConstantsCompat.REJECT
    } else {
        HapticFeedbackConstantsCompat.VIRTUAL_KEY
    }
}

@Immutable
class AppHaptics internal constructor(
    private val sdkInt: Int = Build.VERSION.SDK_INT,
    private val dispatchConstant: (Int) -> Unit
) {
    fun perform(effect: AppHapticEffect) {
        dispatchConstant(resolveHapticConstant(effect, sdkInt))
    }

    fun tick() = perform(AppHapticEffect.TICK)

    fun tap() = perform(AppHapticEffect.TAP)

    fun confirm() = perform(AppHapticEffect.CONFIRM)

    fun destructive() = perform(AppHapticEffect.DESTRUCTIVE)
}

@Composable
fun rememberAppHaptics(): AppHaptics {
    val view: View = LocalView.current
    return remember(view) {
        AppHaptics { constant ->
            ViewCompat.performHapticFeedback(view, constant)
        }
    }
}
