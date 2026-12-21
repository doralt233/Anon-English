package com.anonenglish.app

import com.anonenglish.app.data.confusables
import com.anonenglish.app.data.local.starterWords
import com.anonenglish.app.model.*
import com.anonenglish.app.viewmodel.DrillViewModel
import kotlin.random.Random
import org.junit.Assert.*
import org.junit.Test

class DrillTest {
    private val deck = starterWords.filter { it.level == Level.CET4 }

    @Test fun allFiftyHaveUniqueOptionsInBothDirections() {
        assertEquals(starterWords.map { it.english }.toSet(), confusables.keys)
        val questions = questions(starterWords, confusables, Random(17))
        assertEquals(50, questions.size)
        assertEquals(4, questions.map { it.options.indexOf(it.target) }.distinct().size)
        for (q in questions) {
            assertEquals(4, q.options.map { it.chinese }.distinct().size)
            assertEquals(4, q.options.map { it.english }.distinct().size)
            assertFalse(q.target.chinese.startsWith(q.word.partOfSpeech + " "))
            assertEquals(1, q.options.count { it == q.target })
            assertTrue(q.accepts("  " + q.word.english.uppercase() + " "))
            assertFalse(q.accepts(q.word.english.dropLast(1)))
        }
    }

    @Test fun sessionsAreIndependentAndRepeatedTapsCountOnce() {
        val vm = DrillViewModel(deck)
        val start = vm.state.value
        assertEquals(DrillMode.ZH_EN, start.mode)
        val wrong = start.current!!.options.first { it != start.current!!.target }
        var misses = 0
        repeat(2) { vm.submit(start, wrong) { misses++ } }
        assertEquals(1, misses)
        vm.select(DrillMode.SPELL)
        vm.type("IMPROVE ")
        vm.submit(vm.state.value) { fail() }
        assertEquals(1, vm.state.value.correct)
        vm.select(DrillMode.EN_ZH)
        assertTrue(vm.state.value.answers.isEmpty())
        vm.select(DrillMode.ZH_EN)
        assertEquals(wrong.english, vm.state.value.response)
        val answered = vm.state.value
        repeat(2) { vm.next(answered) }
        assertEquals(1, vm.state.value.index)
        vm.submit(start, wrong) { fail() }
        assertEquals(1, vm.state.value.answers.size)
    }

    @Test fun groupRetryIsOnlyWrongWordsAndAllGroupsAreReachable() {
        for (level in Level.entries) {
            val list = starterWords.filter { it.level == level }
            val vm = DrillViewModel(list)
            val seen = mutableListOf<Long>()
            repeat(vm.groupCount) {
                val batch = vm.state.value.questions
                val wrong = batch.first()
                for (q in batch) {
                    seen += q.word.id
                    vm.submit(vm.state.value, if (q == wrong) q.options.first { it != q.target } else q.target) {}
                    vm.next(vm.state.value)
                }
                val finished = vm.state.value
                assertTrue(finished.finished)
                assertEquals(batch.size - 1, finished.correct)
                vm.retry(finished)
                assertEquals(listOf(wrong.word), vm.state.value.questions.map { it.word })
                vm.submit(vm.state.value, wrong.target) { fail() }
                vm.next(vm.state.value)
                assertTrue(vm.state.value.missed.isEmpty())
                vm.nextGroup(vm.state.value)
            }
            assertEquals(list.map { it.id }, seen)
            assertEquals(0, vm.state.value.group)
        }
    }
}
