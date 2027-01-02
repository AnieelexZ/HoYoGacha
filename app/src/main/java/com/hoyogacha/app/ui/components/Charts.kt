package com.hoyogacha.app.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.hoyogacha.app.model.GameType
import com.hoyogacha.app.model.HighRankPull
import com.hoyogacha.app.ui.theme.GachaColors
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme
import java.util.Locale

fun TextStyle.tabularNumbers(): TextStyle = copy(fontFeatureSettings = "tnum")

internal val TabularNumbersTextStyle = TextStyle(fontFeatureSettings = "tnum")

@Composable
fun HyperPillChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val haptics = rememberAppHaptics()
    val interaction = remember { MutableInteractionSource() }
    val bgColor = if (selected) {
        MiuixTheme.colorScheme.primary
    } else {
        MiuixTheme.colorScheme.secondaryContainer
    }
    val textColor = if (selected) {
        MiuixTheme.colorScheme.onPrimary
    } else {
        MiuixTheme.colorScheme.onSecondaryContainer
    }

    Box(
        modifier = modifier
            .folmePress(interaction, PressStyle.Card)
            .clip(RoundedCornerShape(50))
            .background(bgColor)
            .clickable(interactionSource = interaction, indication = null) {
                haptics.tick()
                onClick()
            }
            .padding(horizontal = 14.dp, vertical = 7.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            fontSize = 13.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            color = textColor,
            maxLines = 1
        )
    }
}

