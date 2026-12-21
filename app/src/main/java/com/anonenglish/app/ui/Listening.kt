package com.anonenglish.app.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.text.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.LifecycleStartEffect
import com.anonenglish.app.model.*
import com.anonenglish.app.ui.components.*
import com.anonenglish.app.ui.theme.*
import kotlinx.coroutines.delay

private val rates = listOf(.75f, 1f, 1.25f)

@Composable
internal fun Listening(modifier: Modifier, lesson: Lesson, player: SentencePlayer,
                       index: Int, seek: (Int) -> Unit, speed: Int, changeSpeed: (Int) -> Unit,
                       subtitles: Int, changeSubtitles: (Int) -> Unit) {
    val lines = lesson.sentences
    var playing by remember { mutableStateOf(false) }
    var loop by rememberSaveable { mutableStateOf(false) }
    LifecycleStartEffect(player) {
        onStopOrDispose {
            playing = false
            player.stop()
        }
    }
    // Restart only on a seek or rate change. Revealing subtitles never interrupts the audio.
    LaunchedEffect(player, playing, index, speed) {
        if (!playing) return@LaunchedEffect
        do {
            if (!player.play(lines[index], rates[speed])) {
                playing = false
                return@LaunchedEffect
            }
            delay(500)
        } while (loop)
        if (index == lines.lastIndex) playing = false else seek(index + 1)
    }

    Column(modifier.verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Panel {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Glyphs.Audio, null, tint = AccentColor)
                Spacer(Modifier.width(8.dp))
                Text("第 ${index + 1} / ${lines.size} 句", Modifier.weight(1f), fontWeight = FontWeight.Bold)
                FilterChip(selected = loop, onClick = withFeedback { loop = !loop },
                    leadingIcon = { Icon(Glyphs.Repeat, null, Modifier.size(17.dp)) }, label = { Text("单句循环") })
            }
            Progress((index + 1f) / lines.size)
            Box(Modifier.fillMaxWidth().heightIn(min = 164.dp).padding(vertical = 18.dp), contentAlignment = Alignment.Center) {
                if (subtitles == 0) Blind(playing)
                else Captions(lines[index], subtitles == 2)
            }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceEvenly) {
                IconButton(onClick = withFeedback { seek(index - 1) }, enabled = index > 0) {
                    Icon(Glyphs.Prev, "上一句")
                }
                FilledIconButton(onClick = withFeedback {
                    if (playing) { playing = false; player.stop() } else playing = true
                }, modifier = Modifier.size(62.dp)) {
                    Icon(if (playing) Glyphs.Stop else Glyphs.Play, if (playing) "停止" else "播放", Modifier.size(30.dp))
                }
                IconButton(onClick = withFeedback { seek(index + 1) }, enabled = index < lines.lastIndex) {
                    Icon(Glyphs.Next, "下一句")
                }
            }
            Spacer(Modifier.height(12.dp))
            Segment(listOf("0.75×", "1.0×", "1.25×"), speed, changeSpeed)
        }
        Column {
            Subheading("字幕模式")
            Spacer(Modifier.height(4.dp))
            Segment(listOf("盲听", "纯英文", "中英对照"), subtitles, changeSubtitles)
        }
        if (subtitles != 0) Coach(com.anonenglish.app.model.CoachFeature.LISTENING,lines[index].en)
        Text(if (loop) "这一句会反复播放。听清后，试着跟读一遍。" else "听完一句后自动播放下一句。打开单句循环可以反复听。", color = Muted, fontSize = 14.sp)
    }
}

@Composable
private fun Blind(playing: Boolean) {
    val accent = AccentColor
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Canvas(Modifier.fillMaxWidth(.78f).height(52.dp)) {
            val peaks = listOf(2, 4, 3, 7, 5, 11, 6, 4, 7, 3, 5, 9, 12, 7, 4, 8, 5, 3, 5, 8, 4, 3, 2)
            val step = size.width / peaks.size
            peaks.forEachIndexed { i, p ->
                val x = step * (i + .5f)
                val h = size.height * p / 27f
                drawLine(accent.copy(alpha = if (playing) .93f else .55f),
                    Offset(x, center.y - h), Offset(x, center.y + h), step * .50f, StrokeCap.Round)
            }
        }
        Text(if (playing) "留意转折和停顿" else "先听一遍，猜猜大意", color = Muted)
    }
}

@Composable
private fun Captions(line: LessonLine, translated: Boolean) {
    val accent = AccentColor
    val wash = SoftAccent
    val text = remember(line.en, accent, wash) {
        buildAnnotatedString {
            append(line.en)
            englishWord.findAll(line.en).filter { it.value.lowercase() in signals }.forEach {
                addStyle(SpanStyle(color = accent, background = wash, fontWeight = FontWeight.Bold),
                    it.range.first, it.range.last + 1)
            }
        }
    }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(text, fontSize = 20.sp, lineHeight = 30.sp)
        if (translated) Text(line.zh, color = Muted, lineHeight = 25.sp)
    }
}
