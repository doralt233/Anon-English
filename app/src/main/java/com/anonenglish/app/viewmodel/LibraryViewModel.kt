package com.anonenglish.app.viewmodel

import android.app.Application
import android.content.Context
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.anonenglish.app.AnonApplication
import com.anonenglish.app.data.SkillDrafts
import com.anonenglish.app.data.decodeBackup
import com.anonenglish.app.data.portable
import com.anonenglish.app.data.portableAddress
import com.anonenglish.app.data.local.*
import com.anonenglish.app.model.*
import com.anonenglish.app.ui.EnglishSpeech
import com.anonenglish.app.ui.theme.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.channels.awaitClose
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

data class RecentPractice(val path: String, val title: String, val detail: String, val updated: Long)

class LibraryViewModel(app: Application) : AndroidViewModel(app) {
    private val anonApp = app as AnonApplication
    private val prefs = app.getSharedPreferences("appearance", 0)
    private val planPrefs = app.getSharedPreferences("plan", Context.MODE_PRIVATE)
    private val voicePrefs = app.getSharedPreferences("voice", 0)
    private val skillDraftPrefs = app.getSharedPreferences("skill_drafts", 0)
    private val dao = anonApp.library
    private val repository = anonApp.repository
    private val resolver = app.contentResolver
    val drafts = dao.drafts()
    val marks = dao.marks()
    fun recentPractice(level: Level): Flow<RecentPractice?> {
        val changes = callbackFlow {
            val listener = android.content.SharedPreferences.OnSharedPreferenceChangeListener { _, _ -> trySend(Unit) }
            skillDraftPrefs.registerOnSharedPreferenceChangeListener(listener)
            trySend(Unit)
            awaitClose { skillDraftPrefs.unregisterOnSharedPreferenceChangeListener(listener) }
        }.conflate()
        return combine(changes, drafts) { _, exams ->
            val allPapers = repository.examPapers(level)
            val pool = allPapers.associateBy { it.id }
            val listeningRepByAudio = allPapers.distinctBy { it.listening.audioUrl.ifBlank { it.id } }
                .associateBy { it.listening.audioUrl.ifBlank { it.id } }
            val prefs = SkillDrafts.exportAll(skillDraftPrefs)
            val skills = prefs.entries.asSequence()
                .filter { (path, _) -> path.startsWith("${level.name}/") && "/answers/" in path }
                .mapNotNull { (path, rawAnswers) ->
                    val kind = path.substringAfter('/').substringBefore('/')
                    val key = path.substringAfter("/answers/")
                    val reading = kind == "reading"
                    val parsedAnswers = runCatching { json.decodeFromString<Map<Int, String>>(rawAnswers) }.getOrNull()
                        ?: return@mapNotNull null
                    val (targetKey, p, index, qs) = if (reading) {
                        val paper = pool[key.substringBefore('#')] ?: return@mapNotNull null
                        val idx = key.substringAfter('#', "").toIntOrNull() ?: return@mapNotNull null
                        val passageQs = paper.careful.getOrNull(idx)?.questions ?: return@mapNotNull null
                        Quadruple(key, paper, idx, passageQs)
                    } else {
                        if ('#' in key) return@mapNotNull null
                        val rawPaper = pool[key] ?: return@mapNotNull null
                        val rep = listeningRepByAudio[rawPaper.listening.audioUrl.ifBlank { rawPaper.id }]
                            ?: return@mapNotNull null
                        Quadruple(rep.id, rep, null, rep.listening.allQuestions)
                    }
                    val count = parsedAnswers.count { (no, value) ->
                        qs.any { it.no == no && it.options.any { option -> option.key == value } }
                    }
                    if (count == 0) return@mapNotNull null
                    val stamp = prefs[path.replace("/answers/", "/updated/")]?.toLongOrNull()
                        ?: if (prefs["${level.name}/$kind/recent"] == key) 1L else 0L
                    val title = if (reading) "精读第 ${index!! + 1} 篇" else "真题精听"
                    RecentPractice("$kind/$targetKey", title, "${p.shortPeriod} 第${p.setNo}套 · 已答 $count/${qs.size}", stamp)
                }.maxByOrNull { it.updated }
            val timed = exams.filter { exam ->
                if (exam.paperId !in pool) return@filter false
                val snap = runCatching { json.decodeFromString<ExamAnswersSnapshot>(exam.content) }.getOrNull()
                    ?: return@filter false
                snap.objective.values.any { it.isNotBlank() } ||
                    snap.writingDraft.isNotBlank() || snap.translationDraft.isNotBlank()
            }.maxByOrNull { it.updated }?.let { exam ->
                val paper = pool.getValue(exam.paperId)
                val mode = ExamMode.fromName(exam.mode)
                val minutes = (mode.durationSec - exam.elapsed).coerceAtLeast(0)
                RecentPractice("exam_session/${paper.id}/${mode.name}", mode.title,
                    "${paper.shortPeriod} 第${paper.setNo}套 · 剩余 ${(minutes + 59) / 60} 分钟", exam.updated)
            }
            listOfNotNull(skills, timed).maxByOrNull { it.updated }
        }.distinctUntilChanged().flowOn(Dispatchers.IO)
    }
    fun days(level: Level) = dao.days(level)
    fun mistakeReasons(level: Level) = dao.observeMistakeReasons(level)
    fun wordGroupTags(level: Level) = dao.observeWordGroupTags(level)
    private val json = Json { ignoreUnknownKeys = true }
    val style = MutableStateFlow(loadReadingStyle())

