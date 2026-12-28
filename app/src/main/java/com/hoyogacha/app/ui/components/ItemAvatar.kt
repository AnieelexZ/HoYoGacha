package com.hoyogacha.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.SubcomposeAsyncImage
import coil.request.ImageRequest
import com.hoyogacha.app.ui.theme.GachaColors
import top.yukonga.miuix.kmp.basic.Text

@Composable
fun ItemAvatar(
    name: String,
    iconUrl: String?,
    isHighRank: Boolean,
    isMidRank: Boolean,
    size: Dp = 42.dp,
    modifier: Modifier = Modifier
) {
    val borderColor = when {
        isHighRank -> GachaColors.HighRankGold
        isMidRank -> GachaColors.MidRankPurple
        else -> GachaColors.LowRankBlue
    }
    val gradientColors = when {
        isHighRank -> listOf(Color(0xFFF3C669), Color(0xFFB7791F))
        isMidRank -> listOf(Color(0xFFA98BFF), Color(0xFF6B46C1))
        else -> listOf(Color(0xFF6BA8FF), Color(0xFF2B6CB0))
    }
    val shape = RoundedCornerShape(size * 0.28f)
    val initial = name.trim().firstOrNull()?.toString() ?: "?"

    Box(
        modifier = modifier
            .size(size)
            .clip(shape)
            .background(Brush.linearGradient(gradientColors))
            .border(width = 1.2.dp, color = borderColor.copy(alpha = 0.75f), shape = shape),
        contentAlignment = Alignment.Center
    ) {
        if (!iconUrl.isNullOrBlank()) {
            SubcomposeAsyncImage(
                model = ImageRequest.Builder(LocalContext.current)
                    .data(iconUrl)
                    .crossfade(true)
                    .build(),
                contentDescription = name,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
                loading = {
                    MonogramFallback(initial = initial, size = size)
                },
                error = {
                    MonogramFallback(initial = initial, size = size)
                }
            )
        } else {
            MonogramFallback(initial = initial, size = size)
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
