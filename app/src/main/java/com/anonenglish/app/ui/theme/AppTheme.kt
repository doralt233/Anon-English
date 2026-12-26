package com.anonenglish.app.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.anonenglish.app.R
import com.anonenglish.app.model.Style
import com.anonenglish.app.model.ThemeMode

val AppShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

const val SYSTEM_FACE = 2

data class ReadingStyle(
    val face: Int = SYSTEM_FACE,
    val ink: Int = 0,
    val size: Int = 100,
    val customCountdownFace: Boolean = face != SYSTEM_FACE
)

val LocalCustomCountdownFace = staticCompositionLocalOf { false }
val inkOptions = listOf(
    "主题色" to 0L,
    "墨黑" to 0xFF202124,
    "海蓝" to 0xFF193957,
    "松绿" to 0xFF175244,
    "葡萄紫" to 0xFF563867,
    "栗棕" to 0xFF603A2C
)
val darkInkOptions = listOf(
    0L,
    0xFFEBE8EE,
    0xFFBBD9F7,
    0xFFB5E8D8,
    0xFFDFC7F2,
    0xFFEBD0C0
)

fun resolveInkColor(index: Int, dark: Boolean, defaultOnSurface: Color): Color {
    val safe = index.coerceIn(0, inkOptions.lastIndex)
    if (safe == 0) return defaultOnSurface
    return Color(if (dark) darkInkOptions[safe] else inkOptions[safe].second)
}
val faceOptions = listOf("Noto 黑体", "Noto 宋体", "系统字体")

@OptIn(androidx.compose.ui.text.ExperimentalTextApi::class)
private fun family(res: Int) = FontFamily(*listOf(400, 500, 600, 700, 800).map {
    Font(res, weight = FontWeight(it), variationSettings = FontVariation.Settings(FontVariation.weight(it)))
}.toTypedArray())

private val baseTypography = Typography()
private fun typography(font: FontFamily) = Typography(
    displayLarge = baseTypography.displayLarge.copy(fontFamily = font),
    displayMedium = baseTypography.displayMedium.copy(fontFamily = font),
    displaySmall = baseTypography.displaySmall.copy(fontFamily = font),
    headlineLarge = baseTypography.headlineLarge.copy(fontFamily = font),
    headlineMedium = baseTypography.headlineMedium.copy(fontFamily = font),
    headlineSmall = baseTypography.headlineSmall.copy(fontFamily = font),
    titleLarge = baseTypography.titleLarge.copy(fontFamily = font),
    titleMedium = baseTypography.titleMedium.copy(fontFamily = font),
    titleSmall = baseTypography.titleSmall.copy(fontFamily = font),
    bodyLarge = baseTypography.bodyLarge.copy(fontFamily = font),
    bodyMedium = baseTypography.bodyMedium.copy(fontFamily = font),
    bodySmall = baseTypography.bodySmall.copy(fontFamily = font),
    labelLarge = baseTypography.labelLarge.copy(fontFamily = font),
    labelMedium = baseTypography.labelMedium.copy(fontFamily = font),
    labelSmall = baseTypography.labelSmall.copy(fontFamily = font)
)

val LocalPink = staticCompositionLocalOf { false }
val LocalDark = staticCompositionLocalOf { false }

val AccentColor: Color @Composable get() = MaterialTheme.colorScheme.primary
val SoftAccent: Color @Composable get() = MaterialTheme.colorScheme.primaryContainer
val Muted: Color @Composable get() = MaterialTheme.colorScheme.onSurfaceVariant
val Line: Color @Composable get() = MaterialTheme.colorScheme.outlineVariant
val CardSurface: Color @Composable get() = MaterialTheme.colorScheme.surface
val CardSubtle: Color @Composable get() = MaterialTheme.colorScheme.surfaceContainerLow

val Track: Color
    @Composable get() = when {
        LocalDark.current && LocalPink.current -> Color(0xFF332530)
        LocalDark.current -> Color(0xFF22302E)
        LocalPink.current -> Color(0xFFF6E6EF)
        else -> Color(0xFFE9F1EF)
    }

val SuccessBg: Color @Composable get() = if (LocalDark.current) Color(0xFF173428) else Color(0xFFE0F7EB)
val SuccessInk: Color @Composable get() = if (LocalDark.current) Color(0xFF74E5B2) else Color(0xFF096847)
val DangerBg: Color @Composable get() = if (LocalDark.current) Color(0xFF3C1D24) else Color(0xFFFFE5EB)
val DangerInk: Color @Composable get() = if (LocalDark.current) Color(0xFFFF8F9B) else Color(0xFFA53142)
val WarningBg: Color @Composable get() = if (LocalDark.current) Color(0xFF3A2D1B) else Color(0xFFFFF5E7)
val WarningInk: Color @Composable get() = if (LocalDark.current) Color(0xFFF7C37A) else Color(0xFF99500C)