    private fun loadReadingStyle(): ReadingStyle {
        val savedFace = prefs.getInt("face", SYSTEM_FACE)
        // Older versions also saved face 0 when only the ink or size changed.
        val selected = prefs.getBoolean("customCountdownFace", savedFace == 1)
        return ReadingStyle(
            face = if (selected && savedFace in faceOptions.indices) savedFace else SYSTEM_FACE,
            ink = prefs.getInt("ink", 0),
            size = prefs.getInt("size", 100),
            customCountdownFace = selected
        )
    }

    val notice = MutableStateFlow<String?>(null)
    val pending = MutableStateFlow<Archive?>(null)
    val skippedSections = MutableStateFlow<List<String>>(emptyList())
    val exportOptions = MutableStateFlow(BackupOptions())
    val restoreOptions = MutableStateFlow(BackupOptions())
    val busy = MutableStateFlow(false)

    fun setExportOptions(options: BackupOptions) {
        exportOptions.value = options
    }

    fun setRestoreOptions(options: BackupOptions) {
        restoreOptions.value = options
    }

    fun appearance(s: ReadingStyle) {
        prefs.edit().putInt("face", s.face).putInt("ink", s.ink).putInt("size", s.size)
            .putBoolean("customCountdownFace", s.customCountdownFace).apply()
        style.value = s
    }

    private fun capturePreferencesBackup(includeAddresses: Boolean): PreferencesBackup {
        val rs = loadReadingStyle()
        val vs = VoiceSourceStore(voicePrefs).load()
        return PreferencesBackup(
            style = repository.style().name,
            themeMode = repository.themeMode().name,
            accent = repository.accent().name,
            dailyGoal = repository.dailyGoal(),
            readingFace = rs.face,
            readingInk = rs.ink,
            readingSize = rs.size,
            customCountdownFace = rs.customCountdownFace,
            anonCompanionEnabled = planPrefs.getBoolean("anon_companion_enabled", true),
            randomOrderEnabled = repository.randomOrderEnabled(),
            onlinePronunciation = voicePrefs.getBoolean(EnglishSpeech.KEY_ONLINE_PRONUNCIATION, true),
            voiceSourceId = vs.selectedSourceId.takeIf { id -> builtInVoiceSources.any { it.id == id } ||
                (includeAddresses && vs.customSources.any { it.id == id && it.portable() }) },
            voiceAutoFallback = vs.autoFallback,
            customVoiceSources = vs.customSources.filter { includeAddresses && it.portable() }
        )
    }

