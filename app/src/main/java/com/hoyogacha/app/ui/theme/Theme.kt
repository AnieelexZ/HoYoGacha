package com.hoyogacha.app.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import com.hoyogacha.app.model.GameType
import top.yukonga.miuix.kmp.theme.ColorSchemeMode
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.theme.ThemeColorSpec
import top.yukonga.miuix.kmp.theme.ThemeController
import top.yukonga.miuix.kmp.theme.ThemePaletteStyle
import top.yukonga.miuix.kmp.theme.darkColorScheme
import top.yukonga.miuix.kmp.theme.lightColorScheme

object GachaColors {
    // Rarity accents
    val HighRankGold = Color(0xFFE09F24)
    val HighRankGoldBg = Color(0x1EE09F24)
    val MidRankPurple = Color(0xFF8B5CF6)
    val MidRankPurpleBg = Color(0x1C8B5CF6)
    val LowRankBlue = Color(0xFF3482FF)
    val LowRankBlueBg = Color(0x1A3482FF)

    // Pity luck colors (HyperOS crisp semantic tones)
    val LuckyGreen = Color(0xFF1DB96E)
    val NormalAmber = Color(0xFFEB9817)
    val UnluckyCoral = Color(0xFFEF4A4A)

    // HyperOS root accent
    val HyperBlue = Color(0xFF3482FF)

    // Banner status badges
    val OffBannerRed = Color(0xFFE54545)
    val GuaranteedTeal = Color(0xFF0E9F8B)
    val HistoryNeutralGray = Color(0xFF8E96A4)

    // HyperOS per-game accent colors (used locally on badges/KPIs without rebuilding root theme)
    fun gameAccent(game: GameType): Color = when (game) {
        GameType.GENSHIN -> Color(0xFF3482FF)   // HyperOS Blue
        GameType.STAR_RAIL -> Color(0xFF6B5CE7) // Astral Violet
        GameType.ZZZ -> Color(0xFFFF6900)       // HyperOS / ZZZ Vibrant Orange
    }
}

@Composable
fun HoYoGachaTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    // Keep a single stable ThemeController across game switches so Miuix glass shaders
    // and the entire UI tree never recompose/rebuild on game switch
    val controller = remember(darkTheme) {
        ThemeController(
            colorSchemeMode = if (darkTheme) ColorSchemeMode.Dark else ColorSchemeMode.Light,
            lightColors = lightColorScheme(primary = GachaColors.HyperBlue),
            darkColors = darkColorScheme(primary = GachaColors.HyperBlue),
            keyColor = GachaColors.HyperBlue,
            colorSpec = ThemeColorSpec.Spec2025,
            paletteStyle = ThemePaletteStyle.Cmf
        )
    }

    MiuixTheme(
        controller = controller,
        content = content
    )
}
