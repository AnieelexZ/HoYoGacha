package com.hoyogacha.app.ui.components

import android.os.Build
import android.os.SystemClock
import android.view.View
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalView
import androidx.core.view.HapticFeedbackConstantsCompat
import androidx.core.view.ViewCompat
import java.util.concurrent.ConcurrentHashMap

/**
 * Semantic tactile feedback levels used across interactive UI surfaces.
 *
 * Routes to MIUI/HyperOS linear-motor waveform IDs when supported on device,
 * and falls back cleanly to [ViewCompat.performHapticFeedback] everywhere else.
 */
enum class AppHapticEffect {
    /** Light crisp tick for navigation tabs, segmented controls, filter chips, and toggles. */
    TICK,

    /** Standard tactile click for buttons, icon actions, preference rows, and clickable cards. */
    TAP,

    /** Affirmative feedback for primary submit, sync, save, and download confirmations. */
    CONFIRM,

    /** Distinct tactile cue for destructive confirmations (delete account, remove role, logout). */
    DESTRUCTIVE,

    /** Soft edge-bounce cue when a scrollable list hits its top or bottom boundary. */
    BOUNDARY
}

internal fun resolveHapticConstant(
    effect: AppHapticEffect,
    sdkInt: Int = Build.VERSION.SDK_INT
): Int = when (effect) {
    AppHapticEffect.TICK,
    AppHapticEffect.BOUNDARY -> HapticFeedbackConstantsCompat.CLOCK_TICK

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

internal fun resolveMiuiPlatformIds(effect: AppHapticEffect): List<Int> = when (effect) {
    AppHapticEffect.TICK -> listOf(0x10000014, 0x10000006)
    AppHapticEffect.TAP -> listOf(0x10000013, 0x10000005)
    AppHapticEffect.CONFIRM -> listOf(0x10000018, 0x10000003)
    AppHapticEffect.DESTRUCTIVE -> listOf(0x10000007)
    AppHapticEffect.BOUNDARY -> listOf(0x1000000f, 0x10000005)
}

private object MiuiHapticCapability {
    private val supportMethod by lazy {
        runCatching {
            Class.forName("miui.util.HapticFeedbackUtil")
                .getMethod("isSupportLinearMotorVibrate", Int::class.javaPrimitiveType!!)
        }.getOrNull()
    }

    private val supportCache = ConcurrentHashMap<Int, Boolean>()

    fun supports(id: Int): Boolean = supportCache.getOrPut(id) {
        runCatching { supportMethod?.invoke(null, id) == true }.getOrDefault(false)
    }
}

@Stable
class AppHaptics internal constructor(
    private val sdkInt: Int = Build.VERSION.SDK_INT,
    private val miuiSupports: (Int) -> Boolean = { false },
    private val miuiPerform: (Int) -> Boolean = { false },
    private val isEnabled: () -> Boolean = { true },
    private val nowMillis: () -> Long = { System.nanoTime() / 1_000_000L },
    private val dispatchConstant: (Int) -> Unit
) {
    private var lastTickMs: Long = Long.MIN_VALUE

    fun perform(effect: AppHapticEffect) {
        if (!isEnabled()) return
        if (effect == AppHapticEffect.TICK) {
            val now = nowMillis()
            if (lastTickMs != Long.MIN_VALUE && (now - lastTickMs) in 0L..TICK_COOLDOWN_MS) {
                return
            }
            lastTickMs = now
        }
        val miuiId = resolveMiuiPlatformIds(effect).firstOrNull { id ->
            runCatching { miuiSupports(id) }.getOrDefault(false)
        }
        if (miuiId != null && runCatching { miuiPerform(miuiId) }.getOrDefault(false)) {
            return
        }
        dispatchConstant(resolveHapticConstant(effect, sdkInt))
    }

    fun tick() = perform(AppHapticEffect.TICK)

    fun tap() = perform(AppHapticEffect.TAP)

    fun confirm() = perform(AppHapticEffect.CONFIRM)

    fun destructive() = perform(AppHapticEffect.DESTRUCTIVE)

    fun boundary() = perform(AppHapticEffect.BOUNDARY)

    private companion object {
        const val TICK_COOLDOWN_MS = 25L
    }
}

/**
 * Shared [AppHaptics] provided at the root composable so cross-control [AppHaptics.TICK_COOLDOWN_MS]
 * throttling works consistently without per-item allocations.
 */
val LocalAppHaptics = staticCompositionLocalOf<AppHaptics?> { null }

@Composable
fun rememberRootAppHaptics(): AppHaptics {
    val view: View = LocalView.current
    return remember(view) {
        AppHaptics(
            miuiSupports = MiuiHapticCapability::supports,
            miuiPerform = { id ->
                runCatching { view.performHapticFeedback(id) }.getOrDefault(false)
            },
            // View.performHapticFeedback / ViewCompat.performHapticFeedback natively honor the
            // system haptic feedback setting when FLAG_IGNORE_GLOBAL_SETTING is not passed.
            isEnabled = { view.isHapticFeedbackEnabled },
            nowMillis = SystemClock::uptimeMillis,
            dispatchConstant = { constant ->
                ViewCompat.performHapticFeedback(view, constant)
            }
        )
    }
}

@Composable
fun rememberAppHaptics(): AppHaptics {
    return LocalAppHaptics.current ?: rememberRootAppHaptics()
}
