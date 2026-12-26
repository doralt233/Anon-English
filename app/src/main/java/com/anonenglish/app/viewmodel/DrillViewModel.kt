package com.anonenglish.app.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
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
    initialMode: DrillMode = DrillMode.ZH_EN,
    private val prepareInBackground: Boolean = false
) : ViewModel() {
    private val activeDeck = deck.filter { it.active }
    private val groups = activeDeck.chunked(DAILY_GOAL)
    private val sessions = mutableMapOf<DrillMode, DrillState>()
    private val bank = DrillOptionBank(activeDeck, confusables)
    private val active = MutableStateFlow(DrillState(initialMode, 0, emptyList()))
    private var randomWords: List<WordEntity>? = null
    init { start(initialMode, 0) }
    val state = active.asStateFlow()
    val groupCount get() = if (focusedWords != null) 0 else groups.size
    val totalWordCount get() = if (focusedWords != null) focusedWords.size else activeDeck.size
    val isFocused get() = focusedWords != null

    private fun start(mode: DrillMode, group: Int, missed: List<WordEntity>? = null) {
        val words = missed ?: focusedWords ?: randomWords ?: groups.getOrNull(group).orEmpty()
        val empty = DrillState(mode, group, emptyList(), retry = missed != null, randomBatch = randomWords != null)
        if (!prepareInBackground || mode.typing || words.isEmpty()) {
            active.value = empty.copy(questions = bank.make(words, mode, random))
            return
        }
        val pending = empty.copy(preparing = true)
        active.value = pending
        viewModelScope.launch {
            val batch = withContext(Dispatchers.Default) {
                synchronized(bank) { bank.make(words, mode, random) }
            }
            if (active.value === pending) active.value = empty.copy(questions = batch)
        }
    }

    fun jumpToGroup(group: Int) {
        if (groups.isEmpty() || isFocused || active.value.preparing) return
        randomWords = null
        sessions.clear()
        start(active.value.mode, group.coerceIn(0, groups.lastIndex))
    }

    fun startRandomBatch() {
        if (activeDeck.isEmpty() || isFocused || active.value.preparing) return
        randomWords = activeDeck.shuffled(random).take(DAILY_GOAL)
        sessions.clear()
        start(active.value.mode, active.value.group)
    }

    fun select(mode: DrillMode) {
        val old = active.value
        if (mode == old.mode) return
        if (!old.preparing) sessions[old.mode] = old
        val existing = sessions[mode]
        if (existing != null) active.value = existing else start(mode, old.group)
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
            start(shown.mode, shown.group, shown.missed)
    }

    fun nextGroup(shown: DrillState) {
        if (active.value !== shown || !shown.finished || groups.isEmpty() || isFocused) return
        if (randomWords != null) startRandomBatch()
        else jumpToGroup((shown.group + 1) % groups.size)
    }
}
