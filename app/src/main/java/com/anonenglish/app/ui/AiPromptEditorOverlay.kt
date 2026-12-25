package com.anonenglish.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.anonenglish.app.data.remote.cetRubricFor
import com.anonenglish.app.data.remote.defaultExplainSystemPrompt
import com.anonenglish.app.model.*
import com.anonenglish.app.ui.components.*
import com.anonenglish.app.ui.theme.*
import com.anonenglish.app.viewmodel.buildObjectiveExplainContext

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ExplainPromptEditorOverlay(
    paper: ExamPaper,
    questionNo: Int,
    userAns: String?,
    aiConfig: AiConfig,
    onDismiss: () -> Unit,
    onSend: (customContext: String, customSystemPrompt: String) -> Unit
) {
    var localCfg by remember(questionNo, aiConfig) { mutableStateOf(aiConfig) }
    var userText by remember(questionNo, aiConfig) {
        mutableStateOf(buildObjectiveExplainContext(paper, questionNo, userAns, aiConfig).orEmpty())
    }
    var systemText by remember(questionNo, aiConfig) {
        mutableStateOf(aiConfig.customExplainInstruction.ifBlank { defaultExplainSystemPrompt() })
    }
    var showSystem by remember { mutableStateOf(false) }

    fun rebuild(next: AiConfig) {
        localCfg = next
        userText = buildObjectiveExplainContext(paper, questionNo, userAns, next).orEmpty()
    }

    val isMatching = questionNo in 36..45
    val hasPassage = questionNo in 26..55

    BackHandler(onBack = onDismiss)

    Surface(
        modifier = Modifier.fillMaxSize().testTag("explainPromptEditor"),
        color = MaterialTheme.colorScheme.background
    ) {
        Column(
            Modifier.fillMaxSize().navigationBarsPadding().imePadding(),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Row(
                Modifier.widthIn(max = 640.dp).fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = withFeedback(onDismiss)) {
                    Icon(Glyphs.Arrow, "关闭发送编辑器", Modifier.rotate(180f))
                }
                Column(Modifier.weight(1f)) {
                    Text("调整发送内容 · 第 $questionNo 题", fontSize = 18.sp, fontWeight = FontWeight.Bold)
                    Text("勾选区块或直接编辑文本，修改仅对本次请求生效", color = Muted, fontSize = 12.sp)
                }
            }

            Column(
                Modifier
                    .widthIn(max = 640.dp)
                    .fillMaxWidth()
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Panel {
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Subheading("快速勾选发送模块")
                        TextButton(
                            onClick = withFeedback { rebuild(localCfg) },
                            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp),
                            modifier = Modifier.heightIn(min = 28.dp)
                        ) {
                            Text("重置正文", fontSize = 12.sp)
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        if (hasPassage) {
                            FilterChip(
                                selected = localCfg.includeExplainPassage,
                                onClick = withFeedback { rebuild(localCfg.copy(includeExplainPassage = !localCfg.includeExplainPassage)) },
                                label = { Text("原文 / 正确段落", fontSize = 12.sp) }
                            )
                        }
                        FilterChip(
                            selected = localCfg.includeExplainUserAnswer,
                            onClick = withFeedback { rebuild(localCfg.copy(includeExplainUserAnswer = !localCfg.includeExplainUserAnswer)) },
                            label = { Text("我的作答", fontSize = 12.sp) }
                        )
                        if (isMatching) {
                            FilterChip(
                                selected = localCfg.includeExplainWrongParagraph && localCfg.includeExplainUserAnswer,
                                enabled = localCfg.includeExplainUserAnswer,
                                onClick = withFeedback {
                                    rebuild(localCfg.copy(includeExplainWrongParagraph = !localCfg.includeExplainWrongParagraph))
                                },
                                label = { Text("误选段落对比", fontSize = 12.sp) }
                            )
                        }
                        FilterChip(
                            selected = localCfg.includeExplainHint,
                            onClick = withFeedback { rebuild(localCfg.copy(includeExplainHint = !localCfg.includeExplainHint)) },
                            label = { Text("内置参考要点", fontSize = 12.sp) }
                        )
                    }
                }

                Panel {
                    Subheading("发送给 AI 的题目内容（可自由修改）")
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "可直接删减长段落或补充你的追问（例如「重点对比一下 C 和 D 选项」）。",
                        color = Muted, fontSize = 12.sp, lineHeight = 17.sp
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = userText,
                        onValueChange = { userText = it },
                        minLines = 7,
                        maxLines = 16,
                        modifier = Modifier.fillMaxWidth().testTag("explainCustomContextInput"),
                        shape = RoundedCornerShape(14.dp),
                        textStyle = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.sp, lineHeight = 20.sp)
                    )
                }

                Panel {
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Subheading("系统精讲指令（System Prompt）")
                        TextButton(
                            onClick = withFeedback { showSystem = !showSystem },
                            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp),
                            modifier = Modifier.heightIn(min = 28.dp)
                        ) {
                            Text(if (showSystem) "收起" else "展开编辑", fontSize = 12.sp)
                        }
                    }
                    if (showSystem) {
                        Spacer(Modifier.height(6.dp))
                        OutlinedTextField(
                            value = systemText,
                            onValueChange = { systemText = it },
                            minLines = 4,
                            maxLines = 10,
                            modifier = Modifier.fillMaxWidth().testTag("explainCustomSystemInput"),
                            shape = RoundedCornerShape(14.dp),
                            textStyle = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.sp, lineHeight = 19.sp)
                        )
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                            TextButton(onClick = withFeedback { systemText = defaultExplainSystemPrompt() }) {
                                Text("恢复默认指令", fontSize = 12.sp)
                            }
                        }
                    }
                }
            }

            Surface(color = CardSurface, shadowElevation = if (LocalDark.current) 0.dp else 4.dp) {
                Row(
                    Modifier.widthIn(max = 640.dp).fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedButton(
                        onClick = withFeedback(onDismiss),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.heightIn(min = 48.dp)
                    ) {
                        Text("取消")
                    }
                    Button(
                        enabled = userText.isNotBlank(),
                        onClick = withFeedback { onSend(userText, systemText) },
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("confirmSendCustomExplain")
                    ) {
                        Text("发送给 AI 精讲", fontSize = 15.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun GradePromptEditorOverlay(
    prompt: Prompt,
    aiConfig: AiConfig,
    initialOverride: GradePayloadOverride? = null,
    confirmLabel: String = "按当前内容开始批改",
    onDismiss: () -> Unit,
    onConfirm: (GradePayloadOverride) -> Unit
) {
    var includeRubric by remember(prompt, aiConfig, initialOverride) {
        mutableStateOf(initialOverride?.includeRubric ?: aiConfig.includeRubric)
    }
    var includeReference by remember(prompt, aiConfig, initialOverride) {
        mutableStateOf(initialOverride?.includeReference ?: aiConfig.includeReference)
    }
    var rubricText by remember(prompt, initialOverride) {
        mutableStateOf(initialOverride?.rubricText ?: cetRubricFor(prompt))
    }
    var referenceText by remember(prompt, initialOverride) {
        mutableStateOf(initialOverride?.referenceText ?: prompt.sample)
    }
    var extraInstruction by remember(aiConfig, initialOverride) {
        mutableStateOf(initialOverride?.extraInstruction ?: aiConfig.customGradeInstruction)
    }

    BackHandler(onBack = onDismiss)

    Surface(
        modifier = Modifier.fillMaxSize().testTag("gradePromptEditor"),
        color = MaterialTheme.colorScheme.background
    ) {
        Column(
            Modifier.fillMaxSize().navigationBarsPadding().imePadding(),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Row(
                Modifier.widthIn(max = 640.dp).fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = withFeedback(onDismiss)) {
                    Icon(Glyphs.Arrow, "关闭批改发送编辑器", Modifier.rotate(180f))
                }
                Column(Modifier.weight(1f)) {
                    Text("调整批改发送内容", fontSize = 18.sp, fontWeight = FontWeight.Bold)
                    Text("可自由勾选并修改评分标准、参考范文与附加要求", color = Muted, fontSize = 12.sp)
                }
            }

            Column(
                Modifier
                    .widthIn(max = 640.dp)
                    .fillMaxWidth()
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Panel {
                    Subheading("本次发送模块")
                    Spacer(Modifier.height(6.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        FilterChip(
                            selected = includeRubric,
                            onClick = withFeedback { includeRubric = !includeRubric },
                            label = { Text("附带评分标准", fontSize = 12.sp) }
                        )
                        FilterChip(
                            selected = includeReference,
                            onClick = withFeedback { includeReference = !includeReference },
                            label = { Text("附带参考范文 / 译文", fontSize = 12.sp) }
                        )
                    }
                }

                if (includeRubric) {
                    Panel {
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Subheading("评分标准（可手动修改）")
                            TextButton(
                                onClick = withFeedback { rubricText = cetRubricFor(prompt) },
                                contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp),
                                modifier = Modifier.heightIn(min = 28.dp)
                            ) {
                                Text("恢复默认", fontSize = 12.sp)
                            }
                        }
                        Spacer(Modifier.height(6.dp))
                        OutlinedTextField(
                            value = rubricText,
                            onValueChange = { rubricText = it },
                            minLines = 4,
                            maxLines = 10,
                            modifier = Modifier.fillMaxWidth().testTag("gradeCustomRubricInput"),
                            shape = RoundedCornerShape(14.dp),
                            textStyle = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.sp, lineHeight = 19.sp)
                        )
                    }
                }

                if (includeReference) {
                    Panel {
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Subheading("参考范文 / 译文（可手动修改）")
                            TextButton(
                                onClick = withFeedback { referenceText = prompt.sample },
                                contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp),
                                modifier = Modifier.heightIn(min = 28.dp)
                            ) {
                                Text("恢复默认", fontSize = 12.sp)
                            }
                        }
                        Spacer(Modifier.height(6.dp))
                        OutlinedTextField(
                            value = referenceText,
                            onValueChange = { referenceText = it },
                            minLines = 4,
                            maxLines = 10,
                            modifier = Modifier.fillMaxWidth().testTag("gradeCustomRefInput"),
                            shape = RoundedCornerShape(14.dp),
                            textStyle = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.sp, lineHeight = 19.sp)
                        )
                    }
                }

                Panel {
                    Subheading("本次附加批改要求（可选）")
                    Spacer(Modifier.height(6.dp))
                    OutlinedTextField(
                        value = extraInstruction,
                        onValueChange = { extraInstruction = it },
                        placeholder = { Text("例如：请重点帮我优化连接词，并给出更地道的六级替换句", color = Muted, fontSize = 12.sp) },
                        minLines = 2,
                        maxLines = 5,
                        modifier = Modifier.fillMaxWidth().testTag("gradeCustomExtraInput"),
                        shape = RoundedCornerShape(14.dp),
                        textStyle = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.sp, lineHeight = 19.sp)
                    )
                }
            }

            Surface(color = CardSurface, shadowElevation = if (LocalDark.current) 0.dp else 4.dp) {
                Row(
                    Modifier.widthIn(max = 640.dp).fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedButton(
                        onClick = withFeedback(onDismiss),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.heightIn(min = 48.dp)
                    ) {
                        Text("取消")
                    }
                    Button(
                        onClick = withFeedback {
                            onConfirm(
                                GradePayloadOverride(
                                    includeRubric = includeRubric,
                                    includeReference = includeReference,
                                    rubricText = if (includeRubric) rubricText else null,
                                    referenceText = if (includeReference) referenceText else null,
                                    extraInstruction = extraInstruction
                                )
                            )
                        },
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("confirmSendCustomGrade")
                    ) {
                        Text(confirmLabel, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}
