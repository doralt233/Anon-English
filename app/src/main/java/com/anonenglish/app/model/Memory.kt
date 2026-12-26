package com.anonenglish.app.model

import com.anonenglish.app.data.local.Phase
import com.anonenglish.app.data.local.WordEntity
import com.anonenglish.app.data.local.WordStatus
import java.time.LocalDate
import java.time.ZoneId
import java.util.Locale

enum class Rating(val label: String) { UNKNOWN("不认识"), FUZZY("模糊"), KNOWN("认识") }
enum class Accent(val label: String, val locale: Locale) { US("美音", Locale.US), UK("英音", Locale.UK) }
enum class Style(val title: String) { MINT("薄荷青"), PINK("爱音粉") }
enum class ThemeMode(val title: String) { SYSTEM("跟随系统"), LIGHT("浅色"), DARK("暗色") }

data class Review(val proficiency: Int, val days: Int)

fun schedule(previous: Int, rating: Rating): Review = when (rating) {
    Rating.UNKNOWN -> Review(0, 0)
    Rating.FUZZY -> Review(0, 1)
    Rating.KNOWN -> {
        val level = (previous + 1).coerceIn(1, 4)
        Review(level, listOf(1, 3, 7, 15)[level - 1])
    }
}

fun LocalDate.startMillis(): Long = atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()

/** The UI sends the turn it actually displayed. Replayed events cannot grade a later card. */
data class Turn(val level: Level, val day: Long, val number: Int, val wordId: Long)

/**
 * Rebuild the same queue on restart from today's rows. One row per word/day, even on
 * repeated misses. A requeued word always moves behind all other outstanding cards.
 */
class Round(
    val level: Level,
    val today: LocalDate,
    words: List<WordStatus>,
    val dailyGoal: Int = DAILY_GOAL,
    val pinnedNewWordIds: List<Long> = emptyList()
) {
    private val day = today.toEpochDay()
    private val tomorrow = today.plusDays(1).startMillis()
    private val pinnedRank = if (pinnedNewWordIds.isEmpty()) emptyMap()
        else pinnedNewWordIds.withIndex().associate { it.value to it.index }
    val seen = words.filter { it.last?.day == day }.sortedBy { it.last!!.turn }
    private val waiting = seen.filter { it.last!!.rating == Rating.UNKNOWN && !it.skipped }
    private val eligible = words.filter {
        it.word.active && !it.skipped && it.last?.day != day && (it.last?.nextReviewTime ?: 0L) < tomorrow
    }.sortedWith(compareBy<WordStatus> {
        when (it.last?.rating) {
            Rating.FUZZY, Rating.UNKNOWN -> 0
            Rating.KNOWN -> 1
            null -> 2
        }
    }.thenBy {
        if (it.last == null) pinnedRank[it.word.id] ?: Int.MAX_VALUE else 0
    }.thenBy { it.last?.nextReviewTime }.thenBy { it.word.id })
    private val allWords = words
    // Practice the current study plan first, then the remaining active non-skipped deck (computed lazily).
    val practiceDeck: List<WordEntity> by lazy(LazyThreadSafetyMode.PUBLICATION) {
        (seen.filter { !it.skipped } + eligible + allWords.filter { !it.skipped })
            .map { it.word }
            .filter { it.active }
            .distinctBy { it.id }
    }
    private val goal = dailyGoal.coerceIn(MIN_DAILY_GOAL, MAX_DAILY_GOAL)
    val count = seen.count { it.last!!.rating != Rating.UNKNOWN }
    private val introduced = count + waiting.size
    // A smaller goal starts tomorrow for cards already introduced. Never strand retries or auto-complete on skip.
    val target = maxOf(introduced, minOf(goal, introduced + eligible.size))
    fun plannedWords(): Sequence<WordEntity> = (seen.asSequence() + eligible.asSequence())
        .filter { !it.skipped && it.word.active }.map { it.word }.take(target)
    val mastered = seen.count { it.last!!.rating == Rating.KNOWN }
    val fuzzy = seen.count { it.last!!.rating == Rating.FUZZY }
    val retries = waiting.size
    val completed = target > 0 && count >= target && waiting.isEmpty()
    private val latest = seen.lastOrNull { it.last?.phase != Phase.CLOSED } ?: seen.lastOrNull()
    val phase = latest?.last?.phase?.takeUnless { it == Phase.SUMMARY && !completed } ?: Phase.CLOSED
    val explanation = phase == Phase.EXPLANATION
    val current = when {
        explanation -> latest
        completed -> null
        introduced < target -> eligible.firstOrNull()
        else -> waiting.firstOrNull()
    }
    /** Next 1-2 cards likely to appear after [current], used for silent online pronunciation prefetching. */
    val upcomingWords: List<WordEntity> = buildList {
        val curId = current?.word?.id
        val remainingNew = (target - introduced).coerceAtLeast(0)
        if (remainingNew > 0) {
            eligible.filter { it.word.id != curId }.take(remainingNew).forEach { add(it.word) }
        }
        waiting.filter { it.word.id != curId }.forEach { w ->
            if (none { it.id == w.word.id }) add(w.word)
        }
    }.take(2)
    val number = seen.maxOfOrNull { it.last?.turn ?: 0 } ?: 0
    val token = Turn(level, day, number, current?.word?.id ?: -1)
    val fraction = if (target == 0) 0f else (count.toFloat() / target).coerceIn(0f, 1f)
}
