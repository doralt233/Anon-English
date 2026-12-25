package com.anonenglish.app.viewmodel

import android.app.Application
import android.content.Context
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.anonenglish.app.AnonApplication
import com.anonenglish.app.data.SkillDrafts
import com.anonenglish.app.data.local.*
import com.anonenglish.app.model.*
import com.anonenglish.app.ui.EnglishSpeech
import com.anonenglish.app.ui.theme.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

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

    private fun capturePreferencesBackup(): PreferencesBackup {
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
            voiceSourceId = vs.selectedSourceId,
            voiceAutoFallback = vs.autoFallback,
            customVoiceSources = vs.customSources
        )
    }

    private fun captureAiNonSecretBackup(): AiNonSecretBackup {
        val ai = repository.aiConfig()
        // Explicitly strip apiKey and savedProviders so no secret ever leaves the device.
        return AiNonSecretBackup(
            customProviders = ai.customProviders,
            customModels = ai.customModels,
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
            preferencesBackup = if (options.includePreferences) capturePreferencesBackup() else null,
            aiNonSecretBackup = if (options.includeAiNonSecret) captureAiNonSecretBackup() else null
        )
    }

    internal suspend fun applyArchive(data: Archive, options: BackupOptions) {
        dao.restore(data)
        if (options.includeSkillDrafts && data.skillDrafts.isNotEmpty()) {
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
                    store.save(
                        VoiceSourceConfig(
                            selectedSourceId = pref.voiceSourceId ?: curVoice.selectedSourceId,
                            autoFallback = pref.voiceAutoFallback ?: curVoice.autoFallback,
                            customSources = pref.customVoiceSources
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
                        customProviders = ai.customProviders,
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
                    )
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
        val data = Json.encodeToString(archive).toByteArray()
        require(data.size <= MAX_SIZE)
        requireNotNull(resolver.openOutputStream(uri, "wt")).use { it.write(data) }
        notice.value = "学习记录已导出（不含任何 API 密钥），请妥善保管文件。"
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
        val parsed = json.decodeFromString<Archive>(data).also { it.validate() }
        restoreOptions.value = BackupOptions(
            includeSkillDrafts = parsed.skillDrafts.isNotEmpty(),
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
