package com.hoyogacha.app.ui.components

import android.content.Context
import android.provider.Settings
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import top.yukonga.miuix.kmp.theme.MiuixTheme
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.sign
import kotlin.math.sin
import kotlin.math.sqrt

data class FolmeSpring(val damping: Float, val response: Float) {
    val stiffness: Float
        get() {
            val omega = 2.0 * PI / max(response.toDouble(), 0.08)
            return (omega * omega).toFloat()
        }

    fun <T> toSpringSpec(visibilityThreshold: T? = null): SpringSpec<T> =
        spring(
            dampingRatio = damping,
            stiffness = stiffness,
            visibilityThreshold = visibilityThreshold
        )
}

object AppMotionSpecs {
    val PressDown = FolmeSpring(damping = 0.99f, response = 0.15f)
    val PressUp = FolmeSpring(damping = 0.99f, response = 0.30f)
    val PageSlide = FolmeSpring(damping = 0.95f, response = 0.36f)
    val ContentSpring: SpringSpec<Float> =
        FolmeSpring(damping = 0.92f, response = 0.35f).toSpringSpec()
    val ExpandSizeSpring: SpringSpec<IntSize> =
        FolmeSpring(damping = 0.92f, response = 0.35f).toSpringSpec()
}

class SpringValue(initial: Float) {
    var value: Float = initial
        private set
    var velocity: Float = 0f
        private set
    var target: Float = initial
        private set
    private var spec: FolmeSpring = AppMotionSpecs.PageSlide

    val running: Boolean
        get() = abs(value - target) > 0.5f || abs(velocity) > 0.5f

    fun retarget(target: Float, spec: FolmeSpring = this.spec) {
        this.target = target
        this.spec = spec
    }

    fun shiftValuePreservingVelocity(newValue: Float) {
        value = newValue
    }

    fun snapTo(target: Float) {
        value = target
        this.target = target
        velocity = 0f
    }

    fun step(seconds: Float) {
        if (seconds <= 0f || !seconds.isFinite() || !running) return
        val t = seconds.toDouble()
        val omega = sqrt(spec.stiffness.toDouble())
        val damping = max(0.0, spec.damping.toDouble())
        val x0 = (value - target).toDouble()
        val v0 = velocity.toDouble()
        val nextX: Double
        val nextV: Double
        if (damping < 0.9999) {
            val wd = omega * sqrt(1.0 - damping * damping)
            val decay = exp(-damping * omega * t)
            val c = cos(wd * t)
            val s = sin(wd * t)
            val b = (v0 + damping * omega * x0) / wd
            val wave = x0 * c + b * s
            nextX = decay * wave
            nextV = decay * (-damping * omega * wave - x0 * wd * s + b * wd * c)
        } else if (damping <= 1.0001) {
            val decay = exp(-omega * t)
            val b = v0 + omega * x0
            nextX = decay * (x0 + b * t)
            nextV = decay * (v0 - omega * b * t)
        } else {
            val root = sqrt(damping * damping - 1.0)
            val r1 = -omega * (damping - root)
            val r2 = -omega * (damping + root)
            val a = (v0 - r2 * x0) / (r1 - r2)
            val b = x0 - a
            nextX = a * exp(r1 * t) + b * exp(r2 * t)
            nextV = a * r1 * exp(r1 * t) + b * r2 * exp(r2 * t)
        }
        value = target + nextX.toFloat()
        velocity = nextV.toFloat()
        if (!running) snapTo(target)
    }
}

suspend fun runMotionFrames(
    durationScale: Float,
    running: () -> Boolean,
    step: (Float) -> Unit
) {
    if (durationScale <= 0f || !running()) return
    var previous = withFrameNanos { it }
    while (running()) {
        withFrameNanos { now ->
            val dt = ((now - previous) / 1_000_000_000f / durationScale).coerceAtMost(0.1f)
            step(dt)
            previous = now
        }
    }
}

/**
 * Shared system animator duration scale provided at the root composable and refreshed on resume,
 * eliminating per-composable synchronous Settings Binder IPC.
 */
val LocalAnimatorDurationScale = compositionLocalOf<Float?> { null }

fun readSystemAnimatorDurationScale(context: Context): Float {
    return runCatching {
        Settings.Global.getFloat(
            context.contentResolver,
            Settings.Global.ANIMATOR_DURATION_SCALE,
            1f
        ).coerceAtLeast(0f)
    }.getOrDefault(1f)
}

@Composable
fun rememberAnimatorDurationScale(): Float {
    LocalAnimatorDurationScale.current?.let { return it }
    val context = LocalContext.current
    return remember(context) { readSystemAnimatorDurationScale(context) }
}

enum class PressStyle { Card, Row }

private val PressDownSpringSpec = AppMotionSpecs.PressDown.toSpringSpec(visibilityThreshold = 0.0001f)
private val PressUpSpringSpec = AppMotionSpecs.PressUp.toSpringSpec(visibilityThreshold = 0.0001f)