@Composable
fun RarityDonutChart(
    game: GameType,
    highCount: Int,
    midCount: Int,
    lowCount: Int,
    unknownNonHighCount: Int = 0,
    modifier: Modifier = Modifier
) {
    val reduceMotion = rememberAnimatorDurationScale() <= 0f
    val safeUnknown = unknownNonHighCount.coerceAtLeast(0)
    val sum = highCount + midCount + lowCount + safeUnknown
    val total = sum.coerceAtLeast(1)
    val highFraction = highCount.toFloat() / total.toFloat()
    val midFraction = midCount.toFloat() / total.toFloat()
    val lowFraction = lowCount.toFloat() / total.toFloat()
    val unknownFraction = safeUnknown.toFloat() / total.toFloat()
    val trackColor = MiuixTheme.colorScheme.secondaryContainer

    val reveal = remember { Animatable(if (reduceMotion) 1f else 0f) }
    LaunchedEffect(Unit) {
        if (!reduceMotion && reveal.value < 1f) {
            reveal.animateTo(1f, AppMotionSpecs.ContentSpring)
        }
    }
    LaunchedEffect(reduceMotion) {
        if (reduceMotion && reveal.value < 1f) {
            reveal.snapTo(1f)
        }
    }

    val fractionSpec = if (reduceMotion) snap() else AppMotionSpecs.ContentSpring
    val animHighFraction by animateFloatAsState(
        targetValue = highFraction,
        animationSpec = fractionSpec,
        label = "donut_high"
    )
    val animMidFraction by animateFloatAsState(
        targetValue = midFraction,
        animationSpec = fractionSpec,
        label = "donut_mid"
    )
    val animLowFraction by animateFloatAsState(
        targetValue = lowFraction,
        animationSpec = fractionSpec,
        label = "donut_low"
    )
    val animUnknownFraction by animateFloatAsState(
        targetValue = unknownFraction,
        animationSpec = fractionSpec,
        label = "donut_unknown"
    )

    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(20.dp)
    ) {
        Box(
            modifier = Modifier.size(124.dp),
            contentAlignment = Alignment.Center
        ) {
            Canvas(modifier = Modifier.size(124.dp)) {
                val strokeWidth = 18.dp.toPx()
                val arcSize = Size(size.width - strokeWidth, size.height - strokeWidth)
                val topLeft = Offset(strokeWidth / 2f, strokeWidth / 2f)
                val arcStyle = Stroke(width = strokeWidth, cap = StrokeCap.Butt)

                drawArc(
                    color = trackColor,
                    startAngle = 0f,
                    sweepAngle = 360f,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = Stroke(width = strokeWidth)
                )

                val revealFactor = reveal.value.coerceIn(0f, 1f)
                val highSweep = animHighFraction.coerceIn(0f, 1f) * 360f * revealFactor
                val midSweep = animMidFraction.coerceIn(0f, 1f) * 360f * revealFactor
                val lowSweep = animLowFraction.coerceIn(0f, 1f) * 360f * revealFactor
                val unknownSweep = animUnknownFraction.coerceIn(0f, 1f) * 360f * revealFactor

                var startAngle = -90f
                if (highSweep > 0.5f) {
                    drawArc(
                        color = GachaColors.HighRankGold,
                        startAngle = startAngle,
                        sweepAngle = highSweep,
                        useCenter = false,
                        topLeft = topLeft,
                        size = arcSize,
                        style = arcStyle
                    )
                    startAngle += highSweep
                }
                if (midSweep > 0.5f) {
                    drawArc(
                        color = GachaColors.MidRankPurple,
                        startAngle = startAngle,
                        sweepAngle = midSweep,
                        useCenter = false,
                        topLeft = topLeft,
                        size = arcSize,
                        style = arcStyle
                    )
                    startAngle += midSweep
                }
                if (lowSweep > 0.5f) {
                    drawArc(
                        color = GachaColors.LowRankBlue,
                        startAngle = startAngle,
                        sweepAngle = lowSweep,
                        useCenter = false,
                        topLeft = topLeft,
                        size = arcSize,
                        style = arcStyle
                    )
                    startAngle += lowSweep
                }
                if (unknownSweep > 0.5f) {
                    drawArc(
                        color = GachaColors.HistoryNeutralGray,
                        startAngle = startAngle,
                        sweepAngle = unknownSweep,
                        useCenter = false,
                        topLeft = topLeft,
                        size = arcSize,
                        style = arcStyle
                    )
                }
            }

            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = "$sum",
                    style = MiuixTheme.textStyles.title3.tabularNumbers(),
                    fontWeight = FontWeight.Bold,
                    color = MiuixTheme.colorScheme.onSurface
                )
                Text(
                    text = "总抽数",
                    style = MiuixTheme.textStyles.footnote1,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                )
            }
        }

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(if (safeUnknown > 0) 8.dp else 10.dp)
        ) {
            RarityLegendRow(
                color = GachaColors.HighRankGold,
                label = game.highRankLabel,
                count = highCount,
                percentage = highFraction * 100f
            )
            RarityLegendRow(
                color = GachaColors.MidRankPurple,
                label = game.midRankLabel,
                count = midCount,
                percentage = midFraction * 100f
            )
            RarityLegendRow(
                color = GachaColors.LowRankBlue,
                label = game.lowRankLabel,
                count = lowCount,
                percentage = lowFraction * 100f
            )
            if (safeUnknown > 0) {
                RarityLegendRow(
                    color = GachaColors.HistoryNeutralGray,
                    label = "历史非${game.highRankLabel.removeSuffix("级")}",
                    count = safeUnknown,
                    percentage = unknownFraction * 100f
                )
            }
        }
    }
}

@Composable
private fun RarityLegendRow(
    color: Color,
    label: String,
    count: Int,
    percentage: Float
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.weight(1f),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(10.dp)
                    .clip(CircleShape)
                    .background(color)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = label,
                style = MiuixTheme.textStyles.body2,
                fontWeight = FontWeight.Medium,
                color = MiuixTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Text(
            text = "$count (${String.format(Locale.US, "%.2f", percentage)}%)",
            style = MiuixTheme.textStyles.footnote1.tabularNumbers(),
            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            maxLines = 1,
            softWrap = false
        )
    }
}

