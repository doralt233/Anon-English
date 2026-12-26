package com.anonenglish.app.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.anonenglish.app.data.local.MistakeReason
import com.anonenglish.app.data.local.MistakeReasonEntity
import com.anonenglish.app.data.local.WordEntity
import com.anonenglish.app.model.*
import com.anonenglish.app.ui.components.*
import com.anonenglish.app.ui.theme.*
import com.anonenglish.app.viewmodel.DrillViewModel
import com.anonenglish.app.viewmodel.StudyState

private val rightInk: Color @Composable get() = SuccessInk
private val wrongInk: Color @Composable get() = DangerInk

@Composable
fun DrillScreen(
    study: StudyState,
    accent: Accent,
    speech: EnglishSpeech,
    busy: Boolean,
    onMiss: (Long) -> Unit,
    focusedWords: List<WordEntity>? = null,
    initialMode: DrillMode = DrillMode.ZH_EN,
    focusedTitle: String? = null,
    focusedReason: MistakeReason? = null,
    onFocusedComplete: (passedWordIds: List<Long>) -> Unit = {},
    back: () -> Unit
) {
    val vmKey = if (focusedWords != null) {
        "drill-focus-${study.level}-${initialMode.name}-${focusedReason?.name}-${focusedWords.map { it.id }.joinToString(",")}"
    } else "drill-${study.level}-${study.today}"
    val vm: DrillViewModel = viewModel(key = vmKey) {
        DrillViewModel(study.round.practiceDeck, focusedWords = focusedWords, initialMode = initialMode, prepareInBackground = true)
    }
    val state by vm.state.collectAsStateWithLifecycle()
    val library = LocalLibrary.current
    val existingReasons by remember(study.level) { library.mistakeReasons(study.level) }.collectAsStateWithLifecycle(emptyList())
    val reasonsByKey = remember(existingReasons) { existingReasons.associateBy { it.recordKey } }
    val focus = LocalFocusManager.current
    val question = state.current
    val progress by animateFloatAsState(state.progress, label = "练习进度")
    var groupPicker by remember { mutableStateOf(false) }
    var focusedReported by remember(vmKey) { mutableStateOf(false) }
    val day = study.today.toEpochDay()

    fun suggestedReason(mode: DrillMode): MistakeReason = when (mode) {
        DrillMode.SPELL -> MistakeReason.SPELLING
        DrillMode.DICTATION -> MistakeReason.LISTENING
        DrillMode.EN_ZH, DrillMode.ZH_EN -> MistakeReason.MEANING
    }

    fun toggleReason(wordId: Long, mode: DrillMode, reason: MistakeReason) {
        val key = wordMistakeKey(mode.name, wordId, day)
        val cur = reasonsByKey[key]
        if (cur?.reason == reason && cur.resolvedAt == null) {
            library.removeMistakeReason(key)
        } else {
            library.recordMistakeReason(
                MistakeReasonEntity(
                    recordKey = key,
                    sourceType = "WORD",
                    level = study.level,
                    wordId = wordId,
                    mode = mode.name,
                    reason = reason,
                    createdAt = System.currentTimeMillis()
                )
            )
        }
    }
    LaunchedEffect(state.mode, state.index, state.group, state.retry, question) {
        speech.stop()
        if (state.mode == DrillMode.DICTATION && question != null && state.response == null) {
            kotlinx.coroutines.delay(300)
            speech.speak(question.word.english)
        }
    }
    if (groupPicker && vm.groupCount > 1) {
        GroupPickerDialog(
            levelTitle = study.level.title,
            currentGroup = state.group,
            groupCount = vm.groupCount,
            totalWords = vm.totalWordCount,
            onSelectGroup = { vm.jumpToGroup(it); groupPicker = false },
            onRandomBatch = { vm.startRandomBatch(); groupPicker = false },
            onDismiss = { groupPicker = false }
        )
    }
    BoxWithConstraints(Modifier.fillMaxSize().navigationBarsPadding().imePadding(),
        contentAlignment = Alignment.TopCenter) {
        val compact = maxHeight < 400.dp && WindowInsets.ime.getBottom(LocalDensity.current) > 0
        val short = maxHeight < 580.dp || LocalDensity.current.fontScale > 1.18f
        Column(Modifier.widthIn(max = 600.dp).fillMaxWidth().fillMaxHeight().padding(horizontal = 16.dp)) {
            if (!compact) {
                Row(Modifier.fillMaxWidth().padding(vertical = if (short) 0.dp else 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = withFeedback(back)) {
                        Icon(Glyphs.Arrow, "返回背单词", Modifier.rotate(180f))
                    }
                    Text(focusedTitle ?: "选词默写", Modifier.weight(1f), fontSize = if (short) 18.sp else 22.sp, lineHeight = 24.sp, fontWeight = FontWeight.Bold)
                    Text(
                        when {
                            focusedTitle != null -> "${study.level.title} · 针对练"
                            state.randomBatch && !state.retry -> "随机练习"
                            state.retry -> "${study.level.title} · 错题重练"
                            else -> "${study.level.title} · 第 ${state.group + 1} 组"
                        },
                        Modifier.clip(CircleShape).background(SoftAccent)
                            .clickable(enabled = vm.groupCount > 1, onClick = withFeedback { groupPicker = true })
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        color = AccentColor, fontSize = if (short) 12.sp else 14.sp, lineHeight = 18.sp)
                }
                if (!vm.isFocused) {
                    Segment(DrillMode.entries.map { it.label }, state.mode.ordinal) {
                        focus.clearFocus()
                        vm.select(DrillMode.entries[it])
                    }
                }
            }
            if (state.preparing) {
                LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = 16.dp))
                return@Column
            }
            if (question == null) {
                LaunchedEffect(state.finished, state.answers.size) {
                    if (vm.isFocused && state.finished && !focusedReported) {
                        focusedReported = true
                        val passedIds = state.questions.zip(state.answers)
                            .filter { (q, a) -> q.accepts(a) }
                            .map { (q, _) -> q.word.id }
                        if (passedIds.isNotEmpty()) onFocusedComplete(passedIds)
                    }
                }
                Summary(
                    s = state,
                    vm = vm,
                    focusedReason = focusedReason,
                    reasonsByKey = reasonsByKey,
                    day = day,
                    suggested = suggestedReason(state.mode),
                    onToggleReason = { wordId, reason -> toggleReason(wordId, state.mode, reason) },
                    back = back,
                    speak = speech::speak
                )
                return@Column
            }
            Row(Modifier.fillMaxWidth().padding(vertical = if (short) 4.dp else 10.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("第 ${state.index + 1} / ${state.questions.size} 题", color = Muted, fontSize = 14.sp)
                Text("答对 ${state.correct} 题", color = AccentColor, fontWeight = FontWeight.Bold, fontSize = 14.sp)
            }
            Progress(progress)
            key(state.index, state.mode, state.group, state.retry, question.word.id) {
                val scroll = rememberScrollState()
                val answered = state.response != null
                val check = {
                    focus.clearFocus()
                    if (!busy) vm.submit(state, onMiss = onMiss)
                }
                LaunchedEffect(answered) {
                    if (answered) scroll.animateScrollTo(scroll.maxValue)
                }
                Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(scroll).padding(vertical = if (short) 8.dp else 14.dp),
                    verticalArrangement = Arrangement.spacedBy(if (short) 8.dp else 12.dp)) {
                    PromptCard(question, state.mode, accent, compact || short && !state.mode.typing, speech::speak)
                    if (state.mode.typing) {
                        if (!answered) {
                            OutlinedTextField(value = state.draft, onValueChange = vm::type,
                                singleLine = true, label = { Text("英文拼写") },
                                placeholder = { Text("输入英文单词") },
                                modifier = Modifier.fillMaxWidth().testTag("spelling"),
                                shape = RoundedCornerShape(18.dp),
                                colors = OutlinedTextFieldDefaults.colors(focusedContainerColor = CardSurface,
                                    unfocusedContainerColor = CardSurface),
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii,
                                    autoCorrectEnabled = false, imeAction = ImeAction.Done),
                                keyboardActions = KeyboardActions(onDone = {
                                    if (state.draft.isNotBlank()) check()
                                }))
                        }
                    } else {
                        question.options.forEachIndexed { index, option ->
                            Choice(index, option, state, !busy && !answered) {
                                vm.submit(state, option, onMiss)
                            }
                        }
                    }
                    if (answered) {
                        val recKey = wordMistakeKey(state.mode.name, question.word.id, day)
                        val pickedReason = reasonsByKey[recKey]?.takeIf { it.resolvedAt == null }?.reason
                        Feedback(
                            s = state,
                            q = question,
                            speak = speech::speak,
                            selectedReason = pickedReason,
                            suggestedReason = suggestedReason(state.mode),
                            onSelectReason = { reason -> toggleReason(question.word.id, state.mode, reason) }
                        )
                    }
                    else if (!compact) Text("答错的词会加入生词本，练习不计入今日背词进度。", color = Muted,
                        fontSize = 13.sp, lineHeight = 20.sp)
                }
                if (answered || state.mode.typing) {
                    Box(Modifier.padding(vertical = 10.dp)) {
                        if (answered) MainAction(if (state.index == state.questions.lastIndex) "查看练习结果" else "下一题", !busy) {
                            vm.next(state)
                        } else MainAction("检查拼写", !busy && state.draft.isNotBlank(), check)
                    }
                }
            }
        }
    }
}

