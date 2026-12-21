package com.anonenglish.app

import com.anonenglish.app.data.local.starterWords
import com.anonenglish.app.model.*
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate

class StudyPlanTest {
    @Test fun suggestedDateAdvancesAcrossYears() {
        assertEquals(LocalDate.of(2027, 6, 1), suggestedTarget(LocalDate.of(2026, 12, 2)))
        assertEquals(LocalDate.of(2027, 12, 1), suggestedTarget(LocalDate.of(2027, 6, 1)))
    }

    @Test fun countdownUsesCalendarDaysAndNeverTurnsNegative() {
        val today = LocalDate.of(2028, 2, 28)
        assertEquals(2L, daysLeft(today, LocalDate.of(2028, 3, 1)))
        assertEquals(0L, daysLeft(today, today))
        assertEquals(0L, daysLeft(today, today.minusDays(1)))
    }

    @Test fun streakAllowsTodayToBeInProgress() {
        assertEquals(0, streak(100, listOf(98, 97)))
        assertEquals(2, streak(100, listOf(99, 98, 96)))
        assertEquals(3, streak(100, listOf(100, 99, 99, 98, 96)))
    }

    @Test fun starterDeckHasThirtyCoreWordsAndPreservesSix() {
        assertEquals(starterWords.size, starterWords.distinctBy { it.id }.size)
        for (level in Level.entries) {
            val words = starterWords.filter { it.level == level }
            assertEquals(if (level == Level.CET4) 30 else 20, words.distinctBy { it.english }.size)
            if (level == Level.CET4) assertTrue(words.all { it.source.isNotBlank() && it.tip.isNotBlank() && it.ukPhonetic.isNotBlank() && it.partOfSpeech.isNotBlank() })
            assertTrue(words.all { w -> listOf(w.phonetic, w.ukPhonetic).all { it.startsWith("/") && it.endsWith("/") && it.any(Char::isLetter) } })
            assertTrue(words.all { it.example.contains(it.english, ignoreCase = true) &&
                it.translation.isNotBlank() && it.phonetic.isNotBlank() && it.meaning.isNotBlank() })
        }
    }
}
