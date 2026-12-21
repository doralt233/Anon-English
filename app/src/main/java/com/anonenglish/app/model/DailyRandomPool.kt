package com.anonenglish.app.model

import android.content.SharedPreferences
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlin.random.Random

/**
 * Persistent state for a single daily-locked, non-repeating random study pool.
 * - Within the same calendar day (`lockedDay == today`), the drawn items stay fixed in order.
 * - Across days, items in `drawnIds` are excluded until the pool is exhausted (auto-starting a new cycle)
 *   or the user explicitly resets the pool.
 */
@Serializable
data class DailyDrawState(
    val lockedDay: Long = Long.MIN_VALUE,
    val lockedIds: List<String> = emptyList(),
    val drawnIds: List<String> = emptyList(),
    val cycle: Int = 1
)

enum class RandomPoolKind(val prefKey: String, val label: String) {
    WORDS_CET4("words_cet4", "四级每日新词"),
    WORDS_CET6("words_cet6", "六级每日新词"),
    SENTENCES("sentences", "每日一句"),
    LESSONS("lessons", "精读文章"),
    READING_CET4("reading_cet4", "四级真题阅读"),
    READING_CET6("reading_cet6", "六级真题阅读"),
    SHADOWING("shadowing", "跟读句子");

    companion object {
        fun wordsFor(level: Level): RandomPoolKind = if (level == Level.CET6) WORDS_CET6 else WORDS_CET4
        fun readingFor(level: Level): RandomPoolKind = if (level == Level.CET6) READING_CET6 else READING_CET4
    }
}

data class DailyRandomSummary(
    val kind: RandomPoolKind,
    val drawnCount: Int,
    val totalCount: Int,
    val cycle: Int,
    val lockedCount: Int
)

fun drawDailyItems(
    allIds: List<String>,
    count: Int,
    today: Long,
    state: DailyDrawState,
    rng: Random = Random.Default
): DailyDrawState {
    val uniqueAll = allIds.distinct()
    if (uniqueAll.isEmpty() || count <= 0) {
        return state.copy(lockedDay = today, lockedIds = emptyList())
    }
    val validSet = uniqueAll.toHashSet()
    val want = count.coerceAtMost(uniqueAll.size)

    if (state.lockedDay == today) {
        val kept = state.lockedIds.filter { it in validSet }.distinct()
        val keptSet = kept.toHashSet()
        val cleanedDrawn = (state.drawnIds.filter { it in validSet } + kept).distinct()
        if (kept.size >= want) {
            return state.copy(lockedDay = today, lockedIds = kept, drawnIds = cleanedDrawn)
        }
        val need = want - kept.size
        val drawnSet = cleanedDrawn.toHashSet()
        val remaining = uniqueAll.filter { it !in drawnSet && it !in keptSet }
        if (remaining.size >= need) {
            val extra = remaining.shuffled(rng).take(need)
            return state.copy(
                lockedDay = today,
                lockedIds = kept + extra,
                drawnIds = (cleanedDrawn + extra).distinct()
            )
        }
        val firstPart = remaining.shuffled(rng)
        val stillNeed = need - firstPart.size
        val usedNow = (kept + firstPart).toHashSet()
        val nextCyclePool = uniqueAll.filter { it !in usedNow }
        val secondPart = nextCyclePool.shuffled(rng).take(stillNeed)
        return DailyDrawState(
            lockedDay = today,
            lockedIds = kept + firstPart + secondPart,
            drawnIds = (kept + secondPart).distinct(),
            cycle = state.cycle + 1
        )
    }

    val validDrawn = state.drawnIds.filter { it in validSet }.distinct()
    val drawnSet = validDrawn.toHashSet()
    val remaining = uniqueAll.filter { it !in drawnSet }

    if (remaining.size >= want) {
        val picked = remaining.shuffled(rng).take(want)
        return DailyDrawState(
            lockedDay = today,
            lockedIds = picked,
            drawnIds = (validDrawn + picked).distinct(),
            cycle = state.cycle.coerceAtLeast(1)
        )
    }
    if (remaining.isEmpty()) {
        val picked = uniqueAll.shuffled(rng).take(want)
        val nextCycle = if (state.drawnIds.isNotEmpty() || state.lockedDay != Long.MIN_VALUE) {
            state.cycle + 1
        } else {
            state.cycle.coerceAtLeast(1)
        }
        return DailyDrawState(
            lockedDay = today,
            lockedIds = picked,
            drawnIds = picked,
            cycle = nextCycle
        )
    }
    val tail = remaining.shuffled(rng)
    val tailSet = tail.toHashSet()
    val extraNeed = want - tail.size
    val freshPool = uniqueAll.filter { it !in tailSet }
    val freshPicked = freshPool.shuffled(rng).take(extraNeed)
    return DailyDrawState(
        lockedDay = today,
        lockedIds = tail + freshPicked,
        drawnIds = freshPicked,
        cycle = state.cycle + 1
    )
}