@Composable
fun Modifier.folmePress(
    interactionSource: InteractionSource,
    style: PressStyle = PressStyle.Card,
    enabled: Boolean = true
): Modifier {
    val pressed by interactionSource.collectIsPressedAsState()
    val reduceMotion = rememberAnimatorDurationScale() <= 0f
    val animated = enabled && !reduceMotion
    val animSpec = if (animated) {
        if (pressed) PressDownSpringSpec else PressUpSpringSpec
    } else {
        snap()
    }

    if (style == PressStyle.Row) {
        val isDark = MiuixTheme.colorScheme.background.luminance() < 0.5f
        val maxAlpha = if (isDark) 0.04f else 0.08f
        val tintColor = if (isDark) Color.White else Color.Black
        val tintAlpha by animateFloatAsState(
            targetValue = if (animated && pressed) maxAlpha else 0f,
            animationSpec = animSpec,
            label = "folme_row_tint"
        )
        return this.drawWithContent {
            drawContent()
            val a = tintAlpha.coerceIn(0f, maxAlpha)
            if (a > 0f) drawRect(tintColor.copy(alpha = a))
        }
    }

    val density = LocalDensity.current.density
    // Plain array holder avoids forcing an unnecessary first-layout recomposition while unpressed.
    val maxSizePxHolder = remember { FloatArray(1) }
    val maxSizePx = maxSizePxHolder[0]
    val targetScale = if (animated && pressed && maxSizePx > 0f) {
        max(0.90f, 1f - 10f / (maxSizePx / density))
    } else {
        1f
    }
    val scale by animateFloatAsState(
        targetValue = targetScale,
        animationSpec = animSpec,
        label = "folme_card_scale"
    )
    return this
        .onSizeChanged { maxSizePxHolder[0] = max(it.width, it.height).toFloat() }
        .graphicsLayer {
            val factor = if (animated) scale else 1f
            scaleX = factor
            scaleY = factor
        }
}

internal class ScrollBoundaryFeedback(
    private val thresholdPx: Float,
    private val rearmDistancePx: Float
) {
    private var userMotion = false
    private var travelled = false
    private var travelledDistance = 0f
    private var edge = 0f
    private var away = 0f
    private var remainder = 0f

    fun scroll(consumedY: Float, availableY: Float, userInput: Boolean): Boolean {
        if (userInput && (consumedY != 0f || availableY != 0f)) userMotion = true
        if (!userMotion) return false
        if (consumedY != 0f) {
            travelledDistance += abs(consumedY)
            if (travelledDistance >= thresholdPx) travelled = true
        }
        if (edge != 0f && consumedY.sign == -edge) {
            away += abs(consumedY)
            if (away >= rearmDistancePx) {
                edge = 0f
                away = 0f
            }
        } else if (consumedY.sign == edge) {
            away = 0f
        }
        if (availableY == 0f) {
            remainder = 0f
            return false
        }
        if (availableY.sign != remainder.sign) remainder = 0f
        remainder += availableY
        if (!travelled || abs(remainder) < thresholdPx || availableY.sign == edge) return false
        edge = availableY.sign
        away = 0f
        remainder = 0f
        return true
    }

    fun finish() {
        userMotion = false
        travelled = false
        travelledDistance = 0f
        remainder = 0f
    }
}

@Composable
fun Modifier.scrollBoundaryHaptics(
    headerOffset: (() -> Float)? = null,
    onBoundaryHit: () -> Unit
): Modifier {
    val density = LocalDensity.current
    val currentHeaderOffset = rememberUpdatedState(headerOffset)
    val currentOnBoundaryHit = rememberUpdatedState(onBoundaryHit)
    val tracker = remember(density) {
        with(density) {
            ScrollBoundaryFeedback(
                thresholdPx = 4.dp.toPx(),
                rearmDistancePx = 24.dp.toPx()
            )
        }
    }
    val connection = remember(tracker) {
        object : NestedScrollConnection {
            private var headerBefore = 0f

            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                headerBefore = currentHeaderOffset.value?.invoke() ?: 0f
                return Offset.Zero
            }

            override fun onPostScroll(
                consumed: Offset,
                available: Offset,
                source: NestedScrollSource
            ): Offset {
                val headerDelta = (currentHeaderOffset.value?.invoke() ?: 0f) - headerBefore
                val travelledY = if (abs(headerDelta) > abs(consumed.y)) headerDelta else consumed.y
                val hit = tracker.scroll(
                    consumedY = travelledY,
                    availableY = available.y,
                    userInput = source == NestedScrollSource.UserInput
                )
                if (hit) currentOnBoundaryHit.value()
                return Offset.Zero
            }

            override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
                tracker.finish()
                return Velocity.Zero
            }
        }
    }
    return this.nestedScroll(connection)
}

@Composable
fun StartupReveal(content: @Composable () -> Unit) {
    val reduceMotion = rememberAnimatorDurationScale() <= 0f
    val progress = remember { Animatable(if (reduceMotion) 1f else 0f) }
    val showOverlay by remember { derivedStateOf { progress.value < 1f } }
    LaunchedEffect(reduceMotion) {
        if (reduceMotion) {
            progress.snapTo(1f)
        } else if (progress.value < 1f) {
            withFrameNanos { }
            progress.animateTo(
                targetValue = 1f,
                animationSpec = tween(
                    durationMillis = 280,
                    easing = CubicBezierEasing(0.22f, 0.61f, 0.36f, 1f)
                )
            )
        }
    }
    Box(modifier = Modifier.fillMaxSize()) {
        content()
        if (showOverlay) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer { alpha = (1f - progress.value).coerceIn(0f, 1f) }
                    .background(MiuixTheme.colorScheme.surface)
            )
        }
    }
}