@Composable
private fun PromptCard(q: DrillQuestion, mode: DrillMode, accent: Accent, compact: Boolean, speak: (String) -> Unit) {
    val word = q.word
    Panel {
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            if (!compact) Text(mode.instruction, color = Muted, fontSize = 14.sp)
            if (mode == DrillMode.DICTATION) {
                FilledTonalButton(onClick = withFeedback { speak(word.english) },
                    modifier = Modifier.heightIn(min = 48.dp).testTag("repeatDictation")) {
                    Icon(Glyphs.Sound, null)
                    Text("  再听一遍")
                }
                if (!compact) {
                    var hint by remember(word.id) { mutableStateOf(false) }
                    TextButton(onClick = withFeedback { hint = !hint }) {
                        Text(if (hint) q.target.chinese else "同音词分不清？看看中文")
                    }
                }
            } else Text(if (mode == DrillMode.EN_ZH) word.english else q.target.chinese,
                Modifier.padding(vertical = if (compact) 2.dp else 10.dp), textAlign = TextAlign.Center,
                fontSize = if (mode == DrillMode.EN_ZH) 32.sp else 24.sp, lineHeight = 36.sp,
                fontWeight = FontWeight.Bold)
            if (mode == DrillMode.EN_ZH || mode == DrillMode.SPELL && !compact) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(if (mode == DrillMode.SPELL) "${word.english.length} 个字母"
                        else if (accent == Accent.UK) word.ukPhonetic.ifBlank { word.phonetic } else word.phonetic,
                        color = Muted)
                    Spacer(Modifier.width(8.dp))
                    SpeakButton("听单词发音") { speak(word.english) }
                }
            }
        }
    }
}

