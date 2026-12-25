package com.anonenglish.app.data

import android.content.SharedPreferences
import com.anonenglish.app.model.ChoiceQuestion
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/** Separate from scored exams. Each change updates memory immediately and queues a disk write. */
internal class SkillDrafts(private val prefs: SharedPreferences, level: String, kind: String) {
    private val prefix = "$level/$kind/"
    private val recent = prefix + "recent"

    fun resumeIndex(keys: List<String>, fallback: Int): Int =
        keys.indexOf(prefs.getString(recent, null)).takeIf { it >= 0 } ?: fallback

    fun hasDraft(key: String) = prefs.contains(prefix + "answers/" + key)

    fun read(key: String, questions: List<ChoiceQuestion>): Map<Int, String> {
        val raw = prefs.getString(prefix + "answers/" + key, null) ?: return emptyMap()
        return runCatching { Json.decodeFromString<Map<Int, String>>(raw) }.getOrNull()
            .orEmpty().filter { (no, value) ->
                questions.any { it.no == no && it.options.any { option -> option.key == value } }
            }
    }

    fun save(key: String, answers: Map<Int, String>) {
        val field = prefix + "answers/" + key
        val edit = prefs.edit()
        if (answers.isEmpty()) {
            edit.remove(field)
            if (prefs.getString(recent, null) == key) edit.remove(recent)
        } else {
            edit.putString(field, Json.encodeToString(answers)).putString(recent, key)
        }
        edit.apply()
    }

    companion object {
        private val validKeyRegex = Regex("^(CET4|CET6)/(reading|listening)/(recent|answers/[A-Za-z0-9_#-]{1,64})$")

        fun isValidDraftKey(key: String): Boolean = validKeyRegex.matches(key)

        fun exportAll(prefs: SharedPreferences): Map<String, String> = buildMap {
            for ((k, v) in prefs.all) {
                if (v is String && isValidDraftKey(k) && v.length <= 8192) {
                    put(k, v)
                }
            }
        }

        fun restoreAll(prefs: SharedPreferences, entries: Map<String, String>) {
            val edit = prefs.edit().clear()
            for ((k, v) in entries) {
                if (isValidDraftKey(k) && v.length <= 8192) {
                    edit.putString(k, v)
                }
            }
            edit.apply()
        }
    }
}
