package com.anonenglish.app.model

import android.content.SharedPreferences
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlin.random.Random

/**
 * Persistent state for a single daily-locked, non-repeating random study pool.
 * - Within the same calendar day (`lockedDay == today`), the drawn items stay fixed in order.
 * - `drawnIds` tracks ONLY items the learner actually studied or submitted, so unstudied days never
 *   count as completed. Across days, completed items are excluded until the pool is exhausted
 *   (auto-starting a new cycle) or the user explicitly resets the pool.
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
    LESSONS("lessons", "入门示例"),
    READING_CET4("reading_cet4", "四级真题精读"),
    READING_CET6("reading_cet6", "六级真题精读"),
    LISTENING_CET4("listening_cet4", "四级真题听力"),
    LISTENING_CET6("listening_cet6", "六级真题听力"),
    SHADOWING("shadowing", "跟读句子");

    companion object {
        fun wordsFor(level: Level): RandomPoolKind = if (level == Level.CET6) WORDS_CET6 else WORDS_CET4
        fun readingFor(level: Level): RandomPoolKind = if (level == Level.CET6) READING_CET6 else READING_CET4
        fun listeningFor(level: Level): RandomPoolKind = if (level == Level.CET6) LISTENING_CET6 else LISTENING_CET4
    }
}

data class DailyRandomSummary(
    val kind: RandomPoolKind,
    val drawnCount: Int,
    val totalCount: Int,
    val cycle: Int,
    val lockedCount: Int,
    val lockedId: String? = null
)

fun drawDailyItems(
    allIds: List<String>,
    count: Int,
    today: Long,
    state: DailyDrawState,
    rng: Random = Random.Default,
    markDrawnOnPick: Boolean = false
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
        val validCompleted = state.drawnIds.filter { it in validSet }.distinct()
        val cleanedDrawn = if (markDrawnOnPick) (validCompleted + kept).distinct() else validCompleted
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
                drawnIds = if (markDrawnOnPick) (cleanedDrawn + extra).distinct() else validCompleted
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
            drawnIds = if (markDrawnOnPick) (kept + secondPart).distinct() else emptyList(),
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
            drawnIds = if (markDrawnOnPick) (validDrawn + picked).distinct() else validDrawn,
            cycle = state.cycle.coerceAtLeast(1)
        )
    }
    if (remaining.isEmpty()) {
        val picked = uniqueAll.shuffled(rng).take(want)
        val nextCycle = if (validDrawn.isNotEmpty()) {
            state.cycle + 1
        } else {
            state.cycle.coerceAtLeast(1)
        }
        return DailyDrawState(
            lockedDay = today,
            lockedIds = picked,
            drawnIds = if (markDrawnOnPick) picked else emptyList(),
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
        drawnIds = if (markDrawnOnPick) freshPicked else validDrawn,
        cycle = if (markDrawnOnPick) state.cycle + 1 else state.cycle.coerceAtLeast(1)
    )
}

fun markCompletedItems(
    state: DailyDrawState,
    completedIds: Collection<String>,
    validIds: Collection<String>? = null
): DailyDrawState {
    if (completedIds.isEmpty()) return state
    val validSet = validIds?.toHashSet()
    val merged = (state.drawnIds + completedIds)
        .filter { it.isNotBlank() && (validSet == null || it in validSet) }
        .distinct()
    return if (merged == state.drawnIds) state else state.copy(drawnIds = merged)
}

fun pruneUncompletedItems(
    state: DailyDrawState,
    actualCompletedIds: Set<String>
): DailyDrawState {
    val kept = state.drawnIds.filter { it in actualCompletedIds }.distinct()
    return if (kept == state.drawnIds) state else state.copy(drawnIds = kept)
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
        today: Long,
        markDrawnOnPick: Boolean = false
    ): Pair<DailyDrawState, DailyRandomSummary> = synchronized(lock) {
        val current = readState(kind)
        val updated = drawDailyItems(allIds, count, today, current, rng, markDrawnOnPick = markDrawnOnPick)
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

    fun markCompleted(kind: RandomPoolKind, ids: Collection<String>, validIds: Collection<String>? = null) = synchronized(lock) {
        if (ids.isEmpty()) return@synchronized
        val current = readState(kind)
        val updated = markCompletedItems(current, ids, validIds)
        if (updated != current) {
            preferences.edit().putString(prefKey(kind), json.encodeToString(updated)).apply()
        }
    }

    fun pruneUncompleted(kind: RandomPoolKind, actualCompletedIds: Set<String>) = synchronized(lock) {
        val current = readState(kind)
        val updated = pruneUncompletedItems(current, actualCompletedIds)
        if (updated != current) {
            preferences.edit().putString(prefKey(kind), json.encodeToString(updated)).apply()
        }
    }

    fun replaceCompleted(kind: RandomPoolKind, actualCompletedIds: Collection<String>) = synchronized(lock) {
        val current = readState(kind)
        val clean = actualCompletedIds.filter { it.isNotBlank() }.distinct()
        if (current.drawnIds != clean) {
            preferences.edit().putString(prefKey(kind), json.encodeToString(current.copy(drawnIds = clean))).apply()
        }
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
