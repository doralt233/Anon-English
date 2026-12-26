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

    fun hasDraft(key: String): Boolean {
        val raw = prefs.getString(prefix + "answers/" + key, null) ?: return false
        return isValidEntry(prefix + "answers/" + key, raw)
    }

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
        val stamp = prefix + "updated/" + key
        if (answers.isEmpty()) {
            edit.remove(field).remove(stamp)
            if (prefs.getString(recent, null) == key) edit.remove(recent)
        } else {
            edit.putString(field, Json.encodeToString(answers)).putString(recent, key)
                .putString(stamp, System.currentTimeMillis().toString())
        }
        edit.apply()
    }

    companion object {
        private val validReadingKeyRegex = Regex("^(CET4|CET6)/reading/(recent|(?:answers|updated)/[A-Za-z0-9_-]{1,60}#[0-9]{1,2})$")
        private val validListeningKeyRegex = Regex("^(CET4|CET6)/listening/(recent|(?:answers|updated)/[A-Za-z0-9_-]{1,64})$")
        private val validReadingRecentRegex = Regex("^[A-Za-z0-9_-]{1,60}#[0-9]{1,2}$")
        private val validListeningRecentRegex = Regex("^[A-Za-z0-9_-]{1,64}$")

        fun isValidDraftKey(key: String): Boolean =
            validReadingKeyRegex.matches(key) || validListeningKeyRegex.matches(key)

        fun isValidEntry(key: String, value: String): Boolean {
            if (!isValidDraftKey(key) || value.length > 8192) return false
            if ("/updated/" in key) return (value.toLongOrNull() ?: -1) >= 0
            if (key.endsWith("/recent")) {
                return if ("/reading/" in key) validReadingRecentRegex.matches(value)
                else validListeningRecentRegex.matches(value)
            }
            val range = if ("/reading/" in key) 46..55 else 1..25
            return runCatching {
                val parsed = Json.decodeFromString<Map<Int, String>>(value)
                parsed.isNotEmpty() && parsed.all { (no, option) ->
                    no in range && option.length == 1 && option.first() in 'A'..'D'
                }
            }.getOrDefault(false)
        }

        fun exportAll(prefs: SharedPreferences): Map<String, String> = buildMap {
            for ((k, v) in prefs.all) {
                if (v is String && isValidEntry(k, v)) {
                    put(k, v)
                }
            }
        }

        fun restoreAll(prefs: SharedPreferences, entries: Map<String, String>) {
            val edit = prefs.edit().clear()
            for ((k, v) in entries) {
                if (isValidEntry(k, v)) {
                    edit.putString(k, v)
                }
            }
            edit.apply()
        }
    }
}
