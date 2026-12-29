package com.hoyogacha.app.ui.components

import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.rememberScrollableState
import androidx.compose.foundation.gestures.scrollable
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.unit.Velocity

/**
 * Consumes leftover horizontal scroll and fling deltas so horizontal strips
 * (e.g. filter chip rows, horizontal avatar strips) never leak edge swipes
 * into an outer HorizontalPager while leaving vertical scrolling untouched.
 */
object ConsumeHorizontalNestedScroll : NestedScrollConnection {
    override fun onPostScroll(
        consumed: Offset,
        available: Offset,
        source: NestedScrollSource
    ): Offset = Offset(x = available.x, y = 0f)

    override suspend fun onPostFling(
        consumed: Velocity,
        available: Velocity
    ): Velocity = Velocity(x = available.x, y = 0f)
}

fun Modifier.consumeHorizontalNestedScroll(): Modifier =
    this.nestedScroll(ConsumeHorizontalNestedScroll)

/**
 * Absorbs horizontal drags anywhere inside a container (including padding and
 * gaps around child LazyRows / TextFields) while letting child horizontal
 * scrollables handle drags first and keeping vertical scrolling intact.
 */
@Composable
fun Modifier.blockParentHorizontalSwipe(): Modifier {
    val absorbState = rememberScrollableState { delta -> delta }
    return this
        .nestedScroll(ConsumeHorizontalNestedScroll)
        .scrollable(
            state = absorbState,
            orientation = Orientation.Horizontal,
            overscrollEffect = null
        )
}