    private fun captureAiNonSecretBackup(includeAddresses: Boolean): AiNonSecretBackup {
        val ai = repository.aiConfig().sanitized()
        // Explicit allowlist. Local credentials and provider profiles are deliberately excluded.
        return AiNonSecretBackup(
            separateProIds = true,
            customProviders = ai.customProviders.filter { includeAddresses && portableAddress(it.baseUrl) }.take(CUSTOM_PROVIDER_LIMIT),
            customModels = ai.customModels.entries.take(MODEL_GROUP_LIMIT).associate { it.toPair() },
            hiddenModels = ai.hiddenModels,
            modelOverrides = ai.modelOverrides,
            reasoningMode = ai.reasoningMode,
            explainMaxTokens = ai.explainMaxTokens,
            gradeMaxTokens = ai.gradeMaxTokens,
            autoContinueOnTruncate = ai.autoContinueOnTruncate,
            defaultTemperature = ai.defaultTemperature,
            defaultTopP = ai.defaultTopP,
            includeRubric = ai.includeRubric,
            includeReference = ai.includeReference,
            includeExplainPassage = ai.includeExplainPassage,
            includeExplainWrongParagraph = ai.includeExplainWrongParagraph,
            includeExplainHint = ai.includeExplainHint,
            includeExplainUserAnswer = ai.includeExplainUserAnswer,
            customGradeInstruction = ai.customGradeInstruction,
            customExplainInstruction = ai.customExplainInstruction,
            coaches = ai.coaches.map { it.name }.toSet(),
            coachNote = ai.coachNote
        )
    }

    internal suspend fun buildArchive(options: BackupOptions): Archive {
        val base = dao.export()
        return base.copy(
            skillDrafts = if (options.includeSkillDrafts) SkillDrafts.exportAll(skillDraftPrefs) else emptyMap(),
            skillDraftsIncluded = options.includeSkillDrafts,
            preferencesBackup = if (options.includePreferences) capturePreferencesBackup(options.includeServiceAddresses) else null,
            aiNonSecretBackup = if (options.includeAiNonSecret) captureAiNonSecretBackup(options.includeServiceAddresses) else null
        ).also { it.validate() }
    }

