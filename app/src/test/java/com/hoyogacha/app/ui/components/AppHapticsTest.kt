package com.hoyogacha.app.ui.components

import androidx.core.view.HapticFeedbackConstantsCompat
import org.junit.Assert.assertEquals
import org.junit.Test

class AppHapticsTest {

    @Test
    fun resolveHapticConstant_api30AndAbove_usesNativeSemanticConstants() {
        assertEquals(
            HapticFeedbackConstantsCompat.CLOCK_TICK,
            resolveHapticConstant(AppHapticEffect.TICK, sdkInt = 30)
        )
        assertEquals(
            HapticFeedbackConstantsCompat.VIRTUAL_KEY,
            resolveHapticConstant(AppHapticEffect.TAP, sdkInt = 34)
        )
        assertEquals(
            HapticFeedbackConstantsCompat.CONFIRM,
            resolveHapticConstant(AppHapticEffect.CONFIRM, sdkInt = 30)
        )
        assertEquals(
            HapticFeedbackConstantsCompat.REJECT,
            resolveHapticConstant(AppHapticEffect.DESTRUCTIVE, sdkInt = 35)
        )
    }

    @Test
    fun resolveHapticConstant_belowApi30_fallsBackToUniversallySupportedConstants() {
        assertEquals(
            HapticFeedbackConstantsCompat.CLOCK_TICK,
            resolveHapticConstant(AppHapticEffect.TICK, sdkInt = 26)
        )
        assertEquals(
            HapticFeedbackConstantsCompat.VIRTUAL_KEY,
            resolveHapticConstant(AppHapticEffect.TAP, sdkInt = 29)
        )
        assertEquals(
            HapticFeedbackConstantsCompat.VIRTUAL_KEY,
            resolveHapticConstant(AppHapticEffect.CONFIRM, sdkInt = 29)
        )
        assertEquals(
            HapticFeedbackConstantsCompat.VIRTUAL_KEY,
            resolveHapticConstant(AppHapticEffect.DESTRUCTIVE, sdkInt = 26)
        )
    }

    @Test
    fun appHaptics_dispatchesExpectedConstantsForEachHelperMethod() {
        val dispatched = mutableListOf<Int>()
        val haptics = AppHaptics(sdkInt = 34) { dispatched += it }

        haptics.tick()
        haptics.tap()
        haptics.confirm()
        haptics.destructive()

        assertEquals(
            listOf(
                HapticFeedbackConstantsCompat.CLOCK_TICK,
                HapticFeedbackConstantsCompat.VIRTUAL_KEY,
                HapticFeedbackConstantsCompat.CONFIRM,
                HapticFeedbackConstantsCompat.REJECT
            ),
            dispatched
        )
    }
}
