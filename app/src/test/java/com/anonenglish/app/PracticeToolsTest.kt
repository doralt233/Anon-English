package com.anonenglish.app

import com.anonenglish.app.ui.*
import com.anonenglish.app.data.local.starterWords
import com.anonenglish.app.data.ExamCatalog
import com.anonenglish.app.model.*
import java.time.ZonedDateTime
import java.io.File
import java.util.Locale
import org.junit.Assert.*
import org.junit.Test

class PracticeToolsTest {
    @Test fun helpersAreOptInAndLanguageFallbackStaysInLanguage() {
        assertTrue(AiConfig().coaches.isEmpty())
        assertEquals(Locale.UK,voiceChoices(Locale.UK).first())
        assertTrue(Locale.US in voiceChoices(Locale.UK))
        assertTrue(voiceChoices(Locale.CHINA).all { it.language=="zh" })
        assertTrue(CoachFeature.WORD.prompt("简单").endsWith("简单"))
        for(q in pairs+phrases) {
            assertNotEquals(q.answer,q.other)
            assertTrue(q.sentence.contains("___"))
        }
    }


    @Test fun reminderTargetsNextLocalTime() {
        val now=ZonedDateTime.parse("2026-01-01T20:00:00+08:00[Asia/Shanghai]")
        assertEquals(now.plusDays(1), nextStudy(now,1200))
        assertEquals(now, nextStudy(now.minusSeconds(1),1200))
        val before=ZonedDateTime.parse("2026-03-07T20:00:00-05:00[America/New_York]")
        assertEquals(before.plusDays(1), nextStudy(before,1200))
    }
    @Test fun practiceContent() {
        for(deck in listOf(senses,pictures)) {
            assertEquals(24,deck.map { it.word }.distinct().size)
            assertEquals(deck.size,deck.map { it.meaning }.distinct().size)
        }
        assertTrue(senses.all { it.sentence.contains(it.word,true) && it.clue!=it.meaning })
        assertTrue(pictures.all { it.sentence.contains("___") })
        assertEquals(8,adjust(8,true))
        assertEquals(0,adjust(0,false))
        assertEquals(3,adjust(4,false))
    }
    @Test fun duplicatePassagesAndWordBoundaries() {
        val p=File("src/main/assets/exams_cet6.json").inputStream().use { ExamCatalog(null).parseStream(it) }.first()
        val paper=p.copy(careful=emptyList(),matching=ExamMatching(emptyList(),emptyList()),
            banked=p.banked.copy(passage="Test test testing. A test?"))
        val hits=frequency(listOf(paper,paper.copy(id="another")),"TEST")
        assertEquals(3,hits.sumOf { it.count })
        assertEquals(2,hits.size)
        assertTrue(frequency(listOf(paper)," ").isEmpty())
    }
    @Test fun radioLanguages() {
        val q=Playlist(starterWords.take(1),Accent.UK,0,1,false,5)
        assertEquals(listOf(Locale.UK,Locale.CHINA,Locale.UK),q.lines(0).map { it.second })
        assertEquals(q.words.first().translation,q.copy(mode=1).lines(0).last().first)
        assertEquals(1,q.copy(mode=2).lines(0).size)
    }

    @Test fun voiceKeyNormalizationAndStableExtraExerciseIds() {
        assertEquals("don't give up", normalizeVoiceKey("  Don’t   give up  "))
        assertEquals("in \"real\" life", normalizeVoiceKey("In “real” life"))
        assertEquals(pairs.size, pairs.map { it.id }.distinct().size)
        assertEquals(phrases.size, phrases.map { it.id }.distinct().size)
        assertTrue(pairs.all { it.id.startsWith("pair_") })
        assertTrue(phrases.all { it.id.startsWith("phrase_") })
        // Legacy index-based preference migrates cleanly to stable IDs.
        assertEquals(listOf(pairs[0].id, pairs[2].id), parseExerciseIds("0,2,999,bad", pairs))
        // New stable IDs are preserved and deduplicated.
        assertEquals(listOf(phrases[1].id, phrases[0].id), parseExerciseIds("${phrases[1].id},${phrases[0].id},${phrases[1].id}", phrases))
    }