fun resetDailyDraw(state: DailyDrawState): DailyDrawState = DailyDrawState(
    lockedDay = Long.MIN_VALUE,
    lockedIds = emptyList(),
    drawnIds = emptyList(),
    cycle = state.cycle.coerceAtLeast(1) + 1
)

class DailyRandomStore(
    private val preferences: SharedPreferences,
    private val rng: Random = Random.Default
) {
    private val json = Json { ignoreUnknownKeys = true }
    private val lock = Any()

    fun isEnabled(): Boolean = preferences.getBoolean(KEY_ENABLED, true)

    fun setEnabled(enabled: Boolean) {
        preferences.edit().putBoolean(KEY_ENABLED, enabled).apply()
    }

    fun readState(kind: RandomPoolKind): DailyDrawState = synchronized(lock) {
        val raw = preferences.getString(prefKey(kind), null) ?: return DailyDrawState()
        runCatching { json.decodeFromString<DailyDrawState>(raw) }.getOrDefault(DailyDrawState())
    }

    fun peekLockedIds(kind: RandomPoolKind, today: Long): List<String> = synchronized(lock) {
        val st = readState(kind)
        if (st.lockedDay == today) st.lockedIds else emptyList()
    }

    fun drawForDay(
        kind: RandomPoolKind,
        allIds: List<String>,
        count: Int,
        today: Long
    ): Pair<DailyDrawState, DailyRandomSummary> = synchronized(lock) {
        val current = readState(kind)
        val updated = drawDailyItems(allIds, count, today, current, rng)
        if (updated != current) {
            preferences.edit().putString(prefKey(kind), json.encodeToString(updated)).apply()
        }
        val uniqueSize = allIds.distinct().size
        val summary = DailyRandomSummary(
            kind = kind,
            drawnCount = updated.drawnIds.size.coerceAtMost(uniqueSize),
            totalCount = uniqueSize,
            cycle = updated.cycle,
            lockedCount = updated.lockedIds.size
        )
        updated to summary
    }

    fun summary(kind: RandomPoolKind, totalCount: Int): DailyRandomSummary = synchronized(lock) {
        val st = readState(kind)
        DailyRandomSummary(
            kind = kind,
            drawnCount = st.drawnIds.size.coerceAtMost(totalCount),
            totalCount = totalCount,
            cycle = st.cycle,
            lockedCount = st.lockedIds.size
        )
    }

    fun reset(kind: RandomPoolKind) = synchronized(lock) {
        val next = resetDailyDraw(readState(kind))
        preferences.edit().putString(prefKey(kind), json.encodeToString(next)).apply()
    }

    fun resetAll(kinds: List<RandomPoolKind>) = synchronized(lock) {
        val editor = preferences.edit()
        kinds.forEach { kind ->
            val next = resetDailyDraw(readState(kind))
            editor.putString(prefKey(kind), json.encodeToString(next))
        }
        editor.apply()
    }

    private fun prefKey(kind: RandomPoolKind): String = "daily_rand_${kind.prefKey}"

    companion object {
        private const val KEY_ENABLED = "daily_random_order_enabled"
    }
}
