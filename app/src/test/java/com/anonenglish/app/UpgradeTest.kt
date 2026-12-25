package com.anonenglish.app

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.anonenglish.app.data.*
import com.anonenglish.app.data.local.*
import com.anonenglish.app.model.*
import com.anonenglish.app.ui.theme.ReadingStyle
import com.anonenglish.app.viewmodel.*
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class UpgradeTest {
    @Test fun mediaProcessorPreservesClockAndChannelSeparation() {
        val processor = com.anonenglish.app.ui.ExamProcessor(com.anonenglish.app.ui.NoiseMode.STRONG)
        processor.configure(androidx.media3.common.audio.AudioProcessor.AudioFormat(
            44100, 2, androidx.media3.common.C.ENCODING_PCM_16BIT))
        processor.flush()
        val pcm = java.nio.ByteBuffer.allocateDirect(16384).order(java.nio.ByteOrder.nativeOrder())
        repeat(4096) { pcm.putShort(if (it % 45 < 22) 4000 else -4000); pcm.putShort(0) }
        pcm.flip()
        processor.queueInput(pcm)
        val out = processor.output
        assertEquals(16384, out.remaining())
        var active = false
        repeat(4096) {
            if (out.short.toInt() != 0) active = true
            assertEquals(0, out.short.toInt())
        }
        assertTrue(active)
        processor.flush()
        pcm.clear()
        repeat(2048) { pcm.putLong(0L) }
        pcm.flip()
        processor.queueInput(pcm)
        val silence = processor.output
        repeat(2048) { assertEquals(0L, silence.long) }
        processor.reset()
    }

    private val app get() = ApplicationProvider.getApplicationContext<AnonApplication>()
    private val papers by lazy { ExamCatalog(app.assets).papers(Level.CET4) }
    private val paper get() = papers.first()
    private fun attempt(): ExamAttemptEntity {
        val vm = ExamViewModel(paper, ExamMode.LISTENING)
        paper.listening.allQuestions.forEach { vm.choose(it.no, if (it.answer == "A") "B" else "A") }
        val rows = mutableListOf<ExamAttemptEntity>()
        vm.submit(onPersist = { rows.add(it) })
        return rows.single()
    }

    @Test fun resumeAndRestoreAreAtomic() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(app, StudyDatabase::class.java).build()
        try {
            val dao = db.studyDao()
            val lib = db.library()
            dao.seed(starterWords)
            dao.recordDrillMiss(401)
            val vm = ExamViewModel(paper, ExamMode.MOCK_FULL)
            vm.choose(1,"B")
            vm.editWriting("My draft")
            vm.editTranslation("Practice")
            vm.selectTab(ExamTab.MATCHING)
            vm.tickSecond()
            lib.keep(vm.checkpoint()!!)
            val copy = ExamViewModel(paper, ExamMode.MOCK_FULL, draft = lib.export().drafts.single())
            assertEquals(vm.state.value, copy.state.value)
            val rows = mutableListOf<ExamAttemptEntity>()
            copy.submit(onPersist = { rows.add(it) })
            dao.saveAttempt(rows.single())
            assertNull(copy.checkpoint())
            assertTrue(lib.export().drafts.isEmpty())
            lib.keep(vm.checkpoint()!!)
            lib.review(ReviewMark("k", 10, false, 1))
            val before = lib.export()
            val saved = Json.decodeFromString<Archive>(Json.encodeToString(before))
            lib.drop(paper.id, ExamMode.MOCK_FULL.name)
            lib.restore(saved)
            assertEquals(before, lib.export())
            val invalid = saved.copy(mistakes = listOf(MistakeEntity(987654321, 1, 1)))
            assertTrue(runCatching { lib.restore(invalid) }.isFailure)
            assertEquals(before, lib.export())
        } finally { db.close() }
    }

    @Test fun upgradeRegradesOldKeysAndPreservesDraftAndLongMatchingLabels() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(app, StudyDatabase::class.java).build()
        try {
            val dao = db.studyDao()
            val p = papers.first { it.id == "cet4-202406-1" }
            val exam = ExamViewModel(p, ExamMode.CAREFUL)
            exam.choose(51, "B")
            val records = mutableListOf<ExamAttemptEntity>()
            exam.submit(onPersist = { records.add(it) })
            val correct = records.single()
            dao.saveAttempt(correct.copy(correctCount = 0, estimatedScore = 0))
            val long = Level.entries.flatMap { ExamCatalog(app.assets).papers(it) }
                .first { it.matching.paragraphs.any { para -> para.key == "Q" } }
            val draft = ExamViewModel(long, ExamMode.MATCHING)
            draft.choose(36, "Q")
            db.library().keep(draft.checkpoint()!!)
            val preferences = app.getSharedPreferences("upgradeTest", 0)
            preferences.edit().clear().commit()
            RoomStudyRepository(dao, preferences, assets = app.assets).initialize()
            val restored = dao.snapshotAttempts(Level.CET4).single()
            assertEquals(1, restored.correctCount)
            assertEquals(correct.estimatedScore, restored.estimatedScore)
            assertEquals(correct.answersJson, restored.answersJson)
            val snapshot = db.library().export()
            db.library().restore(snapshot)
            val saved = db.library().export().drafts.single()
            assertEquals("Q", ExamViewModel(long, ExamMode.MATCHING, draft = saved).state.value.answers[36])
        } finally { db.close() }
    }

    @Test fun retryTomorrowAndDeduplicateSharedRecordings() {
        val row = attempt()
        val other = papers.first { it.id != row.paperId && it.listening.audioUrl == paper.listening.audioUrl }
        val rows = listOf(row, row.copy(paperId = other.id))
        val items = reviewItems(rows, papers, emptyList())
        val today = LocalDate.now().toEpochDay()
        assertEquals(25, items.size)
        assertTrue(dailyItems(items, emptyList(), today).isEmpty())
        assertEquals(5, dailyItems(items, emptyList(), today+1).size)
        val mark = ReviewMark(items.first().id, today+1, false, row.completedAt+1)
        assertFalse(items.first().due(today+1, mark))
        assertTrue(items.first().due(today+2, mark))
        assertEquals(24, reviewItems(rows, papers, listOf(mark.copy(solved = true))).size)
    }

    @Test fun validateAiAndSettings() {
        val e = SimilarExercise("Pick one", listOf("a","b","c","d"), "B", "选第二个")
        e.validate(false)
        assertTrue(runCatching { e.validate(true) }.isFailure)
        assertTrue(runCatching { e.copy(answer = "F").validate(false) }.isFailure)
        assertTrue(runCatching { e.copy(options = listOf("A","a","b","d")).validate(false) }.isFailure)
        val style = ReadingStyle(1, 2, 120)
        LibraryViewModel(app).appearance(style)
        assertEquals(style, LibraryViewModel(app).style.value)
    }

    @Test fun everyPaperHasOrderedCuesAndConsistentAnswerKeys() {
        val all = Level.entries.flatMap { ExamCatalog(app.assets).papers(it) }
        assertEquals(14, all.map(::transcriptId).distinct().size)
        for (paper in all) {
            val id = transcriptId(paper)
            assertEquals(all.first { it.id == id }.listening.audioUrl, paper.listening.audioUrl)
            val cues = app.assets.open("cues/$id.json").bufferedReader().use {
                Json.decodeFromString<List<Cue>>(it.readText())
            }
            val times = cues.flatMap { it.ms }
            assertTrue(times.size > 75 && times.zipWithNext().all { it.first < it.second })
            assertTrue(paper.listening.allQuestions.flatMap { it.options }.none { " Section " in it.text })
            // The external pages are optional, unbundled fixtures for release verification.
            System.getProperty("anon.transcripts")?.let { dir ->
                val clips = parseTranscript(java.io.File(dir, "$id-l0.html").readText(), cues)
                assertEquals(id, times.size, clips.size)
                assertTrue(clips.all { it.en.isNotBlank() && it.zh.isNotBlank() })
            }
        }
        val cet6 = all.first { it.id == "cet6-202506-2" }
        assertEquals("K", cet6.banked.answers.first().answer)
        val cet4 = all.first { it.id == "cet4-202406-1" }
        assertEquals("B", cet4.allCarefulQuestions.single { it.no == 51 }.answer)
    }

    @Test fun subtitlesRequireMatchingSentenceBoundaries() {
        val html = """<p class="lt-en"><span>1</span>Hello. Welcome!</p><p class="lt-zh">你好。欢迎！</p>"""
        val clips = parseTranscript(html, listOf(Cue(12, listOf(100, 300), listOf(6,8), listOf(3,3))))
        assertEquals(Clip("Welcome!", "欢迎！", 300), clips.last())
        assertTrue(runCatching { parseTranscript(html, listOf(Cue(99, listOf(1), listOf(6), listOf(3)))) }.isFailure)
    }

    @Test fun archiveRoundTripsSkipAndMistakeReasonsAndAcceptsLegacyBackup() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(app, StudyDatabase::class.java).build()
        try {
            val dao = db.studyDao()
            val lib = db.library()
            dao.seed(starterWords)
            dao.skipWord(401L, Level.CET4)

            val now = 1_800_000_000_000L
            val recKey = wordMistakeKey("SPELL", 401L, 20900L)
            lib.upsertMistakeReason(
                MistakeReasonEntity(
                    recordKey = recKey,
                    level = Level.CET4,
                    sourceType = "WORD",
                    wordId = 401L,
                    reason = MistakeReason.MEANING,
                    createdAt = now - 1000L
                )
            )
            // Re-tagging same recordKey updates reason in place without duplicating rows.
            lib.upsertMistakeReason(
                MistakeReasonEntity(
                    recordKey = recKey,
                    level = Level.CET4,
                    sourceType = "WORD",
                    wordId = 401L,
                    reason = MistakeReason.SPELLING,
                    createdAt = now
                )
            )
            lib.upsertMistakeReason(
                MistakeReasonEntity(
                    recordKey = wordMistakeKey("SPELL", 405L, 20900L),
                    level = Level.CET4,
                    sourceType = "WORD",
                    wordId = 405L,
                    reason = MistakeReason.SPELLING,
                    createdAt = now
                )
            )
            lib.upsertMistakeReason(
                MistakeReasonEntity(
                    recordKey = extraMistakeKey("pair_1", 20900L),
                    level = Level.CET4,
                    sourceType = "EXTRA",
                    mode = "pair_1",
                    reason = MistakeReason.CONFUSABLE,
                    createdAt = now
                )
            )
            // Old record (>7 days) should be excluded from trailing 7-day top-2 summary.
            lib.upsertMistakeReason(
                MistakeReasonEntity(
                    recordKey = extraMistakeKey("phrase_1", 20880L),
                    level = Level.CET4,
                    sourceType = "EXTRA",
                    mode = "phrase_1",
                    reason = MistakeReason.COLLOCATION,
                    createdAt = now - 9L * 24 * 60 * 60 * 1000
                )
            )

            val savedReasons = lib.observeMistakeReasons(Level.CET4).first()
            assertEquals(4, savedReasons.size)
            val insights = summarizeRecentMistakeReasons(savedReasons, now)
            assertEquals(2, insights.size)
            assertEquals(MistakeReason.SPELLING, insights[0].reason)
            assertEquals(2, insights[0].count)
            assertEquals(MistakeReason.CONFUSABLE, insights[1].reason)
            assertEquals(1, insights[1].count)
            assertTrue(summarizeRecentMistakeReasons(emptyList(), now).isEmpty())

            val exported = lib.export()
            assertEquals(1, exported.skippedWords.size)
            assertEquals(4, exported.mistakeReasons.size)
            lib.upsertWordGroupTag(WordGroupTagEntity(401L, Level.CET4, "高频易错", now))
            val exportedWithGroup = lib.export()
            assertEquals(1, exportedWithGroup.wordGroupTags.size)

            val parser = Json { ignoreUnknownKeys = true }
            val decoded = parser.decodeFromString<Archive>(Json.encodeToString(exportedWithGroup))
            dao.unskipWord(401L)
            lib.deleteMistakeReason(recKey)
            lib.removeWordGroupTag(401L, "高频易错")
            lib.restore(decoded)
            assertEquals(exportedWithGroup, lib.export())

            // Resolving a reason removes it from active 7-day insights.
            lib.resolveWordMistakeReasons(Level.CET4, MistakeReason.SPELLING, listOf(401L, 405L), now + 5000L)
            val afterResolve = summarizeRecentMistakeReasons(lib.observeMistakeReasons(Level.CET4).first(), now + 5000L)
            assertEquals(listOf(MistakeReason.CONFUSABLE), afterResolve.map { it.reason })

            // Legacy 0.9.0 archive JSON without skippedWords/mistakeReasons restores cleanly.
            val legacyJson = """
                {
                  "format": "AnonEnglish.study.1",
                  "extraWords": [],
                  "progress": [],
                  "mistakes": [],
                  "checkIns": [],
                  "attempts": [],
                  "drafts": [],
                  "marks": [],
                  "referenced": []
                }
            """.trimIndent()
            val legacy = parser.decodeFromString<Archive>(legacyJson)
            assertTrue(legacy.skippedWords.isEmpty())
            assertTrue(legacy.mistakeReasons.isEmpty())
            assertTrue(legacy.wordGroupTags.isEmpty())
            lib.restore(legacy)
            assertTrue(lib.export().skippedWords.isEmpty())
            assertTrue(lib.export().mistakeReasons.isEmpty())
            assertTrue(lib.export().wordGroupTags.isEmpty())
        } finally { db.close() }
    }

    @org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
    @Test fun dictationPdfPlansAndRendersAllPages() {
        val large = List(121) { starterWords[it % starterWords.size] }
        val mode = com.anonenglish.app.ui.DictationSheetMode.HIDE_ENGLISH
        val plans = com.anonenglish.app.ui.DictationPdfExporter.planPages(large, mode)
        assertEquals(121, plans.sumOf { it.rows.size })
        // Robolectric 4.14 has no native PdfDocument implementation. Exercise the same
        // Android Canvas drawing code on every planned A4 page, including the last partial one.
        val pageBitmap = android.graphics.Bitmap.createBitmap(595, 842, android.graphics.Bitmap.Config.ARGB_8888)
        val pageCanvas = android.graphics.Canvas(pageBitmap)
        plans.forEachIndexed { index, page ->
            assertEquals(index + 1, page.pageNumber)
            pageCanvas.drawColor(android.graphics.Color.WHITE)
            com.anonenglish.app.ui.DictationPdfExporter.drawPageToCanvas(
                app, pageCanvas, "大词表", large.size, mode, "2026-12-21", page)
            assertTrue((85 until 135).any { y ->
                (30 until 565).any { x -> pageBitmap.getPixel(x, y) != android.graphics.Color.WHITE }
            })
        }
        pageBitmap.recycle()
        val sampleWords = (starterWords + starterWords).take(35)
        val hideEnPages = com.anonenglish.app.ui.DictationPdfExporter.planPages(
            sampleWords,
            com.anonenglish.app.ui.DictationSheetMode.HIDE_ENGLISH
        )
        assertEquals(2, hideEnPages.size)
        assertEquals(35, hideEnPages.sumOf { it.rows.size })
        assertTrue(hideEnPages.first().rows.all { it.blankLeft && !it.blankRight && it.leftPrimary.isEmpty() && it.rightPrimary.isNotBlank() })

        val hideZhPages = com.anonenglish.app.ui.DictationPdfExporter.planPages(
            sampleWords.take(5),
            com.anonenglish.app.ui.DictationSheetMode.HIDE_CHINESE
        )
        assertEquals(1, hideZhPages.size)
        assertTrue(hideZhPages.first().rows.all { !it.blankLeft && it.blankRight && it.leftPrimary.isNotBlank() && it.rightPrimary.isEmpty() })

        val bmp = android.graphics.Bitmap.createBitmap(595, 842, android.graphics.Bitmap.Config.ARGB_8888)
        val canvas = android.graphics.Canvas(bmp)
        canvas.drawColor(android.graphics.Color.WHITE)
        com.anonenglish.app.ui.DictationPdfExporter.drawPageToCanvas(
            context = app,
            canvas = canvas,
            title = "四级生词本测试",
            totalWords = sampleWords.size,
            mode = com.anonenglish.app.ui.DictationSheetMode.HIDE_ENGLISH,
            dateText = "2026-12-21",
            pagePlan = hideEnPages.first()
        )
        // Verify Chinese + phonetic + dictation lines actually rendered non-white ink pixels.
        var nonWhite = 0
        for (y in 35 until 200 step 4) {
            for (x in 40 until 540 step 4) {
                if (bmp.getPixel(x, y) != android.graphics.Color.WHITE) nonWhite++
            }
        }
        bmp.recycle()
        assertTrue("Rendered A4 dictation sheet must draw visible text and rules", nonWhite > 50)
    }

    @Test fun extendedBackupRoundTripsNonSecretStateAndNeverLeaksApiKeys() = runBlocking {
        val secretKey = "sk-super-secret-do-not-export-999"
        val repo = app.repository
        repo.style(Style.MINT)
        repo.themeMode(ThemeMode.DARK)
        repo.accent(Accent.UK)
        repo.dailyGoal(25)
        repo.aiConfig(
            AiConfig(
                enabled = true,
                baseUrl = "https://api.openai.com/v1/",
                apiKey = secretKey,
                model = "gpt-6.3-astra",
                savedProviders = mapOf("openai" to SavedProviderProfile("https://api.openai.com/v1/", secretKey, "gpt-6.3-astra")),
                customModels = mapOf("openai" to listOf(CustomAiModel("my-custom-id", "我的主力备注", "写作专用", "免费")))
            )
        )
        val skillPrefs = app.getSharedPreferences("skill_drafts", 0)
        SkillDrafts(skillPrefs, "CET4", "reading").save("cet4-202506-1#0", mapOf(46 to "A"))
        val voiceStore = VoiceSourceStore(app.getSharedPreferences("voice", 0))
        voiceStore.save(
            VoiceSourceConfig(
                selectedSourceId = "custom_voice_1",
                autoFallback = true,
                customSources = listOf(CustomVoiceSource("custom_voice_1", "自建源", "https://tts.example.com/{text}"))
            )
        )

        val vm = LibraryViewModel(app)
        val archive = vm.buildArchive(BackupOptions(includeSkillDrafts = true, includePreferences = true, includeAiNonSecret = true))
        archive.validate()
        val serialized = Json.encodeToString(archive)
        assertFalse("Exported backup must NEVER contain API keys", serialized.contains(secretKey))
        assertTrue(archive.skillDrafts.containsKey("CET4/reading/answers/cet4-202506-1#0"))
        assertEquals("DARK", archive.preferencesBackup?.themeMode)
        assertEquals("custom_voice_1", archive.preferencesBackup?.voiceSourceId)
        assertEquals("我的主力备注", archive.aiNonSecretBackup?.customModels?.get("openai")?.single()?.label)

        // Mutate local state while keeping a local API key, then restore and verify both recovery & key preservation.
        repo.themeMode(ThemeMode.LIGHT)
        repo.dailyGoal(10)
        val localNewKey = "sk-local-keep-me-888"
        repo.aiConfig(repo.aiConfig().copy(apiKey = localNewKey, customModels = emptyMap()))
        skillPrefs.edit().clear().commit()
        voiceStore.save(VoiceSourceConfig())

        val parser = Json { ignoreUnknownKeys = true }
        val decoded = parser.decodeFromString<Archive>(serialized)
        vm.applyArchive(decoded, BackupOptions(includeSkillDrafts = true, includePreferences = true, includeAiNonSecret = true))

        assertEquals(ThemeMode.DARK, repo.themeMode())
        assertEquals(25, repo.dailyGoal())
        assertEquals(localNewKey, repo.aiConfig().apiKey)
        assertEquals("我的主力备注", repo.aiConfig().customModels["openai"]?.single()?.label)
        assertEquals("custom_voice_1", voiceStore.load().selectedSourceId)
        assertTrue(SkillDrafts(skillPrefs, "CET4", "reading").hasDraft("cet4-202506-1#0"))
    }

    @Test fun listeningCacheManagerDeduplicatesFourteenTracks() {
        val tmpDir = java.nio.file.Files.createTempDirectory("listening-cache-test").toFile()
        try {
            val mgr = ListeningAudioCacheManager(app, cacheRoot = tmpDir)
            val cet4 = ExamCatalog(app.assets).papers(Level.CET4)
            val cet6 = ExamCatalog(app.assets).papers(Level.CET6)
            mgr.ensureCatalogLoaded(cet4, cet6)
            val overview = mgr.overview.value
            assertEquals(14, overview.totalCount)
            assertEquals(0, overview.downloadedCount)
            assertEquals(7, overview.tracks.count { it.level == Level.CET4 })
            assertEquals(7, overview.tracks.count { it.level == Level.CET6 })
            // Simulate a valid cached MP3 file for the first track.
            val firstUrl = overview.tracks.first().url
            val target = mgr.fileFor(firstUrl)
            target.parentFile?.mkdirs()
            target.writeBytes(ByteArray(32_768) { i -> when (i) { 0 -> 'I'.code.toByte(); 1 -> 'D'.code.toByte(); 2 -> '3'.code.toByte(); else -> 1 } })
            mgr.refreshDiskStatus()
            assertTrue(mgr.isCached(firstUrl))
            assertEquals(1, mgr.overview.value.downloadedCount)
            assertEquals(32_768L, mgr.overview.value.totalBytes)
            mgr.delete(firstUrl)
            assertFalse(mgr.isCached(firstUrl))
            assertEquals(0, mgr.overview.value.downloadedCount)
        } finally {
            tmpDir.deleteRecursively()
        }
    }
}
