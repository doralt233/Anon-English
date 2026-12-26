package com.anonenglish.app.model

import kotlinx.serialization.Serializable
import kotlin.math.roundToInt

@Serializable
data class OptionItem(
    val key: String,
    val text: String
)

@Serializable
data class ChoiceQuestion(
    val no: Int,
    val stem: String = "",
    val options: List<OptionItem>,
    val answer: String,
    val explanation: String = ""
)

@Serializable
data class ListeningGroup(
    val title: String,
    val startSec: Float,
    val endSec: Float,
    val questions: List<ChoiceQuestion>
)

@Serializable
data class ExamListening(
    val audioUrl: String,
    val groups: List<ListeningGroup>
) {
    val allQuestions: List<ChoiceQuestion> get() = groups.flatMap { it.questions }
}

@Serializable
data class BlankItem(
    val no: Int,
    val answer: String,
    val explanation: String = ""
)

@Serializable
data class ExamBanked(
    val passage: String,
    val wordBank: List<OptionItem>,
    val answers: List<BlankItem>
)

@Serializable
data class MatchingStatement(
    val no: Int,
    val text: String,
    val answer: String,
    val explanation: String = ""
)

@Serializable
data class ExamMatching(
    val paragraphs: List<OptionItem>,
    val statements: List<MatchingStatement>
)

@Serializable
data class ExamCarefulPassage(
    val label: String,
    val passage: String,
    val questions: List<ChoiceQuestion>
)

@Serializable
data class ExamWriting(
    val directions: String,
    val guide: String,
    val sample: String
)

@Serializable
data class ExamTranslation(
    val chinese: String,
    val reference: String
)

@Serializable
data class ExamPaper(
    val id: String,
    val level: String,
    val year: Int,
    val month: Int,
    val setNo: Int,
    val title: String,
    val sourceUrl: String,
    val writing: ExamWriting,
    val listening: ExamListening,
    val banked: ExamBanked,
    val matching: ExamMatching,
    val careful: List<ExamCarefulPassage>,
    val translation: ExamTranslation
) {
    val examLevel: Level get() = if (level == "CET6") Level.CET6 else Level.CET4
    val shortPeriod: String get() = "${year}年${month}月"
    val allCarefulQuestions: List<ChoiceQuestion> get() = careful.flatMap { it.questions }
}

enum class ExamMode(
    val title: String,
    val subtitle: String,
    val durationSec: Int,
    val isMock: Boolean
) {
    MOCK_FULL("全真模考", "写作 · 听力 · 阅读 · 翻译", 125 * 60, true),
    MOCK_READING("笔试阅读模考", "选词 · 匹配 · 仔细阅读（纯离线）", 70 * 60, true),
    LISTENING("听力真题", "25 题 · 历年原声音频", 25 * 60, false),
    BANKED("选词填空", "Part III·A · 15 词选 10 空", 10 * 60, false),
    MATCHING("长篇匹配", "Part III·B · 10 题快速定位", 15 * 60, false),
    CAREFUL("仔细阅读", "Part III·C · 双篇 10 题精读", 20 * 60, false),
    WRITING("真题写作", "Part I · 历年命题与范文对照", 30 * 60, false),
    TRANSLATION("真题翻译", "Part IV · 段落汉译英与参考译文", 30 * 60, false);

    companion object {
        fun fromName(name: String): ExamMode = entries.firstOrNull { it.name == name } ?: MOCK_READING
        val practiceSections = listOf(BANKED, MATCHING, CAREFUL, LISTENING, WRITING, TRANSLATION)
    }
}

@Serializable
data class ExamAnswersSnapshot(
    val objective: Map<Int, String> = emptyMap(),
    val writingDraft: String = "",
    val translationDraft: String = "",
    val writingReport: ReviewReport? = null,
    val translationReport: ReviewReport? = null,
    val aiModel: String = "",
    // Untimed practice shares the question bank, never the timed session's draft.
    val skillPractice: Boolean = false,
    val passageIndex: Int? = null
)

data class SectionBreakdown(
    val label: String,
    val correct: Int,
    val total: Int,
    val score: Int,
    val maxScore: Int
)

data class ExamResult(
    val mode: ExamMode,
    val correctCount: Int,
    val totalCount: Int,
    val estimatedScore: Int,
    val maxScore: Int,
    val sections: List<SectionBreakdown>
)

/**
 * Official CET4/6 weighting:
 * - Writing: 15% = 106.5
 * - Listening: 35% = 248.5 (Q1-15: 7.1 each, Q16-25: 14.2 each)
 * - Reading: 35% = 248.5 (Banked Q26-35: 3.55 each, Matching Q36-45: 7.1 each, Careful Q46-55: 14.2 each)
 * - Translation: 15% = 106.5
 * Total = 710.
 */
