package com.anonenglish.app.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.anonenglish.app.data.*
import com.anonenglish.app.model.*
import com.anonenglish.app.ui.components.*
import com.anonenglish.app.ui.theme.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

@Composable
fun TranscriptPanel(paper: ExamPaper, audioPlayer: ExamAudioPlayer, play: (Float) -> Unit) {
    val audio by audioPlayer.state.collectAsStateWithLifecycle()
    TranscriptPanel(paper, audio, play)
}

@Composable
fun TranscriptPanel(paper: ExamPaper, audio: ExamAudioState, play: (Float) -> Unit) {
    val assets = LocalContext.current.assets
    val uri = LocalUriHandler.current
    val id = transcriptId(paper)
    val scope = rememberCoroutineScope()
    var clips by remember(id) { mutableStateOf(Transcripts.cached(id)) }
    var status by remember { mutableStateOf("") }
    var loading by remember { mutableStateOf(false) }
    var showList by remember { mutableStateOf(false) }
    var mode by androidx.compose.runtime.saveable.rememberSaveable(id) { mutableIntStateOf(2) }
    var index by androidx.compose.runtime.saveable.rememberSaveable(id) { mutableIntStateOf(0) }

    fun seek(i: Int) {
        index = i
        play(clips[i].time / 1000f)
    }
    val current = clips.indexOfLast { it.time <= audio.positionMs }
    LaunchedEffect(current, audio.status) {
        if (current >= 0 && audio.status == AudioStatus.PLAYING) index = current
        else if (clips.isNotEmpty()) index = index.coerceIn(clips.indices)
    }
    Panel {
        Subheading("原声逐句精听")
        if (clips.isEmpty()) {
            Text("联网读取懒笔记的双语文本。点击句子可跳转原声，自动定位时间可能略有偏差。", fontSize = 13.sp, color = Muted)
            OutlinedButton(enabled = !loading, onClick = withFeedback {
                loading = true
                status = ""
                scope.launch {
                    try { clips = Transcripts.fetch(assets, id) }
                    catch (e: CancellationException) { throw e }
                    catch (_: Exception) { status = "字幕暂不可用，可重试或打开来源页。" }
                    finally { loading = false }
                }
            }) { Text(if (loading) "读取中…" else "加载双语原文") }
        } else {
            Segment(listOf("盲听","英文","中英"), mode) { mode = it }
            Spacer(Modifier.height(8.dp))
            val clip = clips[index.coerceIn(clips.indices)]
            Text("第 ${index+1} / ${clips.size} 句 · ${formatDuration(clip.time/1000)}", color = AccentColor)
            if (mode > 0) Text(clip.en, lineHeight = 25.sp)
            if (mode == 2) Text(clip.zh, color = Muted, lineHeight = 23.sp)
            Row(horizontalArrangement = Arrangement.SpaceEvenly, modifier = Modifier.fillMaxWidth()) {
                IconButton(enabled = index > 0, onClick = { seek(index-1) }) { Icon(Glyphs.Prev, "上一句") }
                FilledIconButton(onClick = { seek(index) }) { Icon(Glyphs.Play, "从本句播放") }
                IconButton(enabled = index < clips.lastIndex, onClick = { seek(index+1) }) { Icon(Glyphs.Next, "下一句") }
            }
            TextButton(onClick = { showList = true }) { Text("全部句子 · 点句定位") }
        }
        TextButton(onClick = { runCatching { uri.openUri(transcriptUrl(id)) }.onFailure { status = "找不到浏览器" } }) {
            Text("原文与翻译来源 · 懒笔记")
        }
        if (status.isNotBlank()) Text(status, color = Muted)
    }
    if (showList) AlertDialog(onDismissRequest = { showList = false }, title = { Text("选择一句") },
        text = {
            LazyColumn(Modifier.heightIn(max = 410.dp), state = androidx.compose.foundation.lazy.rememberLazyListState(index)) {
                itemsIndexed(clips, key = { i, _ -> i }, contentType = { _, _ -> "clip" }) { i, clip ->
                    TextButton(onClick = { showList = false; seek(i) }) {
                        Text("${formatDuration(clip.time/1000)}   " + if (mode == 0) "第 ${i+1} 句" else clip.en,
                            color = if (i == index) AccentColor else MaterialTheme.colorScheme.onSurface)
                    }
                }
            }
        }, confirmButton = { TextButton(onClick = { showList = false }) { Text("关闭") } })
}
