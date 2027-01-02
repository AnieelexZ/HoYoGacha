package com.hoyogacha.app.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

private val TabLeadingSpringSpec: SpringSpec<Float> =
    AppMotionSpecs.TabLeadingSpring.toSpringSpec(visibilityThreshold = 0.001f)
private val TabTrailingSpringSpec: SpringSpec<Float> =
    AppMotionSpecs.TabTrailingSpring.toSpringSpec(visibilityThreshold = 0.001f)
private val TabTextColorSpringSpec: SpringSpec<Color> =
    FolmeSpring(damping = 0.92f, response = 0.35f).toSpringSpec()

@Composable
fun JellyTabRow(
    tabs: List<String>,
    selectedTabIndex: Int,
    onTabSelected: (Int) -> Unit,
    modifier: Modifier = Modifier,
    withContour: Boolean = false
) {
    if (tabs.isEmpty()) return

    val safeIndex = selectedTabIndex.coerceIn(0, tabs.lastIndex)
    val reduceMotion = rememberAnimatorDurationScale() <= 0f
    val isDark = isSystemInDarkTheme()

    // Track previous selection synchronously during composition so leading/trailing springs
    // adopt the exact switch direction on the first frame without extra recompositions.
    val previousIndexHolder = remember { IntArray(1) { safeIndex } }
    val movingRightHolder = remember { BooleanArray(1) { true } }
    if (safeIndex != previousIndexHolder[0]) {
        movingRightHolder[0] = safeIndex > previousIndexHolder[0]
        previousIndexHolder[0] = safeIndex
    }
    val movingRight = movingRightHolder[0]

    val startSpec: AnimationSpec<Float> = when {
        reduceMotion -> snap()
        movingRight -> TabTrailingSpringSpec
        else -> TabLeadingSpringSpec
    }
    val endSpec: AnimationSpec<Float> = when {
        reduceMotion -> snap()
        movingRight -> TabLeadingSpringSpec
        else -> TabTrailingSpringSpec
    }

    // Keep as State<Float> and read .value only inside drawBehind for zero recomposition / relayout
    val indicatorStartState = animateFloatAsState(
        targetValue = safeIndex.toFloat(),
        animationSpec = startSpec,
        label = "jelly_tab_start"
    )
    val indicatorEndState = animateFloatAsState(
        targetValue = (safeIndex + 1).toFloat(),
        animationSpec = endSpec,
        label = "jelly_tab_end"
    )

    val outerRadius = if (withContour) 14.dp else 12.dp
    val pillRadius = outerRadius - 3.dp
    val outerShape = remember(outerRadius) { RoundedCornerShape(outerRadius) }
    val tabShape = remember(pillRadius) { RoundedCornerShape(pillRadius) }

    val containerColor = MiuixTheme.colorScheme.surfaceContainer
    val contourColor = MiuixTheme.colorScheme.outline.copy(alpha = 0.25f)
    val pillColor = MiuixTheme.colorScheme.surface
    val pillLightBorderColor = MiuixTheme.colorScheme.outline.copy(alpha = 0.14f)
    val textColorSpec: AnimationSpec<Color> = if (reduceMotion) snap() else TabTextColorSpringSpec

    Row(
        modifier = modifier
            .height(40.dp)
            .clip(outerShape)
            .background(containerColor)
            .then(
                if (withContour) {
                    Modifier.border(width = 1.dp, color = contourColor, shape = outerShape)
                } else {
                    Modifier
                }
            )
            .drawBehind {
                val tabCount = tabs.size.coerceAtLeast(1)
                val insetPx = 3.dp.toPx()
                val pillCornerPx = pillRadius.toPx()
                val strokeWidthPx = 0.5.dp.toPx()
                val availableWidth = (size.width - insetPx * 2f).coerceAtLeast(0f)
                val slotWidth = availableWidth / tabCount
                val rawStart = indicatorStartState.value
                val rawEnd = indicatorEndState.value
                val clampedStart = minOf(rawStart, rawEnd).coerceIn(0f, tabCount.toFloat())
                val clampedEnd = maxOf(rawStart, rawEnd).coerceIn(0f, tabCount.toFloat())
                val pillLeft = insetPx + clampedStart * slotWidth
                val pillWidth = ((clampedEnd - clampedStart) * slotWidth).coerceAtLeast(0f)
                val pillHeight = (size.height - insetPx * 2f).coerceAtLeast(0f)

                if (pillWidth > 0f && pillHeight > 0f) {
                    val topLeft = Offset(pillLeft, insetPx)
                    val pillSize = Size(pillWidth, pillHeight)
                    val cornerRadius = CornerRadius(pillCornerPx, pillCornerPx)
                    drawRoundRect(
                        color = pillColor,
                        topLeft = topLeft,
                        size = pillSize,
                        cornerRadius = cornerRadius
                    )
                    if (!isDark) {
                        drawRoundRect(
                            color = pillLightBorderColor,
                            topLeft = topLeft,
                            size = pillSize,
                            cornerRadius = cornerRadius,
                            style = Stroke(width = strokeWidthPx)
                        )
                    }
                }
            }
            .padding(3.dp)
            .selectableGroup(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        tabs.forEachIndexed { index, label ->
            val isSelected = index == safeIndex
            val textColor by animateColorAsState(
                targetValue = if (isSelected) {
                    MiuixTheme.colorScheme.onSurface
                } else {
                    MiuixTheme.colorScheme.onSurfaceVariantSummary
                },
                animationSpec = textColorSpec,
                label = "jelly_tab_text_$index"
            )
            val interactionSource = remember(index) { MutableInteractionSource() }

            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .clip(tabShape)
                    .selectable(
                        selected = isSelected,
                        interactionSource = interactionSource,
                        indication = null,
                        role = Role.Tab,
                        onClick = { onTabSelected(index) }
                    ),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = label,
                    style = MiuixTheme.textStyles.body2,
                    fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                    color = textColor,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}