    internal suspend fun applyArchive(data: Archive, options: BackupOptions) {
        dao.restore(data)
        repository.rebuildPracticeProgress()
        if (options.includeSkillDrafts && data.hasSkillDrafts) {
            SkillDrafts.restoreAll(skillDraftPrefs, data.skillDrafts)
        }
        if (options.includePreferences) {
            data.preferencesBackup?.let { pref ->
                pref.style?.let { runCatching { repository.style(Style.valueOf(it)) } }
                pref.themeMode?.let { runCatching { repository.themeMode(ThemeMode.valueOf(it)) } }
                pref.accent?.let { runCatching { repository.accent(Accent.valueOf(it)) } }
                pref.dailyGoal?.let { repository.dailyGoal(it) }
                pref.anonCompanionEnabled?.let { planPrefs.edit().putBoolean("anon_companion_enabled", it).apply() }
                pref.randomOrderEnabled?.let { repository.setRandomOrderEnabled(it) }
                val curStyle = loadReadingStyle()
                appearance(
                    ReadingStyle(
                        face = (pref.readingFace ?: curStyle.face).coerceIn(0, faceOptions.lastIndex),
                        ink = (pref.readingInk ?: curStyle.ink).coerceIn(0, inkOptions.lastIndex),
                        size = (pref.readingSize ?: curStyle.size).coerceIn(85, 130),
                        customCountdownFace = pref.customCountdownFace ?: curStyle.customCountdownFace
                    )
                )
                pref.onlinePronunciation?.let {
                    voicePrefs.edit().putBoolean(EnglishSpeech.KEY_ONLINE_PRONUNCIATION, it).apply()
                }
                if (pref.voiceSourceId != null || pref.voiceAutoFallback != null || pref.customVoiceSources.isNotEmpty()) {
                    val store = VoiceSourceStore(voicePrefs)
                    val curVoice = store.load()
                    val portableBackupSources = if (options.includeServiceAddresses) {
                        pref.customVoiceSources.filter { it.portable() }
                    } else emptyList()
                    val preferredBackup = portableBackupSources.firstOrNull { it.id == pref.voiceSourceId }
                    val mergedSources = if (options.includeServiceAddresses) {
                        (listOfNotNull(preferredBackup) + curVoice.customSources + portableBackupSources)
                            .distinctBy { it.id }.take(MAX_CUSTOM_VOICE_SOURCES)
                    } else curVoice.customSources
                    val mergedSelectedId = pref.voiceSourceId?.takeIf { id ->
                        builtInVoiceSources.any { it.id == id } || mergedSources.any { it.id == id }
                    } ?: curVoice.selectedSourceId.takeIf { id ->
                        builtInVoiceSources.any { it.id == id } || mergedSources.any { it.id == id }
                    } ?: builtInVoiceSources.first().id
                    store.save(
                        VoiceSourceConfig(
                            selectedSourceId = mergedSelectedId,
                            autoFallback = pref.voiceAutoFallback ?: curVoice.autoFallback,
                            customSources = mergedSources
                        )
                    )
                }
            }
        }
        if (options.includeAiNonSecret) {
            data.aiNonSecretBackup?.let { ai ->
                val cur = repository.aiConfig()
                val restoredCoaches = ai.coaches.mapNotNull { name ->
                    CoachFeature.entries.firstOrNull { it.name == name }
                }.toSet()
                // Preserve local API keys, active endpoint, and saved provider key vaults untouched.
                repository.aiConfig(
                    cur.copy(
                        customProviders = if (options.includeServiceAddresses)
                            (cur.customProviders + ai.customProviders.filter { portableAddress(it.baseUrl) })
                                .distinctBy { it.id }.take(CUSTOM_PROVIDER_LIMIT) else cur.customProviders,
                        customModels = ai.customModels,
                        hiddenModels = ai.hiddenModels,
                        modelOverrides = ai.modelOverrides,
                        reasoningMode = ai.reasoningMode ?: cur.reasoningMode,
                        explainMaxTokens = ai.explainMaxTokens ?: cur.explainMaxTokens,
                        gradeMaxTokens = ai.gradeMaxTokens ?: cur.gradeMaxTokens,
                        autoContinueOnTruncate = ai.autoContinueOnTruncate ?: cur.autoContinueOnTruncate,
                        defaultTemperature = ai.defaultTemperature,
                        defaultTopP = ai.defaultTopP,
                        includeRubric = ai.includeRubric ?: cur.includeRubric,
                        includeReference = ai.includeReference ?: cur.includeReference,
                        includeExplainPassage = ai.includeExplainPassage ?: cur.includeExplainPassage,
                        includeExplainWrongParagraph = ai.includeExplainWrongParagraph ?: cur.includeExplainWrongParagraph,
                        includeExplainHint = ai.includeExplainHint ?: cur.includeExplainHint,
                        includeExplainUserAnswer = ai.includeExplainUserAnswer ?: cur.includeExplainUserAnswer,
                        customGradeInstruction = ai.customGradeInstruction ?: cur.customGradeInstruction,
                        customExplainInstruction = ai.customExplainInstruction ?: cur.customExplainInstruction,
                        coaches = restoredCoaches,
                        coachNote = ai.coachNote ?: cur.coachNote
                    ).withSeparateProPreferences(ai.separateProIds)
                )
            }
        }
    }

    private fun transfer(action: suspend () -> Unit) {
        if (!busy.compareAndSet(false, true)) return
        viewModelScope.launch {
            try { withContext(Dispatchers.IO) { action() } }
            catch (e: CancellationException) { throw e }
            catch (_: Exception) { notice.value = "操作失败，请检查备份文件、版本和储存空间。原学习记录已保留。" }
            finally { busy.value = false }
        }
    }

