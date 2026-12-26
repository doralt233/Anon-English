package com.anonenglish.app

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.anonenglish.app.data.RoomStudyRepository
import com.anonenglish.app.data.local.*
import com.anonenglish.app.model.*
import com.anonenglish.app.model.Level.*
import com.anonenglish.app.model.Rating.*
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class StudyDatabaseTest {
    @Test fun sparseUpdateMatchesFullSnapshot() = runBlocking {
        withDb {
            val repo = RoomStudyRepository(this,context.getSharedPreferences("delta",0))
            recordDrillMiss(412L)
            answer(round(CET4, day).token, UNKNOWN)
            assertEquals(snapshot(CET4,day),repo.words(CET4,day).first())
            advance(round(CET4,day).token)
            answer(round(CET4,day).token, KNOWN)
            assertEquals(snapshot(CET4,day),repo.words(CET4,day).first())
            assertEquals(snapshot(CET6,day),repo.words(CET6,day).first())
        }
    }

    @Test fun themeModePersistsAndDefaultsToSystem() = runBlocking {
        withDb {
            val prefs = context.getSharedPreferences("theme_mode_test", 0)
            prefs.edit().clear().commit()
            val repo = RoomStudyRepository(this, prefs)
            assertEquals(ThemeMode.SYSTEM, repo.themeMode())
            repo.themeMode(ThemeMode.DARK)
            assertEquals(ThemeMode.DARK, repo.themeMode())
            repo.themeMode(ThemeMode.LIGHT)
            assertEquals(ThemeMode.LIGHT, repo.themeMode())
        }
    }

    @Test fun unfinishedOnlineGradingCanBeSavedLocallyExactlyOnce() {
        val paper = com.anonenglish.app.data.ExamCatalog(context.assets).papers(CET4).first()
        val vm = com.anonenglish.app.viewmodel.ExamViewModel(paper, ExamMode.WRITING)
        val records = mutableListOf<ExamAttemptEntity>()
        val draft = "The local library can help students."
        vm.editWriting(draft)
        vm.customizeGrade(Exercise.ESSAY, GradePayloadOverride(false, false))
        // Explicitly invalid URL. Even if the worker runs before cancellation it cannot send a request.
        vm.submit(AiConfig(true, "invalid", "dummy", "test"), onPersist = { records.add(it) })
        vm.fallbackToOfflineGrading { records.add(it) }
        vm.fallbackToOfflineGrading { records.add(it) }
        val record = records.single()
        assertTrue(record.answersJson.contains(draft))
        assertFalse(vm.state.value.usedOnlineAi)
        assertNotNull(vm.state.value.writingReport)
        vm.restart()
        assertNull(vm.state.value.writingOverride)
        assertFalse(vm.state.value.submitted)
        assertEquals("", vm.state.value.writingDraft)
    }

    @Test fun drillMissOnlyChangesNotebook() = runBlocking {
        withDb {
            val initial = round(CET4, day)
            recordDrillMiss(401)
            recordDrillMiss(401)
            assertEquals(2, mistake(401)?.times)
            assertEquals(initial.token, round(CET4, day).token)
            assertTrue(observeCheckIns().first().isEmpty())
        }
        withDb {
            val card = snapshot(CET4, day).single { it.word.id == 401L }
            assertNull(card.last)
            assertEquals(2, card.missed)
            answer(round(CET4, day).token, UNKNOWN)
            assertEquals(3, mistake(401)?.times)
        }
    }

    private val context get() = ApplicationProvider.getApplicationContext<Context>()
    private val date = LocalDate.of(2027, 5, 1)
    private val day = date.toEpochDay()

    private suspend fun withDb(block: suspend StudyDao.() -> Unit) {
        val db = Room.databaseBuilder(context, StudyDatabase::class.java, "verify.db")
            .addMigrations(StudyDatabase.FROM_1, StudyDatabase.FROM_2, StudyDatabase.FROM_3, StudyDatabase.FROM_4, StudyDatabase.FROM_5).build()
        try {
            val dao = db.studyDao()
            dao.seed(starterWords)
            dao.block()
        } finally { db.close() }
    }

    private suspend fun StudyDao.grade(level: Level, at: Long, rating: Rating): Round {
        answer(round(level, at).token, rating)
        val after = round(level, at)
        assertTrue(after.explanation)
        advance(after.token)
        return round(level, at)
    }

    @Test fun writingPhrasesPersistWithoutChangingMistakesOrTheQueue() = runBlocking {
        val phrase = Phrase("in my view", "在我看来")
        withDb {
            val first = round(CET4, day).token
            val repo = RoomStudyRepository(this, context.getSharedPreferences("writing", Context.MODE_PRIVATE))
            repeat(2) { repo.savePhrase(CET4, phrase) }
            assertEquals(first, round(CET4, day).token)
        }
        withDb {
            val item = snapshot(CET4, day).single { it.word.english == phrase.english }
            assertEquals(0, item.missed)
            assertEquals("写作练手", item.word.source)
            assertFalse(item.word.active)
            assertEquals(phrase.meaning, item.word.meaning)
            assertFalse(snapshot(CET6, day).any { it.word.english == phrase.english })
            removeMistake(item.word.id)
            assertNull(mistake(item.word.id))
        }
    }

    @Test fun bookmarksSurviveRestartAndStayOutOfQueue() = runBlocking {
        val line = com.anonenglish.app.data.lessons.first().sentences.first()
        withDb {
            val first = round(CET4, day).token
            bookmark(CET4, "Lamp", "台灯", line)
            bookmark(CET4, "lamp", "灯", line)
            assertEquals(first, round(CET4, day).token)
            answer(first, UNKNOWN)
            bookmark(CET4, "improve", "改善", line)
            bookmark(CET6, "lamp", "台灯", line)
        }
        withDb {
            val rows = snapshot(CET4, day)
            val lamp = rows.single { it.word.english == "lamp" }
            assertFalse(lamp.word.active)
            assertEquals(0, lamp.missed)
            assertEquals(30, rows.count { it.word.active })
            assertEquals(1, mistake(401)?.times)
            assertEquals("改善，提高", rows.single { it.word.id == 401L }.word.meaning)
            removeMistake(lamp.word.id)
            assertNull(mistake(lamp.word.id))
            assertEquals(0, snapshot(CET6, day).single { it.word.english == "lamp" }.missed)
        }
    }

    @Test fun missesGoToTailAndSurviveReopen() = runBlocking {
        withDb {
            val token = round(CET4, day).token
            assertEquals(401L, token.wordId)
            answer(token, UNKNOWN)
            answer(token, UNKNOWN)
            assertEquals(1, mistake(401)?.times)
        }
        withDb {
            val reopened = round(CET4, day)
            assertTrue(reopened.explanation)
            assertEquals(0, reopened.count)
            advance(reopened.token)
            assertEquals(405L, round(CET4, day).token.wordId)
            repeat(9) { grade(CET4, day, KNOWN) }
            assertEquals(401L, round(CET4, day).token.wordId)
            assertTrue(observeCheckIns().first().isEmpty())
            val again = grade(CET4, day, UNKNOWN)
            assertEquals(1, again.retries)
            assertEquals(2, mistake(401)?.times)
            assertEquals(9, again.count)
            val finished = grade(CET4, day, FUZZY)
            assertEquals(Phase.SUMMARY, finished.phase)
            assertEquals(9, finished.mastered)
            assertEquals(1, finished.fuzzy)
            dismissSummary(day, CET4)
            assertEquals(Phase.CLOSED, round(CET4, day).phase)
            assertEquals(401L, round(CET4, day + 1).token.wordId)
            repeat(10) { grade(CET6, day, KNOWN) }
            assertEquals(listOf(day), observeCheckIns().first())
            removeMistake(401)
            assertNull(mistake(401))
            assertEquals(10, round(CET4, day).count)
        }
    }

    @Test fun reviewIntervalsAreAppliedToTheQueue() = runBlocking {
        withDb {
            var currentDay = day
            for ((index, gap) in listOf(1, 3, 7, 15, 15).withIndex()) {
                val before = round(CET4, currentDay)
                assertEquals(401L, before.token.wordId)
                val after = grade(CET4, currentDay, KNOWN)
                val entry = after.seen.first().last!!
                assertEquals(minOf(index + 1, 4), entry.proficiency)
                currentDay += gap
                assertEquals(LocalDate.ofEpochDay(currentDay).startMillis(), entry.nextReviewTime)
                if (gap > 1) assertNotEquals(401L, round(CET4, currentDay - 1).token.wordId)
            }
            val next = grade(CET4, currentDay, FUZZY).seen.first().last!!
            assertEquals(0, next.proficiency)
            assertEquals(LocalDate.ofEpochDay(currentDay + 1).startMillis(), next.nextReviewTime)
        }
    }

    @Test fun onlyUsedRouterModelsPersistLocallyAndTheirLimitsDoNotChangePreferences() = runBlocking {
        withDb {
            val repo = RoomStudyRepository(this, context.getSharedPreferences("router_limits", 0))
            val info = RouterModelInfo(2048, temperature = false, imageInput = false)
            val cfg = AiConfig(baseUrl = "https://openrouter.ai/api/v1/", model = "Vendor/Demo",
                defaultTemperature = 0.7, openRouterModels = mapOf("vendor/demo" to info, "unused" to info))
            repo.aiConfig(cfg)
            val read = repo.aiConfig()
            assertEquals(setOf("vendor/demo"), read.openRouterModels.keys)
            assertEquals(info, read.currentRouterInfo())
            assertEquals(0.7, read.defaultTemperature!!, 0.0)
            assertNull(read.requestPlan().policy.temperature)
            assertEquals(8192, read.gradeMaxTokens)
            assertEquals(2048, read.requestPlan().policy.limitTokens(8192))
            assertNull(read.switchToProvider(aiProviderPresets.first { it.id == "qwen" }).currentRouterInfo())
        }
    }

    @Test fun legacySiliconFlowPreferencesSurviveUpgradeAndCanThenBeEditedSeparately() = runBlocking {
        withDb {
            val prefs = context.getSharedPreferences("legacy_pro", 0)
            val normal = "moonshotai/Kimi-K2.6"
            val pro = "Pro/$normal"
            val key = modelOverrideKey("siliconflow", normal)
            val proKey = modelOverrideKey("siliconflow", pro)
            prefs.edit().clear()
                .putString("ai_base_url", "https://api.siliconflow.cn/v1/")
                .putString("ai_model", pro)
                .putString("ai_model_overrides_json", """{"$key":{"temperature":0.2,"gradeMaxTokens":9000}}""")
                .putStringSet("ai_hidden_models", setOf("siliconflow::x"))
                .commit()
            val repo = RoomStudyRepository(this, prefs)
            val old = repo.aiConfig()
            assertEquals(9000, old.effectiveParamsFor().gradeMaxTokens)
            assertEquals(0.2, old.effectiveParamsFor().temperature!!, 0.0)
            assertEquals(old.modelOverrides[key], old.modelOverrides[proKey])
            assertTrue("siliconflow::pro/x" in old.hiddenModels)
            repo.aiConfig(old.withModelOverride("siliconflow", pro, ModelParamOverride(temperature = 0.5)))
            assertEquals(0.5, repo.aiConfig().effectiveParamsFor().temperature!!, 0.0)
            assertEquals(0.2, repo.aiConfig().modelOverrides[key]!!.temperature!!, 0.0)
            repo.aiConfig(repo.aiConfig().resetModelOverride("siliconflow", pro))
            assertFalse(repo.aiConfig().hasModelOverride("siliconflow", pro))
            assertTrue(repo.aiConfig().hasModelOverride("siliconflow", normal))
        }
    }

    @Test fun settingsAndTargetsPersistSeparately() = runBlocking {
        withDb {
            val prefs = context.getSharedPreferences("prefs", Context.MODE_PRIVATE)
            val customAi = AiConfig(
                enabled = true,
                baseUrl = "https://generativelanguage.googleapis.com/v1beta/openai/",
                apiKey = "AIza-local-test-key",
                model = "gemini-4-carbon",
                includeRubric = false,
                includeReference = false,
                includeExplainPassage = false,
                includeExplainWrongParagraph = false,
                includeExplainHint = false,
                includeExplainUserAnswer = false,
                customGradeInstruction = "重点指出时态错误",
                coaches = setOf(CoachFeature.WORD,CoachFeature.REVIEW),coachNote = "短句",
                customExplainInstruction = "用150字讲清考点",
                reasoningMode = AiReasoningMode.HIGH,
                explainMaxTokens = 2048,
                gradeMaxTokens = 16384,
                autoContinueOnTruncate = false,
                customProviders = listOf(CustomAiProvider("custom_relay", "我的中转站", "https://relay.example.invalid/v1/", "glm-5.4")),
                customModels = mapOf("qwen" to listOf(CustomAiModel("glm-5.4", "百炼 GLM-5.4", "百炼托管")))
            )
            RoomStudyRepository(this, prefs).apply {
                assertFalse(tutorialSeen())
                setTutorialSeen(true)
                select(CET6)
                setTarget(CET6, date)
                style(Style.MINT)
                accent(Accent.UK)
                dailyGoal(25)
                aiConfig(customAi)
            }
            val repo = RoomStudyRepository(this, prefs)
            assertTrue(repo.tutorialSeen())
            assertEquals(Style.MINT, repo.style())
            assertEquals(Accent.UK, repo.accent())
            assertEquals(CET6, repo.activeLevel())
            assertEquals(25, repo.dailyGoal())
            assertEquals(date, repo.target(CET6, date.minusDays(2)))
            assertNotEquals(date, repo.target(CET4, date.minusDays(2)))
            assertEquals(customAi.sanitized(), repo.aiConfig())
            assertEquals("AIza-local-test-key", repo.aiConfig().savedProviders["gemini"]?.apiKey)

            // Per-provider local saving persists across reloads and clears disk storage when disabled.
            val switchedOpenAi = repo.aiConfig()
                .switchToProvider(aiProviderPresets.first { it.id == "openai" })
                .copy(apiKey = "sk-openai-persisted")
            repo.aiConfig(switchedOpenAi)
            val reloaded = RoomStudyRepository(this, prefs)
            val backToGemini = reloaded.aiConfig().switchToProvider(aiProviderPresets.first { it.id == "gemini" })
            assertEquals("AIza-local-test-key", backToGemini.apiKey)
            val backToOpenAi = backToGemini.switchToProvider(aiProviderPresets.first { it.id == "openai" })
            assertEquals("sk-openai-persisted", backToOpenAi.apiKey)

            reloaded.aiConfig(backToOpenAi.withLocalSaveEnabled(false))
            val disabledReload = RoomStudyRepository(this, prefs)
            assertFalse(disabledReload.aiConfig().saveProviderKeysLocally)
            assertTrue(disabledReload.aiConfig().savedProviders.isEmpty())
            assertFalse(prefs.contains("ai_saved_providers_json"))

            // Verify custom smaller daily goal triggers check-in at custom target (5 words)
            repo.dailyGoal(5)
            repeat(5) {
                val cur = round(CET4, day, 5)
                repo.answer(cur.token, KNOWN)
                repo.advance(round(CET4, day, 5).token)
            }
            assertEquals(5, round(CET4, day, 5).count)
            assertTrue(round(CET4, day, 5).completed)
            assertEquals(listOf(day), observeCheckIns().first())
        }
    }

    @Test fun upgradeV2WithFullAssetsKeepsBookmarksProgressAndStreak() = runBlocking {
        context.openOrCreateDatabase("verify.db", Context.MODE_PRIVATE, null).use { db ->
            javaClass.getResourceAsStream("/version2.sql")!!.bufferedReader().useLines { lines ->
                lines.forEach { db.execSQL(it) }
            }
            db.execSQL("INSERT INTO words(id,level,english,phonetic,meaning,example,translation,active) VALUES" +
                "(401,'CET4','improve','ipa','改善','old','old',1),(-1,'CET4','lamp','','灯','old','old',0)," +
                "(-2,'CET4','learn by doing','','做中学','','',0)")
            db.execSQL("INSERT INTO mistakes VALUES(-1,2,888),(-2,0,111),(401,3,222)")
            db.execSQL("INSERT INTO study_progress VALUES($day,401,1,555,'KNOWN',2,999,1,'EXPLANATION')")
            db.execSQL("INSERT INTO study_progress VALUES(${day-1},-1,0,333,'FUZZY',0,222,1,'CLOSED')")
            db.execSQL("INSERT INTO check_ins VALUES(${day-1},'CET4')")
            db.version = 2
        }
        repeat(2) {
            withDb {
                RoomStudyRepository(this, context.getSharedPreferences("verify", 0), assets = context.assets).initialize()
                val rows = snapshot(CET4, day)
                assertEquals(4547, rows.count { it.word.active })
                assertEquals(3992, snapshot(CET6, day).count { it.word.active })
                val lamp = rows.single { it.word.english == "lamp" }
                assertTrue(lamp.word.id > 0 && lamp.word.active)
                assertEquals(2, lamp.missed)
                assertEquals(888L, mistake(lamp.word.id)?.lastMissedAt)
                assertEquals(FUZZY, lamp.last?.rating)
                assertEquals(0, mistake(-2)?.times)
                assertEquals(3, mistake(401)?.times)
                val last = rows.single { it.word.id == 401L }.last!!
                assertEquals(2, last.proficiency)
                assertEquals(Phase.EXPLANATION, last.phase)
                assertEquals(999L, last.nextReviewTime)
                assertEquals(listOf(day - 1), observeCheckIns().first())
            }
        }
    }

    @Test fun refreshingGeminiCatalogKeepsStableIdsAndLearningData() = runBlocking {
        withDb {
            val lamp = WordEntity(13340, CET4, "lamp", "/læmp/", "灯", "old", "old")
            seedCatalog(listOf(lamp))
            recordDrillMiss(lamp.id)
            val update = lamp.copy(example = "Turn on the lamp.", translation = "把灯打开。")
            seedCatalog(listOf(update))
            val current = snapshot(CET4, day).single { it.word.english == "lamp" }
            assertEquals(update, current.word)
            assertEquals(1, current.missed)
        }
    }

    @Test fun loweringGoalPreservesOutstandingRetriesAndCountsCheckInOnce() = runBlocking {
        withDb {
            grade(CET4, day, UNKNOWN)
            repeat(5) { grade(CET4, day, KNOWN) }
            checkGoal(CET4, day, 5)
            assertTrue(observeCheckIns().first().isEmpty())
            val reduced = round(CET4, day, 5)
            assertFalse(reduced.completed)
            assertEquals(401L, reduced.token.wordId)
            answer(reduced.token, KNOWN, 5)
            advance(round(CET4, day, 5).token, 5)
            assertEquals(6, round(CET4, day, 5).target)
            assertEquals(listOf(day), observeCheckIns().first())
            assertEquals(Phase.CLOSED, round(CET4, day, 10).phase)
            repeat(5) { grade(CET6, day + 1, KNOWN) }
            checkGoal(CET6, day + 1, 5)
            checkGoal(CET6, day + 1, 5)
            assertEquals(listOf(day + 1, day), observeCheckIns().first())
        }
    }

    @Test fun migrateVersionOneWithoutLosingHistory() = runBlocking {
        context.openOrCreateDatabase("verify.db", Context.MODE_PRIVATE, null).use { db ->
            val sql = javaClass.getResourceAsStream("/version1.sql")!!.bufferedReader().use { it.readLines() }
            sql.forEach { db.execSQL(it) }
            for ((id, text) in listOf(401 to "improve", 402 to "habit")) {
                db.execSQL("INSERT INTO words VALUES($id,'CET4','$text','ipa','meaning','old','translation')")
                db.execSQL("INSERT INTO study_progress VALUES($day,$id,0,5)")
                db.execSQL("INSERT INTO mistakes VALUES($id,2,5)")
            }
            db.execSQL("INSERT INTO check_ins VALUES(${day-1},'CET4')")
            db.version = 1
        }
        withDb {
            val words = snapshot(CET4, day)
            assertEquals(30, words.count { it.word.active })
            assertEquals(2, round(CET4, day).count)
            assertEquals(2, mistake(402)?.times)
            assertEquals(listOf(day-1), observeCheckIns().first())
            assertTrue(words.single { it.word.id == 401L }.word.source.isNotEmpty())
            assertFalse(words.single { it.word.id == 402L }.word.active)
            assertEquals(405L, round(CET4, day).token.wordId)
        }
    }

    @Test fun seedCatalogPreservesLegacyIdsAndMigratesNegativeBookmarks() = runBlocking {
        val line = com.anonenglish.app.data.lessons.first().sentences.first()
        context.openOrCreateDatabase("verify.db", Context.MODE_PRIVATE, null).use { db ->
            val sql = javaClass.getResourceAsStream("/version1.sql")!!.bufferedReader().use { it.readLines() }
            sql.forEach { db.execSQL(it) }
            db.execSQL("INSERT INTO words VALUES(401,'CET4','improve','ipa','meaning','old','translation')")
            db.execSQL("INSERT INTO words VALUES(402,'CET4','habit','ipa','old habit','old','translation')")
            db.execSQL("INSERT INTO study_progress VALUES($day,402,0,5)")
            db.execSQL("INSERT INTO mistakes VALUES(402,2,5)")
            db.version = 1
        }
        withDb {
            bookmark(CET4, "Lamp", "灯，台灯", line)
            val beforeLamp = snapshot(CET4, day).single { it.word.english == "lamp" }
            assertTrue(beforeLamp.word.id < 0)
            assertEquals(0, beforeLamp.missed)

            seedCatalog(listOf(
                WordEntity(10001L, CET4, "lamp", "/læmp/", "灯，台灯", "Turn on the lamp.", "打开台灯。", "n.", "/læmp/", "", "四级大纲词汇", true),
                WordEntity(10002L, CET4, "habit", "/ˈhæbɪt/", "习惯", "Form a good habit.", "养成好习惯。", "n.", "/ˈhæbɪt/", "", "四级大纲词汇", true),
                WordEntity(10003L, CET4, "abandon", "/əˈbændən/", "放弃", "Never abandon hope.", "绝不放弃希望。", "v.", "/əˈbændən/", "", "四级大纲词汇", true)
            ))

            val rows = snapshot(CET4, day)
            val lamp = rows.single { it.word.english == "lamp" }
            assertEquals(10001L, lamp.word.id)
            assertTrue(lamp.word.active)
            assertEquals(0, lamp.missed)
            assertEquals("/læmp/", lamp.word.phonetic)

            val habit = rows.single { it.word.english == "habit" }
            assertEquals(402L, habit.word.id)
            assertTrue(habit.word.active)
            assertEquals(2, habit.missed)
            assertNotNull(habit.last)
            assertEquals("习惯", habit.word.meaning)

            val attemptId = saveAttempt(ExamAttemptEntity(
                paperId = "cet4-202506-1",
                paperTitle = "2025年6月 四级 第1套",
                level = CET4,
                mode = ExamMode.MOCK_READING.name,
                correctCount = 24,
                totalCount = 30,
                estimatedScore = 199,
                maxScore = 249,
                durationSeconds = 1800,
                answersJson = "{}",
                completedAt = 123456L
            ))
            assertTrue(attemptId > 0)
            assertEquals(1, snapshotAttempts(CET4).size)
            assertTrue(snapshotAttempts(CET6).isEmpty())
            deleteAttempt(attemptId)
            assertTrue(snapshotAttempts(CET4).isEmpty())
        }
    }

    @Test fun familiarWordSkipAndRestorePreservesHistoryAndNeverTriggersCheckIn() = runBlocking {
        withDb {
            val repo = RoomStudyRepository(this, context.getSharedPreferences("skip_test", Context.MODE_PRIVATE))
            // 1. Skip an unseen word: advances immediately, never increments count or triggers check-in.
            val first = round(CET4, day)
            assertEquals(401L, first.token.wordId)
            skipWord(401L, CET4, day, 10)
            val afterFirstSkip = round(CET4, day)
            assertEquals(0, afterFirstSkip.count)
            assertNotEquals(401L, afterFirstSkip.token.wordId)
            assertEquals(1, snapshot(CET4, day).count { it.skipped })
            assertTrue(observeCheckIns().first().isEmpty())
            assertEquals(snapshot(CET4, day), repo.words(CET4, day).first())

            // 2. Answer UNKNOWN on next word (405), then skip during EXPLANATION:
            // must NOT count as completed, clears pending retry, preserves mistake record.
            val unknownToken = afterFirstSkip.token
            answer(unknownToken, UNKNOWN)
            assertEquals(1, mistake(unknownToken.wordId)?.times)
            skipWord(unknownToken.wordId, CET4, day, 10)
            val afterUnknownSkip = round(CET4, day)
            assertEquals(0, afterUnknownSkip.count)
            assertEquals(0, afterUnknownSkip.retries)
            assertFalse(afterUnknownSkip.explanation)
            assertEquals(1, mistake(unknownToken.wordId)?.times)
            assertTrue(observeCheckIns().first().isEmpty())

            // 3. Answer KNOWN on word, then skip: preserves history, excluded next day, CET6 isolated.
            val knownId = afterUnknownSkip.token.wordId
            grade(CET4, day, KNOWN)
            assertEquals(1, round(CET4, day).count)
            skipWord(knownId, CET4, day, 10)
            val knownRow = snapshot(CET4, day).single { it.word.id == knownId }
            assertTrue(knownRow.skipped)
            assertNotNull(knownRow.last)
            assertFalse(round(CET4, day + 1).practiceDeck.any { it.id == knownId })
            assertEquals(0, snapshot(CET6, day).count { it.skipped })

            // 4. Restore skipped words and verify sparse delta parity.
            unskipWord(401L)
            assertFalse(snapshot(CET4, day).single { it.word.id == 401L }.skipped)
            assertEquals(snapshot(CET4, day), repo.words(CET4, day).first())

            // 5. All-skipped empty state: never loops infinitely or marks daily goal completed.
            val allActiveCet4 = snapshot(CET4, day).filter { it.word.active }.map { it.word.id }
            skipWords(CET4, allActiveCet4, day + 2, 10)
            val allSkipped = round(CET4, day + 2, 10)
            assertNull(allSkipped.current)
            assertFalse(allSkipped.completed)
            assertEquals(0, allSkipped.target)
            assertTrue(observeCheckIns().first().isEmpty())
            unskipWords(allActiveCet4)
            assertEquals(0, snapshot(CET4, day + 2).count { it.skipped })
        }
    }

    @Test fun bulkImportNotebookWordsPreservesQueueAndHandlesUnlisted() = runBlocking {
        withDb {
            val first = round(CET4, day).token
            val id1 = importNotebookWord(CET4, "IMPROVE", "忽略自定义释义复用词库")
            val id2 = importNotebookWord(CET4, "serendipity", "意外发现珍奇事物的运气")
            assertEquals(401L, id1)
            assertTrue(id2 < 0L)
            assertEquals(first, round(CET4, day).token)
            val rows = snapshot(CET4, day)
            val custom = rows.single { it.word.id == id2 }
            assertFalse(custom.word.active)
            assertEquals("意外发现珍奇事物的运气", custom.word.meaning)
            assertTrue(custom.inNotebook)
            assertTrue(rows.single { it.word.id == 401L }.inNotebook)
        }
    }

    @Test fun dailyRandomWordsSentencesAndModelOverridesPersistCleanly() = runBlocking {
        withDb {
            val prefs = context.getSharedPreferences("random_plan_test", Context.MODE_PRIVATE)
            prefs.edit().clear().commit()
            val repo = RoomStudyRepository(this, prefs)
            repo.initialize()

            // 1. Model parameter overrides persist across repository reloads.
            val cfg = AiConfig(
                enabled = true,
                baseUrl = "https://api.moonshot.cn/v1/",
                apiKey = "sk-kimi-local",
                model = "kimi-k3.1-pro"
            ).withModelOverride(
                "kimi",
                "kimi-k3.1-pro",
                ModelParamOverride(reasoningMode = AiReasoningMode.HIGH, explainMaxTokens = 8192, temperature = 0.7)
            )
            repo.aiConfig(cfg)
            val reloaded = RoomStudyRepository(this, prefs).aiConfig()
            assertEquals(AiReasoningMode.HIGH, reloaded.effectiveParamsFor().reasoningMode)
            assertEquals(8192, reloaded.effectiveParamsFor().explainMaxTokens)
            assertEquals(0.7, reloaded.effectiveParamsFor().temperature!!, 1e-6)

            // 2. Daily random word selection locks within day, aligns with DAO grading, and avoids repeats next day.
            val today = LocalDate.ofEpochDay(day)
            val wordsDay1 = repo.words(CET4, day).first()
            val (pinned1, sum1) = repo.dailyPinnedWordIds(CET4, today, wordsDay1, 5)
            assertEquals(5, pinned1.size)
            assertEquals(1, sum1.cycle)
            val (pinned1Again, _) = repo.dailyPinnedWordIds(CET4, today, wordsDay1, 5)
            assertEquals(pinned1, pinned1Again)

            // Grade the first randomly drawn word via repository: only actually studied word enters completed set.
            val roundBefore = Round(CET4, today, wordsDay1, 5, pinned1)
            assertEquals(pinned1.first(), roundBefore.current!!.word.id)
            repo.dailyGoal(5)
            repo.answer(roundBefore.token, KNOWN)
            val afterAnswer = repo.words(CET4, day).first()
            val roundAfter = Round(CET4, today, afterAnswer, 5, pinned1)
            assertEquals(1, roundAfter.count)
            repo.advance(roundAfter.token)

            val (_, summaryAfterOne) = repo.dailyPinnedWordIds(CET4, today, afterAnswer, 5)
            assertEquals(1, summaryAfterOne.drawnCount)

            // Next day must never repeat the actually studied word, while unstudied words remain eligible.
            val tomorrow = today.plusDays(1)
            val wordsDay2 = repo.words(CET4, day + 1).first()
            val (pinned2, _) = repo.dailyPinnedWordIds(CET4, tomorrow, wordsDay2, 5)
            assertEquals(5, pinned2.size)
            assertFalse(pinned1.first() in pinned2)

            // Submitting an empty exam attempt must be rejected and not saved as completed.
            val blankId = repo.saveExamAttempt(
                com.anonenglish.app.data.local.ExamAttemptEntity(
                    paperId = "cet4-202506-1",
                    paperTitle = "Test Blank",
                    level = CET4,
                    mode = ExamMode.CAREFUL.name,
                    correctCount = 0,
                    totalCount = 10,
                    estimatedScore = 0,
                    maxScore = 142,
                    durationSeconds = 5,
                    answersJson = "{}",
                    completedAt = System.currentTimeMillis()
                )
            )
            assertEquals(-1L, blankId)
            assertTrue(repo.examAttempts(CET4).first().isEmpty())
            assertTrue(repo.completedPoolIds(RandomPoolKind.READING_CET4).isEmpty())

            // Daily sentence locks within day and advances cycle on manual reset.
            val (sent1, sSum1) = repo.dailySentence(today)
            val (sent1Again, _) = repo.dailySentence(today)
            assertEquals(sent1, sent1Again)
            assertEquals(1, sSum1.cycle)
            repo.resetRandomPool(RandomPoolKind.SENTENCES)
            val (_, sSumReset) = repo.dailySentence(today)
            assertEquals(2, sSumReset.cycle)

            // Deleting a saved reading attempt must revoke its completed state in the random pool.
            val repoWithAssets = RoomStudyRepository(this, prefs, assets = context.assets)
            val realPaper = repoWithAssets.examPapers(CET4).first()
            val firstPassage = realPaper.careful.first()
            val firstQ = firstPassage.questions.first()
            val realAttempt = com.anonenglish.app.ui.buildSkillReadingAttempt(
                realPaper, firstPassage, mapOf(firstQ.no to firstQ.answer)
            )!!
            val savedId = repoWithAssets.saveExamAttempt(realAttempt)
            assertTrue(savedId > 0L)
            assertTrue(realPaper.readingKey(0) in repoWithAssets.completedPoolIds(RandomPoolKind.READING_CET4))
            repoWithAssets.deleteExamAttempt(savedId)
            assertFalse(realPaper.readingKey(0) in repoWithAssets.completedPoolIds(RandomPoolKind.READING_CET4))
        }
    }
}
