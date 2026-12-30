package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

enum class DapThemeMode(val label: String) {
    OBSIDIAN("Obsidian"),
    OLED_BLACK("OLED"),
    WARM_PAPER("Paper"),
}

@Immutable
data class ToneExtendedColors(
    val hairline: Color,
    val signalOk: Color,
    val signalWarn: Color,
    val activeAccent: Color,
    val lyricsActive: Color,
    val lyricsInactive: Color,
    val scrimDark: Color,
    val frostedCard: Color,
    val isDark: Boolean,
)

val LocalToneColors = staticCompositionLocalOf {
    ToneExtendedColors(
        hairline = HairlineDark,
        signalOk = SignalEmerald,
        signalWarn = SignalCoral,
        activeAccent = ChampagneAmber,
        lyricsActive = AlabasterWhite,
        lyricsInactive = TitaniumMuted,
        scrimDark = Color(0xCC060608),
        frostedCard = Color(0x66121216),
        isDark = true,
    )
}

private val ObsidianColorScheme = darkColorScheme(
    primary = AlabasterWhite,
    onPrimary = ObsidianBg,
    primaryContainer = ChampagneAmberDim,
    onPrimaryContainer = ChampagneAmber,
    secondary = ChampagneAmber,
    onSecondary = ObsidianBg,
    secondaryContainer = DeckSurfaceBright,
    onSecondaryContainer = AlabasterWhite,
    tertiary = SignalEmerald,
    onTertiary = ObsidianBg,
    background = ObsidianBg,
    onBackground = AlabasterWhite,
    surface = DeckSurface,
    onSurface = AlabasterWhite,
    surfaceVariant = DeckSurfaceHigh,
    onSurfaceVariant = TitaniumMuted,
    outline = HairlineDark,
    outlineVariant = Color(0xFF1D1D23),
)

private val OledColorScheme = darkColorScheme(
    primary = AlabasterWhite,
    onPrimary = OledBlack,
    primaryContainer = Color(0xFF2E2417),
    onPrimaryContainer = ChampagneAmber,
    secondary = ChampagneAmber,
    onSecondary = OledBlack,
    secondaryContainer = Color(0xFF16161A),
    onSecondaryContainer = AlabasterWhite,
    tertiary = SignalEmerald,
    onTertiary = OledBlack,
    background = OledBlack,
    onBackground = AlabasterWhite,
    surface = Color(0xFF0A0A0C),
    onSurface = AlabasterWhite,
    surfaceVariant = Color(0xFF141418),
    onSurfaceVariant = TitaniumMuted,
    outline = Color(0xFF1F1F25),
    outlineVariant = Color(0xFF141418),
)

private val PaperColorScheme = lightColorScheme(
    primary = PaperInk,
    onPrimary = PaperBg,
    primaryContainer = Color(0xFFDCD2BF),
    onPrimaryContainer = Color(0xFF5D4219),
    secondary = Color(0xFF9C6D27),
    onSecondary = PaperBg,
    secondaryContainer = PaperSurfaceHigh,
    onSecondaryContainer = PaperInk,
    tertiary = Color(0xFF2E7855),
    onTertiary = PaperBg,
    background = PaperBg,
    onBackground = PaperInk,
    surface = PaperSurface,
    onSurface = PaperInk,
    surfaceVariant = PaperSurfaceHigh,
    onSurfaceVariant = PaperInkMuted,
    outline = PaperHairline,
    outlineVariant = Color(0xFFD9D3C4),
)

private val ToneShapes = Shapes(
    extraSmall = RoundedCornerShape(4.dp),
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

@Composable
fun ToneDeskTheme(
    mode: DapThemeMode = DapThemeMode.OBSIDIAN,
    content: @Composable () -> Unit,
) {
    val colorScheme = when (mode) {
        DapThemeMode.OBSIDIAN -> ObsidianColorScheme
        DapThemeMode.OLED_BLACK -> OledColorScheme
        DapThemeMode.WARM_PAPER -> PaperColorScheme
    }

    val extendedColors = when (mode) {
        DapThemeMode.OBSIDIAN -> ToneExtendedColors(
            hairline = HairlineDark,
            signalOk = SignalEmerald,
            signalWarn = SignalCoral,
            activeAccent = ChampagneAmber,
            lyricsActive = AlabasterWhite,
            lyricsInactive = Color(0xFF7D7C86),
            scrimDark = Color(0xCC070709),
            frostedCard = Color(0x73141418),
            isDark = true,
        )
        DapThemeMode.OLED_BLACK -> ToneExtendedColors(
            hairline = Color(0xFF1F1F25),
            signalOk = SignalEmerald,
            signalWarn = SignalCoral,
            activeAccent = ChampagneAmber,
            lyricsActive = AlabasterWhite,
            lyricsInactive = Color(0xFF74737D),
            scrimDark = Color(0xDD000000),
            frostedCard = Color(0x800B0B0D),
            isDark = true,
        )
        DapThemeMode.WARM_PAPER -> ToneExtendedColors(
            hairline = PaperHairline,
            signalOk = Color(0xFF2E7855),
            signalWarn = Color(0xFFB1473E),
            activeAccent = Color(0xFF9C6D27),
            lyricsActive = PaperInk,
            lyricsInactive = PaperInkMuted,
            scrimDark = Color(0xCC070709),
            frostedCard = Color(0x80121216),
            isDark = false,
        )
    }

    CompositionLocalProvider(LocalToneColors provides extendedColors) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = ToneTypography,
            shapes = ToneShapes,
            content = content,
        )
    }
}