fun scoreExam(
    paper: ExamPaper,
    mode: ExamMode,
    answers: Map<Int, String>,
    writingScore15: Int? = null,
    translationScore15: Int? = null
): ExamResult {
    fun gradeListening(): SectionBreakdown {
        val qs = paper.listening.allQuestions
        var correct = 0
        var units = 0
        for (q in qs) {
            if (answers[q.no]?.equals(q.answer, ignoreCase = true) == true) {
                correct++
                units += if (q.no <= 15) 1 else 2
            }
        }
        return SectionBreakdown("听力理解", correct, qs.size, (units * 71 + 5) / 10, 249)
    }

    fun gradeBanked(): SectionBreakdown {
        val items = paper.banked.answers
        var correct = 0
        for (b in items) {
            if (answers[b.no]?.equals(b.answer, ignoreCase = true) == true) correct++
        }
        return SectionBreakdown("选词填空", correct, items.size, (correct * 3.55).roundToInt(), 36)
    }

    fun gradeMatching(): SectionBreakdown {
        val items = paper.matching.statements
        var correct = 0
        for (s in items) {
            if (answers[s.no]?.equals(s.answer, ignoreCase = true) == true) correct++
        }
        return SectionBreakdown("长篇匹配", correct, items.size, (correct * 7.1).roundToInt(), 71)
    }

    fun gradeCareful(): SectionBreakdown {
        val qs = paper.allCarefulQuestions
        var correct = 0
        for (q in qs) {
            if (answers[q.no]?.equals(q.answer, ignoreCase = true) == true) correct++
        }
        return SectionBreakdown("仔细阅读", correct, qs.size, (correct * 14.2).roundToInt(), (qs.size * 14.2).roundToInt())
    }

    return when (mode) {
        ExamMode.MOCK_FULL -> {
            val l = gradeListening()
            val b = gradeBanked()
            val m = gradeMatching()
            val c = gradeCareful()
            val wPts = if (writingScore15 != null) (writingScore15.coerceIn(0, 15) * 7.1).roundToInt() else 0
            val tPts = if (translationScore15 != null) (translationScore15.coerceIn(0, 15) * 7.1).roundToInt() else 0
            val wSec = SectionBreakdown("写作（估分）", writingScore15 ?: 0, 15, wPts, 107)
            val tSec = SectionBreakdown("翻译（估分）", translationScore15 ?: 0, 15, tPts, 107)
            val objCorrect = l.correct + b.correct + m.correct + c.correct
            val objTotal = l.total + b.total + m.total + c.total
            // Each unit is 3.55 points. Round once, after summing all six sections.
            val listeningUnits = paper.listening.allQuestions.sumOf { q ->
                if (answers[q.no]?.equals(q.answer, ignoreCase = true) != true) 0L
                else if (q.no <= 15) 2L else 4L
            }
            val units = listeningUnits + b.correct + 2 * m.correct + 4 * c.correct +
                2 * ((writingScore15 ?: 0).coerceIn(0, 15) + (translationScore15 ?: 0).coerceIn(0, 15))
            val totalScore = ((units * 355 + 50) / 100).toInt().coerceIn(0, 710)
            ExamResult(mode, objCorrect, objTotal, totalScore, 710, listOf(wSec, l, b, m, c, tSec))
        }
        ExamMode.MOCK_READING -> {
            val b = gradeBanked()
            val m = gradeMatching()
            val c = gradeCareful()
            val correct = b.correct + m.correct + c.correct
            val total = b.total + m.total + c.total
            val score = (b.correct * 3.55 + m.correct * 7.1 + c.correct * 14.2).roundToInt().coerceIn(0, 249)
            ExamResult(mode, correct, total, score, 249, listOf(b, m, c))
        }
        ExamMode.LISTENING -> {
            val l = gradeListening()
            ExamResult(mode, l.correct, l.total, l.score, 249, listOf(l))
        }
        ExamMode.BANKED -> {
            val b = gradeBanked()
            ExamResult(mode, b.correct, b.total, b.score, 36, listOf(b))
        }
        ExamMode.MATCHING -> {
            val m = gradeMatching()
            ExamResult(mode, m.correct, m.total, m.score, 71, listOf(m))
        }
        ExamMode.CAREFUL -> {
            val c = gradeCareful()
            ExamResult(mode, c.correct, c.total, c.score, c.maxScore, listOf(c))
        }
        ExamMode.WRITING -> {
            val s = (writingScore15 ?: 0).coerceIn(0, 15)
            ExamResult(mode, s, 15, (s * 7.1).roundToInt(), 107, listOf(SectionBreakdown("写作估分", s, 15, (s * 7.1).roundToInt(), 107)))
        }
        ExamMode.TRANSLATION -> {
            val s = (translationScore15 ?: 0).coerceIn(0, 15)
            ExamResult(mode, s, 15, (s * 7.1).roundToInt(), 107, listOf(SectionBreakdown("翻译估分", s, 15, (s * 7.1).roundToInt(), 107)))
        }
    }
}

fun formatDuration(seconds: Int): String {
    val safe = seconds.coerceAtLeast(0)
    val mins = safe / 60
    val secs = safe % 60
    return "%02d:%02d".format(mins, secs)
}
