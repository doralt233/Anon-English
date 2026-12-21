package com.anonenglish.app.viewmodel

import androidx.lifecycle.ViewModel
import com.anonenglish.app.data.confusables
import com.anonenglish.app.data.local.WordEntity
import com.anonenglish.app.model.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.random.Random

/** A separate cursor per direction. Only a miss is shared with the learning notebook. */
class DrillViewModel(
    deck: List<WordEntity>,
    private val random: Random = Random.Default,
    private val focusedWords: List<WordEntity>? = null,
    initialMode: DrillMode = DrillMode.ZH_EN
) : ViewModel() {
    private val activeDeck = deck.filter { it.active }
    private val groups = activeDeck.chunked(DAILY_GOAL)
    private val sessions = mutableMapOf<DrillMode, DrillState>()
    private val active = MutableStateFlow(start(initialMode, 0, focusedWords))
    val state = active.asStateFlow()
    val groupCount get() = if (focusedWords != null) 0 else groups.size
    val totalWordCount get() = if (focusedWords != null) focusedWords.size else activeDeck.size
    val isFocused get() = focusedWords != null

    private fun start(mode: DrillMode, group: Int, mistakes: List<WordEntity>? = null): DrillState {
        val words = mistakes ?: groups.getOrNull(group).orEmpty()
        return DrillState(
            mode = mode,
            group = group,
            questions = questions(words, confusables, random, (activeDeck + words).distinctBy { it.id }),
            retry = mistakes != null && focusedWords == null
        )
    }

    fun jumpToGroup(group: Int) {
        if (groups.isEmpty()) return
        val safe = group.coerceIn(0, groups.lastIndex)
        sessions.clear()
        active.value = start(active.value.mode, safe)
    }

    fun startRandomBatch() {
        if (activeDeck.isEmpty()) return
        val count = minOf(DAILY_GOAL, activeDeck.size)
        val sampled = activeDeck.shuffled(random).take(count)
        sessions.clear()
        active.value = DrillState(
            mode = active.value.mode,
            group = active.value.group,
            questions = questions(sampled, confusables, random, activeDeck),
            retry = false
        )
    }

    fun select(mode: DrillMode) {
        val old = active.value
        if (mode == old.mode) return
        sessions[old.mode] = old
        active.value = sessions[mode] ?: start(mode, old.group)
    }

    fun type(text: String) {
        val s = active.value
        if (s.mode.typing && s.response == null && !s.finished)
            active.value = s.copy(draft = text.take(80))
    }

    // Check the displayed question to ignore stale taps and repeated keyboard submissions.
    fun submit(shown: DrillState, choice: WordPair? = null, onMiss: (Long) -> Unit) {
        val question = shown.current ?: return
        if (active.value !== shown || shown.response != null) return
        val answer = if (shown.mode.typing) shown.draft.trim() else {
            if (choice == null || choice !in question.options) return
            choice.english
        }
        if (answer.isEmpty()) return
        active.value = shown.copy(answers = shown.answers + answer)
        if (!question.accepts(answer)) onMiss(question.word.id)
    }

    fun next(shown: DrillState) {
        if (active.value === shown && shown.response != null)
            active.value = shown.copy(index = shown.index + 1, draft = "")
    }

    fun retry(shown: DrillState) {
        if (active.value === shown && shown.finished && shown.missed.isNotEmpty())
            active.value = start(shown.mode, shown.group, shown.missed)
    }

    fun nextGroup(shown: DrillState) {
        if (active.value === shown && shown.finished && groups.isNotEmpty())
            active.value = start(shown.mode, (shown.group + 1) % groups.size)
    }
}
