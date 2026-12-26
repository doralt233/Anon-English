package com.anonenglish.app

import com.anonenglish.app.data.ExamCatalog
import com.anonenglish.app.data.VocabCatalog
import com.anonenglish.app.data.confusables
import com.anonenglish.app.data.local.ExamAttemptEntity
import com.anonenglish.app.data.local.starterWords
import com.anonenglish.app.model.*
import com.anonenglish.app.viewmodel.DrillViewModel
import com.anonenglish.app.viewmodel.ExamViewModel
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import kotlin.random.Random

class CatalogAndExamTest {
    private fun assetFile(name: String): File {
        val candidates = listOf(
            File("src/main/assets/$name"),
            File("app/src/main/assets/$name")
        )
        return candidates.firstOrNull { it.isFile }
            ?: error("Asset $name not found from cwd=${File(".").absolutePath}")
    }

    @Test fun fullVocabularyAssetsAreCompleteAndValid() {
        val cet4Added = assetFile("vocab_cet4.tsv").inputStream().use { VocabCatalog.parseStream(Level.CET4, it) }
        val cet6Added = assetFile("vocab_cet6.tsv").inputStream().use { VocabCatalog.parseStream(Level.CET6, it) }

        assertTrue("Expected >4500 CET4 added words, got ${cet4Added.size}", cet4Added.size >= 4500)
        assertTrue("Expected >3900 CET6 added words, got ${cet6Added.size}", cet6Added.size >= 3900)

        val all = starterWords + cet4Added + cet6Added
        assertEquals("All word IDs must be unique", all.size, all.distinctBy { it.id }.size)

        for (level in Level.entries) {
            val words = all.filter { it.level == level }
            assertEquals(
                "Duplicate (level, english) found in $level",
                words.size,
                words.distinctBy { it.english.lowercase() }.size
            )
            for (w in words) {
                assertTrue("Invalid US IPA for ${w.english}: ${w.phonetic}",
                    w.phonetic.startsWith("/") && w.phonetic.endsWith("/") && w.phonetic.any(Char::isLetter))
                assertTrue("Invalid UK IPA for ${w.english}: ${w.ukPhonetic}",
                    w.ukPhonetic.startsWith("/") && w.ukPhonetic.endsWith("/") && w.ukPhonetic.any(Char::isLetter))
                assertTrue("Blank meaning for ${w.english}", w.meaning.isNotBlank())
                assertTrue("Blank example for ${w.english}", w.example.isNotBlank())
                assertTrue("Missing translation for ${w.english}", w.translation.isNotBlank() &&
                    !w.translation.startsWith("真题语境例句"))
                assertTrue("Blank POS for ${w.english}", w.partOfSpeech.isNotBlank())
            }
        }
    }

    @Test fun fullVocabularyDrillBuildsFourUniqueOptionsForNonConfusableWords() {
        val cet4Added = assetFile("vocab_cet4.tsv").inputStream().use { VocabCatalog.parseStream(Level.CET4, it) }
        val deck = starterWords.filter { it.level == Level.CET4 } + cet4Added
        val sampleNew = cet4Added.take(200)
        val qs = questions(sampleNew, confusables, Random(42), deck)
        assertEquals(200, qs.size)
        for (q in qs) {
            assertEquals(4, q.options.size)
            assertEquals(4, q.options.map { it.english.lowercase() }.distinct().size)
            assertEquals(4, q.options.map { it.chinese }.distinct().size)
            assertEquals(1, q.options.count { it == q.target })
        }

        val vm = DrillViewModel(deck, Random(7))
        assertTrue(vm.groupCount > 450)
        vm.jumpToGroup(10)
        assertEquals(10, vm.state.value.group)
        assertEquals(10, vm.state.value.questions.size)
        vm.startRandomBatch()
        assertEquals(10, vm.state.value.questions.size)
    }

