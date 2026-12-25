package com.anonenglish.app.ui.components

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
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
 * Tactile spring press scale for touch-first interactions (zero hover dependency).
 */
fun Modifier.pressScale(
    interactionSource: InteractionSource,
    pressedScale: Float = 0.975f
): Modifier = composed {
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) pressedScale else 1f,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow, dampingRatio = 0.85f),
        label = "pressScale"
    )
    this.graphicsLayer {
        scaleX = scale
        scaleY = scale
    }
}

@Composable
fun withFeedback(action: () -> Unit): () -> Unit {
    val feedback = LocalHapticFeedback.current
    return {
        feedback.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        action()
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
                    if (!subtitle.isNullOrBlank()) {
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
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Column(
            Modifier
                .widthIn(max = 600.dp)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(AppTokens.SpaceLG),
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
        shadowElevation = if (dark) 0.dp else 0.75.dp,
        border = BorderStroke(1.dp, Line.copy(alpha = if (dark) 1f else 0.85f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(Modifier.padding(AppTokens.SpaceXL), content = content)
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
    Text(title, fontSize = 26.sp, lineHeight = 34.sp, fontWeight = FontWeight.Bold)
}

@Composable
fun Subheading(title: String, modifier: Modifier = Modifier) {
    Text(title, modifier, fontSize = 17.5.sp, lineHeight = 25.sp, fontWeight = FontWeight.Bold)
}

@Composable
fun MainAction(label: String, enabled: Boolean = true, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    Button(
        onClick = withFeedback(onClick),
        enabled = enabled,
        interactionSource = interaction,
        shape = RoundedCornerShape(AppTokens.ButtonRadius),
        elevation = ButtonDefaults.buttonElevation(defaultElevation = 0.dp, pressedElevation = 0.dp),
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 54.dp)
            .pressScale(interaction, pressedScale = 0.98f)
    ) {
        Text(label, fontSize = 16.5.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.width(10.dp))
        Icon(Glyphs.Arrow, contentDescription = null, Modifier.size(20.dp))
    }
}

@Composable
fun SpeakButton(description: String, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    IconButton(
        onClick = withFeedback(onClick),
        interactionSource = interaction,
        modifier = Modifier.size(48.dp).pressScale(interaction, pressedScale = 0.90f)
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
