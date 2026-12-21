package com.anonenglish.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.anonenglish.app.ui.theme.*

@Composable
fun withFeedback(action: () -> Unit): () -> Unit {
    val feedback = LocalHapticFeedback.current
    return {
        feedback.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        action()
    }
}

@Composable
fun Page(content: @Composable ColumnScope.() -> Unit) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Column(
            Modifier.widthIn(max = 600.dp).fillMaxWidth().verticalScroll(rememberScrollState())
                .padding(start = 20.dp, end = 20.dp, top = 18.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
            content = content
        )
    }
}

@Composable
fun Panel(content: @Composable ColumnScope.() -> Unit) {
    Surface(
        shape = RoundedCornerShape(24.dp), color = Color.White, shadowElevation = 1.dp,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(Modifier.padding(20.dp), content = content)
    }
}

@Composable
fun Heading(title: String) {
    Text(title, fontSize = 28.sp, lineHeight = 36.sp, fontWeight = FontWeight.Bold)
}

@Composable
fun Subheading(title: String, modifier: Modifier = Modifier) {
    Text(title, modifier, fontSize = 18.sp, lineHeight = 26.sp, fontWeight = FontWeight.Bold)
}

@Composable
fun MainAction(label: String, enabled: Boolean = true, onClick: () -> Unit) {
    Button(
        onClick = withFeedback(onClick), enabled = enabled,
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)
    ) {
        Text(label, fontSize = 17.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.width(10.dp))
        Icon(Glyphs.Arrow, contentDescription = null, Modifier.size(21.dp))
    }
}

@Composable
fun SpeakButton(description: String, onClick: () -> Unit) {
    IconButton(onClick = withFeedback(onClick), modifier = Modifier.size(48.dp)) {
        Box(Modifier.size(40.dp).background(SoftAccent, CircleShape), contentAlignment = Alignment.Center) {
            Icon(Glyphs.Sound, description, Modifier.size(22.dp), tint = AccentColor)
        }
    }
}

@Composable
fun Progress(fraction: Float) {
    LinearProgressIndicator(
        progress = { fraction.coerceIn(0f, 1f) },
        modifier = Modifier.fillMaxWidth().height(10.dp),
        color = AccentColor, trackColor = Track, gapSize = 0.dp, drawStopIndicator = {}
    )
}
