package com.anonenglish.app.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.anonenglish.app.ui.theme.*

object AppTokens {
    val CardRadius = 22.dp
    val InnerRadius = 14.dp
    val ButtonRadius = 16.dp
    val SpaceXS = 4.dp
    val SpaceSM = 8.dp
    val SpaceMD = 12.dp
    val SpaceLG = 16.dp
    val SpaceXL = 20.dp
}

/**
 * Lightweight no-op pressScale kept for source compatibility; native Material 3 ripple handles
 * touch feedback without per-item composed coroutines or graphicsLayer allocations during scrolls.
 */
@Suppress("UNUSED_PARAMETER")
fun Modifier.pressScale(
    interactionSource: InteractionSource,
    pressedScale: Float = 0.975f
): Modifier = this

@Composable
fun withFeedback(action: () -> Unit): () -> Unit {
    val feedback = LocalHapticFeedback.current
    return remember(feedback, action) {
        {
            feedback.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            action()
        }
    }
}

@Composable
fun AppTopBar(
    title: String,
    subtitle: String? = null,
    backLabel: String = "返回",
    backTag: String? = null,
    maxWidth: androidx.compose.ui.unit.Dp = 600.dp,
    back: () -> Unit,
    trailing: (@Composable RowScope.() -> Unit)? = null
) {
    Surface(
        color = MaterialTheme.colorScheme.background,
        tonalElevation = 0.dp,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            Row(
                Modifier
                    .widthIn(max = maxWidth)
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                val backModifier = Modifier
                    .size(48.dp)
                    .let { if (backTag != null) it.testTag(backTag) else it }
                IconButton(onClick = withFeedback(back), modifier = backModifier) {
                    Icon(Glyphs.Arrow, backLabel, Modifier.rotate(180f))
                }
                Column(Modifier.weight(1f).padding(end = 8.dp)) {
                    Text(
                        title,
                        fontWeight = FontWeight.Bold,
                        fontSize = 20.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (!subtitle.isNullOrBlank() && LocalConfiguration.current.screenHeightDp >= 480) {
                        Text(
                            subtitle,
                            fontSize = 12.sp,
                            color = Muted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                if (trailing != null) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        content = trailing
                    )
                }
            }
            HorizontalDivider(color = Line.copy(alpha = 0.72f))
        }
    }
}

@Composable
fun Page(content: @Composable ColumnScope.() -> Unit) {
    val gutter = if (LocalConfiguration.current.screenWidthDp < 360) 12.dp else 18.dp
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Column(
            Modifier
                .widthIn(max = 600.dp)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(start = gutter, end = gutter, top = 12.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
            content = content
        )
    }
}

@Composable
fun Panel(content: @Composable ColumnScope.() -> Unit) {
    val dark = LocalDark.current
    Surface(
        shape = RoundedCornerShape(AppTokens.CardRadius),
        color = CardSurface,
        shadowElevation = 0.dp,
        border = BorderStroke(1.dp, Line.copy(alpha = if (dark) 1f else 0.92f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        val compact = LocalConfiguration.current.screenWidthDp < 360 || LocalDensity.current.fontScale > 1.16f
        Column(Modifier.padding(if (compact) 14.dp else 18.dp), content = content)
    }
}

@Composable
fun SubCard(
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(12.dp),
    content: @Composable ColumnScope.() -> Unit
) {
    Surface(
        shape = RoundedCornerShape(AppTokens.InnerRadius),
        color = CardSubtle,
        border = BorderStroke(1.dp, Line.copy(alpha = 0.85f)),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(Modifier.padding(contentPadding), content = content)
    }
}

@Composable
fun Heading(title: String) {
    Text(title, Modifier.semantics { heading() }, fontSize = 25.sp, lineHeight = 33.sp,
        letterSpacing = (-0.4).sp, fontWeight = FontWeight.ExtraBold)
}

@Composable
fun Subheading(title: String, modifier: Modifier = Modifier) {
    Text(title, modifier.semantics { heading() }, fontSize = 17.5.sp, lineHeight = 25.sp, fontWeight = FontWeight.Bold)
}

@Composable
fun MainAction(label: String, enabled: Boolean = true, onClick: () -> Unit) {
    Button(
        onClick = withFeedback(onClick),
        enabled = enabled,
        shape = RoundedCornerShape(AppTokens.ButtonRadius),
        elevation = ButtonDefaults.buttonElevation(defaultElevation = 0.dp, pressedElevation = 0.dp),
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 54.dp)
    ) {
        Text(label, fontSize = 16.sp, lineHeight = 22.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.width(10.dp))
        Icon(Glyphs.Arrow, contentDescription = null, Modifier.size(20.dp))
    }
}

@Composable
fun SpeakButton(description: String, onClick: () -> Unit) {
    IconButton(
        onClick = withFeedback(onClick),
        modifier = Modifier.size(48.dp)
    ) {
        Box(
            Modifier
                .size(40.dp)
                .clip(CircleShape)
                .background(SoftAccent)
                .border(1.dp, AccentColor.copy(alpha = 0.18f), CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Icon(Glyphs.Sound, description, Modifier.size(20.dp), tint = AccentColor)
        }
    }
}

@Composable
fun Progress(fraction: Float) {
    LinearProgressIndicator(
        progress = { fraction.coerceIn(0f, 1f) },
        modifier = Modifier
            .fillMaxWidth()
            .height(8.dp)
            .clip(CircleShape),
        color = AccentColor,
        trackColor = Track,
        gapSize = 0.dp,
        drawStopIndicator = {}
    )
}