@Composable
private fun Choice(i: Int, option: WordPair, s: DrillState, enabled: Boolean, select: () -> Unit) {
    val correct = s.response != null && option == s.current?.target
    val wrong = !correct && s.response == option.english
    val ink = when { correct -> rightInk; wrong -> wrongInk; else -> MaterialTheme.colorScheme.onSurface }
    val fill = when { correct -> SuccessBg; wrong -> DangerBg; else -> CardSurface }
    Surface(onClick = withFeedback(select), enabled = enabled, shape = RoundedCornerShape(18.dp),
        color = fill, contentColor = ink,
        border = BorderStroke(1.dp, if (correct || wrong) ink.copy(alpha = 0.44f) else Line),
        modifier = Modifier.fillMaxWidth().testTag("option$i")) {
        Row(Modifier.heightIn(min = 56.dp).padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(32.dp).background(if (correct || wrong) CardSurface else SoftAccent, CircleShape),
                contentAlignment = Alignment.Center) {
                Text(('A' + i).toString(), color = if (correct || wrong) ink else AccentColor, fontWeight = FontWeight.Bold)
            }
            Spacer(Modifier.width(14.dp))
            Text(option.label(s.mode), Modifier.weight(1f), fontSize = 18.sp, lineHeight = 25.sp, color = ink)
            if (correct) Icon(Glyphs.Check, "正确选项", tint = rightInk)
            if (wrong) Icon(Glyphs.Close, "误选", tint = wrongInk)
        }
    }
}