    @Test fun aiFormattedMarkdownParserRemovesRawSymbolsAndBuildsSections() {
        CoachFeature.entries.forEach { feature ->
            val p = feature.prompt("简洁一点")
            assertTrue("${feature.name} prompt should guide structured sections", p.contains("【"))
            assertTrue("${feature.name} prompt should end with note", p.endsWith("简洁一点"))
        }

        val noisyMarkdown = """
            <think>先分析句子主干</think>
            ### 1. **意群切分**
            > `Although the plan sounded risky` / **we agreed** to try it.

            【主干与修饰】
            - **主干**：we agreed to try it
            * 修饰：Although 引导让步状语从句
            ---
            **自然译文**：尽管计划听起来有风险，我们还是同意试一试。
        """.trimIndent()

        val blocks = com.anonenglish.app.ui.components.parseAiBlocks(noisyMarkdown)
        val sections = com.anonenglish.app.ui.components.groupAiSections(blocks)
        assertEquals(listOf("1. 意群切分", "主干与修饰", "自然译文"), sections.map { it.title })
        assertTrue(sections[0].blocks.single() is com.anonenglish.app.ui.components.AiBlock.Quote)
        val bullets = sections[1].blocks.filterIsInstance<com.anonenglish.app.ui.components.AiBlock.Bullet>()
        assertEquals(2, bullets.size)
        assertEquals("•", bullets[0].marker)
        assertEquals("•", bullets[1].marker)

        val rich = com.anonenglish.app.ui.components.parseInlineRichText(
            "**主干**：`we agreed` *quickly*",
            androidx.compose.ui.graphics.Color.Black,
            androidx.compose.ui.graphics.Color.LightGray
        )
        assertFalse(rich.text.contains("**"))
        assertFalse(rich.text.contains("`"))
        assertTrue(rich.text.contains("主干： we agreed  quickly"))
        assertTrue(rich.spanStyles.size >= 3)
    }

    @Test fun rootsCatalogPlacementAdaptivePlanAndBulkImportLogic() {
        // 1. 30 verifiable root families with distinct IDs, etymology source, derivatives, collocations, and mnemonic note.
        val roots = com.anonenglish.app.data.wordRootFamilies
        assertEquals(30, roots.size)
        assertEquals(30, roots.map { it.id }.distinct().size)
        assertTrue(roots.all { it.source.isNotBlank() && it.etymology.isNotBlank() && it.derivatives.size >= 3 && it.collocations.size >= 2 && it.mnemonicNote.contains("非词源") })

        // 2. Separate reading & listening placement with unsure option and silent skip.
        assertEquals(8, readingPlacementQuestions.size)
        assertEquals(8, listeningPlacementQuestions.size)
        assertTrue(readingPlacementQuestions.map { it.id }.intersect(listeningPlacementQuestions.map { it.id }.toSet()).isEmpty())
        val silentResult = evaluatePlacement(
            readingAnswers = readingPlacementQuestions.associate { it.id to if (it.id == "pr_8") PLACEMENT_UNSURE else it.answerIndex },
            listeningAnswers = emptyMap(),
            listeningSkipped = true
        )
        assertTrue(silentResult.listeningSkipped)
        assertNull(silentResult.listeningAccuracy)
        assertEquals(7, silentResult.readingCorrect)
        assertEquals(1, silentResult.readingUnsure)

        // 3. Adaptive plan handles normal, targetPassed, deckCompleted, and low mastery.
        val today = java.time.LocalDate.of(2026, 12, 21)
        val normal = computeAdaptivePlan(AdaptivePlanInput(today, today.plusDays(120), 30, 4000, 200, 0, 10, 10, 0.85f, 2))
        assertFalse(normal.targetPassed)
        assertFalse(normal.deckCompleted)
        assertTrue(normal.recommendedGoal in MIN_DAILY_GOAL..MAX_DAILY_GOAL)

        val passed = computeAdaptivePlan(AdaptivePlanInput(today, today.minusDays(5), 20, 4000, 200, 0, 5, 15, null, 0))
        assertTrue(passed.targetPassed)
        assertTrue(passed.recommendedGoal <= 20)

        val done = computeAdaptivePlan(AdaptivePlanInput(today, today.plusDays(60), 30, 100, 80, 20, 4, 20, 0.92f, 0))
        assertTrue(done.deckCompleted)
        assertTrue(done.recommendedGoal <= 20)

        // 4. Bulk import parser normalizes case, deduplicates, and classifies catalog/notebook/unlisted.
        val catalog = starterWords.take(5).mapIndexed { i, w ->
            com.anonenglish.app.data.local.WordStatus(w, null, if (i == 0) 1 else null, null)
        }
        val preview = parseVocabImport("IMPROVE\nimprove\nChoice\nSerendipity - 意外惊喜\nserendipity", catalog)
        assertEquals(2, preview.duplicateCount)
        assertEquals(3, preview.candidates.size)
        assertEquals(ImportMatchStatus.ALREADY_IN_NOTEBOOK, preview.candidates[0].status)
        assertEquals(ImportMatchStatus.IN_CATALOG, preview.candidates[1].status)
        assertEquals(ImportMatchStatus.UNLISTED, preview.candidates[2].status)
        assertEquals("意外惊喜", preview.candidates[2].meaning)
    }

