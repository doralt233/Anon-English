package com.anonenglish.app.model

import com.anonenglish.app.data.local.ExamAttemptEntity
import kotlinx.serialization.json.Json

private val attemptJson = Json { ignoreUnknownKeys = true }

internal fun ExamAttemptEntity.snapshotOrNull(): ExamAnswersSnapshot? =
    runCatching { attemptJson.decodeFromString<ExamAnswersSnapshot>(answersJson) }.getOrNull()

/** Older single-passage records only stored the actual question numbers and total. */
internal fun ExamPaper.passageFor(
    row: ExamAttemptEntity,
    answers: ExamAnswersSnapshot
): Int? {
    if (row.mode != ExamMode.CAREFUL.name) return null
    answers.passageIndex?.takeIf { it in careful.indices }?.let { return it }
    if (row.totalCount >= allCarefulQuestions.size) return null
    return careful.indices.singleOrNull { i ->
        val qs = careful[i].questions
        qs.size == row.totalCount && qs.any { it.no in answers.objective }
    }
}

internal fun ExamPaper.scopedTo(index: Int?): ExamPaper =
    if (index == null) this else copy(careful = listOf(careful[index]))

internal fun ExamPaper.readingKey(index: Int) = "$id#$index"

internal data class CompletedSections(val passages: List<String>, val listening: String?)

internal fun ExamPaper.completedSections(
    row: ExamAttemptEntity,
    snapshot: ExamAnswersSnapshot,
    papers: List<ExamPaper>
): CompletedSections {
    val mode = ExamMode.fromName(row.mode)
    fun answered(q: ChoiceQuestion) = q.options.any {
        it.key.equals(snapshot.objective[q.no], ignoreCase = true)
    }
    val reading = if (mode == ExamMode.CAREFUL || mode == ExamMode.MOCK_READING || mode == ExamMode.MOCK_FULL) {
        careful.indices.filter { careful[it].questions.any(::answered) }.map(::readingKey)
    } else emptyList()
    val audioId = if ((mode == ExamMode.LISTENING || mode == ExamMode.MOCK_FULL) &&
        listening.allQuestions.any(::answered)) {
        // Multiple sets in a period can share one listening track.
        papers.firstOrNull {
            listening.audioUrl.isNotBlank() && it.listening.audioUrl == listening.audioUrl
        }?.id ?: id
    } else null
    return CompletedSections(reading, audioId)
}
