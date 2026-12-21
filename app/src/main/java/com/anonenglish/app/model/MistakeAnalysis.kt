package com.anonenglish.app.model

import com.anonenglish.app.data.local.MistakeReason
import com.anonenglish.app.data.local.MistakeReasonEntity
import java.util.concurrent.TimeUnit

data class TopMistakeInsight(
    val reason: MistakeReason,
    val count: Int,
    val wordIds: List<Long>,
    val examItemIds: List<String>
)

/**
 * Summarizes the top 2 mistake reasons within the trailing [windowDays] (default 7 days).
 * Returns an empty list when no records exist, never fabricating counts.
 */
fun summarizeRecentMistakeReasons(
    records: List<MistakeReasonEntity>,
    nowMillis: Long,
    windowDays: Int = 7
): List<TopMistakeInsight> {
    if (records.isEmpty()) return emptyList()
    val cutoff = nowMillis - TimeUnit.DAYS.toMillis(windowDays.toLong())
    val recent = records.filter { it.createdAt >= cutoff && it.resolvedAt == null }
    if (recent.isEmpty()) return emptyList()
    return recent.groupBy { it.reason }
        .entries
        .sortedWith(
            compareByDescending<Map.Entry<MistakeReason, List<MistakeReasonEntity>>> { it.value.size }
                .thenByDescending { it.value.maxOf { r -> r.createdAt } }
                .thenBy { it.key.ordinal }
        )
        .take(2)
        .map { (reason, items) ->
            val ordered = items.sortedByDescending { it.createdAt }
            TopMistakeInsight(
                reason = reason,
                count = items.size,
                wordIds = ordered.mapNotNull { it.wordId }.distinct(),
                examItemIds = ordered
                    .filter { it.sourceType == "EXAM" && it.paperId.isNotBlank() && it.questionNo > 0 }
                    .map { "${it.paperId}#${it.questionNo}" }
                    .distinct()
            )
        }
}

fun wordMistakeKey(mode: String, wordId: Long, epochDay: Long): String = "WORD:$mode:$wordId:$epochDay"

fun examMistakeKey(reviewItemId: String, attemptAt: Long): String = "EXAM:$reviewItemId:$attemptAt"

fun extraMistakeKey(exerciseId: String, epochDay: Long): String = "EXTRA:$exerciseId:$epochDay"
