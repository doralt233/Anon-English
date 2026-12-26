package com.anonenglish.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.anonenglish.app.model.*
import com.anonenglish.app.ui.components.*
import com.anonenglish.app.ui.theme.*
import com.anonenglish.app.viewmodel.StudyState
import com.anonenglish.app.viewmodel.WritingState
import com.anonenglish.app.viewmodel.WritingViewModel

@Composable
internal fun WritingScreen(
    study: StudyState,
    busy: Boolean,
    save: (Phrase) -> Unit,
    exit: () -> Unit,
    aiConfig: AiConfig = AiConfig(),
    openAiSettings: () -> Unit = {},
    vm: WritingViewModel = viewModel()
) {
    val state by vm.state.collectAsStateWithLifecycle()
    val result = state.report
    val back = if (result != null) vm::backToDraft else exit
    val online = aiConfig.isOnlineReady
    var showCustomGrade by remember { mutableStateOf(false) }
    BackHandler(enabled = result != null && !showCustomGrade) { vm.backToDraft() }
    BoxWithConstraints(Modifier.fillMaxSize().navigationBarsPadding().imePadding(), contentAlignment = Alignment.TopCenter) {
        val short = maxHeight < 230.dp
        val compact = maxHeight < 390.dp
        Column(Modifier.fillMaxHeight().widthIn(max = 640.dp).fillMaxWidth()) {
            if (!short) Row(Modifier.fillMaxWidth().padding(start = 4.dp, end = 16.dp, top = 4.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = withFeedback(back)) {
                    Icon(Glyphs.Arrow, if (result == null) "返回听说读写" else "返回草稿", Modifier.rotate(180f))
                }
                Text(if (result == null) "写作/翻译练手" else "批改结果", Modifier.weight(1f),
                    fontWeight = FontWeight.Bold, fontSize = 20.sp)
                Text(
                    if (online) "AI · ${aiConfig.model}" else "离线模拟",
                    Modifier
                        .widthIn(max = 196.dp)
                        .clip(CircleShape)
                        .background(SoftAccent)
                        .clickable(onClick = withFeedback(openAiSettings))
                        .padding(horizontal = 10.dp, vertical = 6.dp)
                        .testTag("writingAiBadge"),
                    fontSize = 12.sp,
                    color = AccentColor,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (result == null) {
                Editor(
                    state = state,
                    aiConfig = aiConfig,
                    compact = compact,
                    select = vm::select,
                    edit = vm::edit,
                    submit = { vm.submit(aiConfig) },
                    customizeSend = { showCustomGrade = true },
                    openAiSettings = openAiSettings
                )
            } else {
                Report(
                    prompt = state.prompt,
                    result = result,
                    mock = !state.usedOnlineAi,
                    usedModel = state.usedModel,
                    study = study,
                    busy = busy,
                    save = save,
                    revise = vm::backToDraft
                )
            }
        }
        if (showCustomGrade && result == null) {
            GradePromptEditorOverlay(
                prompt = state.prompt,
                aiConfig = aiConfig,
                onDismiss = { showCustomGrade = false },
                onConfirm = { override ->
                    showCustomGrade = false
                    vm.submit(aiConfig, override)
                }
            )
        }
    }
}

@Composable
private fun ColumnScope.Editor(
    state: WritingState,
    aiConfig: AiConfig,
    compact: Boolean,
    select: (Int) -> Unit,
    edit: (String) -> Unit,
    submit: () -> Unit,
    customizeSend: () -> Unit,
    openAiSettings: () -> Unit
) {
    val focus = LocalFocusManager.current
    val prompt = state.prompt
    val essay = prompt.type == Exercise.ESSAY
    val mock = !aiConfig.isOnlineReady
    val scroll = rememberScrollState()
    LaunchedEffect(state.selected) { scroll.scrollTo(0) }
    Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(scroll).padding(horizontal = 16.dp)
        .padding(bottom = 20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Segment(listOf("英语写作", "汉译英"), state.selected) {
            if (!state.submitting) { focus.clearFocus(); select(it) }
        }
        Panel {
            Text(prompt.source, color = AccentColor, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(8.dp))
            Subheading(prompt.title)
            Spacer(Modifier.height(6.dp))
            Text(prompt.task, color = Muted, fontSize = 15.sp, lineHeight = 24.sp)
        }
        key(prompt.type) {
            HintCard(prompt.hints)
            OutlinedTextField(value = state.draft, onValueChange = edit,
                modifier = Modifier.fillMaxWidth().testTag("draft"),
                enabled = !state.submitting, singleLine = false, minLines = if (compact) 3 else 6, maxLines = if (compact) 4 else 12,
                label = { Text(if (essay) "我的作文" else "我的译文") },
                placeholder = { Text(if (essay) "In my view, …" else "The dates of …", color = Muted) },
                shape = RoundedCornerShape(18.dp),
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences,
                    keyboardType = KeyboardType.Text),
                colors = OutlinedTextFieldDefaults.colors(focusedContainerColor = CardSurface,
                    unfocusedContainerColor = CardSurface, unfocusedBorderColor = Muted.copy(alpha = .45f)),
                textStyle = MaterialTheme.typography.bodyLarge.copy(fontSize = 18.sp, lineHeight = 28.sp))
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                if (mock) "当前使用离线模拟批改，点击右侧可配置在线 AI 接口。"
                else "提交后将由 ${aiConfig.model} 在线逐句批改，请勿填写个人敏感信息。",
                Modifier.weight(1f),
                color = Muted, fontSize = 13.sp, lineHeight = 20.sp
            )
            if (!mock) {
                TextButton(
                    enabled = state.canSubmit,
                    onClick = withFeedback { focus.clearFocus(); customizeSend() },
                    modifier = Modifier.testTag("writingCustomizeSend")
                ) {
                    Text("调整发送", fontSize = 13.sp)
                }
            }
            TextButton(onClick = withFeedback(openAiSettings)) {
                Text(if (mock) "配置 AI" else "切换模型", fontSize = 13.sp)
            }
        }
    }
    // A non-scrolling action bar above the consumed IME/navigation insets.
    Surface(color = CardSurface, shadowElevation = if (LocalDark.current) 0.dp else 4.dp) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp)) {
            val error = when {
                state.draft.length > MAX_DRAFT -> "请缩短至 $MAX_DRAFT 个字符以内。"
                state.draft.isNotBlank() && state.count == 0 -> "请至少输入一个英文单词。"
                else -> state.error
            }
            if (error != null) Text(error, Modifier.padding(bottom = 6.dp),
                color = MaterialTheme.colorScheme.error, fontSize = 14.sp)
            if (essay && !compact) {
                LinearProgressIndicator(
                    progress = { (state.count / 120f).coerceIn(0f, 1f) },
                    color = if (state.count > 180) WarningInk else if (state.count >= 120) SuccessInk else AccentColor,
                    trackColor = Track, modifier = Modifier.fillMaxWidth().height(4.dp)
                )
                Spacer(Modifier.height(8.dp))
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("已写 ${state.count} 词", color = if (essay && state.count > 180) WarningInk else AccentColor, fontWeight = FontWeight.Bold)
                    Text(if (essay) "目标 120–180 词" else "汉译英练习", color = Muted, fontSize = 13.sp)
                }
                Button(enabled = state.canSubmit, onClick = withFeedback { focus.clearFocus(); submit() },
                    modifier = Modifier.weight(1.1f).heightIn(min = 52.dp), shape = RoundedCornerShape(16.dp),
                    contentPadding = PaddingValues(horizontal = 10.dp)) {
                    if (state.submitting) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                    else Icon(Glyphs.Pencil, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(if (state.submitting) "批改中" else "AI 批改", fontSize = 16.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
private fun HintCard(hints: List<Pair<String, String>>) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    Surface(shape = RoundedCornerShape(18.dp), color = SoftAccent.copy(alpha = .68f)) {
        Column {
            Row(Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = withFeedback { expanded = !expanded })
                .heightIn(min = 52.dp).padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Glyphs.Quote, null, tint = AccentColor, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(8.dp))
                Text("初学者万能句型提示", Modifier.weight(1f), fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
                Text(if (expanded) "收起" else "展开", color = AccentColor, fontSize = 14.sp)
            }
            AnimatedVisibility(expanded) {
                Column(Modifier.padding(horizontal = 16.dp).padding(bottom = 14.dp)) {
                    hints.forEach { (en, zh) ->
                        Text(en, color = AccentColor, fontWeight = FontWeight.Bold)
                        Text(zh, Modifier.padding(bottom = 8.dp), color = Muted, fontSize = 14.sp)
                    }
                }
            }
        }
    }
}

@Composable
private fun ColumnScope.Report(prompt: Prompt, result: ReviewReport, mock: Boolean, usedModel: String, study: StudyState,
                               busy: Boolean, save: (Phrase) -> Unit, revise: () -> Unit) {
    LazyColumn(Modifier.weight(1f).testTag("report"), contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)) {
        item {
            Panel {
                Text(
                    if (mock) prompt.title else "${prompt.title} · AI 模型 $usedModel",
                    color = Muted
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("估算得分", fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.width(12.dp))
                    Text(result.score.toString(), color = AccentColor, fontSize = 38.sp, lineHeight = 50.sp,
                        fontWeight = FontWeight.Bold)
                    Text(" / 15", color = Muted, fontSize = 18.sp)
                }
                Text(result.encouragement, lineHeight = 25.sp)
                if (mock) Text("模拟分数仅按篇幅和规则命中估算，不能预测考试成绩。",
                    Modifier.padding(top = 8.dp), color = Muted, fontSize = 13.sp, lineHeight = 20.sp)
            }
        }
        item { Subheading("逐句纠错") }
        if (result.corrections.isEmpty()) {
            item {
                Text(if (mock) "本次未命中离线规则。下面是独立的教学示例。" else "本次未返回需要修改的句子。", color = Muted)
            }
            if (mock) item { Comparison(prompt.example, "教学示例") }
        } else {
            items(result.corrections) { Comparison(it, "原句") }
        }
        item {
            Panel {
                Subheading(if (prompt.type == Exercise.ESSAY) "高分润色范文" else "高分参考译文")
                if (mock) Text("本题示范答案", color = Muted, fontSize = 13.sp)
                Text(result.modelAnswer, Modifier.padding(top = 10.dp), fontSize = 17.sp, lineHeight = 27.sp)
            }
        }
        item {
            Panel {
                Subheading("万能词组")
                Text("可收藏到${study.level.title}生词本", color = Muted, fontSize = 14.sp)
                result.phrases.forEach { phrase ->
                    val saved = study.mistakes.any { it.word.english.equals(phrase.english, true) }
                    HorizontalDivider(Modifier.padding(vertical = 12.dp), color = Line)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(phrase.english, fontWeight = FontWeight.SemiBold)
                            Text(phrase.meaning, color = Muted, fontSize = 14.sp)
                        }
                        TextButton(onClick = withFeedback { save(phrase) }, enabled = !busy && !saved) {
                            Text(if (saved) "已收藏" else "收藏")
                        }
                    }
                }
            }
        }
        item { MainAction("返回修改", onClick = revise) }
    }
}

@Composable
private fun Comparison(change: Correction, label: String) {
    Panel {
        Text(label, color = DangerInk, fontSize = 14.sp)
        Text(change.original, Modifier.padding(top = 4.dp).fillMaxWidth()
            .background(DangerBg, RoundedCornerShape(12.dp)).padding(12.dp),
            color = DangerInk, textDecoration = TextDecoration.LineThrough, lineHeight = 24.sp)
        Text("修正句", Modifier.padding(top = 12.dp), color = SuccessInk, fontSize = 14.sp)
        Text(change.corrected, Modifier.padding(top = 4.dp).fillMaxWidth()
            .background(SuccessBg, RoundedCornerShape(12.dp)).padding(12.dp),
            color = SuccessInk, lineHeight = 24.sp)
        Text(change.reason, Modifier.padding(top = 12.dp), color = Muted, lineHeight = 23.sp)
    }
}
