package com.anonenglish.app.viewmodel

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.anonenglish.app.AnonApplication
import com.anonenglish.app.data.local.*
import com.anonenglish.app.ui.theme.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

class LibraryViewModel(app: Application) : AndroidViewModel(app) {
    private val prefs = app.getSharedPreferences("appearance", 0)
    private val dao = (app as AnonApplication).library
    private val resolver = app.contentResolver
    val drafts = dao.drafts()
    val marks = dao.marks()
    fun days(level: com.anonenglish.app.model.Level) = dao.days(level)
    fun mistakeReasons(level: com.anonenglish.app.model.Level) = dao.observeMistakeReasons(level)
    fun wordGroupTags(level: com.anonenglish.app.model.Level) = dao.observeWordGroupTags(level)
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
    val busy = MutableStateFlow(false)
    fun appearance(s: ReadingStyle) {
        prefs.edit().putInt("face", s.face).putInt("ink", s.ink).putInt("size", s.size)
            .putBoolean("customCountdownFace", s.customCountdownFace).apply()
        style.value = s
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
    fun export(uri: Uri) = transfer {
        val data = Json.encodeToString(dao.export()).toByteArray()
        require(data.size <= MAX_SIZE)
        requireNotNull(resolver.openOutputStream(uri, "wt")).use { it.write(data) }
        notice.value = "学习记录已导出，请妥善保管文件。"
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
        pending.value = json.decodeFromString<Archive>(data).also { it.validate() }
    }
    fun restore() {
        val data = pending.value ?: return
        pending.value = null
        transfer { dao.restore(data); notice.value = "恢复完成，学习记录已更新。" }
    }
    fun review(mark: ReviewMark) = viewModelScope.launch { dao.review(mark) }
    fun recordMistakeReason(entry: MistakeReasonEntity) = viewModelScope.launch { dao.upsertMistakeReason(entry) }
    fun removeMistakeReason(recordKey: String) = viewModelScope.launch { dao.deleteMistakeReason(recordKey) }
    fun resolveWordMistakeReasons(level: com.anonenglish.app.model.Level, reason: MistakeReason, wordIds: List<Long>) {
        if (wordIds.isEmpty()) return
        viewModelScope.launch { dao.resolveWordMistakeReasons(level, reason, wordIds, System.currentTimeMillis()) }
    }
    fun resolveExtraMistakeReasons(level: com.anonenglish.app.model.Level, reason: MistakeReason) =
        viewModelScope.launch { dao.resolveExtraMistakeReasons(level, reason, System.currentTimeMillis()) }
    fun resolveExamMistakeReasons(paperId: String, questionNo: Int) =
        viewModelScope.launch { dao.resolveExamMistakeReasons(paperId, questionNo, System.currentTimeMillis()) }
    fun addWordGroupTag(wordId: Long, level: com.anonenglish.app.model.Level, groupName: String) {
        val clean = groupName.trim().take(20)
        if (clean.isEmpty()) return
        viewModelScope.launch { dao.upsertWordGroupTag(WordGroupTagEntity(wordId, level, clean, System.currentTimeMillis())) }
    }
    fun removeWordGroupTag(wordId: Long, groupName: String) =
        viewModelScope.launch { dao.removeWordGroupTag(wordId, groupName) }
    fun deleteWordGroup(level: com.anonenglish.app.model.Level, groupName: String) =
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