@Composable
fun AppTheme(
    style: Style,
    reading: ReadingStyle = ReadingStyle(),
    themeMode: ThemeMode = ThemeMode.SYSTEM,
    content: @Composable () -> Unit
) {
    val pink = style == Style.PINK
    val systemDark = isSystemInDarkTheme()
    val dark = when (themeMode) {
        ThemeMode.SYSTEM -> systemDark
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }
    val type = remember(reading.face) {
        typography(
            when (reading.face) {
                0 -> family(R.font.notosanssc)
                1 -> family(R.font.notoserifsc)
                else -> FontFamily.Default
            }
        )
    }
    val display = LocalDensity.current
    val safeInkIndex = reading.ink.coerceIn(0, inkOptions.lastIndex)
    val ink = if (dark) {
        if (safeInkIndex != 0) Color(darkInkOptions[safeInkIndex])
        else if (pink) Color(0xFFF3E8EE) else Color(0xFFE5F0EE)
    } else {
        if (safeInkIndex != 0) Color(inkOptions[safeInkIndex].second)
        else if (pink) Color(0xFF40263A) else Color(0xFF152F2B)
    }
    val colors = remember(dark, pink, ink) {
        if (dark) {
            val primary = if (pink) Color(0xFFFF9DC4) else Color(0xFF72DBC4)
            val onAccent = if (pink) Color(0xFF48112B) else Color(0xFF00382F)
            val wash = if (pink) Color(0xFF48283B) else Color(0xFF183833)
            val bg = if (pink) Color(0xFF141014) else Color(0xFF0F1514)
            val surface = if (pink) Color(0xFF211A20) else Color(0xFF182120)
            val subtle = if (pink) Color(0xFF2B222A) else Color(0xFF202B29)
            darkColorScheme(
                primary = primary,
                onPrimary = onAccent,
                primaryContainer = wash,
                onPrimaryContainer = if (pink) Color(0xFFFFD0E2) else Color(0xFFB7F3E6),
                secondary = primary,
                onSecondary = onAccent,
                secondaryContainer = wash,
                onSecondaryContainer = ink,
                background = bg,
                onBackground = ink,
                surface = surface,
                onSurface = ink,
                surfaceTint = Color.Transparent,
                surfaceContainerLowest = bg,
                surfaceContainerLow = subtle,
                surfaceContainer = surface,
                surfaceContainerHigh = surface,
                surfaceContainerHighest = subtle,
                onSurfaceVariant = if (pink) Color(0xFFCDB6C4) else Color(0xFFACC9C3),
                outline = if (pink) Color(0xFF594655) else Color(0xFF3C524F),
                outlineVariant = if (pink) Color(0xFF3A2D38) else Color(0xFF283A37)
            )
        } else {
            val primary = if (pink) Color(0xFFB72C68) else Color(0xFF007461)
            val wash = if (pink) Color(0xFFFFE5F0) else Color(0xFFDEF7F0)
            lightColorScheme(
                primary = primary,
                onPrimary = Color.White,
                primaryContainer = wash,
                onPrimaryContainer = if (pink) Color(0xFF83234E) else Color(0xFF005143),
                secondary = primary,
                onSecondary = Color.White,
                secondaryContainer = wash,
                onSecondaryContainer = ink,
                background = if (pink) Color(0xFFFFF6FA) else Color(0xFFF6F8FA),
                onBackground = ink,
                surface = Color.White,
                onSurface = ink,
                surfaceTint = Color.Transparent,
                surfaceContainerLowest = Color.White,
                surfaceContainerLow = if (pink) Color(0xFFFCF4F8) else Color(0xFFF3F7F6),
                surfaceContainer = Color.White,
                surfaceContainerHigh = Color.White,
                surfaceContainerHighest = if (pink) Color(0xFFF7EAF0) else Color(0xFFEAF2F0),
                onSurfaceVariant = if (pink) Color(0xFF735F6B) else Color(0xFF506963),
                outline = if (pink) Color(0xFFD7BECE) else Color(0xFFC1D3CF),
                outlineVariant = if (pink) Color(0xFFF1E0EA) else Color(0xFFE5EEEC)
            )
        }
    }
    val scaledDensity = remember(display, reading.size) {
        Density(display.density, display.fontScale * reading.size / 100f)
    }
    CompositionLocalProvider(
        LocalPink provides pink,
        LocalDark provides dark,
        LocalCustomCountdownFace provides reading.customCountdownFace,
        LocalDensity provides scaledDensity
    ) {
        MaterialTheme(colorScheme = colors, typography = type, shapes = AppShapes) {
            ProvideTextStyle(type.bodyLarge, content = content)
        }
    }
}
