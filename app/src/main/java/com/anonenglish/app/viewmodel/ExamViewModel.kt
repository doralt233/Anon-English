package com.anonenglish.app.viewmodel

import com.anonenglish.app.data.local.ExamDraft
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.anonenglish.app.data.WritingRepository
import com.anonenglish.app.data.local.ExamAttemptEntity
import com.anonenglish.app.data.mockWritingJson
import com.anonenglish.app.data.remote.ChatWritingApi
import com.anonenglish.app.data.remote.WritingFailure
import com.anonenglish.app.model.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.cancelChildren
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.IOException

enum class ExamTab(val label: String) {
    WRITING("写作"),
    LISTENING("听力"),
    BANKED("选词填空"),
    MATCHING("长篇匹配"),
    CAREFUL("仔细阅读"),
    TRANSLATION("翻译")
}

data class ExamTimerState(
    val remainingSec: Int,
    val timerPaused: Boolean,
    val submitted: Boolean
)

data class ExamSessionState(
    val paper: ExamPaper,
    val mode: ExamMode,
    val tabs: List<ExamTab>,
    val activeTab: ExamTab,
    val answers: Map<Int, String> = emptyMap(),
    val writingDraft: String = "",
    val translationDraft: String = "",
    val remainingSec: Int = mode.durationSec,
    val elapsedSec: Int = 0,
    val timerPaused: Boolean = false,
    val submitted: Boolean = false,
    val reviewOnlyWrong: Boolean = false,
    val result: ExamResult? = null,
    val writingReport: ReviewReport? = null,
    val translationReport: ReviewReport? = null,
    val gradingSubjective: Boolean = false,
    val subjectiveError: String? = null,
    val usedOnlineAi: Boolean = false,
    val usedModel: String = "",
    val aiExplanations: Map<Int, String> = emptyMap(),
    val explainingNos: Set<Int> = emptySet(),
    val explainErrors: Map<Int, String> = emptyMap(),
    val writingOverride: GradePayloadOverride? = null,
    val translationOverride: GradePayloadOverride? = null,
    val fromHistory: Boolean = false,
    val savedAsCompleted: Boolean = true
) {
    val objectiveQuestionNos: List<Int> = tabs.flatMap { tab ->
        when (tab) {
            ExamTab.LISTENING -> paper.listening.allQuestions.map { it.no }
            ExamTab.BANKED -> paper.banked.answers.map { it.no }
            ExamTab.MATCHING -> paper.matching.statements.map { it.no }
            ExamTab.CAREFUL -> paper.allCarefulQuestions.map { it.no }
            ExamTab.WRITING, ExamTab.TRANSLATION -> emptyList()
        }
    }

    val answeredObjectiveCount: Int get() = objectiveQuestionNos.count { !answers[it].isNullOrBlank() }

    val hasAnyInput: Boolean
        get() = answeredObjectiveCount > 0 || writingDraft.isNotBlank() || translationDraft.isNotBlank()

    fun tabAnswered(tab: ExamTab): Pair<Int, Int> = when (tab) {
        ExamTab.LISTENING -> paper.listening.allQuestions.let { qs -> qs.count { !answers[it.no].isNullOrBlank() } to qs.size }
        ExamTab.BANKED -> paper.banked.answers.let { qs -> qs.count { !answers[it.no].isNullOrBlank() } to qs.size }
        ExamTab.MATCHING -> paper.matching.statements.let { qs -> qs.count { !answers[it.no].isNullOrBlank() } to qs.size }
        ExamTab.CAREFUL -> paper.allCarefulQuestions.let { qs -> qs.count { !answers[it.no].isNullOrBlank() } to qs.size }
        ExamTab.WRITING -> (if (wordCount(writingDraft) > 0) 1 else 0) to 1
        ExamTab.TRANSLATION -> (if (wordCount(translationDraft) > 0) 1 else 0) to 1
    }
}

