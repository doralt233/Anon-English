package com.anonenglish.app.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.anonenglish.app.model.*
import com.anonenglish.app.ui.components.*
import com.anonenglish.app.ui.theme.*
import kotlin.random.Random

@Composable
fun PlacementScreen(
    speak: (String) -> Unit,
    openAdaptivePlan: (Int) -> Unit,
    back: () -> Unit
) {
    var phase by rememberSaveable { mutableStateOf("intro") } // intro, reading, listening, result
    var skipListening by rememberSaveable { mutableStateOf(false) }
    var index by rememberSaveable { mutableIntStateOf(0) }
    var readingAnswers by remember { mutableStateOf<Map<String, Int>>(emptyMap()) }
    var listeningAnswers by remember { mutableStateOf<Map<String, Int>>(emptyMap()) }

    fun resetTest() {
        readingAnswers = emptyMap()
        listeningAnswers = emptyMap()
        index = 0
        phase = "intro"
    }

    StudyPage("阅读 / 听力摸底自测", back) {
        when (phase) {
            "intro" -> {
                Panel {
                    Subheading("分开摸底：阅读词义 & 听力辨音")
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "阅读与听力采用同难度、不同题目的两套小样本（各 8 题）。拿不准的题可以直接点「不确定」，不需要盲猜。",
                        color = Muted,
                        fontSize = 14.sp,
                        lineHeight = 21.sp
                    )
                    Spacer(Modifier.height(10.dp))
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = SoftAccent.copy(alpha = 0.45f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            "说明：本测试用于帮助你了解阅读与听辨的相对强弱并规划复习节奏，不把小样本结果冒充官方词汇量或四六级预测分。",
                            fontSize = 12.5.sp,
                            lineHeight = 19.sp,
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                    Spacer(Modifier.height(12.dp))
                    Row(
                        Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(Modifier.weight(1f).padding(end = 10.dp)) {
                            Text("当前为无声环境，跳过听力测", fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                            Text("跳过后仅测阅读词义样本，随时可补测听力。", color = Muted, fontSize = 12.sp)
                        }
                        Switch(
                            checked = skipListening,
                            onCheckedChange = { skipListening = it },
                            modifier = Modifier.testTag("placementSkipListening")
                        )
                    }
                    Spacer(Modifier.height(14.dp))
                    MainAction(
                        label = if (skipListening) "开始阅读摸底（8 题）" else "开始阅读 + 听力摸底（16 题）",
                        onClick = {
                            readingAnswers = emptyMap()
                            listeningAnswers = emptyMap()
                            index = 0
                            phase = "reading"
                        }
                    )
                }
            }

            "reading", "listening" -> {
                val isListening = phase == "listening"
                val questions = if (isListening) listeningPlacementQuestions else readingPlacementQuestions
                val q = questions.getOrNull(index)
                if (q == null) {
                    phase = if (!isListening && !skipListening) {
                        index = 0
                        "listening"
                    } else "result"
                    return@StudyPage
                }
                val shuffled = remember(q.id) {
                    q.options.mapIndexed { idx, text -> idx to text }.shuffled(Random(q.id.hashCode()))
                }
                LaunchedEffect(q.id) {
                    if (isListening && q.spokenText.isNotBlank()) speak(q.spokenText)
                }
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "${q.section.label} · 第 ${index + 1} / ${questions.size} 题",
                        color = AccentColor,
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp
                    )
                    Text(
                        when (q.tier) {
                            1 -> "基础档"
                            2 -> "核心档"
                            else -> "进阶档"
                        },
                        Modifier.background(SoftAccent, CircleShape).padding(horizontal = 8.dp, vertical = 2.dp),
                        color = AccentColor,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
                Progress((index + 1).toFloat() / questions.size.toFloat())
                Panel {
                    Text(q.prompt, fontSize = 16.sp, lineHeight = 24.sp, fontWeight = FontWeight.Medium)
                    if (isListening && q.spokenText.isNotBlank()) {
                        Spacer(Modifier.height(10.dp))
                        FilledTonalButton(
                            onClick = withFeedback { speak(q.spokenText) },
                            modifier = Modifier.fillMaxWidth().heightIn(min = 46.dp).testTag("placementPlayAudio")
                        ) {
                            Icon(Glyphs.Sound, null, Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("重听一遍音频", fontWeight = FontWeight.Bold)
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        shuffled.forEachIndexed { pos, (origIdx, label) ->
                            OutlinedButton(
                                onClick = withFeedback {
                                    if (isListening) listeningAnswers = listeningAnswers + (q.id to origIdx)
                                    else readingAnswers = readingAnswers + (q.id to origIdx)
                                    if (index + 1 < questions.size) {
                                        index++
                                    } else if (!isListening && !skipListening) {
                                        index = 0
                                        phase = "listening"
                                    } else {
                                        phase = "result"
                                    }
                                },
                                border = BorderStroke(1.dp, Line),
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("placementOpt_$pos")
                            ) {
                                Text(label, Modifier.fillMaxWidth(), fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurface)
                            }
                        }
                        TextButton(
                            onClick = withFeedback {
                                if (isListening) listeningAnswers = listeningAnswers + (q.id to PLACEMENT_UNSURE)
                                else readingAnswers = readingAnswers + (q.id to PLACEMENT_UNSURE)
                                if (index + 1 < questions.size) {
                                    index++
                                } else if (!isListening && !skipListening) {
                                    index = 0
                                    phase = "listening"
                                } else {
                                    phase = "result"
                                }
                            },
                            modifier = Modifier.fillMaxWidth().testTag("placementUnsure")
                        ) {
                            Text("不确定（跳过盲猜）", color = Muted, fontSize = 13.sp)
                        }
                        if (isListening) {
                            TextButton(
                                onClick = withFeedback {
                                    skipListening = true
                                    phase = "result"
                                },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text("当前不便听音，跳过剩余听力题", color = Muted, fontSize = 12.sp)
                            }
                        }
                    }
                }
            }

            else -> {
                val summary = remember(readingAnswers, listeningAnswers, skipListening) {
                    evaluatePlacement(readingAnswers, listeningAnswers, skipListening)
                }
                Panel {
                    Subheading("摸底样本结果")
                    Spacer(Modifier.height(8.dp))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = SoftAccent.copy(alpha = 0.5f),
                            modifier = Modifier.weight(1f)
                        ) {
                            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                Text("阅读词义样本", color = Muted, fontSize = 12.sp)
                                Text(
                                    "${summary.readingAccuracy ?: 0}%",
                                    color = AccentColor,
                                    fontSize = 24.sp,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    "对 ${summary.readingCorrect}/8 · 不确定 ${summary.readingUnsure}",
                                    color = Muted,
                                    fontSize = 11.sp
                                )
                            }
                        }
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = Color(0xFFF6F6FA),
                            modifier = Modifier.weight(1f)
                        ) {
                            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                Text("听力辨音样本", color = Muted, fontSize = 12.sp)
                                Text(
                                    if (summary.listeningSkipped) "已跳过" else "${summary.listeningAccuracy ?: 0}%",
                                    color = if (summary.listeningSkipped) Muted else AccentColor,
                                    fontSize = 24.sp,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    if (summary.listeningSkipped) "有声环境可随时补测"
                                    else "对 ${summary.listeningCorrect}/8 · 不确定 ${summary.listeningUnsure}",
                                    color = Muted,
                                    fontSize = 11.sp
                                )
                            }
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    Text(summary.focusHint, fontSize = 14.sp, lineHeight = 21.sp)
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "仅基于小样本结果给出训练建议，不代表官方词汇量或考试预测分。",
                        color = Muted,
                        fontSize = 12.sp
                    )
                    Spacer(Modifier.height(12.dp))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = withFeedback(::resetTest),
                            modifier = Modifier.weight(1f)
                        ) { Text("再测一次") }
                        Button(
                            onClick = withFeedback { openAdaptivePlan(summary.suggestedDailyGoal) },
                            modifier = Modifier.weight(1f).testTag("placementToPlan")
                        ) { Text("查看备考计划") }
                    }
                }
                Panel {
                    Subheading("逐题解析复盘")
                    Spacer(Modifier.height(6.dp))
                    val allReviewed = readingPlacementQuestions +
                        if (summary.listeningSkipped) emptyList() else listeningPlacementQuestions
                    allReviewed.forEach { q ->
                        val ans = if (q.section == PlacementSection.READING) readingAnswers[q.id] else listeningAnswers[q.id]
                        val status = when (ans) {
                            q.answerIndex -> "答对"
                            PLACEMENT_UNSURE -> "不确定"
                            else -> "答错"
                        }
                        val statusColor = when (ans) {
                            q.answerIndex -> Color(0xFF1F7A54)
                            PLACEMENT_UNSURE -> Muted
                            else -> Color(0xFFB3382A)
                        }
                        HorizontalDivider(Modifier.padding(vertical = 8.dp), color = Line)
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("${q.section.label} · ${q.spokenText.ifBlank { q.options[q.answerIndex] }}", fontWeight = FontWeight.Bold, fontSize = 13.sp, modifier = Modifier.weight(1f))
                            Text(status, color = statusColor, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                        }
                        Text(q.explanation, color = Muted, fontSize = 12.5.sp, lineHeight = 19.sp)
                    }
                }
            }
        }
    }
}
