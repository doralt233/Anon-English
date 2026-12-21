package com.anonenglish.app.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.material3.Typography
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import com.anonenglish.app.R
import com.anonenglish.app.model.Style

import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.text.font.FontVariation

const val SYSTEM_FACE = 2

data class ReadingStyle(val face: Int = SYSTEM_FACE, val ink: Int = 0, val size: Int = 100,
    val customCountdownFace: Boolean = face != SYSTEM_FACE)
val LocalCustomCountdownFace = staticCompositionLocalOf { false }
val inkOptions = listOf("主题色" to 0L, "墨黑" to 0xFF202124, "海蓝" to 0xFF193957,
    "松绿" to 0xFF175244, "葡萄紫" to 0xFF563867, "栗棕" to 0xFF603A2C)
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
val AccentColor: Color @Composable get() = MaterialTheme.colorScheme.primary
val SoftAccent: Color @Composable get() = MaterialTheme.colorScheme.primaryContainer
val Muted: Color @Composable get() = MaterialTheme.colorScheme.onSurfaceVariant
val Track: Color @Composable get() = if (LocalPink.current) Color(0xFFF6E6EF) else Color(0xFFE9F1EF)
val Line: Color @Composable get() = MaterialTheme.colorScheme.outlineVariant

@Composable
fun AppTheme(style: Style, reading: ReadingStyle = ReadingStyle(), content: @Composable () -> Unit) {
    val pink = style == Style.PINK
    val primary = if (pink) Color(0xFFC33774) else Color(0xFF007C68)
    val wash = if (pink) Color(0xFFFFE2EF) else Color(0xFFDEFAEF)
    val type = remember(reading.face) {
        typography(when (reading.face) {
            0 -> family(R.font.notosanssc)
            1 -> family(R.font.notoserifsc)
            else -> FontFamily.Default
        })
    }
    val display = LocalDensity.current
    val ink = if (reading.ink != 0) Color(inkOptions[reading.ink].second) else if (pink) Color(0xFF40263A) else Color(0xFF152F2B)
    val colors = lightColorScheme(
        primary = primary, onPrimary = Color.White, primaryContainer = wash,
        onPrimaryContainer = if (pink) Color(0xFF852651) else Color(0xFF005244),
        secondary = primary, secondaryContainer = wash, onSecondaryContainer = ink,
        background = if (pink) Color(0xFFFFF6FA) else Color(0xFFF6F8FA),
        onBackground = ink, surface = Color.White, onSurface = ink,
        surfaceTint = Color.Transparent, surfaceContainerHigh = Color.White,
        onSurfaceVariant = if (pink) Color(0xFF806575) else Color(0xFF60736F),
        outlineVariant = if (pink) Color(0xFFF3E3EC) else Color(0xFFEBF0F0)
    )
    androidx.compose.runtime.CompositionLocalProvider(LocalPink provides pink,
        LocalCustomCountdownFace provides reading.customCountdownFace,
        LocalDensity provides Density(display.density, display.fontScale * reading.size / 100f)) {
        MaterialTheme(colorScheme = colors, typography = type) {
            ProvideTextStyle(type.bodyLarge, content = content)
        }
    }
}