class ExamViewModel(
    paper: ExamPaper,
    mode: ExamMode,
    history: ExamAttemptEntity? = null,
    draft: ExamDraft? = null
) : ViewModel() {
    private val json = Json { ignoreUnknownKeys = true }
    private var persistedAttempt = history != null

    private fun tabsFor(mode: ExamMode): List<ExamTab> = when (mode) {
        ExamMode.MOCK_FULL -> listOf(
            ExamTab.WRITING, ExamTab.LISTENING, ExamTab.BANKED,
            ExamTab.MATCHING, ExamTab.CAREFUL, ExamTab.TRANSLATION
        )
        ExamMode.MOCK_READING -> listOf(ExamTab.BANKED, ExamTab.MATCHING, ExamTab.CAREFUL)
        ExamMode.LISTENING -> listOf(ExamTab.LISTENING)
        ExamMode.BANKED -> listOf(ExamTab.BANKED)
        ExamMode.MATCHING -> listOf(ExamTab.MATCHING)
        ExamMode.CAREFUL -> listOf(ExamTab.CAREFUL)
        ExamMode.WRITING -> listOf(ExamTab.WRITING)
        ExamMode.TRANSLATION -> listOf(ExamTab.TRANSLATION)
    }

    private val stored = history?.snapshotOrNull()
    private val passageIndex = if (history != null && stored != null) paper.passageFor(history, stored) else null
    val isPractice = stored?.skillPractice == true || passageIndex != null ||
        (history?.durationSeconds == 0 && mode == ExamMode.LISTENING)
    private val attemptTitle = history?.paperTitle ?: paper.title
    private val initial = buildInitial(paper.scopedTo(passageIndex), mode, history, draft)
    private val _state = MutableStateFlow(initial)
    val state = _state.asStateFlow()
    private val _contentState = MutableStateFlow(normalizeContent(initial))
    val contentState = _contentState.asStateFlow()
    private val _timerState = MutableStateFlow(timerOf(initial))
    val timerState = _timerState.asStateFlow()

    private fun normalizeContent(s: ExamSessionState): ExamSessionState =
        if (s.submitted) s else s.copy(elapsedSec = 0, remainingSec = s.mode.durationSec)

    private fun timerOf(s: ExamSessionState): ExamTimerState =
        ExamTimerState(s.remainingSec, s.timerPaused, s.submitted)

    private fun setState(next: ExamSessionState) {
        _state.value = next
        _contentState.value = normalizeContent(next)
        _timerState.value = timerOf(next)
    }

    private fun buildInitial(paper: ExamPaper, mode: ExamMode, history: ExamAttemptEntity?, draft: ExamDraft?): ExamSessionState {
        val tabs = tabsFor(mode)
        if (history == null) {
            val blank = ExamSessionState(paper, mode, tabs, tabs.first())
            if (draft == null || draft.mode != mode.name || draft.paperId != paper.id) return blank
            val data = runCatching { json.decodeFromString<ExamAnswersSnapshot>(draft.content) }.getOrNull() ?: return blank
            return blank.copy(
                answers = data.objective, writingDraft = data.writingDraft, translationDraft = data.translationDraft,
                activeTab = tabs.firstOrNull { it.name == draft.tab } ?: tabs.first(),
                elapsedSec = draft.elapsed, remainingSec = (mode.durationSec - draft.elapsed).coerceAtLeast(0)
            )
        }
        val snap = stored ?: ExamAnswersSnapshot()
        val wReport = snap.writingReport ?: evaluateSubjectiveOffline(paper, Exercise.ESSAY, snap.writingDraft)
        val tReport = snap.translationReport ?: evaluateSubjectiveOffline(paper, Exercise.TRANSLATION, snap.translationDraft)
        val result = scoreExam(
            paper = paper,
            mode = mode,
            answers = snap.objective,
            writingScore15 = wReport?.score,
            translationScore15 = tReport?.score
        )
        return ExamSessionState(
            paper = paper,
            mode = mode,
            tabs = tabs,
            activeTab = tabs.first(),
            answers = snap.objective,
            writingDraft = snap.writingDraft,
            translationDraft = snap.translationDraft,
            remainingSec = (mode.durationSec - history.durationSeconds).coerceAtLeast(0),
            elapsedSec = history.durationSeconds,
            timerPaused = true,
            submitted = true,
            // Keep the original estimate shown by the history list across scoring revisions.
            result = result.copy(estimatedScore = history.estimatedScore),
            writingReport = wReport,
            translationReport = tReport,
            usedOnlineAi = snap.aiModel.isNotBlank(),
            usedModel = snap.aiModel,
            fromHistory = true
        )
    }

    fun checkpoint(): ExamDraft? {
        val s = state.value
        if (s.submitted || isPractice) return null
        return ExamDraft(s.paper.id, s.mode.name, s.activeTab.name,
            json.encodeToString(ExamAnswersSnapshot(s.answers, s.writingDraft, s.translationDraft)),
            s.elapsedSec, System.currentTimeMillis())
    }

    fun customizeGrade(type: Exercise, options: GradePayloadOverride) {
        val cur = _state.value
        if (cur.submitted) return
        setState(if (type == Exercise.ESSAY) cur.copy(writingOverride = options)
            else cur.copy(translationOverride = options))
    }

    fun selectTab(tab: ExamTab) {
        val cur = _state.value
        if (tab in cur.tabs && tab != cur.activeTab) {
            setState(cur.copy(activeTab = tab))
        }
    }

    fun choose(questionNo: Int, answer: String) {
        val cur = _state.value
        if (cur.submitted) return
        setState(cur.copy(answers = cur.answers + (questionNo to answer)))
    }

    fun clearChoice(questionNo: Int) {
        val cur = _state.value
        if (cur.submitted) return
        setState(cur.copy(answers = cur.answers - questionNo))
    }

    fun editWriting(text: String) {
        val cur = _state.value
        if (cur.submitted) return
        setState(cur.copy(writingDraft = text.take(MAX_DRAFT)))
    }

    fun editTranslation(text: String) {
        val cur = _state.value
        if (cur.submitted) return
        setState(cur.copy(translationDraft = text.take(MAX_DRAFT)))
    }

    fun toggleTimerPause() {
        val cur = _state.value
        if (cur.submitted) return
        setState(cur.copy(timerPaused = !cur.timerPaused))
    }

    fun tickSecond() {
        val cur = _state.value
        if (cur.submitted || cur.timerPaused || cur.remainingSec <= 0) return
        setState(cur.copy(
            elapsedSec = cur.elapsedSec + 1,
            remainingSec = (cur.remainingSec - 1).coerceAtLeast(0)
        ))
    }

    fun toggleOnlyWrong() {
        val cur = _state.value
        if (!cur.submitted) return
        setState(cur.copy(reviewOnlyWrong = !cur.reviewOnlyWrong))
    }

    fun restart(draft: ExamDraft? = null) {
        val cur = _state.value
        if (cur.gradingSubjective || cur.subjectiveError != null) return
        viewModelScope.coroutineContext.cancelChildren()
        persistedAttempt = false
        setState(buildInitial(cur.paper, cur.mode, null, draft.takeUnless { isPractice }))
    }

    fun submit(
        aiConfig: AiConfig = AiConfig(),
        onPersist: (ExamAttemptEntity) -> Unit,
        writingOverride: GradePayloadOverride? = null,
        translationOverride: GradePayloadOverride? = null
    ) {
        val cur = _state.value
        if (cur.submitted) return
        val clean = aiConfig.sanitized()
        val needEssay = ExamTab.WRITING in cur.tabs && wordCount(cur.writingDraft) > 0
        val needTrans = ExamTab.TRANSLATION in cur.tabs && wordCount(cur.translationDraft) > 0

        if (!clean.isOnlineReady || (!needEssay && !needTrans)) {
            val wReport = if (needEssay) evaluateSubjectiveOffline(cur.paper, Exercise.ESSAY, cur.writingDraft) else null
            val tReport = if (needTrans) evaluateSubjectiveOffline(cur.paper, Exercise.TRANSLATION, cur.translationDraft) else null
            finalizeSubmission(cur, wReport, tReport, usedOnline = false, usedModel = "", onPersist = onPersist)
            return
        }

        val provisionalResult = scoreExam(
            paper = cur.paper,
            mode = cur.mode,
            answers = cur.answers,
            writingScore15 = null,
            translationScore15 = null
        )
        setState(cur.copy(
            submitted = true,
            timerPaused = true,
            result = provisionalResult,
            gradingSubjective = true,
            subjectiveError = null,
            usedOnlineAi = true,
            usedModel = clean.model
        ))
        runOnlineSubjectiveGrading(clean, onPersist, writingOverride, translationOverride)
    }

    fun retrySubjectiveGrading(
        aiConfig: AiConfig,
        onPersist: (ExamAttemptEntity) -> Unit,
        writingOverride: GradePayloadOverride? = null,
        translationOverride: GradePayloadOverride? = null
    ) {
        val cur = _state.value
        if (!cur.submitted || cur.gradingSubjective) return
        val clean = aiConfig.sanitized()
        val needEssay = ExamTab.WRITING in cur.tabs && wordCount(cur.writingDraft) > 0
        val needTrans = ExamTab.TRANSLATION in cur.tabs && wordCount(cur.translationDraft) > 0
        if (!needEssay && !needTrans) return
        if (!clean.isOnlineReady) {
            fallbackToOfflineGrading(onPersist)
            return
        }
        setState(cur.copy(
            gradingSubjective = true,
            subjectiveError = null,
            usedOnlineAi = true,
            usedModel = clean.model
        ))
        runOnlineSubjectiveGrading(clean, onPersist, writingOverride, translationOverride)
    }

    fun fallbackToOfflineGrading(onPersist: (ExamAttemptEntity) -> Unit) {
        val cur = _state.value
        if (!cur.submitted || persistedAttempt) return
        viewModelScope.coroutineContext.cancelChildren()
        val wReport = if (ExamTab.WRITING in cur.tabs) evaluateSubjectiveOffline(cur.paper, Exercise.ESSAY, cur.writingDraft) else null
        val tReport = if (ExamTab.TRANSLATION in cur.tabs) evaluateSubjectiveOffline(cur.paper, Exercise.TRANSLATION, cur.translationDraft) else null
        finalizeSubmission(cur, wReport, tReport, usedOnline = false, usedModel = "", onPersist = onPersist)
    }

    fun explainObjectiveQuestion(
        questionNo: Int,
        aiConfig: AiConfig,
        customContextOverride: String? = null,
        customSystemOverride: String? = null
    ) {
        val cur = _state.value
        if (!cur.submitted || questionNo in cur.explainingNos) return
        val clean = aiConfig.sanitized()
        if (!clean.isOnlineReady) return
        val context = customContextOverride?.trim()?.takeIf { it.isNotBlank() }
            ?: buildObjectiveExplainContext(cur.paper, questionNo, cur.answers[questionNo], clean)
            ?: return
        val sysPrompt = customSystemOverride?.trim() ?: clean.customExplainInstruction
        setState(cur.copy(
            explainingNos = cur.explainingNos + questionNo,
            explainErrors = cur.explainErrors - questionNo
        ))
        viewModelScope.launch {
            try {
                val reply = ChatWritingApi.from(clean)
                    .explainQuestion(context, sysPrompt)
                val latest = _state.value
                setState(latest.copy(
                    aiExplanations = latest.aiExplanations + (questionNo to reply),
                    explainingNos = latest.explainingNos - questionNo,
                    explainErrors = latest.explainErrors - questionNo
                ))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val msg = when (e) {
                    is WritingFailure -> e.messageForUser
                    is IOException -> "网络连接失败，请稍后重试。"
                    else -> "AI 精讲返回异常，请重试。"
                }
                val latest = _state.value
                setState(latest.copy(
                    explainingNos = latest.explainingNos - questionNo,
                    explainErrors = latest.explainErrors + (questionNo to msg)
                ))
            }
        }
    }

    private fun runOnlineSubjectiveGrading(
        clean: AiConfig,
        onPersist: (ExamAttemptEntity) -> Unit,
        writingOverride: GradePayloadOverride? = null,
        translationOverride: GradePayloadOverride? = null
    ) {
        val snapshotState = _state.value
        val needEssay = ExamTab.WRITING in snapshotState.tabs && wordCount(snapshotState.writingDraft) > 0
        val needTrans = ExamTab.TRANSLATION in snapshotState.tabs && wordCount(snapshotState.translationDraft) > 0
        val essayRepo = WritingRepository(clean, writingOverride)
        val transRepo = WritingRepository(clean, translationOverride)
        viewModelScope.launch {
            try {
                val wReport = if (needEssay) {
                    essayRepo.grade(buildSubjectivePrompt(snapshotState.paper, Exercise.ESSAY), snapshotState.writingDraft)
                } else null
                val tReport = if (needTrans) {
                    transRepo.grade(buildSubjectivePrompt(snapshotState.paper, Exercise.TRANSLATION), snapshotState.translationDraft)
                } else null
                finalizeSubmission(_state.value, wReport, tReport, usedOnline = true, usedModel = clean.model, onPersist = onPersist)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val message = when (e) {
                    is WritingFailure -> e.messageForUser
                    is IOException -> "网络连接失败，请检查网络或代理设置后重试。"
                    else -> "AI 批改返回格式异常，请重试或改用离线规则估分。"
                }
                setState(_state.value.copy(
                    gradingSubjective = false,
                    subjectiveError = message
                ))
            }
        }
    }

    private fun finalizeSubmission(
        base: ExamSessionState,
        wReport: ReviewReport?,
        tReport: ReviewReport?,
        usedOnline: Boolean,
        usedModel: String,
        onPersist: (ExamAttemptEntity) -> Unit
    ) {
        val res = scoreExam(
            paper = base.paper,
            mode = base.mode,
            answers = base.answers,
            writingScore15 = wReport?.score,
            translationScore15 = tReport?.score
        )
        val hasActualWork = base.hasAnyInput
        setState(base.copy(
            submitted = true,
            timerPaused = true,
            gradingSubjective = false,
            subjectiveError = null,
            result = res,
            writingReport = wReport,
            translationReport = tReport,
            usedOnlineAi = usedOnline,
            usedModel = usedModel,
            savedAsCompleted = hasActualWork || base.fromHistory
        ))
        if (!persistedAttempt && hasActualWork) {
            persistedAttempt = true
            val snapshot = ExamAnswersSnapshot(
                objective = base.answers,
                writingDraft = base.writingDraft,
                translationDraft = base.translationDraft,
                writingReport = wReport,
                translationReport = tReport,
                aiModel = if (usedOnline) usedModel else "",
                skillPractice = isPractice,
                passageIndex = passageIndex
            )
            onPersist(
                ExamAttemptEntity(
                    paperId = base.paper.id,
                    paperTitle = attemptTitle,
                    level = base.paper.examLevel,
                    mode = base.mode.name,
                    correctCount = res.correctCount,
                    totalCount = res.totalCount,
                    estimatedScore = res.estimatedScore,
                    maxScore = res.maxScore,
                    durationSeconds = base.elapsedSec,
                    answersJson = json.encodeToString(snapshot),
                    completedAt = System.currentTimeMillis()
                )
            )
        }
    }

    internal fun buildSubjectivePrompt(paper: ExamPaper, type: Exercise): Prompt =
        if (type == Exercise.ESSAY) {
            Prompt(
                type = Exercise.ESSAY,
                title = "${paper.title} · 写作",
                source = paper.title,
                task = paper.writing.directions,
                hints = emptyList(),
                sample = paper.writing.sample,
                phrases = listOf(
                    Phrase("from my perspective", "从我的角度来看"),
                    Phrase("play a vital role", "发挥至关重要的作用"),
                    Phrase("take measures to", "采取措施做某事")
                ),
                example = Correction(
                    "The university should opens more labs.",
                    "The university should open more labs.",
                    "情态动词 should 后接动词原形。"
                ),
                level = paper.examLevel,
                guide = paper.writing.guide
            )
        } else {
            Prompt(
                type = Exercise.TRANSLATION,
                title = "${paper.title} · 翻译",
                source = paper.title,
                task = paper.translation.chinese,
                hints = emptyList(),
                sample = paper.translation.reference,
                phrases = listOf(
                    Phrase("in recent years", "近年来"),
                    Phrase("be closely linked to", "与……密切相关"),
                    Phrase("make great contributions to", "为……作出巨大贡献")
                ),
                example = Correction(
                    "Many student likes this tradition.",
                    "Many students like this tradition.",
                    "many 后接可数名词复数，谓语动词与复数主语保持一致。"
                ),
                level = paper.examLevel
            )
        }

    private fun evaluateSubjectiveOffline(paper: ExamPaper, type: Exercise, draft: String): ReviewReport? {
        if (wordCount(draft) == 0) return null
        val prompt = buildSubjectivePrompt(paper, type)
        return runCatching {
            json.decodeFromString<ReviewReport>(mockWritingJson(prompt, draft))
        }.getOrNull()
    }
}