    @Test fun visualAndMeaningChoicesAreDistinctAndFreeOfObviousClues() {
        val deck = starterWords.filter { it.level == Level.CET4 } +
            assetFile("vocab_cet4.tsv").inputStream().use { VocabCatalog.parseStream(Level.CET4, it) }
        val sample = deck.take(30) + deck.shuffled(Random(8)).take(240)
        val bank = DrillOptionBank(deck, confusables)
        val visual = bank.make(sample, DrillMode.ZH_EN, Random(7))
        val meaning = bank.make(sample, DrillMode.EN_ZH, Random(7))
        assertTrue(visual.first().options.contains(WordPair("approve", "赞成，批准")))
        assertTrue(visual.zip(meaning).count { (a, b) -> a.options.toSet() != b.options.toSet() } > 250)
        for (q in visual + meaning) {
            assertEquals(4, q.options.map { it.chinese }.distinct().size)
            assertEquals(4, q.options.map { it.english.lowercase() }.distinct().size)
            assertEquals(1, q.options.count { it == q.target })
        }
        val near = visual.count { q ->
            q.options.any { opt -> opt != q.target && q.target.english.windowed(2).any { it in opt.english } }
        }
        assertTrue("Only $near had a similar spelling", near > 225)
        val balanced = meaning.count { q ->
            q.options.all { kotlin.math.abs(it.chinese.length - q.target.chinese.length) <= 2 }
        }
        assertTrue("Only $balanced had matching gloss lengths", balanced > 210)
        assertTrue(bank.make(sample, DrillMode.SPELL, Random(1)).all { it.options.isEmpty() })
    }

    @Test fun partialReadingHistoryPreservesPassageForOldAndNewRecords() {
        val p = assetFile("exams_cet4.json").inputStream().use { ExamCatalog(null).parseStream(it) }.first()
        for ((i, passage) in p.careful.withIndex()) {
            val answers = passage.questions.associate { it.no to it.answer }
            val row = com.anonenglish.app.ui.buildSkillReadingAttempt(p, passage, answers)!!
            val old = row.copy(answersJson = kotlinx.serialization.json.Json.encodeToString(
                ExamAnswersSnapshot.serializer(), ExamAnswersSnapshot(answers)))
            for (record in listOf(row, old)) {
                val vm = ExamViewModel(p, ExamMode.CAREFUL, record)
                val s = vm.state.value
                assertEquals(5, s.result!!.totalCount)
                assertEquals(71, s.result!!.maxScore)
                assertEquals(5, s.result!!.correctCount)
                assertEquals(listOf(passage), s.paper.careful)
                assertEquals(listOf(p.readingKey(i)), p.completedSections(record, record.snapshotOrNull()!!, listOf(p)).passages)
                vm.restart()
                assertNull(vm.checkpoint())
            }
            val full = ExamViewModel(p, ExamMode.CAREFUL, old.copy(totalCount = 10, maxScore = 142))
            assertEquals(10, full.state.value.result!!.totalCount)
            val one = com.anonenglish.app.ui.buildSkillReadingAttempt(p, passage, answers.entries.take(1).associate { it.toPair() })!!
            assertEquals(5, ExamViewModel(p, ExamMode.CAREFUL, one).state.value.result!!.totalCount)
        }
    }

    @Test fun allTwentyRecentExamPapersValidateCompletely() {
        val catalog = ExamCatalog(null)
        val cet4 = assetFile("exams_cet4.json").inputStream().use { catalog.parseStream(it) }
        val cet6 = assetFile("exams_cet6.json").inputStream().use { catalog.parseStream(it) }

        assertEquals(10, cet4.size)
        assertEquals(10, cet6.size)
        val all = cet4 + cet6
        assertEquals(20, all.distinctBy { it.id }.size)

        for (p in all) {
            assertTrue(p.year in 2023..2026)
            assertTrue(p.listening.audioUrl.startsWith("https://"))
            val choices = p.listening.allQuestions + p.allCarefulQuestions
            assertEquals((1..25).toList() + (46..55).toList(), choices.map { it.no })
            choices.forEach { q ->
                assertEquals("${p.id} Q${q.no}", 4, q.options.map { it.text.trim() }.distinct().size)
                assertEquals(1, q.options.count { it.key == q.answer })
            }
            assertEquals(25, p.listening.allQuestions.size)
            assertTrue(p.listening.allQuestions.all {
                it.options.size == 4 && it.answer in listOf("A", "B", "C", "D") && it.explanation.isNotBlank()
            })

            assertEquals(15, p.banked.wordBank.size)
            assertEquals(10, p.banked.answers.size)
            assertTrue(p.banked.answers.all { it.explanation.isNotBlank() })
            for (n in 26..35) assertTrue("${p.id} missing [$n]", p.banked.passage.contains("[$n]"))

            assertTrue(p.matching.paragraphs.size >= 9)
            assertEquals(10, p.matching.statements.size)
            val validKeys = p.matching.paragraphs.map { it.key }.toSet()
            assertTrue(p.matching.statements.all { it.answer in validKeys && it.explanation.isNotBlank() })

            assertEquals(2, p.careful.size)
            assertEquals(10, p.allCarefulQuestions.size)
            assertTrue(p.allCarefulQuestions.all { it.stem.isNotBlank() && it.options.size == 4 && it.explanation.isNotBlank() })

            assertTrue(p.writing.directions.length > 40)
            assertTrue(p.writing.sample.length > 200)
            assertTrue(p.translation.chinese.length > 50)
            assertTrue(p.translation.reference.length > 150)
        }
    }

