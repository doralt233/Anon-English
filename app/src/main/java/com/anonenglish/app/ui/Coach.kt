package com.anonenglish.app.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.anonenglish.app.data.remote.ChatWritingApi
import com.anonenglish.app.data.remote.WritingFailure
import com.anonenglish.app.model.AiConfig
import com.anonenglish.app.model.CoachFeature
import com.anonenglish.app.ui.components.*
import com.anonenglish.app.ui.theme.*
import kotlinx.coroutines.*

internal val LocalCoach = compositionLocalOf { AiConfig() }

@Composable
internal fun CoachSettings(draft: AiConfig, change: (AiConfig) -> Unit) {
    Panel {
        Subheading("AI 学习助手")
        Text("开启总开关并保存模型配置后生效。点 AI 按钮时才发送当前词句或题目，错题分析沿用精讲的作答发送设置。可能产生费用。",fontSize=13.sp,color=Muted)
        CoachFeature.entries.forEach { feature ->
            Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
                Text(feature.label,Modifier.weight(1f))
                Switch(feature in draft.coaches,{ on ->
                    change(draft.copy(coaches=if(on) draft.coaches+feature else draft.coaches-feature))
                },Modifier.testTag("coach-${feature.name}"))
            }
        }
        OutlinedTextField(draft.coachNote,{change(draft.copy(coachNote=it.take(com.anonenglish.app.model.COACH_NOTE_LIMIT)))},
            label={Text("补充要求（选填）")},placeholder={Text("例如，多用校园生活举例")},maxLines=4,
            modifier=Modifier.fillMaxWidth())
        Text("补充要求随每次助手请求一起发送，请勿填写密码或个人资料。",color=Muted,fontSize=12.sp)
    }
}

@Composable
internal fun Coach(feature: CoachFeature, material: String) {
    val config = LocalCoach.current
    if (!config.isOnlineReady || feature !in config.coaches || material.isBlank()) return
    key(config, feature, material) {
        var answer by remember { mutableStateOf("") }
        var error by remember { mutableStateOf("") }
        var show by remember { mutableStateOf(false) }
        var run by remember { mutableIntStateOf(0) }
        var copied by remember { mutableStateOf(false) }
        val clipboard = LocalClipboardManager.current

        TextButton(onClick = withFeedback { show = true }) { Text("AI · " + feature.label) }
        if (show) {
            val waiting = answer.isBlank() && error.isBlank()
            if (waiting) LaunchedEffect(run) {
                copied = false
                try {
                    answer = withContext(Dispatchers.IO) {
                        ChatWritingApi.from(config)
                            .explainQuestion(material.take(12000), feature.prompt(config.coachNote))
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: WritingFailure) {
                    error = e.messageForUser
                } catch (_: Exception) {
                    error = "暂时无法连接，请检查网络及模型配置。"
                }
            }

            Dialog(
                onDismissRequest = { show = false },
                properties = DialogProperties(usePlatformDefaultWidth = false)
            ) {
                Surface(
                    shape = RoundedCornerShape(22.dp),
                    color = CardSurface,
                    border = BorderStroke(1.dp, Line),
                    shadowElevation = 6.dp,
                    modifier = Modifier
                        .fillMaxWidth(0.92f)
                        .widthIn(max = 560.dp)
                        .heightIn(max = 640.dp)
                        .testTag("coachDialog_${feature.name}")
                ) {
                    Column(Modifier.padding(horizontal = 18.dp, vertical = 16.dp)) {
                        Row(
                            Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(Glyphs.Pick, null, Modifier.size(18.dp), tint = AccentColor)
                            Text(
                                feature.label,
                                fontSize = 18.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            Text(
                                config.model,
                                color = AccentColor,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier
                                    .widthIn(max = 150.dp)
                                    .background(SoftAccent, CircleShape)
                                    .padding(horizontal = 8.dp, vertical = 3.dp)
                            )
                            IconButton(
                                onClick = withFeedback { show = false },
                                modifier = Modifier.size(32.dp)
                            ) {
                                Icon(Glyphs.Close, "关闭助手", Modifier.size(18.dp), tint = Muted)
                            }
                        }
                        HorizontalDivider(Modifier.padding(vertical = 10.dp), color = Line)
                        Column(
                            Modifier
                                .weight(1f, fill = false)
                                .verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            when {
                                waiting -> {
                                    LinearProgressIndicator(Modifier.fillMaxWidth())
                                    Text(
                                        "正在为你整理清晰分节讲解…",
                                        color = Muted,
                                        fontSize = 13.sp
                                    )
                                }
                                error.isNotBlank() -> {
                                    Surface(
                                        shape = RoundedCornerShape(12.dp),
                                        color = DangerBg,
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Text(
                                            error,
                                            color = DangerInk,
                                            fontSize = 13.5.sp,
                                            lineHeight = 21.sp,
                                            modifier = Modifier.padding(12.dp)
                                        )
                                    }
                                }
                                else -> {
                                    SelectionContainer {
                                        AiFormattedContent(answer)
                                    }
                                    Text(
                                        "由 ${config.model} 生成，仅供练习参考。",
                                        color = Muted,
                                        fontSize = 12.sp
                                    )
                                }
                            }
                        }
                        HorizontalDivider(Modifier.padding(top = 10.dp, bottom = 6.dp), color = Line)
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.End,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (!waiting && answer.isNotBlank()) {
                                TextButton(
                                    onClick = withFeedback {
                                        clipboard.setText(AnnotatedString(sanitizeAiMarkdown(answer)))
                                        copied = true
                                    }
                                ) {
                                    Text(if (copied) "已复制" else "复制内容", fontSize = 13.sp)
                                }
                            }
                            if (!waiting) {
                                TextButton(
                                    onClick = withFeedback {
                                        answer = ""
                                        error = ""
                                        copied = false
                                        run++
                                    }
                                ) {
                                    Text("重新生成", fontSize = 13.sp)
                                }
                            }
                            TextButton(onClick = withFeedback { show = false }) {
                                Text(if (waiting) "取消" else "关闭", fontSize = 13.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }
        }
    }
}