    @Test fun dailyRandomPoolLocksWithinDayDoesNotRepeatAndResetsCleanly() {
        val pool = (1..6).map { "item_$it" }
        val rng = kotlin.random.Random(20261221)
        val day1 = drawDailyItems(pool, count = 2, today = 100L, state = DailyDrawState(), rng = rng)
        assertEquals(2, day1.lockedIds.size)
        assertEquals(1, day1.cycle)
        // Unstudied items must NOT be counted as completed merely by being drawn.
        assertTrue(day1.drawnIds.isEmpty())

        // Same day repeated draw stays locked in exact order.
        val day1Again = drawDailyItems(pool, count = 2, today = 100L, state = day1, rng = kotlin.random.Random(999))
        assertEquals(day1.lockedIds, day1Again.lockedIds)
        assertTrue(day1Again.drawnIds.isEmpty())

        // Raising daily count on same day keeps existing prefix and appends non-repeating extras.
        val day1Expanded = drawDailyItems(pool, count = 3, today = 100L, state = day1Again, rng = rng)
        assertEquals(day1.lockedIds, day1Expanded.lockedIds.take(2))
        assertEquals(3, day1Expanded.lockedIds.distinct().size)
        assertTrue(day1Expanded.drawnIds.isEmpty())

        // Only after marking day1's 3 items actually completed do they enter drawnIds and stay excluded on day 2.
        val day1Completed = markCompletedItems(day1Expanded, day1Expanded.lockedIds, pool)
        assertEquals(3, day1Completed.drawnIds.size)

        // Day 2 draws remaining unseen 3 items with zero overlap.
        val day2 = drawDailyItems(pool, count = 3, today = 101L, state = day1Completed, rng = rng)
        assertEquals(3, day2.lockedIds.size)
        assertTrue(day2.lockedIds.intersect(day1Expanded.lockedIds.toSet()).isEmpty())
        assertEquals(3, day2.drawnIds.size) // Day 2 not completed yet
        assertEquals(1, day2.cycle)

        // Complete Day 2 as well -> Day 3 pool exhausted -> automatically starts cycle 2.
        val day2Completed = markCompletedItems(day2, day2.lockedIds, pool)
        assertEquals(6, day2Completed.drawnIds.size)
        val day3 = drawDailyItems(pool, count = 2, today = 102L, state = day2Completed, rng = rng)
        assertEquals(2, day3.cycle)
        assertEquals(2, day3.lockedIds.size)
        assertTrue(day3.drawnIds.isEmpty())

        // Pruning removes any item without real completion backing.
        val withFake = markCompletedItems(day3, listOf("item_1", "item_2"), pool)
        val pruned = pruneUncompletedItems(withFake, setOf("item_1"))
        assertEquals(listOf("item_1"), pruned.drawnIds)

        // Manual reset immediately clears drawn history and increments cycle.
        val cleared = resetDailyDraw(day3)
        assertEquals(3, cleared.cycle)
        assertTrue(cleared.drawnIds.isEmpty())
        assertTrue(cleared.lockedIds.isEmpty())

        // Expanded daily sentences pool has 30 distinct IDs.
        assertEquals(30, dailySentences.size)
        assertEquals(30, dailySentences.map { it.first }.distinct().size)
    }

