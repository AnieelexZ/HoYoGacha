package com.hoyogacha.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.hoyogacha.app.ui.theme.GachaColors
import top.yukonga.miuix.kmp.basic.Text

private val HighRankBrush = Brush.linearGradient(listOf(Color(0xFFF3C669), Color(0xFFB7791F)))
private val MidRankBrush = Brush.linearGradient(listOf(Color(0xFFA98BFF), Color(0xFF6B46C1)))
private val LowRankBrush = Brush.linearGradient(listOf(Color(0xFF6BA8FF), Color(0xFF2B6CB0)))

@Composable
fun ItemAvatar(
    name: String,
    iconUrl: String?,
    isHighRank: Boolean,
    isMidRank: Boolean,
    size: Dp = 42.dp,
    isCapturingRadiance: Boolean = false,
    modifier: Modifier = Modifier
) {
    val borderColor = when {
        isHighRank && isCapturingRadiance -> GachaColors.CapturingRadianceViolet
        isHighRank -> GachaColors.HighRankGold
        isMidRank -> GachaColors.MidRankPurple
        else -> GachaColors.LowRankBlue
    }
    val backgroundBrush = when {
        isHighRank && isCapturingRadiance -> GachaColors.CapturingRadianceBrush
        isHighRank -> HighRankBrush
        isMidRank -> MidRankBrush
        else -> LowRankBrush
    }
    val shape = remember(size) { RoundedCornerShape(size * 0.28f) }
    val initial = remember(name) { name.trim().firstOrNull()?.toString() ?: "?" }
    val context = LocalContext.current
    val sizePx = with(LocalDensity.current) { size.roundToPx().coerceAtLeast(1) }
    var loadSucceeded by remember(iconUrl) { mutableStateOf(false) }
    val imageRequest = remember(context, iconUrl, sizePx) {
        if (iconUrl.isNullOrBlank()) {
            null
        } else {
            ImageRequest.Builder(context)
                .data(iconUrl)
                .size(sizePx)
                .crossfade(false)
                .build()
        }
    }

    Box(
        modifier = modifier
            .size(size)
            .clip(shape)
            .background(backgroundBrush)
            .border(width = 1.2.dp, color = borderColor.copy(alpha = 0.75f), shape = shape),
        contentAlignment = Alignment.Center
    ) {
        if (imageRequest == null || !loadSucceeded) {
            MonogramFallback(initial = initial, size = size)
        }
        if (imageRequest != null) {
            AsyncImage(
                model = imageRequest,
                contentDescription = name,
                contentScale = ContentScale.Crop,
                onSuccess = { loadSucceeded = true },
                onError = { loadSucceeded = false },
                modifier = Modifier.fillMaxSize()
            )
        }
    }
}

@Composable
private fun MonogramFallback(
    initial: String,
    size: Dp
) {
    Text(
        text = initial,
        fontSize = (size.value * 0.40f).sp,
        fontWeight = FontWeight.Bold,
        color = Color.White
    )
}