    @Test fun fullScoreRoundsOnceAndClockStopsAtZero() {
        val paper = assetFile("exams_cet4.json").inputStream().use { ExamCatalog(null).parseStream(it) }.first()
        assertEquals(213, scoreExam(paper, ExamMode.MOCK_FULL, emptyMap(), 15, 15).estimatedScore)
        val vm = ExamViewModel(paper, ExamMode.BANKED)
        vm.toggleTimerPause()
        vm.tickSecond()
        assertEquals(0, vm.state.value.elapsedSec)
        vm.toggleTimerPause()
        repeat(700) { vm.tickSecond() }
        assertEquals(600, vm.state.value.elapsedSec)
        assertEquals(0, vm.state.value.remainingSec)
    }

    @Test fun examScoringAndViewModelLifecycleWorkAccurately() {
        val paper = assetFile("exams_cet4.json").inputStream().use { ExamCatalog(null).parseStream(it) }.first()

        // Perfect objective answers
        val perfectMap = buildMap {
            paper.listening.allQuestions.forEach { put(it.no, it.answer) }
            paper.banked.answers.forEach { put(it.no, it.answer) }
            paper.matching.statements.forEach { put(it.no, it.answer) }
            paper.allCarefulQuestions.forEach { put(it.no, it.answer) }
        }
        val fullScore = scoreExam(paper, ExamMode.MOCK_FULL, perfectMap, writingScore15 = 15, translationScore15 = 15)
        assertEquals(55, fullScore.correctCount)
        assertEquals(55, fullScore.totalCount)
        assertEquals(710, fullScore.estimatedScore)

        val readingScore = scoreExam(paper, ExamMode.MOCK_READING, perfectMap)
        assertEquals(30, readingScore.correctCount)
        assertEquals(249, readingScore.estimatedScore)

        val zeroScore = scoreExam(paper, ExamMode.CAREFUL, emptyMap())
        assertEquals(0, zeroScore.correctCount)
        assertEquals(0, zeroScore.estimatedScore)

        // ViewModel submit guard & history restore
        val vm = ExamViewModel(paper, ExamMode.BANKED)
        vm.choose(26, paper.banked.answers.first().answer)
        vm.choose(27, "Z")
        var persisted: ExamAttemptEntity? = null
        var saveCount = 0
        repeat(2) {
            vm.submit(onPersist = { attempt ->
                saveCount++
                persisted = attempt
            })
        }
        assertEquals(1, saveCount)
        assertNotNull(persisted)
        assertEquals(1, persisted!!.correctCount)
        assertEquals(10, persisted!!.totalCount)

        val reviewVm = ExamViewModel(paper, ExamMode.BANKED, persisted)
        assertTrue(reviewVm.state.value.submitted)
        assertTrue(reviewVm.state.value.fromHistory)
        assertEquals(1, reviewVm.state.value.result?.correctCount)
        reviewVm.toggleOnlyWrong()
        assertTrue(reviewVm.state.value.reviewOnlyWrong)
    }
}