    @Test fun onlinePronunciationCandidateUrlCacheAndPayloadValidation() {
        assertTrue(isOnlinePronunciationCandidate("improve", Locale.US))
        assertTrue(isOnlinePronunciationCandidate("pay attention to", Locale.UK))
        assertTrue(isOnlinePronunciationCandidate("Brains can refresh and improve with learning.", Locale.US))
        assertTrue(isOnlinePronunciationCandidate("This is a longer English sentence. ".repeat(8), Locale.US))
        assertFalse(isOnlinePronunciationCandidate("a".repeat(1250), Locale.US))
        assertFalse(isOnlinePronunciationCandidate("中文测试", Locale.CHINA))
        assertFalse(isOnlinePronunciationCandidate("english 与中文混合", Locale.US))

        assertTrue(onlinePronunciationUrl("improve", Accent.UK).endsWith("audio=improve&type=1"))
        assertTrue(onlinePronunciationUrl("improve", Accent.US).endsWith("audio=improve&type=2"))

        // Voice source URL templating, custom source validation, and long-sentence splitting.
        assertTrue(validateVoiceUrlTemplate("https://tts.example.com/speak?accent={accent}&q={text}"))
        assertFalse(validateVoiceUrlTemplate("ftp://tts.example.com/speak?q={text}"))
        assertFalse(validateVoiceUrlTemplate("not a url"))
        assertEquals(
            "https://tts.example.com/speak?accent=uk&lang=en-GB&t=1&q=hello+world",
            renderVoiceUrl("https://tts.example.com/speak?accent={accent}&lang={locale}&t={youdao_type}&q={text}", "hello world", Accent.UK)
        )
        val longSentence = "First clause introduces the main argument clearly, while the second clause adds supporting evidence; finally, the third sentence wraps up the entire paragraph with a memorable conclusion."
        val segments = splitLongSpeechSegments(longSentence, maxChars = 75)
        assertTrue(segments.size >= 3)
        assertTrue(segments.all { it.length <= 75 })

        // Dark mode ink preview resolves to high-contrast light colors instead of light-mode dark RGB.
        val lightInk = com.anonenglish.app.ui.theme.resolveInkColor(2, dark = false, defaultOnSurface = androidx.compose.ui.graphics.Color.Black)
        val darkInk = com.anonenglish.app.ui.theme.resolveInkColor(2, dark = true, defaultOnSurface = androidx.compose.ui.graphics.Color.White)
        assertNotEquals(lightInk, darkInk)
        assertEquals(androidx.compose.ui.graphics.Color(com.anonenglish.app.ui.theme.darkInkOptions[2]), darkInk)

        // System voice takes priority for whichever accent the system actually supports;
        // missing accents fall back to online cache.
        assertEquals(
            SpeechRoute.SYSTEM_EXACT,
            decideSpeechRoute(Locale.US, "improve", ttsFailed = false, usAvailable = true, ukAvailable = false, genericEnAvailable = true, zhAvailable = true, tryWordCache = true)
        )
        assertEquals(
            SpeechRoute.ONLINE_CACHE,
            decideSpeechRoute(Locale.UK, "improve", ttsFailed = false, usAvailable = true, ukAvailable = false, genericEnAvailable = true, zhAvailable = true, tryWordCache = true)
        )
        assertEquals(
            SpeechRoute.SYSTEM_EXACT,
            decideSpeechRoute(Locale.UK, "improve", ttsFailed = false, usAvailable = false, ukAvailable = true, genericEnAvailable = true, zhAvailable = true, tryWordCache = true)
        )
        assertEquals(
            SpeechRoute.ONLINE_CACHE,
            decideSpeechRoute(Locale.US, "improve", ttsFailed = false, usAvailable = false, ukAvailable = true, genericEnAvailable = true, zhAvailable = true, tryWordCache = true)
        )
        assertEquals(
            SpeechRoute.ONLINE_CACHE,
            decideSpeechRoute(Locale.US, "improve", ttsFailed = true, usAvailable = false, ukAvailable = false, genericEnAvailable = false, zhAvailable = false, tryWordCache = true)
        )
        assertEquals(
            SpeechRoute.SYSTEM_FALLBACK,
            decideSpeechRoute(Locale.UK, "improve", ttsFailed = false, usAvailable = true, ukAvailable = false, genericEnAvailable = true, zhAvailable = true, tryWordCache = false)
        )
        assertEquals(
            SpeechRoute.SYSTEM_EXACT,
            decideSpeechRoute(Locale.CHINA, "改善", ttsFailed = false, usAvailable = true, ukAvailable = false, genericEnAvailable = true, zhAvailable = true, tryWordCache = true)
        )

        val fakeMp3 = ByteArray(512).apply {
            this[0] = 'I'.code.toByte()
            this[1] = 'D'.code.toByte()
            this[2] = '3'.code.toByte()
        }
        val fakeHtml = "<html><body>404 Not Found</body></html>".repeat(20).toByteArray()
        assertTrue(isLikelyAudioPayload(fakeMp3))
        assertFalse(isLikelyAudioPayload(fakeHtml))
        assertFalse(isLikelyAudioPayload(ByteArray(32)))

        val tmpDir = java.nio.file.Files.createTempDirectory("pron-cache-test").toFile()
        try {
            var fetchCount = 0
            val cache = OnlinePronunciationCache(tmpDir) { url ->
                fetchCount++
                if ("type=1" in url) fakeMp3 else fakeMp3.copyOf().apply { this[4] = 9 }
            }
            val ukFirst = cache.getOrFetch("Improve", Accent.UK)
            assertNotNull(ukFirst)
            assertFalse(ukFirst!!.fromCache)
            assertEquals(1, fetchCount)

            val ukSecond = cache.getOrFetch("improve", Accent.UK)
            assertNotNull(ukSecond)
            assertTrue(ukSecond!!.fromCache)
            assertEquals(1, fetchCount)

            // US accent is cached separately from UK accent.
            val usFirst = cache.getOrFetch("improve", Accent.US)
            assertNotNull(usFirst)
            assertFalse(usFirst!!.fromCache)
            assertEquals(2, fetchCount)
            assertEquals(2, cache.cachedCount())
            assertTrue(ukFirst.file.absolutePath != usFirst.file.absolutePath)

            assertEquals(2, cache.clear())
            assertEquals(0, cache.cachedCount())

            // Fallback chain skips a failing primary source and caches under the working backup source.
            val customBad = VoiceSourceOption("custom_bad", "Bad", "", "https://bad.example.com/{text}", "https://bad.example.com/{text}", builtIn = false)
            val customOk = VoiceSourceOption("custom_ok", "Good", "", "https://good.example.com/{accent}/{text}", "https://good.example.com/{accent}/{text}", builtIn = false)
            val fallbackCache = OnlinePronunciationCache(tmpDir) { url ->
                if ("good.example.com" in url) fakeMp3 else null
            }
            val hit = fallbackCache.getOrFetchWithFallback("improve", Accent.UK, listOf(customBad, customOk), allowNetwork = true)
            assertNotNull(hit)
            assertEquals("custom_ok", hit!!.sourceId)
            assertFalse(hit.fromCache)
            val secondHit = fallbackCache.getOrFetchWithFallback("improve", Accent.UK, listOf(customBad, customOk), allowNetwork = false)
            assertNotNull(secondHit)
            assertTrue(secondHit!!.fromCache)
            assertEquals("custom_ok", secondHit.sourceId)
        } finally {
            tmpDir.deleteRecursively()
        }
    }

