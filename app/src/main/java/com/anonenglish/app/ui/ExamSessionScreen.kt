package com.anonenglish.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.anonenglish.app.data.local.ExamAttemptEntity
import com.anonenglish.app.model.*
import com.anonenglish.app.ui.components.*
import com.anonenglish.app.ui.theme.*
import com.anonenglish.app.viewmodel.ExamSessionState
import com.anonenglish.app.viewmodel.ExamTab
import com.anonenglish.app.viewmodel.ExamViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

private val examCorrectInk: Color @Composable get() = SuccessInk
private val examCorrectBg: Color @Composable get() = SuccessBg
private val examWrongInk: Color @Composable get() = DangerInk
private val examWrongBg: Color @Composable get() = DangerBg
private val bankedSlotRegex = Regex("\\[(2[6-9]|3[0-5])]")

@Composable
fun ExamSessionScreen(
    paper: ExamPaper,
    mode: ExamMode,
    history: ExamAttemptEntity? = null,
    draft: com.anonenglish.app.data.local.ExamDraft? = null,
    aiConfig: AiConfig = AiConfig(),
    openAiSettings: () -> Unit = {},
    savedWords: Set<String> = emptySet(),
    busy: Boolean = false,
    onSavePhrase: (Phrase) -> Unit = {},
    onSaveAttempt: (ExamAttemptEntity) -> Unit,
    exit: () -> Unit
) {
    val vmKey = if (history != null) "exam-rev-${history.id}" else "exam-${paper.id}-${mode.name}"
    val vm: ExamViewModel = viewModel(key = vmKey) { ExamViewModel(paper, mode, history, draft) }
    // Isolate per-second countdown ticks from the main exam body so scrolling never recomposes at 1Hz.
    val state by vm.contentState.collectAsStateWithLifecycle()

    val library = LocalLibrary.current
    val dirty = state.hasAnyInput || draft != null
    LaunchedEffect(state.answers, state.activeTab, state.writingDraft, state.translationDraft, state.submitted, dirty) {
        if (dirty && !state.submitted) {
            delay(300)
            vm.checkpoint()?.let { library.keep(it) }
        }
    }
    LaunchedEffect(vm, state.submitted) {
        if (!state.submitted) {
            vm.state.map { it.elapsedSec / 10 }.distinctUntilChanged().collect { _ ->
                val cur = vm.state.value
                if (!cur.submitted && (cur.hasAnyInput || draft != null)) {
                    vm.checkpoint()?.let { library.keep(it) }
                }
            }
        }
    }
    val shouldSave by rememberUpdatedState(dirty)
    LifecycleStartEffect(vm) {
        onStopOrDispose {
            if (shouldSave || vm.state.value.hasAnyInput || draft != null)
                vm.checkpoint()?.let { library.keep(it) }
        }
    }

    val context = androidx.compose.ui.platform.LocalContext.current
    val audioPlayer = remember(paper.id) { ExamAudioPlayer(context) }
    LaunchedEffect(paper.listening.audioUrl) {
        audioPlayer.refreshCacheStatus(paper.listening.audioUrl)
    }
    DisposableEffect(audioPlayer) {
        onDispose { audioPlayer.release() }
    }
    LifecycleStartEffect(audioPlayer) {
        onStopOrDispose { audioPlayer.pause() }
    }
    LaunchedEffect(state.activeTab) {
        if (state.activeTab != ExamTab.LISTENING) audioPlayer.pause()
    }

    val owner = LocalLifecycleOwner.current
    val ticking = !state.submitted && !state.timerPaused
    LaunchedEffect(owner, ticking) {
        if (ticking) owner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            while (vm.state.value.remainingSec > 0) {
                delay(1_000L)
                vm.tickSecond()
            }
        }
    }

    var saving by remember { mutableStateOf(false) }
    var confirmExit by remember { mutableStateOf(false) }
    var confirmSubmit by remember { mutableStateOf(false) }
    var showSheet by remember { mutableStateOf(false) }
    var editingExplainNo by remember { mutableStateOf<Int?>(null) }
    var editingGradeType by remember { mutableStateOf<Exercise?>(null) }
    val writingOverride = state.writingOverride
    val translationOverride = state.translationOverride
    val pendingGrade = state.gradingSubjective || state.subjectiveError != null
    var pendingRestart by remember { mutableStateOf(false) }
    fun restart() {
        audioPlayer.pause()
        if (pendingGrade) {
            pendingRestart = true
            confirmExit = true
        } else vm.restart(if (state.fromHistory) draft else null)
    }

    val tryExit = {
        pendingRestart = false
        if ((!state.submitted && state.hasAnyInput) || pendingGrade) confirmExit = true
        else {
            audioPlayer.pause()
            exit()
        }
    }
    BackHandler(enabled = editingExplainNo == null && editingGradeType == null, onBack = tryExit)

    Box(Modifier.fillMaxSize()) {
    Column(
        Modifier.fillMaxSize().navigationBarsPadding().imePadding(),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // Top Exam Bar
        Column(Modifier.widthIn(max = 660.dp).fillMaxWidth().padding(horizontal = 12.dp)) {
            Row(
                Modifier.fillMaxWidth().padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = withFeedback(tryExit)) {
                    Icon(Glyphs.Arrow, "返回真题中心", Modifier.rotate(180f))
                }
                Column(Modifier.weight(1f)) {
                    Text(
                        mode.title,
                        fontSize = 17.sp, fontWeight = FontWeight.Bold,
                        maxLines = 1, overflow = TextOverflow.Ellipsis
                    )
                    Text(paper.title, color = Muted, fontSize = 12.sp, maxLines = 1)
                }
                ExamTimerPill(vm = vm, onPauseAudio = audioPlayer::pause)
            }

            // Multi-section tab bar when more than 1 section
            if (state.tabs.size > 1) {
                Row(
                    Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(bottom = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    state.tabs.forEach { tab ->
                        val selected = tab == state.activeTab
                        val (done, total) = state.tabAnswered(tab)
                        FilterChip(
                            selected = selected,
                            onClick = withFeedback { vm.selectTab(tab) },
                            border = null,
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = AccentColor,
                                selectedLabelColor = MaterialTheme.colorScheme.onPrimary,
                                containerColor = CardSurface,
                                labelColor = Muted
                            ),
                            label = {
                                Text(
                                    "${tab.label} $done/$total",
                                    fontSize = 13.sp,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                                )
                            }
                        )
                    }
                }
            }
        }

        // Main Content Body
        Box(Modifier.widthIn(max = 660.dp).fillMaxWidth().weight(1f)) {
            val triggerAiExplain: (Int) -> Unit = { qNo ->
                if (aiConfig.isOnlineReady) vm.explainObjectiveQuestion(qNo, aiConfig)
                else openAiSettings()
            }
            val openCustomizeExplain: (Int) -> Unit = { qNo ->
                if (aiConfig.isOnlineReady) editingExplainNo = qNo
                else openAiSettings()
            }
            when (state.activeTab) {
                ExamTab.LISTENING -> ListeningExamSection(
                    state = state,
                    aiConfig = aiConfig,
                    audioPlayer = audioPlayer,
                    url = paper.listening.audioUrl,
                    onChoose = vm::choose,
                    onExplain = triggerAiExplain,
                    onCustomizeExplain = openCustomizeExplain,
                    onToggleOnlyWrong = vm::toggleOnlyWrong,
                    onRestart = ::restart,
                    onExit = tryExit
                )
                ExamTab.BANKED -> BankedClozeSection(
                    state = state,
                    aiConfig = aiConfig,
                    onChoose = vm::choose,
                    onClear = vm::clearChoice,
                    onExplain = triggerAiExplain,
                    onCustomizeExplain = openCustomizeExplain,
                    onToggleOnlyWrong = vm::toggleOnlyWrong,
                    onRestart = ::restart,
                    onExit = tryExit
                )
                ExamTab.MATCHING -> MatchingSection(
                    state = state,
                    aiConfig = aiConfig,
                    onChoose = vm::choose,
                    onExplain = triggerAiExplain,
                    onCustomizeExplain = openCustomizeExplain,
                    onToggleOnlyWrong = vm::toggleOnlyWrong,
                    onRestart = ::restart,
                    onExit = tryExit
                )
                ExamTab.CAREFUL -> CarefulReadingSection(
                    state = state,
                    aiConfig = aiConfig,
                    onChoose = vm::choose,
                    onExplain = triggerAiExplain,
                    onCustomizeExplain = openCustomizeExplain,
                    onToggleOnlyWrong = vm::toggleOnlyWrong,
                    onRestart = ::restart,
                    onExit = tryExit
                )
                ExamTab.WRITING -> SubjectiveExamSection(
                    state = state,
                    isEssay = true,
                    aiConfig = aiConfig,
                    hasCustomSend = writingOverride != null,
                    savedWords = savedWords,
                    busy = busy,
                    onEdit = vm::editWriting,
                    onOpenAiSettings = openAiSettings,
                    onCustomizeSend = { editingGradeType = Exercise.ESSAY },
                    onRetryAi = { vm.retrySubjectiveGrading(aiConfig, onSaveAttempt, writingOverride, translationOverride) },
                    onFallbackOffline = { vm.fallbackToOfflineGrading(onSaveAttempt) },
                    onSavePhrase = onSavePhrase,
                    onRestart = ::restart,
                    onExit = tryExit
                )
                ExamTab.TRANSLATION -> SubjectiveExamSection(
                    state = state,
                    isEssay = false,
                    aiConfig = aiConfig,
                    hasCustomSend = translationOverride != null,
                    savedWords = savedWords,
                    busy = busy,
                    onEdit = vm::editTranslation,
                    onOpenAiSettings = openAiSettings,
                    onCustomizeSend = { editingGradeType = Exercise.TRANSLATION },
                    onRetryAi = { vm.retrySubjectiveGrading(aiConfig, onSaveAttempt, writingOverride, translationOverride) },
                    onFallbackOffline = { vm.fallbackToOfflineGrading(onSaveAttempt) },
                    onSavePhrase = onSavePhrase,
                    onRestart = ::restart,
                    onExit = tryExit
                )
            }
        }

        // Bottom Submit / Navigation Bar
        if (!state.submitted) {
            Surface(color = CardSurface, shadowElevation = if (LocalDark.current) 0.dp else 4.dp) {
                Row(
                    Modifier.widthIn(max = 660.dp).fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (state.objectiveQuestionNos.isNotEmpty()) {
                        OutlinedButton(
                            onClick = withFeedback { showSheet = true },
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.heightIn(min = 48.dp)
                        ) {
                            Text(
                                "答题卡 ${state.answeredObjectiveCount}/${state.objectiveQuestionNos.size}",
                                fontSize = 14.sp, fontWeight = FontWeight.SemiBold
                            )
                        }
                    } else {
                        val wc = if (state.activeTab == ExamTab.WRITING) wordCount(state.writingDraft)
                        else wordCount(state.translationDraft)
                        Text(
                            "已写 $wc 词",
                            color = AccentColor, fontWeight = FontWeight.Bold, fontSize = 15.sp,
                            modifier = Modifier.weight(0.7f)
                        )
                    }
                    Button(
                        onClick = withFeedback {
                            if (state.answeredObjectiveCount < state.objectiveQuestionNos.size ||
                                (state.mode == ExamMode.MOCK_FULL && aiConfig.isOnlineReady &&
                                    (wordCount(state.writingDraft) + wordCount(state.translationDraft) > 0))
                            ) {
                                confirmSubmit = true
                            } else {
                                audioPlayer.pause()
                                vm.submit(aiConfig, onSaveAttempt, writingOverride, translationOverride)
                            }
                        },
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("submitExam"),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Text(
                            when {
                                state.objectiveQuestionNos.isEmpty() && aiConfig.isOnlineReady -> "提交 AI 批改"
                                state.objectiveQuestionNos.isEmpty() -> "提交批改并看范文"
                                else -> "交卷阅卷"
                            },
                            fontSize = 15.sp, fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }
    }
    editingExplainNo?.let { qNo ->
        ExplainPromptEditorOverlay(
            paper = paper,
            questionNo = qNo,
            userAns = state.answers[qNo],
            aiConfig = aiConfig,
            onDismiss = { editingExplainNo = null },
            onSend = { customCtx, customSys ->
                editingExplainNo = null
                vm.explainObjectiveQuestion(qNo, aiConfig, customCtx, customSys)
            }
        )
    }
    editingGradeType?.let { type ->
        val prompt = remember(paper.id, type) { vm.buildSubjectivePrompt(paper, type) }
        GradePromptEditorOverlay(
            prompt = prompt,
            aiConfig = aiConfig,
            initialOverride = if (type == Exercise.ESSAY) writingOverride else translationOverride,
            confirmLabel = "保存本次发送设置",
            onDismiss = { editingGradeType = null },
            onConfirm = { override ->
                vm.customizeGrade(type, override)
                editingGradeType = null
            }
        )
    }
    }

    if (confirmExit && state.submitted) {
        val action = if (pendingRestart) "再练一遍" else "退出"
        AlertDialog(
            onDismissRequest = { confirmExit = false },
            title = { Text(if (pendingGrade) "在线批改尚未完成" else "批改结果已保存") },
            text = { Text(if (pendingGrade) "现在$action 将结束在线批改，用离线估分保存整份作答。" else "现在可以继续操作。") },
            confirmButton = {
                TextButton(onClick = withFeedback {
                    confirmExit = false
                    if (pendingGrade) vm.fallbackToOfflineGrading(onSaveAttempt)
                    if (pendingRestart) vm.restart() else exit()
                }) { Text(if (pendingGrade) "离线保存并$action" else action) }
            },
            dismissButton = { TextButton(onClick = withFeedback { confirmExit = false }) { Text("留在此页") } }
        )
    } else if (confirmExit && vm.isPractice) {
        AlertDialog(
            onDismissRequest = { confirmExit = false },
            title = { Text("退出重练？") },
            text = { Text("本次重练尚未交卷，退出会丢弃新答案。原成绩和计时草稿都会保留。") },
            confirmButton = { TextButton(onClick = withFeedback { audioPlayer.pause(); exit() }) { Text("退出重练") } },
            dismissButton = { TextButton(onClick = withFeedback { confirmExit = false }) { Text("继续作答") } }
        )
    } else if (confirmExit) {
        AlertDialog(
            onDismissRequest = { if (!saving) confirmExit = false },
            title = { Text("退出当前练习？") },
            text = { Text("本次答案和剩余时间会保存在本机。回到真题中心即可继续。") },
            confirmButton = {
                TextButton(enabled = !saving, onClick = withFeedback {
                    val snapshot = vm.checkpoint() ?: return@withFeedback
                    saving = true
                    audioPlayer.pause()
                    library.keep(snapshot) {
                        if (owner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
                            confirmExit = false
                            exit()
                        }
                    }.invokeOnCompletion { saving = false }
                }) {
                    Text(if (saving) "保存中…" else "保存并退出")
                }
            },
            dismissButton = {
                TextButton(enabled = !saving, onClick = withFeedback { confirmExit = false }) { Text("继续作答") }
            }
        )
    }

    if (confirmSubmit) {
        val unanswered = state.objectiveQuestionNos.size - state.answeredObjectiveCount
        val noInput = !state.hasAnyInput
        AlertDialog(
            onDismissRequest = { confirmSubmit = false },
            title = { Text(if (noInput) "尚未作答任何题目" else "确认现在交卷？") },
            text = { Text(buildString {
                if (noInput) {
                    append("你还没有选择任何答案或填写内容。直接查看参考答案与解析不会计入「已完成」记录与模考成绩。")
                } else {
                    if (unanswered > 0) append("客观题还有 $unanswered 题未作答。")
                    if (aiConfig.isOnlineReady && wordCount(state.writingDraft) + wordCount(state.translationDraft) > 0) {
                        append("交卷后，已填写的作文或译文将发送至 ${aiConfig.model} 批改。")
                    } else append("交卷后将核对答案并保存成绩。")
                }
            }) },
            confirmButton = {
                TextButton(onClick = withFeedback {
                    confirmSubmit = false
                    audioPlayer.pause()
                    vm.submit(aiConfig, onSaveAttempt, writingOverride, translationOverride)
                }) { Text(if (noInput) "仅看解析" else "立即交卷") }
            },
            dismissButton = {
                TextButton(onClick = withFeedback { confirmSubmit = false }) { Text(if (noInput) "继续作答" else "继续检查") }
            }
        )
    }

    if (showSheet) {
        AnswerSheetDialog(
            state = state,
            onJumpTab = { tab -> vm.selectTab(tab); showSheet = false },
            onDismiss = { showSheet = false }
        )
    }
}

@Composable
private fun ScoreSummaryBanner(
    state: ExamSessionState,
    onToggleOnlyWrong: () -> Unit,
    onRestart: () -> Unit,
    onExit: () -> Unit
) {
    val result = state.result ?: return
    Panel {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(
                    when {
                        state.fromHistory -> "历史练习复盘"
                        state.gradingSubjective -> "AI 批改中 · 暂未计入主观题"
                        state.subjectiveError != null -> "批改失败 · 请在主观题页重试或离线估分"
                        else -> "本次阅卷成绩"
                    },
                    color = AccentColor, fontSize = 13.sp, fontWeight = FontWeight.Bold
                )
                Row(verticalAlignment = Alignment.Bottom) {
                    Text(
                        "${result.estimatedScore}",
                        color = AccentColor, fontSize = 40.sp, lineHeight = 46.sp, fontWeight = FontWeight.ExtraBold
                    )
                    Text(
                        " / ${result.maxScore} 分",
                        Modifier.padding(bottom = 6.dp), color = Muted, fontSize = 16.sp
                    )
                }
                Text(
                    if (state.objectiveQuestionNos.isEmpty()) {
                        "主观题估分 ${result.correctCount} / ${result.totalCount} · 用时 ${formatDuration(state.elapsedSec)}"
                    } else {
                        "客观题答对 ${result.correctCount} / ${result.totalCount}" +
                    if (state.elapsedSec > 0) " · 用时 ${formatDuration(state.elapsedSec)}" else ""
                    },
                    color = Muted, fontSize = 13.sp
                )
            }
        }
        Spacer(Modifier.height(10.dp))
        if (!state.savedAsCompleted && !state.fromHistory) {
            Text(
                "本次未作答题目，仅预览答案与解析，未收入「已完成」记录。",
                color = examWrongInk,
                fontSize = 12.5.sp,
                fontWeight = FontWeight.SemiBold,
                lineHeight = 18.sp
            )
            Spacer(Modifier.height(6.dp))
        }
        val uri = androidx.compose.ui.platform.LocalUriHandler.current
        var sourceFailed by remember { mutableStateOf(false) }
        Text("按公开整理版参考答案估分，仅供自测。", color = Muted, fontSize = 12.sp)
        TextButton(onClick = {
            runCatching { uri.openUri(state.paper.sourceUrl) }.onFailure { sourceFailed = true }
        }) { Text(if (sourceFailed) "未找到浏览器" else "查看试卷底本 · 南京大学") }
        result.sections.forEach { sec ->
            Row(
                Modifier.fillMaxWidth().padding(vertical = 3.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(sec.label, Modifier.width(88.dp), fontSize = 13.sp, fontWeight = FontWeight.Medium)
                Box(Modifier.weight(1f)) {
                    Progress(if (sec.maxScore == 0) 0f else sec.score.toFloat() / sec.maxScore)
                }
                Spacer(Modifier.width(10.dp))
                Text(
                    "${sec.correct}/${sec.total} (${sec.score}分)",
                    fontSize = 12.sp, color = Muted, modifier = Modifier.width(86.dp)
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(
            "总分按权重相加后取整，仅供练习参考。分项单独取整，合计可能略有差异。",
            color = Muted, fontSize = 12.sp
        )
        Spacer(Modifier.height(12.dp))
        @OptIn(ExperimentalLayoutApi::class)
        FlowRow(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            if (state.objectiveQuestionNos.isNotEmpty()) {
                FilterChip(
                    selected = state.reviewOnlyWrong,
                    onClick = withFeedback(onToggleOnlyWrong),
                    label = { Text(if (state.reviewOnlyWrong) "显示全部题目" else "仅看错题") }
                )
            }
            OutlinedButton(onClick = withFeedback(onRestart), shape = RoundedCornerShape(12.dp)) {
                Text("再练一遍")
            }
            TextButton(onClick = withFeedback(onExit)) { Text("返回") }
        }
    }
}

@Composable
private fun ExamTimerPill(vm: ExamViewModel, onPauseAudio: () -> Unit) {
    val timer by vm.timerState.collectAsStateWithLifecycle()
    val (remainingSec, timerPaused, submitted) = timer
    if (!submitted) {
        Text(
            if (remainingSec == 0) "时间到" else
                (if (timerPaused) "已暂停 " else "") + formatDuration(remainingSec),
            Modifier.clip(CircleShape)
                .background(if (remainingSec <= 300) examWrongBg else SoftAccent)
                .clickable(enabled = remainingSec > 0, onClick = withFeedback {
                    if (!timerPaused) onPauseAudio()
                    vm.toggleTimerPause()
                })
                .padding(horizontal = 10.dp, vertical = 6.dp),
            color = if (remainingSec <= 300) examWrongInk else AccentColor,
            fontSize = 13.sp, fontWeight = FontWeight.Bold
        )
    } else {
        Text(
            "复盘模式",
            Modifier.background(examCorrectBg, CircleShape)
                .padding(horizontal = 10.dp, vertical = 6.dp),
            color = examCorrectInk, fontSize = 13.sp, fontWeight = FontWeight.Bold
        )
    }
}

@Composable
private fun ExamListeningAudioCard(audioPlayer: ExamAudioPlayer, url: String) {
    val audioState by audioPlayer.state.collectAsStateWithLifecycle()
    val rates = remember { listOf(0.75f, 1f, 1.25f) }
    Surface(
        color = CardSurface,
        shadowElevation = 0.dp,
        border = BorderStroke(1.dp, Line),
        shape = RoundedCornerShape(AppTokens.CardRadius),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp)
    ) {
        Column(Modifier.padding(horizontal = 12.dp, vertical = 6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                FilledIconButton(
                    onClick = withFeedback { audioPlayer.playOrToggle(url) },
                    modifier = Modifier.size(44.dp)
                ) {
                    if (audioState.status == AudioStatus.PREPARING) {
                        CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimary)
                    } else {
                        Icon(
                            if (audioState.status == AudioStatus.PLAYING) Glyphs.Stop else Glyphs.Play,
                            if (audioState.status == AudioStatus.PLAYING) "暂停音频" else "播放真题听力",
                            Modifier.size(22.dp)
                        )
                    }
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        when (audioState.status) {
                            AudioStatus.PREPARING -> "缓冲中 · 点击暂停"
                            AudioStatus.PLAYING -> "听力播放中"
                            AudioStatus.PAUSED -> "已暂停 · 点击继续"
                            AudioStatus.ERROR -> "音频加载失败"
                            AudioStatus.IDLE -> "播放真题听力"
                        },
                        fontSize = 14.sp, fontWeight = FontWeight.Bold
                    )
                    val posText = formatDuration(audioState.positionMs / 1000)
                    val durText = if (audioState.durationMs > 0) formatDuration(audioState.durationMs / 1000) else "--:--"
                    val cacheTag = if (audioState.isOfflineCached) " · 已离线缓存" else " · 在线原声"
                    Text("$posText / $durText$cacheTag", color = Muted, fontSize = 12.sp)
                }
                Box {
                    var expanded by remember { mutableStateOf(false) }
                    TextButton(onClick = withFeedback { expanded = true }) {
                        Text("${audioState.rate}× ▾", maxLines = 1)
                    }
                    DropdownMenu(expanded, onDismissRequest = { expanded = false }) {
                        rates.forEach { rate ->
                            DropdownMenuItem(
                                text = { Text("$rate×") },
                                onClick = withFeedback {
                                    audioPlayer.setRate(rate)
                                    expanded = false
                                }
                            )
                        }
                    }
                }
            }
            NoiseSelector(audioState.noise, audioPlayer::setNoise)
            if (audioState.durationMs > 0) {
                var dragging by remember { mutableStateOf<Float?>(null) }
                Slider(
                    value = dragging ?: audioState.positionMs.toFloat().coerceIn(0f, audioState.durationMs.toFloat()),
                    onValueChange = { dragging = it },
                    onValueChangeFinished = {
                        dragging?.let { audioPlayer.seekTo(it.toInt()) }
                        dragging = null
                    },
                    valueRange = 0f..audioState.durationMs.toFloat(),
                    modifier = Modifier.fillMaxWidth().height(28.dp)
                )
            }
            if (audioState.error != null) {
                Text(audioState.error.orEmpty(), color = examWrongInk, fontSize = 12.sp, lineHeight = 18.sp)
            }
        }
    }
}

@Composable
private fun ListeningExamSection(
    state: ExamSessionState,
    aiConfig: AiConfig,
    audioPlayer: ExamAudioPlayer,
    url: String,
    onChoose: (Int, String) -> Unit,
    onExplain: (Int) -> Unit,
    onCustomizeExplain: (Int) -> Unit,
    onToggleOnlyWrong: () -> Unit,
    onRestart: () -> Unit,
    onExit: () -> Unit
) {
    val onPlayGroup = remember(audioPlayer, url) { { startSec: Float -> audioPlayer.playFrom(url, startSec) } }
    val listState = rememberLazyListState()
    LaunchedEffect(state.submitted) { if (state.submitted) listState.animateScrollToItem(0) }
    Column(Modifier.fillMaxSize()) {
        // Isolated sticky audio controller so 400ms position updates never recompose the 25 questions.
        ExamListeningAudioCard(audioPlayer = audioPlayer, url = url)

        LazyColumn(
            Modifier.weight(1f).fillMaxWidth(),
            state = listState,
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (!state.submitted) item(key = "l-hint", contentType = "hint") {
                Text("问题在录音中播报。点题组旁的 ▶ 从该组开始听。", color = Muted,
                    fontSize = 12.sp, lineHeight = 18.sp)
            }
            if (state.submitted) {
                item(key = "l-score", contentType = "score") { ScoreSummaryBanner(state, onToggleOnlyWrong, onRestart, onExit) }
            }
            if (state.submitted) {
                item(key = "l-transcript", contentType = "transcript") { TranscriptPanel(state.paper, audioPlayer, onPlayGroup) }
            }
            state.paper.listening.groups.forEach { grp ->
                val visibleQs = if (state.submitted && state.reviewOnlyWrong) {
                    grp.questions.filter { state.answers[it.no] != it.answer }
                } else grp.questions
                if (visibleQs.isNotEmpty()) {
                    item(key = "lgrp-${grp.title}-${grp.startSec}", contentType = "groupHeader") {
                        Row(
                            Modifier.fillMaxWidth().padding(top = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(grp.title, fontSize = 15.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                            TextButton(onClick = withFeedback { onPlayGroup(grp.startSec) }) {
                                Text("▶ ${formatDuration(grp.startSec.toInt())}", fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                    items(visibleQs, key = { "lq-${it.no}" }, contentType = { "question" }) { q ->
                        ChoiceQuestionCard(
                            question = q,
                            selected = state.answers[q.no],
                            submitted = state.submitted,
                            aiOnline = aiConfig.isOnlineReady,
                            aiModel = aiConfig.model,
                            aiExplanation = state.aiExplanations[q.no],
                            explaining = q.no in state.explainingNos,
                            explainError = state.explainErrors[q.no],
                            onChoose = { onChoose(q.no, it) },
                            onExplain = { onExplain(q.no) },
                            onCustomizeExplain = { onCustomizeExplain(q.no) }
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun BankedClozeSection(
    state: ExamSessionState,
    aiConfig: AiConfig,
    onChoose: (Int, String) -> Unit,
    onClear: (Int) -> Unit,
    onExplain: (Int) -> Unit,
    onCustomizeExplain: (Int) -> Unit,
    onToggleOnlyWrong: () -> Unit,
    onRestart: () -> Unit,
    onExit: () -> Unit
) {
    val banked = state.paper.banked
    val wordMap = remember(banked) { banked.wordBank.associate { it.key to it.text } }
    var pickingBlankNo by remember { mutableStateOf<Int?>(null) }
    val activeAccent = AccentColor
    val softWash = SoftAccent.copy(alpha = .65f)
    val okInk = examCorrectInk
    val okBg = examCorrectBg
    val errInk = examWrongInk
    val errBg = examWrongBg
    val listState = rememberLazyListState()
    LaunchedEffect(state.submitted) { if (state.submitted) listState.animateScrollToItem(0) }

    val annotatedPassage = remember(banked.passage, state.answers, state.submitted, activeAccent, softWash, okInk, okBg, errInk, errBg) {
        buildAnnotatedString {
            var last = 0
            for (match in bankedSlotRegex.findAll(banked.passage)) {
                append(banked.passage.substring(last, match.range.first))
                val no = match.groupValues[1].toInt()
                val chosenKey = state.answers[no]
                val chosenWord = chosenKey?.let { wordMap[it] }
                val correctKey = banked.answers.firstOrNull { it.no == no }?.answer
                val correctWord = correctKey?.let { wordMap[it] }
                val (fg, bg) = when {
                    !state.submitted -> activeAccent to softWash
                    chosenKey == correctKey -> okInk to okBg
                    else -> errInk to errBg
                }
                val label = when {
                    state.submitted && chosenKey != correctKey ->
                        " [$no: ${chosenWord ?: "未选"} → $correctKey.$correctWord] "
                    chosenWord != null -> " [$no: $chosenKey.$chosenWord] "
                    else -> " [$no ____] "
                }
                withStyle(SpanStyle(color = fg, background = bg, fontWeight = FontWeight.Bold)) {
                    append(label)
                }
                last = match.range.last + 1
            }
            append(banked.passage.substring(last))
        }
    }

    LazyColumn(
        Modifier.fillMaxSize().testTag("bankedList"),
        state = listState,
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (state.submitted) {
            item { ScoreSummaryBanner(state, onToggleOnlyWrong, onRestart, onExit) }
        }
        item {
            Panel {
                Text("Part III · A  选词填空（15 词选 10 空）", color = AccentColor, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(8.dp))
                Text(annotatedPassage, fontSize = 16.sp, lineHeight = 27.sp)
            }
        }
        item {
            Panel {
                Subheading("备选词库（A–O）")
                Spacer(Modifier.height(8.dp))
                val usedKeys = state.answers.filterKeys { it in 26..35 }.values.toSet()
                banked.wordBank.chunked(3).forEach { row ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        row.forEach { opt ->
                            val used = opt.key in usedKeys
                            Text(
                                "${opt.key}. ${opt.text}",
                                Modifier.weight(1f)
                                    .background(if (used) Track else SoftAccent.copy(alpha = .55f), RoundedCornerShape(10.dp))
                                    .padding(horizontal = 8.dp, vertical = 6.dp),
                                fontSize = 13.sp,
                                color = if (used) Muted else MaterialTheme.colorScheme.onSurface,
                                textDecoration = if (used) TextDecoration.LineThrough else TextDecoration.None,
                                maxLines = 1, overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }
        item { Subheading(if (state.submitted) "逐空答案核对（点击下方可查看）" else "点击题号选择对应词汇") }
        val blanks = if (state.submitted && state.reviewOnlyWrong) {
            banked.answers.filter { state.answers[it.no] != it.answer }
        } else banked.answers
        items(blanks, key = { "blank-${it.no}" }) { item ->
            val chosen = state.answers[item.no]
            val right = chosen == item.answer
            val bg = when {
                !state.submitted -> CardSurface
                right -> examCorrectBg
                else -> examWrongBg
            }
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = bg,
                border = BorderStroke(1.dp, Line),
                shadowElevation = 0.dp,
                modifier = Modifier.fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .clickable(enabled = !state.submitted, onClick = withFeedback { pickingBlankNo = item.no })
                    .testTag("blank_${item.no}")
            ) {
                Column(Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            Modifier.size(32.dp).background(SoftAccent, CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            Text("${item.no}", color = AccentColor, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                if (chosen != null) "$chosen. ${wordMap[chosen].orEmpty()}" else "点击选择词汇",
                                fontSize = 16.sp,
                                fontWeight = if (chosen != null) FontWeight.Bold else FontWeight.Normal,
                                color = when {
                                    !state.submitted && chosen == null -> Muted
                                    !state.submitted -> MaterialTheme.colorScheme.onSurface
                                    right -> examCorrectInk
                                    else -> examWrongInk
                                }
                            )
                            if (state.submitted && !right) {
                                Text(
                                    "正确答案：${item.answer}. ${wordMap[item.answer].orEmpty()}",
                                    color = examCorrectInk, fontSize = 13.sp, fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                        if (!state.submitted && chosen != null) {
                            TextButton(onClick = withFeedback { onClear(item.no) }) { Text("清除", color = Muted) }
                        }
                    }
                    if (state.submitted) {
                        ObjectiveExplanationBox(
                            questionNo = item.no,
                            explanation = item.explanation,
                            aiOnline = aiConfig.isOnlineReady,
                            aiModel = aiConfig.model,
                            aiExplanation = state.aiExplanations[item.no],
                            explaining = item.no in state.explainingNos,
                            explainError = state.explainErrors[item.no],
                            onExplain = { onExplain(item.no) },
                            onCustomize = { onCustomizeExplain(item.no) }
                        )
                    }
                }
            }
        }
    }

    pickingBlankNo?.let { blankNo ->
        val usedByOther = state.answers.filter { (k, _) -> k in 26..35 && k != blankNo }.values.toSet()
        ModalBottomSheet(
            onDismissRequest = { pickingBlankNo = null },
            containerColor = CardSurface
        ) {
            Column(
                Modifier.fillMaxWidth().verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp).padding(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Subheading("为第 $blankNo 空选择词汇")
                    TextButton(onClick = withFeedback { pickingBlankNo = null }) { Text("完成") }
                }
                banked.wordBank.chunked(2).forEach { pair ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        pair.forEach { opt ->
                            val selected = state.answers[blankNo] == opt.key
                            val used = opt.key in usedByOther
                            Surface(
                                onClick = withFeedback {
                                    onChoose(blankNo, opt.key)
                                    val nextUnfilled = (blankNo + 1..35).firstOrNull { state.answers[it].isNullOrBlank() }
                                    pickingBlankNo = nextUnfilled
                                },
                                shape = RoundedCornerShape(14.dp),
                                color = when {
                                    selected -> AccentColor
                                    used -> Track
                                    else -> SoftAccent.copy(alpha = .55f)
                                },
                                modifier = Modifier.weight(1f).testTag("wb_${opt.key}")
                            ) {
                                Row(
                                    Modifier.padding(horizontal = 12.dp, vertical = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        "${opt.key}. ${opt.text}",
                                        color = when {
                                            selected -> MaterialTheme.colorScheme.onPrimary
                                            used -> Muted
                                            else -> MaterialTheme.colorScheme.onSurface
                                        },
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                        fontSize = 15.sp
                                    )
                                }
                            }
                        }
                        if (pair.size == 1) Spacer(Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

@Composable
private fun MatchingSection(
    state: ExamSessionState,
    aiConfig: AiConfig,
    onChoose: (Int, String) -> Unit,
    onExplain: (Int) -> Unit,
    onCustomizeExplain: (Int) -> Unit,
    onToggleOnlyWrong: () -> Unit,
    onRestart: () -> Unit,
    onExit: () -> Unit
) {
    val matching = state.paper.matching
    var combinedView by rememberSaveable { mutableStateOf(false) }
    var viewTab by rememberSaveable { mutableIntStateOf(0) } // 0: 题目作答, 1: 完整段落原文
    var previewParaKey by remember { mutableStateOf<String?>(null) }
    val paraMap = remember(matching) { matching.paragraphs.associate { it.key to it.text } }
    val paraIndexMap = remember(matching) { matching.paragraphs.mapIndexed { idx, p -> p.key to idx }.toMap() }
    val listState = rememberLazyListState()
    val paraListState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    LaunchedEffect(state.submitted) {
        if (state.submitted) {
            combinedView = false
            viewTab = 0
            listState.scrollToItem(0)
        }
    }

    val stmts = if (state.submitted && state.reviewOnlyWrong) {
        matching.statements.filter { state.answers[it.no] != it.answer }
    } else matching.statements

    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                if (combinedView) "原文与题目同屏对照" else "分栏查看（可开启同屏对照）",
                color = Muted, fontSize = 13.sp, modifier = Modifier.weight(1f)
            )
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("同屏对照", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = AccentColor)
                Switch(
                    checked = combinedView,
                    onCheckedChange = { combinedView = it },
                    modifier = Modifier.testTag("matchingSplitSwitch")
                )
            }
        }

        if (combinedView) {
            // Top half: scrollable original paragraphs with quick A..O jump strip
            Surface(
                color = CardSurface,
                shape = RoundedCornerShape(18.dp),
                shadowElevation = 0.dp,
                border = BorderStroke(1.dp, Line),
                modifier = Modifier.fillMaxWidth().weight(0.45f).padding(horizontal = 16.dp)
            ) {
                Column(Modifier.fillMaxSize()) {
                    Row(
                        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("速跳", color = Muted, fontSize = 12.sp)
                        matching.paragraphs.forEachIndexed { idx, para ->
                            Box(
                                Modifier.size(28.dp).clip(CircleShape).background(SoftAccent)
                                    .clickable(onClick = withFeedback {
                                        scope.launch { paraListState.animateScrollToItem(idx) }
                                    }),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(para.key, color = AccentColor, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                    HorizontalDivider(color = Line)
                    LazyColumn(
                        Modifier.weight(1f).fillMaxWidth().testTag("matchingSplitPassage"),
                        state = paraListState,
                        contentPadding = PaddingValues(12.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        items(matching.paragraphs, key = { "spara-${it.key}" }, contentType = { "para" }) { para ->
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(
                                    "Paragraph ${para.key}",
                                    color = AccentColor, fontWeight = FontWeight.Bold, fontSize = 13.sp
                                )
                                Text(para.text, fontSize = 14.sp, lineHeight = 22.sp)
                            }
                            HorizontalDivider(Modifier.padding(top = 8.dp), color = Line)
                        }
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            // Bottom half: matching statements 36-45
            LazyColumn(
                Modifier.weight(0.55f).fillMaxWidth().testTag("matchingSplitQuestions"),
                state = listState,
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (state.submitted) {
                    item { ScoreSummaryBanner(state, onToggleOnlyWrong, onRestart, onExit) }
                }
                items(stmts, key = { "smstmt-${it.no}" }, contentType = { "stmt" }) { stmt ->
                    MatchingStatementCard(
                        stmt = stmt,
                        paragraphs = matching.paragraphs,
                        chosen = state.answers[stmt.no],
                        submitted = state.submitted,
                        aiOnline = aiConfig.isOnlineReady,
                        aiModel = aiConfig.model,
                        aiExplanation = state.aiExplanations[stmt.no],
                        explaining = stmt.no in state.explainingNos,
                        explainError = state.explainErrors[stmt.no],
                        onChoose = { onChoose(stmt.no, it) },
                        onExplain = { onExplain(stmt.no) },
                        onCustomizeExplain = { onCustomizeExplain(stmt.no) },
                        onPeekParagraph = { key ->
                            val idx = paraIndexMap[key] ?: -1
                            if (idx >= 0) scope.launch { paraListState.animateScrollToItem(idx) }
                        }
                    )
                }
            }
        } else {
            Box(Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
                Segment(
                    listOf("匹配陈述（36–45）", "原文段落（A–${matching.paragraphs.last().key}）"),
                    viewTab
                ) { viewTab = it }
            }
            LazyColumn(
                Modifier.weight(1f).fillMaxWidth().testTag("matchingReview"),
                state = listState,
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                if (state.submitted) {
                    item { ScoreSummaryBanner(state, onToggleOnlyWrong, onRestart, onExit) }
                }
                if (viewTab == 1) {
                    items(matching.paragraphs, key = { "para-${it.key}" }, contentType = { "para" }) { para ->
                        Panel {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Box(
                                    Modifier.size(30.dp).background(SoftAccent, CircleShape),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(para.key, color = AccentColor, fontWeight = FontWeight.Bold)
                                }
                                Spacer(Modifier.width(10.dp))
                                Text("Paragraph ${para.key}", fontWeight = FontWeight.Bold, color = AccentColor)
                            }
                            Spacer(Modifier.height(8.dp))
                            Text(para.text, fontSize = 15.sp, lineHeight = 24.sp)
                        }
                    }
                } else {
                    items(stmts, key = { "mstmt-${it.no}" }, contentType = { "stmt" }) { stmt ->
                        MatchingStatementCard(
                            stmt = stmt,
                            paragraphs = matching.paragraphs,
                            chosen = state.answers[stmt.no],
                            submitted = state.submitted,
                            aiOnline = aiConfig.isOnlineReady,
                            aiModel = aiConfig.model,
                            aiExplanation = state.aiExplanations[stmt.no],
                            explaining = stmt.no in state.explainingNos,
                            explainError = state.explainErrors[stmt.no],
                            onChoose = { onChoose(stmt.no, it) },
                            onExplain = { onExplain(stmt.no) },
                            onCustomizeExplain = { onCustomizeExplain(stmt.no) },
                            onPeekParagraph = { previewParaKey = it }
                        )
                    }
                }
            }
        }
    }

    previewParaKey?.let { key ->
        AlertDialog(
            onDismissRequest = { previewParaKey = null },
            title = { Text("Paragraph $key 原文") },
            text = {
                Text(
                    paraMap[key].orEmpty(),
                    Modifier.verticalScroll(rememberScrollState()),
                    fontSize = 15.sp, lineHeight = 24.sp
                )
            },
            confirmButton = {
                TextButton(onClick = withFeedback { previewParaKey = null }) { Text("关闭") }
            }
        )
    }
}

@Composable
private fun MatchingStatementCard(
    stmt: MatchingStatement,
    paragraphs: List<OptionItem>,
    chosen: String?,
    submitted: Boolean,
    aiOnline: Boolean,
    aiModel: String,
    aiExplanation: String?,
    explaining: Boolean,
    explainError: String?,
    onChoose: (String) -> Unit,
    onExplain: () -> Unit,
    onCustomizeExplain: () -> Unit,
    onPeekParagraph: (String) -> Unit
) {
    val right = chosen == stmt.answer
    Panel {
        Text("${stmt.no}. ${stmt.text}", fontSize = 16.sp, lineHeight = 24.sp, fontWeight = FontWeight.Medium)
        Spacer(Modifier.height(10.dp))
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            paragraphs.forEach { p ->
                val isSel = chosen == p.key
                val isCorrectAns = submitted && p.key == stmt.answer
                val bg = when {
                    isCorrectAns -> examCorrectBg
                    submitted && isSel && !right -> examWrongBg
                    isSel -> AccentColor
                    else -> Track
                }
                val fg = when {
                    isCorrectAns -> examCorrectInk
                    submitted && isSel && !right -> examWrongInk
                    isSel -> MaterialTheme.colorScheme.onPrimary
                    else -> Muted
                }
                Box(
                    Modifier.size(38.dp).clip(CircleShape).background(bg)
                        .clickable(enabled = !submitted, onClick = withFeedback { onChoose(p.key) })
                        .testTag("match_${stmt.no}_${p.key}"),
                    contentAlignment = Alignment.Center
                ) {
                    Text(p.key, color = fg, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                }
            }
        }
        if (submitted) {
            Spacer(Modifier.height(8.dp))
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    if (right) "答对了 · 段落 ${stmt.answer}"
                    else "你的选择：${chosen ?: "未选"} · 正确答案：段落 ${stmt.answer}",
                    color = if (right) examCorrectInk else examWrongInk,
                    fontSize = 13.sp, fontWeight = FontWeight.Bold
                )
                TextButton(onClick = withFeedback { onPeekParagraph(stmt.answer) }) {
                    Text("查看 ${stmt.answer} 段")
                }
            }
            ObjectiveExplanationBox(
                questionNo = stmt.no,
                explanation = stmt.explanation,
                aiOnline = aiOnline,
                aiModel = aiModel,
                aiExplanation = aiExplanation,
                explaining = explaining,
                explainError = explainError,
                onExplain = onExplain,
                onCustomize = onCustomizeExplain
            )
        } else if (chosen != null) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                TextButton(onClick = withFeedback { onPeekParagraph(chosen) }) {
                    Text("核对 $chosen 段原文", fontSize = 12.sp)
                }
            }
        }
    }
}

@Composable
private fun CarefulReadingSection(
    state: ExamSessionState,
    aiConfig: AiConfig,
    onChoose: (Int, String) -> Unit,
    onExplain: (Int) -> Unit,
    onCustomizeExplain: (Int) -> Unit,
    onToggleOnlyWrong: () -> Unit,
    onRestart: () -> Unit,
    onExit: () -> Unit
) {
    val passages = state.paper.careful
    var passageIdx by rememberSaveable { mutableIntStateOf(0) }
    var showPassageText by rememberSaveable { mutableStateOf(true) }
    val active = passages.getOrNull(passageIdx) ?: return
    val paragraphs = remember(active.passage) {
        active.passage.split(Regex("\\n+")).map { it.trim() }.filter { it.isNotEmpty() }
    }
    val qs = remember(active.questions, state.submitted, state.reviewOnlyWrong, state.answers) {
        if (state.submitted && state.reviewOnlyWrong) {
            active.questions.filter { state.answers[it.no] != it.answer }
        } else active.questions
    }
    val listState = rememberLazyListState()
    LaunchedEffect(state.submitted) { if (state.submitted) listState.animateScrollToItem(0) }

    Column(Modifier.fillMaxSize()) {
        if (passages.size > 1) {
            Box(Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
                Segment(passages.mapIndexed { i, p ->
                    val done = p.questions.count { !state.answers[it.no].isNullOrBlank() }
                    "Passage ${i + 1} ($done/${p.questions.size})"
                }, passageIdx) { passageIdx = it }
            }
        }
        LazyColumn(
            Modifier.weight(1f).fillMaxWidth(),
            state = listState,
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (state.submitted) {
                item(key = "c-score", contentType = "score") { ScoreSummaryBanner(state, onToggleOnlyWrong, onRestart, onExit) }
            }
            item(key = "c-passage-header-$passageIdx", contentType = "passageHeader") {
                Panel {
                    Row(
                        Modifier.fillMaxWidth().clickable(onClick = withFeedback { showPassageText = !showPassageText }),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("${active.label} 原文", color = AccentColor, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                        Text(if (showPassageText) "收起原文" else "展开原文", color = AccentColor, fontSize = 13.sp)
                    }
                }
            }
            if (showPassageText) {
                itemsIndexed(
                    paragraphs,
                    key = { i, _ -> "c-para-$passageIdx-$i" },
                    contentType = { _, _ -> "para" }
                ) { _, para ->
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = CardSurface,
                        border = BorderStroke(1.dp, Line),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            para,
                            fontSize = 16.sp,
                            lineHeight = 26.sp,
                            modifier = Modifier.padding(horizontal = 18.dp, vertical = 14.dp)
                        )
                    }
                }
            }
            items(qs, key = { "cq-${it.no}" }, contentType = { "question" }) { q ->
                ChoiceQuestionCard(
                    question = q,
                    selected = state.answers[q.no],
                    submitted = state.submitted,
                    aiOnline = aiConfig.isOnlineReady,
                    aiModel = aiConfig.model,
                    aiExplanation = state.aiExplanations[q.no],
                    explaining = q.no in state.explainingNos,
                    explainError = state.explainErrors[q.no],
                    onChoose = { onChoose(q.no, it) },
                    onExplain = { onExplain(q.no) },
                    onCustomizeExplain = { onCustomizeExplain(q.no) }
                )
            }
        }
    }
}

@Composable
private fun ChoiceQuestionCard(
    question: ChoiceQuestion,
    selected: String?,
    submitted: Boolean,
    aiOnline: Boolean,
    aiModel: String,
    aiExplanation: String?,
    explaining: Boolean,
    explainError: String?,
    onChoose: (String) -> Unit,
    onExplain: () -> Unit,
    onCustomizeExplain: () -> Unit
) {
    Panel {
        Text(
            if (question.stem.isBlank()) "第 ${question.no} 题 · 请听录音选择答案" else "${question.no}. ${question.stem}",
            fontSize = 16.sp, fontWeight = FontWeight.Bold, lineHeight = 24.sp
        )
        Spacer(Modifier.height(10.dp))
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            question.options.forEach { opt ->
                val isSelected = selected == opt.key
                val isAnswer = opt.key == question.answer
                val bg = when {
                    submitted && isAnswer -> examCorrectBg
                    submitted && isSelected && !isAnswer -> examWrongBg
                    isSelected -> SoftAccent
                    else -> CardSubtle
                }
                val ink = when {
                    submitted && isAnswer -> examCorrectInk
                    submitted && isSelected && !isAnswer -> examWrongInk
                    isSelected -> AccentColor
                    else -> MaterialTheme.colorScheme.onSurface
                }
                val borderColor = when {
                    submitted && isAnswer -> examCorrectInk.copy(alpha = .4f)
                    submitted && isSelected && !isAnswer -> examWrongInk.copy(alpha = .4f)
                    isSelected -> AccentColor
                    else -> Line
                }
                Row(
                    Modifier.fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(bg)
                        .border(1.dp, borderColor, RoundedCornerShape(14.dp))
                        .clickable(enabled = !submitted, onClick = withFeedback { onChoose(opt.key) })
                        .padding(horizontal = 12.dp, vertical = 11.dp)
                        .testTag("q_${question.no}_${opt.key}"),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        Modifier.size(28.dp).background(
                            if (isSelected || (submitted && isAnswer)) CardSurface else SoftAccent,
                            CircleShape
                        ),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(opt.key, color = ink, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                    }
                    Spacer(Modifier.width(10.dp))
                    Text(opt.text, Modifier.weight(1f), fontSize = 15.sp, lineHeight = 22.sp, color = ink)
                    if (submitted && isAnswer) Icon(Glyphs.Check, "正确答案", tint = examCorrectInk, modifier = Modifier.size(18.dp))
                    if (submitted && isSelected && !isAnswer) Icon(Glyphs.Close, "误选", tint = examWrongInk, modifier = Modifier.size(18.dp))
                }
            }
        }
        if (submitted) {
            Spacer(Modifier.height(8.dp))
            val right = selected == question.answer
            Text(
                if (right) "答对了 · 正确答案 ${question.answer}"
                else "你的选择：${selected ?: "未作答"} · 正确答案：${question.answer}",
                color = if (right) examCorrectInk else examWrongInk,
                fontSize = 13.sp, fontWeight = FontWeight.SemiBold
            )
            ObjectiveExplanationBox(
                questionNo = question.no,
                explanation = question.explanation,
                aiOnline = aiOnline,
                aiModel = aiModel,
                aiExplanation = aiExplanation,
                explaining = explaining,
                explainError = explainError,
                onExplain = onExplain,
                onCustomize = onCustomizeExplain
            )
        }
    }
}

@Composable
private fun ObjectiveExplanationBox(
    questionNo: Int,
    explanation: String,
    aiOnline: Boolean,
    aiModel: String,
    aiExplanation: String?,
    explaining: Boolean,
    explainError: String?,
    onExplain: () -> Unit,
    onCustomize: () -> Unit
) {
    Column(
        Modifier
            .padding(top = 10.dp)
            .fillMaxWidth()
            .background(CardSubtle, RoundedCornerShape(12.dp))
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(if (questionNo <= 25) "听力参考解析" else "答案解析", Modifier.weight(1f), color = AccentColor, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                if (aiOnline && !explaining) {
                    TextButton(
                        onClick = withFeedback(onCustomize),
                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp),
                        modifier = Modifier.heightIn(min = 28.dp).testTag("customizeExplain_$questionNo")
                    ) {
                        Text("调整发送", fontSize = 12.sp, color = Muted)
                    }
                }
                TextButton(
                    enabled = !explaining,
                    onClick = withFeedback(onExplain),
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                    modifier = Modifier.heightIn(min = 28.dp)
                ) {
                    if (explaining) {
                        CircularProgressIndicator(Modifier.size(12.dp), strokeWidth = 1.8.dp)
                        Spacer(Modifier.width(5.dp))
                        Text("AI 精讲中…", fontSize = 12.sp)
                    } else {
                        Text(
                            when {
                                !aiOnline -> "配置 AI 精讲"
                                aiExplanation != null -> "重新 AI 精讲"
                                else -> "AI 精讲"
                            },
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        }
        if (explanation.isNotBlank()) {
            Text(explanation, fontSize = 13.sp, lineHeight = 20.sp, color = MaterialTheme.colorScheme.onSurface)
        }
        if (explainError != null) {
            Text(explainError, fontSize = 12.sp, color = examWrongInk, lineHeight = 18.sp)
        }
        if (!aiExplanation.isNullOrBlank()) {
            HorizontalDivider(color = Line)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("AI 深度精讲", color = examCorrectInk, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                if (aiModel.isNotBlank()) {
                    Text(
                        aiModel,
                        Modifier.background(examCorrectBg, CircleShape).padding(horizontal = 6.dp, vertical = 1.dp),
                        color = examCorrectInk,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
            SelectionContainer {
                AiFormattedContent(aiExplanation, compact = true)
            }
        }
    }
}

@Composable
private fun SubjectiveExamSection(
    state: ExamSessionState,
    isEssay: Boolean,
    aiConfig: AiConfig,
    hasCustomSend: Boolean,
    savedWords: Set<String>,
    busy: Boolean,
    onEdit: (String) -> Unit,
    onOpenAiSettings: () -> Unit,
    onCustomizeSend: () -> Unit,
    onRetryAi: () -> Unit,
    onFallbackOffline: () -> Unit,
    onSavePhrase: (Phrase) -> Unit,
    onRestart: () -> Unit,
    onExit: () -> Unit
) {
    val draft = if (isEssay) state.writingDraft else state.translationDraft
    val report = if (isEssay) state.writingReport else state.translationReport
    val taskTitle = if (isEssay) "Part I · 真题写作" else "Part IV · 真题翻译"
    val taskBody = if (isEssay) state.paper.writing.directions else state.paper.translation.chinese
    val modelLabel = if (isEssay) "试卷参考范文" else "试卷参考译文"
    val modelText = if (isEssay) state.paper.writing.sample else state.paper.translation.reference
    val listState = rememberLazyListState()
    LaunchedEffect(state.submitted) { if (state.submitted) listState.animateScrollToItem(0) }

    LazyColumn(
        Modifier.fillMaxSize(),
        state = listState,
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (state.submitted) {
            item { ScoreSummaryBanner(state, {}, onRestart, onExit) }
        }
        item {
            Panel {
                Text(taskTitle, color = AccentColor, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(6.dp))
                Text(taskBody, fontSize = 16.sp, lineHeight = 26.sp)
            }
        }
        if (!state.submitted) {
            item {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .background(SoftAccent.copy(alpha = 0.65f), RoundedCornerShape(14.dp))
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        when {
                            aiConfig.isOnlineReady && hasCustomSend -> "在线 AI 批改 · ${aiConfig.model}（已自定义发送内容）"
                            aiConfig.isOnlineReady -> "在线 AI 批改已开启 · 模型 ${aiConfig.model}"
                            else -> "当前为离线规则批改，配置 API 可开启在线逐句批改"
                        },
                        Modifier.weight(1f),
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        fontSize = 12.sp,
                        lineHeight = 18.sp
                    )
                    if (aiConfig.isOnlineReady) {
                        TextButton(
                            onClick = withFeedback(onCustomizeSend),
                            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp)
                        ) {
                            Text("调整发送", fontSize = 12.sp)
                        }
                    }
                    TextButton(
                        onClick = withFeedback(onOpenAiSettings),
                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp)
                    ) {
                        Text(if (aiConfig.isOnlineReady) "切换模型" else "配置 AI", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
        item {
            OutlinedTextField(
                value = draft,
                onValueChange = onEdit,
                enabled = !state.submitted,
                minLines = 6,
                maxLines = 14,
                label = { Text(if (isEssay) "我的真题作文（已写 ${wordCount(draft)} 词）" else "我的真题译文（已写 ${wordCount(draft)} 词）") },
                placeholder = { Text(if (isEssay) "在此起草英文作文…" else "在此起草英文译文…", color = Muted) },
                modifier = Modifier.fillMaxWidth().testTag("subjectiveDraft"),
                shape = RoundedCornerShape(18.dp),
                keyboardOptions = KeyboardOptions(
                    capitalization = KeyboardCapitalization.Sentences,
                    keyboardType = KeyboardType.Text
                ),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = CardSurface,
                    unfocusedContainerColor = CardSurface,
                    disabledContainerColor = CardSurface
                ),
                textStyle = MaterialTheme.typography.bodyLarge.copy(fontSize = 16.sp, lineHeight = 25.sp)
            )
        }
        if (state.submitted) {
            if (state.gradingSubjective && wordCount(draft) > 0) {
                item {
                    Panel {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.5.dp)
                            Column {
                                Subheading("正在调用 AI 逐句批改…")
                                Text("当前模型：${state.usedModel.ifBlank { aiConfig.model }}", color = Muted, fontSize = 13.sp)
                            }
                        }
                    }
                }
            }
            if (state.subjectiveError != null && wordCount(draft) > 0) {
                item {
                    Panel {
                        Subheading("在线 AI 批改未能完成")
                        Spacer(Modifier.height(6.dp))
                        Text(state.subjectiveError, color = examWrongInk, fontSize = 14.sp, lineHeight = 21.sp)
                        Spacer(Modifier.height(10.dp))
                        @OptIn(ExperimentalLayoutApi::class)
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Button(onClick = withFeedback(onRetryAi), shape = RoundedCornerShape(12.dp)) {
                                Text("重试 AI 批改", fontSize = 13.sp)
                            }
                            OutlinedButton(onClick = withFeedback(onFallbackOffline), shape = RoundedCornerShape(12.dp)) {
                                Text("离线规则估分", fontSize = 13.sp)
                            }
                            TextButton(onClick = withFeedback(onOpenAiSettings)) {
                                Text("检查设置", fontSize = 13.sp)
                            }
                        }
                    }
                }
            }
            if (report != null) {
                item {
                    Panel {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Subheading(
                                if (state.usedOnlineAi) "AI 批改估分：${report.score} / 15 分"
                                else "离线规则估分：${report.score} / 15 分"
                            )
                            Spacer(Modifier.weight(1f))
                            if (state.usedOnlineAi && state.usedModel.isNotBlank()) {
                                Text(
                                    state.usedModel,
                                    Modifier.background(SoftAccent, CircleShape).padding(horizontal = 8.dp, vertical = 3.dp),
                                    color = AccentColor, fontSize = 11.sp, fontWeight = FontWeight.SemiBold,
                                    maxLines = 1, overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                        Spacer(Modifier.height(6.dp))
                        Text(report.encouragement, color = Muted, fontSize = 14.sp, lineHeight = 22.sp)
                        if (report.corrections.isNotEmpty()) {
                            Spacer(Modifier.height(10.dp))
                            report.corrections.forEach { c ->
                                HorizontalDivider(Modifier.padding(vertical = 8.dp), color = Line)
                                Text(
                                    c.original,
                                    Modifier.fillMaxWidth().background(examWrongBg, RoundedCornerShape(10.dp)).padding(10.dp),
                                    color = examWrongInk, fontSize = 14.sp, textDecoration = TextDecoration.LineThrough
                                )
                                Spacer(Modifier.height(6.dp))
                                Text(
                                    c.corrected,
                                    Modifier.fillMaxWidth().background(examCorrectBg, RoundedCornerShape(10.dp)).padding(10.dp),
                                    color = examCorrectInk, fontSize = 14.sp, fontWeight = FontWeight.SemiBold
                                )
                                Spacer(Modifier.height(4.dp))
                                Text(c.reason, color = Muted, fontSize = 13.sp, lineHeight = 20.sp)
                            }
                        } else if (state.usedOnlineAi) {
                            Spacer(Modifier.height(8.dp))
                            Text("AI 未发现明显语法错误，可结合下方润色范文进一步提升表达地道度。", color = Muted, fontSize = 13.sp)
                        }
                    }
                }
                if (state.usedOnlineAi && report.modelAnswer.isNotBlank() && report.modelAnswer.trim() != modelText.trim()) {
                    item {
                        Panel {
                            Subheading(if (isEssay) "AI 高分润色范文" else "AI 高分参考译文")
                            Spacer(Modifier.height(8.dp))
                            Text(report.modelAnswer, fontSize = 16.sp, lineHeight = 26.sp)
                        }
                    }
                }
                if (report.phrases.isNotEmpty()) {
                    item {
                        Panel {
                            Subheading("推荐表达与万能词组")
                            Text("可一键收藏到当前级别生词本", color = Muted, fontSize = 13.sp)
                            report.phrases.forEach { phrase ->
                                val saved = phrase.english.lowercase() in savedWords
                                HorizontalDivider(Modifier.padding(vertical = 10.dp), color = Line)
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Column(Modifier.weight(1f)) {
                                        Text(phrase.english, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
                                        Text(phrase.meaning, color = Muted, fontSize = 13.sp)
                                    }
                                    TextButton(
                                        onClick = withFeedback { onSavePhrase(phrase) },
                                        enabled = !busy && !saved
                                    ) {
                                        Text(if (saved) "已收藏" else "收藏")
                                    }
                                }
                            }
                        }
                    }
                }
            }
            if (isEssay && state.paper.writing.guide.isNotBlank()) {
                item {
                    Panel {
                        Subheading("写作思路与要点")
                        Spacer(Modifier.height(8.dp))
                        Text(state.paper.writing.guide, fontSize = 14.sp, lineHeight = 23.sp, color = Muted)
                    }
                }
            }
            item {
                Panel {
                    Subheading(modelLabel)
                    Spacer(Modifier.height(8.dp))
                    Text(modelText, fontSize = 16.sp, lineHeight = 26.sp)
                }
            }
        }
    }
}

@Composable
private fun AnswerSheetDialog(
    state: ExamSessionState,
    onJumpTab: (ExamTab) -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("答题卡 · 已答 ${state.answeredObjectiveCount}/${state.objectiveQuestionNos.size}") },
        text = {
            Column(
                Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                state.tabs.forEach { tab ->
                    val nos = when (tab) {
                        ExamTab.LISTENING -> state.paper.listening.allQuestions.map { it.no }
                        ExamTab.BANKED -> state.paper.banked.answers.map { it.no }
                        ExamTab.MATCHING -> state.paper.matching.statements.map { it.no }
                        ExamTab.CAREFUL -> state.paper.allCarefulQuestions.map { it.no }
                        else -> emptyList()
                    }
                    if (nos.isNotEmpty()) {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(
                                Modifier.fillMaxWidth().clickable(onClick = withFeedback { onJumpTab(tab) }),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(tab.label, fontWeight = FontWeight.Bold, color = AccentColor)
                                Text("前往 →", color = AccentColor, fontSize = 12.sp)
                            }
                            nos.chunked(5).forEach { row ->
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    row.forEach { no ->
                                        val ans = state.answers[no]
                                        Box(
                                            Modifier.size(38.dp).clip(CircleShape)
                                                .background(if (!ans.isNullOrBlank()) AccentColor else Track)
                                                .clickable(onClick = withFeedback { onJumpTab(tab) }),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Text(
                                                if (!ans.isNullOrBlank()) "$no:$ans" else "$no",
                                                color = if (!ans.isNullOrBlank()) MaterialTheme.colorScheme.onPrimary else Muted,
                                                fontSize = 11.sp, fontWeight = FontWeight.Bold
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = withFeedback(onDismiss)) { Text("关闭") }
        }
    )
}
