package com.anonenglish.app.ui

import android.Manifest
import android.content.pm.PackageManager
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.anonenglish.app.data.lessons
import com.anonenglish.app.ui.components.*
import com.anonenglish.app.ui.theme.*
import com.anonenglish.app.viewmodel.StudyState
import java.io.File

private data class ShadowLine(val id: String, val en: String, val zh: String)

@Composable
fun ShadowingScreen(
    state: StudyState,
    speak: (String) -> Unit,
    stopVoice: () -> Unit,
    back: () -> Unit
) {
    val context = LocalContext.current
    val recordDir = remember { File(context.filesDir, "shadowing").apply { mkdirs() } }
    val randomStore = remember {
        com.anonenglish.app.model.DailyRandomStore(
            context.getSharedPreferences("plan", android.content.Context.MODE_PRIVATE)
        )
    }
    var randomRevision by remember { mutableIntStateOf(0) }
    val baseLines = remember(state.round.practiceDeck) {
        val lessonLines = lessons.flatMapIndexed { li, lesson ->
            lesson.sentences.mapIndexed { si, s -> ShadowLine("lesson_${li}_$si", s.en, s.zh) }
        }
        val wordLines = state.round.practiceDeck.take(10)
            .filter { it.example.isNotBlank() }
            .map { ShadowLine("word_${it.id}", it.example, it.translation) }
        (lessonLines + wordLines).ifEmpty {
            listOf(ShadowLine("fallback_0", "Brains can refresh and improve with learning.", "学习能让大脑焕发活力、得到提升。"))
        }
    }
    val (lines, shadowSummary) = remember(baseLines, state.today, state.randomOrderEnabled, randomRevision) {
        if (!state.randomOrderEnabled) {
            baseLines to null
        } else {
            val ids = baseLines.map { it.id }
            val byId = baseLines.associateBy { it.id }
            val (st, summary) = randomStore.drawForDay(
                com.anonenglish.app.model.RandomPoolKind.SHADOWING,
                ids,
                minOf(8, ids.size),
                state.today.toEpochDay()
            )
            val picked = st.lockedIds.mapNotNull { byId[it] }.ifEmpty { baseLines }
            picked to summary
        }
    }

    var index by rememberSaveable { mutableIntStateOf(0) }
    val current = lines[index.coerceIn(0, lines.lastIndex)]
    val recordFile = remember(current.id) { File(recordDir, "${current.id}.m4a") }
    var fileRevision by remember { mutableIntStateOf(0) }
    val hasRecording = remember(current.id, fileRevision) { recordFile.isFile && recordFile.length() > 0L }
    val totalSavedCount = remember(fileRevision) { recordDir.listFiles { f -> f.extension == "m4a" }?.size ?: 0 }

    var isRecording by remember { mutableStateOf(false) }
    var isPlayingBack by remember { mutableStateOf(false) }
    var permissionDenied by remember { mutableStateOf(false) }
    var statusTip by remember { mutableStateOf<String?>(null) }
    var selfRatings by remember { mutableStateOf<Map<String, String>>(emptyMap()) }

    var recorder by remember { mutableStateOf<MediaRecorder?>(null) }
    var playbackPlayer by remember { mutableStateOf<MediaPlayer?>(null) }

    fun stopPlayback() {
        runCatching { playbackPlayer?.stop() }
        runCatching { playbackPlayer?.release() }
        playbackPlayer = null
        isPlayingBack = false
    }

    var pending by remember { mutableStateOf<Pair<File, File>?>(null) }

    fun stopRecording() {
        val rec = recorder
        recorder = null
        if (rec != null) {
            val valid = runCatching { rec.stop() }.isSuccess
            runCatching { rec.release() }
            pending?.let { (temp, dest) ->
                if (valid && temp.length() > 0 && temp.renameTo(dest)) {
                    fileRevision++
                } else {
                    temp.delete()
                    statusTip = "未能保存这次录音，请稍微多读几秒再试。"
                }
            }
            pending = null
        }
        isRecording = false
    }

    fun beginRecording() {
        stopVoice()
        stopPlayback()
        stopRecording()
        statusTip = null
        val target = File(recordDir, "${current.id}.tmp")
        runCatching {
            val rec = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) MediaRecorder(context)
            else @Suppress("DEPRECATION") MediaRecorder()
            recorder = rec
            rec.setAudioSource(MediaRecorder.AudioSource.MIC)
            rec.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            rec.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            rec.setAudioSamplingRate(22050)
            rec.setAudioEncodingBitRate(64000)
            rec.setOutputFile(target.absolutePath)
            rec.prepare()
            rec.start()
            pending = target to recordFile
            isRecording = true
        }.onFailure {
            runCatching { recorder?.release() }
            recorder = null
            runCatching { target.delete() }
            isRecording = false
            statusTip = "当前设备无法启动麦克风录音，仍可正常听原声跟读。"
        }
    }

    val permLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) {
            permissionDenied = false
            beginRecording()
        } else {
            permissionDenied = true
            statusTip = "未授予麦克风权限。不影响听原声跟读及其他任何模块，需要录音时可再次授权。"
        }
    }

    androidx.lifecycle.compose.LifecycleStartEffect(current.id) {
        onStopOrDispose {
            stopVoice()
            stopRecording()
            stopPlayback()
        }
    }

    StudyPage("跟读自评", back) {
        Panel {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Subheading("第 ${index + 1} / ${lines.size} 句")
                    if (shadowSummary != null && shadowSummary.totalCount > 0) {
                        Text(
                            "今日随机 · 第${shadowSummary.cycle}轮（已完成 ${shadowSummary.drawnCount}/${shadowSummary.totalCount} 句）",
                            color = Muted,
                            fontSize = 11.sp
                        )
                    }
                }
                if (shadowSummary != null) {
                    TextButton(
                        onClick = withFeedback {
                            stopRecording()
                            stopPlayback()
                            randomStore.reset(com.anonenglish.app.model.RandomPoolKind.SHADOWING)
                            index = 0
                            randomRevision++
                        },
                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp),
                        modifier = Modifier.heightIn(min = 26.dp)
                    ) { Text("重新开始", fontSize = 11.5.sp) }
                }
                Text(
                    if (hasRecording) "本句已录音" else "未录音",
                    Modifier.background(if (hasRecording) Color(0xFFE7F7EF) else Track, CircleShape)
                        .padding(horizontal = 8.dp, vertical = 2.dp),
                    color = if (hasRecording) Color(0xFF1F7A54) else Muted,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold
                )
            }
            Spacer(Modifier.height(10.dp))
            Text(current.en, fontSize = 17.sp, lineHeight = 26.sp, fontWeight = FontWeight.Medium)
            if (current.zh.isNotBlank()) {
                Spacer(Modifier.height(6.dp))
                Text(current.zh, color = Muted, fontSize = 14.sp, lineHeight = 21.sp)
            }
            Spacer(Modifier.height(14.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilledTonalButton(
                    enabled = !isRecording,
                    onClick = withFeedback {
                        stopPlayback()
                        speak(current.en)
                    },
                    modifier = Modifier.weight(1f).heightIn(min = 46.dp).testTag("shadowOriginal")
                ) {
                    Icon(Glyphs.Sound, null, Modifier.size(16.dp))
                    Spacer(Modifier.width(5.dp))
                    Text("听原声", fontWeight = FontWeight.Bold)
                }
                Button(
                    onClick = withFeedback {
                        if (isRecording) {
                            stopRecording()
                        } else {
                            val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
                                PackageManager.PERMISSION_GRANTED
                            if (granted) beginRecording() else permLauncher.launch(Manifest.permission.RECORD_AUDIO)
                        }
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (isRecording) Color(0xFFC63B2F) else AccentColor
                    ),
                    modifier = Modifier.weight(1f).heightIn(min = 46.dp).testTag("shadowRecord")
                ) {
                    Text(if (isRecording) "停止录音" else "开始跟读录音", fontWeight = FontWeight.Bold)
                }
            }

            if (hasRecording) {
                Spacer(Modifier.height(10.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        enabled = !isRecording,
                        onClick = withFeedback {
                            if (isPlayingBack) {
                                stopPlayback()
                            } else {
                                runCatching {
                                    stopVoice()
                                    val mp = MediaPlayer()
                                    playbackPlayer = mp
                                    mp.apply {
                                        setDataSource(recordFile.absolutePath)
                                        setOnCompletionListener { if (it === playbackPlayer) stopPlayback() }
                                        setOnErrorListener { p, _, _ -> if (p === playbackPlayer) stopPlayback(); true }
                                        prepare()
                                        start()
                                    }
                                    isPlayingBack = true
                                }.onFailure {
                                    stopPlayback()
                                    statusTip = "录音回放失败，可尝试重新录制。"
                                }
                            }
                        },
                        modifier = Modifier.weight(1f).testTag("shadowPlayback")
                    ) { Text(if (isPlayingBack) "停止回放" else "回放我的录音") }
                    TextButton(
                        enabled = !isRecording,
                        onClick = withFeedback {
                            stopPlayback()
                            recordFile.delete()
                            fileRevision++
                        },
                        modifier = Modifier.testTag("shadowDeleteOne")
                    ) { Text("删除本句录音", color = Color(0xFFB3382A), fontSize = 12.sp) }
                }
            }

            statusTip?.let { tip ->
                Spacer(Modifier.height(8.dp))
                Text(tip, color = if (permissionDenied) Color(0xFFB3382A) else Muted, fontSize = 12.5.sp, lineHeight = 18.sp)
            }

            HorizontalDivider(Modifier.padding(vertical = 12.dp), color = Line)
            Text("跟读自评", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(6.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                val chosen = selfRatings[current.id]
                listOf("流畅自然", "断句需多练", "连读没听清").forEach { tag ->
                    val selected = chosen == tag
                    FilterChip(
                        selected = selected,
                        onClick = withFeedback {
                            selfRatings = selfRatings + (current.id to tag)
                            randomStore.markCompleted(com.anonenglish.app.model.RandomPoolKind.SHADOWING, listOf(current.id))
                            randomRevision++
                        },
                        border = null,
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = AccentColor,
                            selectedLabelColor = Color.White,
                            containerColor = Track,
                            labelColor = Muted
                        ),
                        label = { Text(tag, fontSize = 12.sp) }
                    )
                }
            }
            Spacer(Modifier.height(10.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                TextButton(
                    enabled = index > 0 && !isRecording,
                    onClick = withFeedback { stopPlayback(); index-- }
                ) { Text("上一句") }
                TextButton(
                    enabled = index < lines.lastIndex && !isRecording,
                    onClick = withFeedback { stopPlayback(); index++ }
                ) { Text("下一句") }
            }
        }

        Panel {
            Subheading("隐私与录音管理")
            Spacer(Modifier.height(4.dp))
            Text(
                "所有跟读录音仅保存在本机应用私有目录（${recordDir.name}/），绝不上传网络，也不会进入学习数据备份。当前已保存 $totalSavedCount 条本机录音。",
                color = Muted,
                fontSize = 12.5.sp,
                lineHeight = 19.sp
            )
            if (totalSavedCount > 0) {
                Spacer(Modifier.height(8.dp))
                OutlinedButton(
                    enabled = !isRecording,
                    border = BorderStroke(1.dp, Color(0xFFE5B3AC)),
                    onClick = withFeedback {
                        stopPlayback()
                        recordDir.listFiles { f -> f.extension == "m4a" }?.forEach { it.delete() }
                        fileRevision++
                        statusTip = "已清空全部本机跟读录音。"
                    },
                    modifier = Modifier.testTag("shadowClearAll")
                ) { Text("一键清空全部本机录音", color = Color(0xFFB3382A), fontSize = 13.sp) }
            }
        }
    }
}