@Composable
fun PityProgressBar(
    currentPity: Int,
    maxPity: Int,
    softPity: Int,
    modifier: Modifier = Modifier
) {
    val reduceMotion = rememberAnimatorDurationScale() <= 0f
    val safeMax = maxPity.coerceAtLeast(1)
    val rawRatio = (currentPity.toFloat() / safeMax.toFloat()).coerceIn(0f, 1f)
    val animRatio by animateFloatAsState(
        targetValue = rawRatio,
        animationSpec = if (reduceMotion) snap() else AppMotionSpecs.ContentSpring,
        label = "pity_progress"
    )
    val softRatio = (softPity.toFloat() / safeMax.toFloat()).coerceIn(0f, 1f)

    val barColor = when {
        currentPity >= softPity -> GachaColors.UnluckyCoral
        currentPity >= (softPity * 0.65f).toInt() -> GachaColors.NormalAmber
        else -> GachaColors.LuckyGreen
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(9.dp)
            .clip(RoundedCornerShape(5.dp))
            .background(MiuixTheme.colorScheme.secondaryContainer)
    ) {
        Canvas(modifier = Modifier.matchParentSize()) {
            drawRect(
                color = barColor,
                size = Size(size.width * animRatio.coerceIn(0f, 1f), size.height)
            )
            if (softPity < maxPity) {
                val markerX = size.width * softRatio
                drawLine(
                    color = Color.White.copy(alpha = 0.85f),
                    start = Offset(markerX, 0f),
                    end = Offset(markerX, size.height),
                    strokeWidth = 2.dp.toPx()
                )
            }
        }
    }
}