@Composable
private fun SpellingContrast(target: String, chosen: String) {
    val start = target.commonPrefixWith(chosen, ignoreCase = true).length
    val end = target.drop(start).commonSuffixWith(chosen.drop(start), ignoreCase = true).length
    if (start + end < 2) return
    fun contrast(word: String, highlight: Color) = buildAnnotatedString {
        append(word.take(start))
        withStyle(SpanStyle(color = highlight, fontWeight = FontWeight.ExtraBold)) {
            append(word.substring(start, word.length - end))
        }
        append(word.takeLast(end))
    }
    Row(Modifier.fillMaxWidth().padding(top = 10.dp).clip(RoundedCornerShape(12.dp))
        .background(SoftAccent).padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(contrast(chosen, wrongInk), Modifier.weight(1f), color = Muted, fontSize = 17.sp)
        Text(" → ", color = Muted)
        Text(contrast(target, rightInk), Modifier.weight(1f), color = Muted, fontSize = 17.sp)
    }
}

@Composable
private fun Feedback(
    s: DrillState,
    q: DrillQuestion,
    speak: (String) -> Unit,
    selectedReason: MistakeReason? = null,
    suggestedReason: MistakeReason? = null,
    onSelectReason: (MistakeReason) -> Unit = {}
) {
    val answer = s.response ?: return
    val good = q.accepts(answer)
    val selected = q.options.find { it.english == answer }
    Panel {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(if (good) "答对了" else "再记一次", Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Polite }, fontWeight = FontWeight.Bold,
                color = if (good) rightInk else wrongInk, fontSize = 18.sp)
            SpeakButton("朗读答案") { speak(q.word.english) }
        }
        if (!good) {
            Text(if (s.mode.typing) "你的拼写  $answer" else "你选了  $answer · ${selected?.chinese}",
                color = wrongInk, lineHeight = 23.sp)
            Spacer(Modifier.height(6.dp))
        }
        Text("${q.target.english}  ·  ${q.target.chinese}", color = rightInk, fontWeight = FontWeight.Bold,
            fontSize = 17.sp, lineHeight = 25.sp)
        val rawMeaning = q.word.meaning.removePrefix("${q.word.partOfSpeech} ")
        if (rawMeaning != q.target.chinese) {
            Text(rawMeaning, color = Muted, fontSize = 14.sp, lineHeight = 22.sp)
        }
        if (!good && s.mode == DrillMode.ZH_EN && selected != null) {
            SpellingContrast(q.target.english, selected.english)
        }
        if (q.word.example.isNotBlank()) {
            Spacer(Modifier.height(10.dp))
            Text(q.word.example, lineHeight = 23.sp)
            Text(q.word.translation, color = Muted, fontSize = 14.sp, lineHeight = 22.sp)
        }
        if (!good) {
            HorizontalDivider(Modifier.padding(vertical = 8.dp), color = Line)
            MistakeReasonPicker(
                selected = selectedReason,
                suggested = suggestedReason,
                onSelect = onSelectReason
            )
        }
    }
}

