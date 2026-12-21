package com.anonenglish.app.model

import com.anonenglish.app.data.local.ExamAttemptEntity
import com.anonenglish.app.data.local.ReviewMark
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.time.Instant
import java.time.ZoneId

data class ReviewItem(
    val id: String, val paper: ExamPaper, val no: Int, val category: String, val question: String,
    val passage: String, val options: List<OptionItem>, val key: String, val reason: String,
    val chosen: String, val submitted: Long, val audioStart: Float? = null
) {
    fun due(day: Long, mark: ReviewMark?): Boolean {
        if (mark != null && mark.at >= submitted) return !mark.solved && mark.day < day
        return Instant.ofEpochMilli(submitted).atZone(ZoneId.systemDefault()).toLocalDate().toEpochDay() < day
    }
}

fun reviewItems(attempts: List<ExamAttemptEntity>, papers: List<ExamPaper>,
                marks: List<ReviewMark>): List<ReviewItem> {
    val reviewed = marks.associateBy { it.item }
    val seen = hashSetOf<String>()
    val result = mutableListOf<ReviewItem>()
    val byId = papers.associateBy { it.id }
    val json = Json { ignoreUnknownKeys = true }
    for (a in attempts.sortedByDescending { it.completedAt }) {
        val p = byId[a.paperId] ?: continue
        val answers = runCatching { json.decodeFromString<ExamAnswersSnapshot>(a.answersJson) }.getOrNull() ?: continue
        for ((n, chosen) in answers.objective.toSortedMap()) {
            val id = when {
                n <= 25 -> "${p.listening.audioUrl}#$n"
                p.id == "cet6-202506-3" -> "cet6-202506-2#$n"
                else -> "${p.id}#$n"
            }
            if (!seen.add(id)) continue
            val last = reviewed[id]
            if (last != null && last.solved && last.at >= a.completedAt) continue
            fun add(type: String, question: String, passage: String, options: List<OptionItem>,
                    correct: String, reason: String, time: Float? = null) {
                if (chosen != correct && options.any { it.key == chosen }) {
                    result += ReviewItem(id, p, n, type, question, passage, options, correct, reason, chosen, a.completedAt, time)
                }
            }
            when (n) {
                in 1..25 -> p.listening.groups.forEach { g ->
                    g.questions.find { it.no == n }?.let {
                        add("听力", "听这组录音，回答第 $n 题", "", it.options, it.answer, it.explanation, g.startSec)
                    }
                }
                in 26..35 -> p.banked.answers.find { it.no == n }?.let {
                    add("选词", "为 [$n] 选择合适的词", p.banked.passage, p.banked.wordBank, it.answer, it.explanation)
                }
                in 36..45 -> p.matching.statements.find { it.no == n }?.let {
                    add("匹配", it.text, "", p.matching.paragraphs, it.answer, it.explanation)
                }
                in 46..55 -> p.careful.forEach { c ->
                    c.questions.find { it.no == n }?.let {
                        add("阅读", it.stem, c.passage, it.options, it.answer, it.explanation)
                    }
                }
            }
        }
    }
    return result
}

fun dailyItems(all: List<ReviewItem>, marks: List<ReviewMark>, day: Long): List<ReviewItem> {
    val byId = marks.associateBy { it.item }
    val quota = 5 - marks.count { it.day == day }
    return all.filter { it.due(day, byId[it.id]) }
        .sortedBy { byId[it.id]?.day ?: 0L }.take(quota.coerceAtLeast(0))
}

@Serializable
data class SimilarExercise(val question: String, val options: List<String>, val answer: String,
                           val explanation: String, val listeningText: String = "") {
    fun validate(listening: Boolean) {
        require(question.isNotBlank() && question.length <= 1800)
        require(options.size == 4 && options.all { it.isNotBlank() && it.length <= 320 } &&
            options.distinctBy { it.trim().lowercase() }.size == 4)
        require(answer in listOf("A","B","C","D") && explanation.isNotBlank())
        if (listening) require(listeningText.isNotBlank() && listeningText.length <= 1500)
    }
}