    @Test fun wordAudioUsesChosenSourceAndSkipsCachedWordsOnResume() = kotlinx.coroutines.runBlocking {
        val dir = java.nio.file.Files.createTempDirectory("word-audio").toFile()
        try {
            val words = wordAudioList(sequenceOf("Improve", " improve ", "中文", "user@example.com", "apple", "can't", "turn off"))
            assertEquals(listOf("improve", "apple", "can't", "turn off"), words)
            val source = VoiceSourceOption("test", "local", "", "https://local.invalid/{text}", "https://local.invalid/{text}", builtIn = false)
            val downloads = mutableListOf<String>()
            var wifi = true
            val cache = OnlinePronunciationCache(dir) { url ->
                downloads += url
                if (downloads.size == 2) wifi = false
                ByteArray(270).apply { this[0] = 73; this[1] = 68; this[2] = 51 }
            }
            val first = cache.prepareWords(words, Accent.US, source, { wifi }) {}
            assertTrue(first.interrupted)
            assertEquals(1, first.ready)
            assertEquals(1, cache.cachedCount())
            wifi = true
            val completed = cache.prepareWords(words, Accent.US, source, { wifi }) {}
            assertEquals(WordAudioResult(4, false), completed)
            assertEquals(5, downloads.size)
            assertTrue(downloads.all { it.startsWith("https://local.invalid/") })
            assertEquals(1, downloads.count { it.contains("improve") })
            val offline = cache.prepareWords(words, Accent.US, source, { false }) {}
            assertEquals(completed, offline)
            assertEquals(5, downloads.size)
            assertNull(cache.getOrFetchWithFallback("apple", Accent.UK, listOf(source), allowNetwork = false))
            assertNotNull(cache.getOrFetchWithFallback("apple", Accent.US, listOf(source), allowNetwork = false))
            assertTrue(dir.walkTopDown().none { it.extension == "part" })
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test fun listeningMp3HeaderCheckAndSkillAttemptReviewSync() {
        val validId3 = byteArrayOf('I'.code.toByte(), 'D'.code.toByte(), '3'.code.toByte(), 3, 0, 0)
        val validSync = byteArrayOf(0xFF.toByte(), 0xFB.toByte(), 0x90.toByte(), 0x00)
        val htmlPage = "<html>404</html>".toByteArray()
        assertTrue(com.anonenglish.app.data.isLikelyListeningMp3Header(validId3, validId3.size))
        assertTrue(com.anonenglish.app.data.isLikelyListeningMp3Header(validSync, validSync.size))
        assertFalse(com.anonenglish.app.data.isLikelyListeningMp3Header(htmlPage, htmlPage.size))

        val cet4 = File("src/main/assets/exams_cet4.json").inputStream().use { ExamCatalog(null).parseStream(it) }
        val paper = cet4.first()
        val passage = paper.careful.first()
        val firstQ = passage.questions.first()
        val wrong = listOf("A", "B", "C", "D").first { it != firstQ.answer }
        val attempt = buildSkillReadingAttempt(paper, passage, mapOf(firstQ.no to wrong), now = 1000L)
        assertNotNull(attempt)
        assertEquals(0, attempt!!.correctCount)
        assertEquals(passage.questions.size, attempt.totalCount)
        val review = reviewItems(listOf(attempt), cet4, emptyList())
        assertEquals(1, review.size)
        assertEquals(firstQ.no, review.single().no)
        // Re-submitting the same question with the right answer clears it from the mistake notebook.
        val fixed = buildSkillReadingAttempt(paper, passage, mapOf(firstQ.no to firstQ.answer), now = 2000L)!!
        assertTrue(reviewItems(listOf(attempt, fixed), cet4, emptyList()).isEmpty())
    }
}
