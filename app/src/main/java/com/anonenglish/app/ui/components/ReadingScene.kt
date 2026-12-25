package com.anonenglish.app.ui.components

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.anonenglish.app.R
import com.anonenglish.app.ui.theme.LocalDark
import com.anonenglish.app.ui.theme.LocalPink

@Composable
fun ReadingScene(modifier: Modifier, compact: Boolean) {
    val pink = LocalPink.current
    val dark = LocalDark.current
    val ink = when {
        dark && pink -> Color(0xFFF38DB8)
        dark -> Color(0xFF5ADBC4)
        pink -> Color(0xFFEA669A)
        else -> Color(0xFF21B8A0)
    }
    val paper = when {
        dark && pink -> Color(0xFF2E1A26)
        dark -> Color(0xFF152A27)
        pink -> Color(0xFFFFE7F0)
        else -> Color(0xFFE0FAF1)
    }
    val edge = when {
        dark && pink -> Color(0xFF532A41)
        dark -> Color(0xFF234A43)
        pink -> Color(0xFFFFB9D1)
        else -> Color(0xFF94E7D2)
    }
    val glowAlpha = if (dark) .14f else .43f
    val staffAlpha = if (dark) .32f else .78f
    val dotAlpha = if (dark) .38f else .72f
    val app = LocalContext.current.applicationContext
    val portrait = remember(app) {
        BitmapPainter((app as? com.anonenglish.app.AnonApplication)?.portrait ?:
            android.graphics.BitmapFactory.decodeResource(app.resources, R.drawable.reading_portrait).asImageBitmap())
    }
    BoxWithConstraints(modifier.graphicsLayer()) {
        // Keep the face in the right-hand third at compact widths and large font scales.
        val shift = (maxHeight * .60f - maxWidth * .28f).coerceAtLeast(0.dp)
        Box(Modifier.matchParentSize().drawWithCache {
            val w = size.width
            val h = size.height
            val bgBrush = Brush.linearGradient(listOf(paper, edge), Offset(w * .30f, 0f), Offset(w, h))
            val staffStroke = Stroke(1.dp.toPx())
            val staffPaths = List(5) { i ->
                val dy = i * h * .033f
                Path().apply {
                    moveTo(w * .28f, -h * .16f + dy)
                    cubicTo(w * .43f, h * .44f + dy, w * .75f, h * .38f + dy, w * 1.04f, h * .01f + dy)
                }
            }
            onDrawBehind {
                drawRect(bgBrush)
                drawCircle(Color.White.copy(glowAlpha), h * .68f, Offset(w * .76f, h * .65f))
                staffPaths.forEach { drawPath(it, Color.White.copy(staffAlpha), style = staffStroke) }
            }
        })
        Image(portrait, null,
            Modifier.matchParentSize().offset(x = shift),
            alignment = Alignment.TopEnd, contentScale = ContentScale.FillHeight)
        Box(Modifier.matchParentSize().drawWithCache {
            val w = size.width
            val h = size.height
            val unit = minOf(h, w * .5f)
            val fadeBrush = Brush.horizontalGradient(.38f to paper, .63f to paper.copy(alpha = 0f))
            val wavePath = Path().apply {
                moveTo(0f, h * .65f)
                cubicTo(w * .22f, h * .68f, w * .32f, h * 1.06f, w * .62f, h)
                lineTo(0f, h)
                close()
            }
            val dotRadius = 1.25.dp.toPx()
            val dotStep = 9.dp.toPx()
            val dots = buildList {
                for (i in 0..9) for (j in 0..(9 - i)) {
                    add(Offset(i * dotStep, h - j * dotStep))
                }
            }
            val sparkles = listOf(
                buildSparklePath(w * .53f, h * .11f, unit * .052f) to Color.White,
                buildSparklePath(w * (if (compact) .46f else .43f), h * .52f, unit * .059f) to Color.White,
                buildSparklePath(w * (if (compact) .50f else .48f), h * .58f, unit * .028f) to Color(0xFFFFBC4E),
                buildSparklePath(w * .91f, h * .65f, unit * .068f) to Color.White,
                buildSparklePath(w * .952f, h * .57f, unit * .032f) to Color(0xFFFFDB81),
                buildSparklePath(w * .36f, h * .045f, unit * .022f) to ink.copy(.57f)
            )
            onDrawBehind {
                // Soften the book only. Do not fade out the eyes or hair.
                drawRect(fadeBrush, topLeft = Offset(0f, h * .73f), size = Size(w, h * .27f))
                drawPath(wavePath, ink.copy(.13f))
                dots.forEach { drawCircle(Color.White.copy(dotAlpha), dotRadius, it) }
                note(Offset(w * .47f, h * .31f), unit * .125f, ink.copy(.83f))
                note(Offset(w * .945f, h * .21f), unit * .092f, Color.White)
                sparkles.forEach { (p, c) -> drawPath(p, c) }
            }
        })
    }
}

private fun buildSparklePath(x: Float, y: Float, r: Float): Path = Path().apply {
    moveTo(x, y - r)
    quadraticTo(x + r * .14f, y - r * .12f, x + r * .83f, y)
    quadraticTo(x + r * .14f, y + r * .12f, x, y + r)
    quadraticTo(x - r * .14f, y + r * .12f, x - r * .83f, y)
    quadraticTo(x - r * .14f, y - r * .12f, x, y - r)
    close()
}

private fun DrawScope.note(p: Offset, s: Float, color: Color) {
    rotate(12f, p) {
        for (i in 0..1) {
            val base = p + Offset((i - .5f) * .57f * s, (.43f - i * .26f) * s)
            drawOval(color, base - Offset(.37f * s, .14f * s), Size(.43f * s, .30f * s))
            drawLine(color, base, base - Offset(0f, .65f * s), s * .115f, StrokeCap.Round)
        }
        drawLine(color, p + Offset(-.285f * s, -.20f * s), p + Offset(.285f * s, -.46f * s),
            s * .17f, StrokeCap.Round)
    }
}