@Composable
fun HighRankHorizontalStrip(
    pulls: List<HighRankPull>,
    softPity: Int,
    modifier: Modifier = Modifier
) {
    LazyRow(
        modifier = modifier
            .fillMaxWidth()
            .consumeHorizontalNestedScroll(),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        items(
            items = pulls,
            key = { pull -> pull.recordId.ifBlank { "${pull.itemId}_${pull.name}_${pull.time}_${pull.pityUsed}" } }
        ) { pull ->
            val pityColor = when {
                pull.pityUsed <= (softPity * 0.55f).toInt() -> GachaColors.LuckyGreen
                pull.pityUsed < softPity -> GachaColors.NormalAmber
                else -> GachaColors.UnluckyCoral
            }

            Column(
                modifier = Modifier
                    .width(64.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(MiuixTheme.colorScheme.secondaryContainer.copy(alpha = 0.65f))
                    .padding(horizontal = 5.dp, vertical = 7.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Box(contentAlignment = Alignment.TopEnd) {
                    ItemAvatar(
                        name = pull.name,
                        iconUrl = pull.iconUrl,
                        isHighRank = true,
                        isMidRank = false,
                        size = 42.dp,
                        isCapturingRadiance = pull.isCapturingRadiance
                    )
                    when {
                        pull.isOffBanner -> {
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(5.dp))
                                    .background(GachaColors.OffBannerRed)
                                    .padding(horizontal = 3.dp, vertical = 0.5.dp)
                            ) {
                                Text(
                                    text = "歪",
                                    fontSize = 9.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = Color.White
                                )
                            }
                        }

                        pull.isGuaranteed -> {
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(5.dp))
                                    .background(GachaColors.GuaranteedTeal)
                                    .padding(horizontal = 3.dp, vertical = 0.5.dp)
                            ) {
                                Text(
                                    text = "保",
                                    fontSize = 9.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = Color.White
                                )
                            }
                        }
                    }
                }
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = pull.name,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                    color = MiuixTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(2.dp))
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(pityColor.copy(alpha = 0.16f))
                        .padding(horizontal = 5.dp, vertical = 1.dp)
                ) {
                    Text(
                        text = "${pull.pityUsed}抽",
                        style = TabularNumbersTextStyle,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        color = pityColor,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

@Composable
fun PityHistoryBarChart(
    pulls: List<HighRankPull>,
    maxPity: Int,
    softPity: Int,
    modifier: Modifier = Modifier,
    reserveWideBadgeColumn: Boolean = pulls.any { it.isCapturingRadiance }
) {
    val reduceMotion = rememberAnimatorDurationScale() <= 0f
    val reveal = remember { Animatable(if (reduceMotion) 1f else 0f) }
    LaunchedEffect(Unit) {
        if (!reduceMotion && reveal.value < 1f) {
            reveal.animateTo(1f, AppMotionSpecs.ContentSpring)
        }
    }
    LaunchedEffect(reduceMotion) {
        if (reduceMotion && reveal.value < 1f) {
            reveal.snapTo(1f)
        }
    }

    val safeMax = maxPity.coerceAtLeast(1)
    val badgeColumnMinWidth = if (reserveWideBadgeColumn) 58.dp else 46.dp
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(9.dp)
    ) {
        pulls.forEachIndexed { index, pull ->
            val ratio = (pull.pityUsed.toFloat() / safeMax.toFloat()).coerceIn(0.06f, 1f)
            val barColor = when {
                pull.pityUsed <= (softPity * 0.55f).toInt() -> GachaColors.LuckyGreen
                pull.pityUsed < softPity -> GachaColors.NormalAmber
                else -> GachaColors.UnluckyCoral
            }
            val externalCountColor = if (pull.isCapturingRadiance) {
                GachaColors.CapturingRadianceViolet
            } else {
                barColor
            }
            // Subtle capped stagger across the first 8 rows without dragging out large lists
            val staggerStart = index.coerceAtMost(8) * 0.03f

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                ItemAvatar(
                    name = pull.name,
                    iconUrl = pull.iconUrl,
                    isHighRank = true,
                    isMidRank = false,
                    size = 28.dp,
                    isCapturingRadiance = pull.isCapturingRadiance
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = pull.name,
                    style = MiuixTheme.textStyles.footnote1,
                    fontWeight = FontWeight.Medium,
                    color = MiuixTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.width(72.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 18.dp)
                        .clip(RoundedCornerShape(9.dp))
                        .background(MiuixTheme.colorScheme.secondaryContainer),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(ratio)
                            .heightIn(min = 18.dp)
                            .drawBehind {
                                val progress = ((reveal.value - staggerStart) / (1f - staggerStart))
                                    .coerceIn(0f, 1f)
                                val barWidth = size.width * progress
                                if (barWidth > 0f) {
                                    val radius = size.height / 2f
                                    if (pull.isCapturingRadiance) {
                                        drawRoundRect(
                                            brush = GachaColors.CapturingRadianceBrush,
                                            size = Size(barWidth, size.height),
                                            cornerRadius = CornerRadius(radius, radius)
                                        )
                                    } else {
                                        drawRoundRect(
                                            color = barColor,
                                            size = Size(barWidth, size.height),
                                            cornerRadius = CornerRadius(radius, radius)
                                        )
                                    }
                                }
                            },
                        contentAlignment = Alignment.CenterEnd
                    ) {
                        if (ratio > 0.22f) {
                            Text(
                                text = "${pull.pityUsed}",
                                style = TabularNumbersTextStyle,
                                fontSize = 11.sp,
                                color = Color.White,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                modifier = Modifier.padding(end = 6.dp)
                            )
                        }
                    }
                    if (ratio <= 0.22f) {
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "${pull.pityUsed}",
                            style = TabularNumbersTextStyle,
                            fontSize = 11.sp,
                            color = externalCountColor,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1
                        )
                    }
                }
                Spacer(modifier = Modifier.width(6.dp))
                Box(
                    modifier = Modifier.widthIn(min = badgeColumnMinWidth),
                    contentAlignment = Alignment.CenterEnd
                ) {
                    when {
                        pull.isOffBanner -> MiniBadge("歪", GachaColors.OffBannerRed)
                        pull.isCapturingRadiance -> MiniBadge("捕获明光", GachaColors.CapturingRadianceViolet)
                        pull.isGuaranteed -> MiniBadge("大保底", GachaColors.GuaranteedTeal)
                    }
                }
            }
        }
    }
}

@Composable
fun MiniBadge(text: String, color: Color) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(color.copy(alpha = 0.14f))
            .padding(horizontal = 6.dp, vertical = 2.dp)
    ) {
        Text(
            text = text,
            fontSize = 11.sp,
            color = color,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            softWrap = false
        )
    }
}