internal fun buildObjectiveExplainContext(
    paper: ExamPaper,
    questionNo: Int,
    userAns: String?,
    config: AiConfig = AiConfig()
): String? {
    val chosen = userAns?.trim().orEmpty().ifBlank { "未作答" }
    fun StringBuilder.appendCommonTail(explanation: String) {
        if (config.includeExplainUserAnswer) {
            append("\n学生作答：").append(chosen)
        }
        if (config.includeExplainHint && explanation.isNotBlank()) {
            append("\n参考要点：").append(explanation)
        }
    }
    if (questionNo in 1..25) {
        for (g in paper.listening.groups) {
            val q = g.questions.firstOrNull { it.no == questionNo } ?: continue
            val opts = q.options.joinToString("\n") { "${it.key}. ${it.text}" }
            return buildString {
                append("试卷：${paper.title}")
                append("\n题型：听力理解（${g.title}）")
                append("\n未提供录音或听力原文。请仅分析选项及参考信息，明确说明无法核对录音，不得编造原话。")
                append("\n题号：第 $questionNo 题")
                append("\n选项：\n$opts")
                append("\n正确答案：${q.answer}")
                appendCommonTail(q.explanation)
            }
        }
    }
    if (questionNo in 26..35) {
        val b = paper.banked.answers.firstOrNull { it.no == questionNo } ?: return null
        val wb = paper.banked.wordBank.joinToString(", ") { "${it.key}.${it.text}" }
        return buildString {
            append("试卷：${paper.title}")
            append("\n题型：选词填空")
            if (config.includeExplainPassage && paper.banked.passage.isNotBlank()) {
                append("\n文章：\n${paper.banked.passage}")
            }
            append("\n备选词库：$wb")
            append("\n题号：第 [$questionNo] 空")
            append("\n正确答案：${b.answer}")
            appendCommonTail(b.explanation)
        }
    }
    if (questionNo in 36..45) {
        val s = paper.matching.statements.firstOrNull { it.no == questionNo } ?: return null
        val para = paper.matching.paragraphs.firstOrNull { it.key.equals(s.answer, ignoreCase = true) }?.text.orEmpty()
        return buildString {
            append("试卷：${paper.title}")
            append("\n题型：长篇阅读匹配")
            append("\n陈述（第 $questionNo 题）：${s.text}")
            append("\n正确答案：Paragraph ${s.answer}")
            if (config.includeExplainPassage && para.isNotBlank()) {
                append("\n正确对应段落 Paragraph ${s.answer}：\n$para")
            }
            if (config.includeExplainUserAnswer) {
                append("\n学生作答：$chosen")
                if (config.includeExplainWrongParagraph && !userAns.isNullOrBlank() && !userAns.equals(s.answer, ignoreCase = true)) {
                    val wrongPara = paper.matching.paragraphs.firstOrNull { it.key.equals(userAns.trim(), ignoreCase = true) }
                    if (wrongPara != null && wrongPara.text.isNotBlank()) {
                        append("\n学生误选段落 Paragraph ${wrongPara.key}：\n${wrongPara.text}")
                    }
                }
            }
            if (config.includeExplainHint && s.explanation.isNotBlank()) {
                append("\n参考要点：${s.explanation}")
            }
        }
    }
    if (questionNo in 46..55) {
        for (cp in paper.careful) {
            val q = cp.questions.firstOrNull { it.no == questionNo } ?: continue
            val opts = q.options.joinToString("\n") { "${it.key}. ${it.text}" }
            return buildString {
                append("试卷：${paper.title}")
                append("\n题型：仔细阅读（${cp.label}）")
                if (config.includeExplainPassage && cp.passage.isNotBlank()) {
                    append("\n原文：\n${cp.passage}")
                }
                append("\n题干（第 $questionNo 题）：${q.stem}")
                append("\n选项：\n$opts")
                append("\n正确答案：${q.answer}")
                appendCommonTail(q.explanation)
            }
        }
    }
    return null
}