@Composable
private fun ColumnScope.Summary(
    s: DrillState,
    vm: DrillViewModel,
    focusedReason: MistakeReason?,
    reasonsByKey: Map<String, MistakeReasonEntity>,
    day: Long,
    suggested: MistakeReason,
    onToggleReason: (Long, MistakeReason) -> Unit,
    back: () -> Unit,
    speak: (String) -> Unit
) {
    Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(vertical = 18.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Panel {
            Subheading(if (s.questions.isEmpty()) "暂无可练习的单词" else "本组练习完成")
            if (s.questions.isNotEmpty()) {
                Text("答对 ${s.correct} / ${s.questions.size} 题", Modifier.padding(vertical = 12.dp),
                    fontSize = 24.sp, fontWeight = FontWeight.Bold, color = AccentColor)
                Text(
                    when {
                        focusedReason != null && s.missed.isEmpty() ->
                            "「${focusedReason.label}」针对性练习已完成，相关错因记录已更新，主线背词熟练度保持不变。"
                        s.missed.isEmpty() -> "全对！换个方向再试试吧。"
                        else -> "错词已加入生词本，可在下方标记错因以便错题本生成针对性复习（可跳过）。"
                    },
                    color = Muted
                )
            }
        }
        if (s.missed.isNotEmpty()) MainAction("错题重练") { vm.retry(s) }
        if (vm.groupCount > 0 && !s.randomBatch) {
            OutlinedButton(onClick = withFeedback { vm.nextGroup(s) }, modifier = Modifier.fillMaxWidth().heightIn(min = 50.dp)) {
                Text(if (s.group + 1 < vm.groupCount) "练下一组" else "从第一组开始")
            }
        }
        if (!vm.isFocused && vm.totalWordCount > DAILY_GOAL) {
            OutlinedButton(onClick = withFeedback { vm.startRandomBatch() }, modifier = Modifier.fillMaxWidth().heightIn(min = 50.dp)) {
                Text("全库随机抽测 10 词")
            }
        }
        TextButton(onClick = withFeedback(back), modifier = Modifier.fillMaxWidth()) {
            Text(if (vm.isFocused) "返回错题本" else "返回背单词")
        }
        s.missed.forEach { w ->
            val recKey = wordMistakeKey(s.mode.name, w.id, day)
            val chosenReason = reasonsByKey[recKey]?.takeIf { it.resolvedAt == null }?.reason
            Panel {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Subheading(w.english)
                        Text(w.definition, color = Muted)
                    }
                    SpeakButton("朗读 ${w.english}") { speak(w.english) }
                }
                MistakeReasonPicker(
                    selected = chosenReason,
                    suggested = suggested,
                    onSelect = { r -> onToggleReason(w.id, r) }
                )
            }
        }
    }
}

@Composable
private fun GroupPickerDialog(
    levelTitle: String,
    currentGroup: Int,
    groupCount: Int,
    totalWords: Int,
    onSelectGroup: (Int) -> Unit,
    onRandomBatch: () -> Unit,
    onDismiss: () -> Unit
) {
    var input by remember { mutableStateOf((currentGroup + 1).toString()) }
    val parsed = input.trim().toIntOrNull()
    val valid = parsed != null && parsed in 1..groupCount
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("${levelTitle}练习分组") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("当前已收录 $totalWords 词，每组 10 词，共 $groupCount 组。", color = Muted, fontSize = 14.sp)
                OutlinedTextField(
                    value = input,
                    onValueChange = { input = it.filter(Char::isDigit).take(4) },
                    label = { Text("跳转到第几组（1–$groupCount）") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth()
                )
                FilledTonalButton(
                    onClick = withFeedback(onRandomBatch),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("从全库随机抽测 10 词", fontWeight = FontWeight.Bold)
                }
            }
        },
        confirmButton = {
            TextButton(enabled = valid, onClick = withFeedback { onSelectGroup(parsed!! - 1) }) {
                Text("跳转")
            }
        },
        dismissButton = {
            TextButton(onClick = withFeedback(onDismiss)) { Text("取消") }
        }
    )
}
