package com.hoyogacha.app.ui

import android.annotation.SuppressLint
import android.content.Context
import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.systemGestures
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner

internal const val NAV_BAR_MODE_3BUTTON = 0
internal const val NAV_BAR_MODE_2BUTTON = 1
internal const val NAV_BAR_MODE_GESTURAL = 2
internal const val CLASSIC_NAV_BAR_MIN_HEIGHT_DP = 36f

/**
 * Resolves whether the floating navigation bar should be enabled:
 * - Full-screen gesture navigation -> true (floating GlassNavigationBar)
 * - Classic 3-button / 2-button navigation -> false (docked full-width NavigationBar)
 */
internal fun resolveUseFloatingNavigationBar(
    aospNavMode: Int?,
    miuiForceFsg: Int?,
    resourceNavBarMode: Int?,
    hasSideGestureInsets: Boolean,
    navBarBottomDp: Float
): Boolean {
    if (aospNavMode != null) {
        return when (aospNavMode) {
            NAV_BAR_MODE_GESTURAL -> {
                !(miuiForceFsg == 0 && !hasSideGestureInsets && navBarBottomDp >= CLASSIC_NAV_BAR_MIN_HEIGHT_DP)
            }

            NAV_BAR_MODE_3BUTTON, NAV_BAR_MODE_2BUTTON -> {
                miuiForceFsg == 1 && (hasSideGestureInsets || navBarBottomDp < CLASSIC_NAV_BAR_MIN_HEIGHT_DP)
            }

            else -> hasSideGestureInsets
        }
    }

    if (miuiForceFsg != null) {
        return miuiForceFsg == 1
    }

    if (resourceNavBarMode != null) {
        return resourceNavBarMode == NAV_BAR_MODE_GESTURAL
    }

    return hasSideGestureInsets
}

private fun readAospNavigationMode(context: Context): Int? = try {
    Settings.Secure.getInt(context.contentResolver, "navigation_mode")
} catch (_: Throwable) {
    null
}

private fun readMiuiForceFsgNavBar(context: Context): Int? = try {
    Settings.Global.getInt(context.contentResolver, "force_fsg_nav_bar")
} catch (_: Throwable) {
    null
}

@SuppressLint("DiscouragedApi")
private fun readResourceNavBarInteractionMode(context: Context): Int? = try {
    val resId = context.resources.getIdentifier("config_navBarInteractionMode", "integer", "android")
    if (resId != 0) context.resources.getInteger(resId) else null
} catch (_: Throwable) {
    null
}

/**
 * Reactively observes the system navigation mode (gesture navigation vs classic navigation keys)
 * and automatically switches between floating navigation bar and full-width docked navigation bar.
 */
@Composable
fun rememberUseFloatingNavigationBar(): Boolean {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val configuration = LocalConfiguration.current
    val density = LocalDensity.current
    val layoutDirection = LocalLayoutDirection.current

    var refreshTick by remember { mutableIntStateOf(0) }

    DisposableEffect(context, lifecycleOwner) {
        val contentResolver = context.contentResolver
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) {
                refreshTick += 1
            }
        }
        try {
            contentResolver.registerContentObserver(
                Settings.Secure.getUriFor("navigation_mode"),
                false,
                observer
            )
        } catch (_: Throwable) {
        }
        try {
            contentResolver.registerContentObserver(
                Settings.Global.getUriFor("force_fsg_nav_bar"),
                false,
                observer
            )
        } catch (_: Throwable) {
        }

        val lifecycleObserver = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                refreshTick += 1
            }
        }
        lifecycleOwner.lifecycle.addObserver(lifecycleObserver)

        onDispose {
            lifecycleOwner.lifecycle.removeObserver(lifecycleObserver)
            try {
                contentResolver.unregisterContentObserver(observer)
            } catch (_: Throwable) {
            }
        }
    }

    val navBars = WindowInsets.navigationBars
    val systemGestures = WindowInsets.systemGestures
    val navLeftPx = navBars.getLeft(density, layoutDirection)
    val navRightPx = navBars.getRight(density, layoutDirection)
    val navBottomDp = with(density) { navBars.getBottom(density).toDp().value }
    val navLeftDp = with(density) { navLeftPx.toDp().value }
    val navRightDp = with(density) { navRightPx.toDp().value }
    val navBarThicknessDp = maxOf(navBottomDp, navLeftDp, navRightDp)
    val gestureLeftPx = systemGestures.getLeft(density, layoutDirection)
    val gestureRightPx = systemGestures.getRight(density, layoutDirection)
    val hasSideGestureInsets = gestureLeftPx > navLeftPx && gestureRightPx > navRightPx

    val aospNavMode = remember(context, configuration, refreshTick) {
        readAospNavigationMode(context)
    }
    val miuiForceFsg = remember(context, configuration, refreshTick) {
        readMiuiForceFsgNavBar(context)
    }
    val resourceNavBarMode = remember(context, configuration, refreshTick) {
        readResourceNavBarInteractionMode(context)
    }

    return resolveUseFloatingNavigationBar(
        aospNavMode = aospNavMode,
        miuiForceFsg = miuiForceFsg,
        resourceNavBarMode = resourceNavBarMode,
        hasSideGestureInsets = hasSideGestureInsets,
        navBarBottomDp = navBarThicknessDp
    )
}
