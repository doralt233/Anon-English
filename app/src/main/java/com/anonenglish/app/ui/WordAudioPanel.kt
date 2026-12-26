package com.anonenglish.app.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.anonenglish.app.model.Accent
import com.anonenglish.app.model.VoiceSourceOption
import com.anonenglish.app.ui.components.withFeedback
import com.anonenglish.app.ui.theme.*
import com.anonenglish.app.viewmodel.StudyState
import kotlinx.coroutines.*

private val spokenWord = Regex("[a-z]+(?:[' -][a-z]+)*")

internal fun wordAudioList(words: Sequence<String>): List<String> = words
    .map(::normalizeVoiceKey)
    .filter { it.length <= 64 && spokenWord.matches(it) }
    .distinct().take(100).toList()

internal data class WordAudioResult(val ready: Int, val interrupted: Boolean)

/** Use only the source shown to the user, never forward a whole word list to fallback services. */
internal suspend fun OnlinePronunciationCache.prepareWords(
    words: List<String>,
    accent: Accent,
    source: VoiceSourceOption,
    canDownload: () -> Boolean,
    onProgress: suspend (Int) -> Unit
): WordAudioResult {
    val context = currentCoroutineContext()
    val missing = words.filter { getCached(it, accent, source) == null }
    var ready = words.size - missing.size
    for (word in missing) {
        context.ensureActive()
        if (!canDownload()) return WordAudioResult(ready, interrupted = true)
        val hit = getOrFetchWithFallback(word, accent, listOf(source)) {
            context.isActive && canDownload()
        }
        context.ensureActive()
        if (hit != null) ready++ else if (!canDownload()) return WordAudioResult(ready, interrupted = true)
        onProgress(ready)
    }
    return WordAudioResult(ready, interrupted = false)
}

@Composable
internal fun WordAudioPanel(state: StudyState, accent: Accent, speech: EnglishSpeech, diag: VoiceDiagnostics) {
    var mistakes by rememberSaveable { mutableStateOf(false) }
    val source = diag.availableSources.firstOrNull { it.id == diag.selectedSourceId } ?: return
    val words = remember(state, mistakes) {
        val items = if (mistakes) state.mistakes.asSequence().map { it.word }
        else state.round.plannedWords()
        wordAudioList(items.map { it.english })
    }
    key(accent, source, mistakes, words, diag.onlineEnabled, diag.cacheClearedEpoch) {
        var ready by remember { mutableIntStateOf(-1) }
        var message by remember { mutableStateOf("") }
        var running by remember { mutableStateOf(false) }
        var confirm by remember { mutableStateOf(false) }
        val systemHasAccent = diag.ttsReady && !diag.ttsFailed &&
            ((accent == Accent.US && diag.usAvailable) || (accent == Accent.UK && diag.ukAvailable))
        LaunchedEffect(diag.onlineCacheCount, running) {
            if (!running) ready = speech.cachedWordCount(words, accent, source)
        }
        LaunchedEffect(running) {
            if (!running) return@LaunchedEffect
            try {
                val result = speech.prepareWordAudio(words, accent, source) { count -> ready = count }
                message = when {
                    result.interrupted -> "请连接 Wi-Fi 后继续，已缓存的发音会保留。"
                    result.ready == words.size -> "本组发音已备好，无网络时也能使用。"
                    else -> "还有 ${words.size - result.ready} 词未获取成功。可重试或更换发音源。"
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                message = "未能完成缓存，请检查网络和剩余存储空间。"
            } finally {
                running = false
            }
        }
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                listOf("今日计划", "生词本").forEachIndexed { index, label ->
                    FilterChip(
                        modifier = Modifier.weight(1f).heightIn(min = 44.dp).testTag("audioList_$index"),
                        selected = mistakes == (index == 1),
                        enabled = !running,
                        onClick = withFeedback { mistakes = index == 1 },
                        label = { Text(label, fontSize = 14.sp, fontWeight = FontWeight.Medium) },
                        colors = FilterChipDefaults.filterChipColors(selectedContainerColor = SoftAccent, selectedLabelColor = AccentColor)
                    )
                }
            }
            Text("${accent.label} · ${source.name}", fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            val status = when {
                words.isEmpty() -> if (mistakes) "生词本还没有可缓存的单词" else "今天没有待缓存的单词"
                ready < 0 -> "正在检查本机缓存…"
                else -> "已缓存 $ready / ${words.size} 词"
            }
            Text(status, color = Muted, fontSize = 13.sp, modifier = Modifier.testTag("wordAudioStatus"))
            if (words.isNotEmpty()) {
                LinearProgressIndicator(
                    progress = { (ready.coerceAtLeast(0).toFloat() / words.size).coerceIn(0f, 1f) },
                    modifier = Modifier.fillMaxWidth().height(6.dp),
                    color = AccentColor,
                    trackColor = Track,
                    gapSize = 0.dp,
                    drawStopIndicator = {}
                )
                if (systemHasAccent) {
                    Text(
                        "当前系统已自带${accent.label}，默认优先使用系统语音；离线缓存会在系统语音不可用时生效。",
                        fontSize = 12.sp,
                        color = Muted,
                        lineHeight = 17.sp
                    )
                }
                if (mistakes && state.mistakes.size > 100) Text("优先准备高频错词及排在前列的 100 个生词。", fontSize = 12.sp, color = Muted)
                if (message.isNotEmpty()) Text(message, color = AccentColor, fontSize = 13.sp, lineHeight = 18.sp)
                if (!diag.onlineEnabled && ready < words.size) {
                    Text("新增缓存需开启上方联网发音。已存的发音仍可离线使用。", color = Muted, fontSize = 13.sp)
                } else if (running || ready < words.size) {
                    FilledTonalButton(
                        enabled = ready >= 0,
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("cacheWordAudio"),
                        shape = RoundedCornerShape(14.dp),
                        onClick = withFeedback {
                            if (running) {
                                running = false
                                message = "已停止，已缓存的发音会保留。"
                            } else confirm = true
                        }
                    ) { Text(if (running) "停止缓存" else "通过 Wi-Fi 缓存发音") }
                }
            }
        }
        if (confirm) AlertDialog(
            onDismissRequest = { confirm = false },
            title = { Text("缓存${accent.label}发音") },
            text = { Text("将通过 Wi-Fi 向${source.name}逐个发送 ${words.size - ready} 个英文词条。离开语音设置会停止下载。文件存放在本机缓存中，清理后需重新获取。") },
            confirmButton = {
                TextButton(onClick = withFeedback { confirm = false; message = ""; running = true },
                    modifier = Modifier.testTag("confirmWordAudio")) { Text("开始缓存") }
            },
            dismissButton = { TextButton(onClick = { confirm = false }) { Text("取消") } }
        )
    }
}
