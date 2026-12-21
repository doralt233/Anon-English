package com.anonenglish.app.viewmodel

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.anonenglish.app.data.WritingRepository
import com.anonenglish.app.data.remote.WritingFailure
import com.anonenglish.app.data.writingPrompts
import com.anonenglish.app.model.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.io.IOException

data class WritingState(
    val selected: Int, val draft: String, val submitting: Boolean = false,
    val report: ReviewReport? = null, val error: String? = null,
    val usedOnlineAi: Boolean = false, val usedModel: String = ""
) {
    val prompt get() = writingPrompts[selected]
    val count = wordCount(draft)
    val canSubmit = count > 0 && !submitting && draft.length <= MAX_DRAFT && report == null
}

class WritingViewModel(private val saved: SavedStateHandle) : ViewModel() {
    private fun load(index: Int) = WritingState(index, saved["draft$index"] ?: "")
    private val current = MutableStateFlow(load(saved["selected"] ?: 0))
    val state = current.asStateFlow()

    fun select(index: Int) {
        if (current.value.submitting || index == current.value.selected) return
        saved["selected"] = index
        current.value = load(index)
    }

    fun edit(text: String) {
        val old = current.value
        if (old.submitting) return
        saved["draft${old.selected}"] = text
        current.value = old.copy(draft = text, error = null, report = null)
    }

    fun backToDraft() { current.value = current.value.copy(report = null) }

    fun submit(aiConfig: AiConfig = AiConfig(), override: GradePayloadOverride? = null) {
        val form = current.value
        if (!form.canSubmit) return
        val clean = aiConfig.sanitized()
        val repository = WritingRepository(clean, override)
        current.value = form.copy(submitting = true, error = null)
        viewModelScope.launch {
            current.value = try {
                form.copy(
                    report = repository.grade(form.prompt, form.draft),
                    error = null,
                    usedOnlineAi = !repository.mock,
                    usedModel = if (!repository.mock) clean.model else ""
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                form.copy(error = when (e) {
                    is WritingFailure -> e.messageForUser
                    is IOException -> "网络连接失败，请稍后重试。草稿已保留。"
                    else -> "批改结果格式异常，请重试或检查所选模型。草稿已保留。"
                })
            }
        }
    }
}