    fun export(uri: Uri, options: BackupOptions = exportOptions.value) = transfer {
        val archive = buildArchive(options)
        val payload = Json.encodeToString(archive)
        val data = payload.toByteArray()
        require(data.size <= MAX_SIZE)
        require(decodeBackup(payload).skipped.isEmpty())
        requireNotNull(resolver.openOutputStream(uri, "wt")).use { it.write(data) }
        notice.value = "已导出明文备份。未包含密钥字段和非常规地址，请妥善保管。"
    }

    fun read(uri: Uri) = transfer {
        val data = requireNotNull(resolver.openInputStream(uri)).buffered().use { input ->
            val out = java.io.ByteArrayOutputStream()
            val buffer = ByteArray(8192)
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                require(out.size() + count <= MAX_SIZE)
                out.write(buffer, 0, count)
            }
            out.toString("UTF-8")
        }
        val (parsed, skipped) = decodeBackup(data)
        skippedSections.value = skipped
        restoreOptions.value = BackupOptions(
            includeSkillDrafts = parsed.hasSkillDrafts,
            includePreferences = parsed.preferencesBackup != null,
            includeAiNonSecret = parsed.aiNonSecretBackup != null
        )
        pending.value = parsed
    }

    fun restore(onRestored: () -> Unit = {}) {
        val data = pending.value ?: return
        val opts = restoreOptions.value
        pending.value = null
        transfer {
            applyArchive(data, opts)
            withContext(Dispatchers.Main) { onRestored() }
            notice.value = "恢复完成，学习记录与所选偏好已更新。"
        }
    }

    fun review(mark: ReviewMark) = viewModelScope.launch { dao.review(mark) }
    fun recordMistakeReason(entry: MistakeReasonEntity) = viewModelScope.launch { dao.upsertMistakeReason(entry) }
    fun removeMistakeReason(recordKey: String) = viewModelScope.launch { dao.deleteMistakeReason(recordKey) }
    fun resolveWordMistakeReasons(level: Level, reason: MistakeReason, wordIds: List<Long>) {
        if (wordIds.isEmpty()) return
        viewModelScope.launch { dao.resolveWordMistakeReasons(level, reason, wordIds, System.currentTimeMillis()) }
    }
    fun resolveExtraMistakeReasons(level: Level, reason: MistakeReason) =
        viewModelScope.launch { dao.resolveExtraMistakeReasons(level, reason, System.currentTimeMillis()) }
    fun resolveExamMistakeReasons(paperId: String, questionNo: Int) =
        viewModelScope.launch { dao.resolveExamMistakeReasons(paperId, questionNo, System.currentTimeMillis()) }
    fun addWordGroupTag(wordId: Long, level: Level, groupName: String) {
        val clean = groupName.trim().take(20)
        if (clean.isEmpty()) return
        viewModelScope.launch { dao.upsertWordGroupTag(WordGroupTagEntity(wordId, level, clean, System.currentTimeMillis())) }
    }
    fun removeWordGroupTag(wordId: Long, groupName: String) =
        viewModelScope.launch { dao.removeWordGroupTag(wordId, groupName) }
    fun deleteWordGroup(level: Level, groupName: String) =
        viewModelScope.launch { dao.deleteGroup(level, groupName) }
    fun discard(id: String, mode: String) = viewModelScope.launch { dao.drop(id, mode) }
    fun keep(draft: ExamDraft, onSaved: () -> Unit = {}) = viewModelScope.launch {
        try {
            dao.keep(draft)
            onSaved()
        }
        catch (e: CancellationException) { throw e }
        catch (_: Exception) { notice.value = "暂存失败，请检查设备空间。" }
    }
    private companion object { const val MAX_SIZE = 24 * 1024 * 1024 }
}

private data class Quadruple<A, B, C, D>(val first: A, val second: B, val third: C, val fourth: D)
