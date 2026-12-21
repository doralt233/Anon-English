package com.anonenglish.app.updater

import android.content.Context

class UpdatePrefs(context: Context) {
    private val prefs = context.getSharedPreferences("app_updater_prefs", Context.MODE_PRIVATE)

    companion object {
        private const val KEY_SKIPPED_VERSION = "skipped_version"
        private const val KEY_LAST_AUTO_CHECK_MS = "last_auto_check_ms"
        private const val KEY_AUTO_CHECK_ENABLED = "auto_check_enabled"
        const val AUTO_CHECK_COOLDOWN_MS = 6L * 60L * 60L * 1000L
    }

    var autoCheckEnabled: Boolean
        get() = prefs.getBoolean(KEY_AUTO_CHECK_ENABLED, true)
        set(value) {
            prefs.edit().putBoolean(KEY_AUTO_CHECK_ENABLED, value).apply()
        }

    var skippedVersion: String?
        get() = prefs.getString(KEY_SKIPPED_VERSION, null)
            ?.takeIf { it.isNotBlank() }
            ?.let(VersionUtils::normalizeVersion)
        set(value) {
            prefs.edit().apply {
                if (value.isNullOrBlank()) remove(KEY_SKIPPED_VERSION)
                else putString(KEY_SKIPPED_VERSION, VersionUtils.normalizeVersion(value))
            }.apply()
        }

    fun isAutoCheckDue(nowMs: Long = System.currentTimeMillis()): Boolean {
        if (!autoCheckEnabled) return false
        val last = prefs.getLong(KEY_LAST_AUTO_CHECK_MS, 0L)
        return last <= 0L || nowMs - last >= AUTO_CHECK_COOLDOWN_MS
    }

    fun markAutoCheckDone(nowMs: Long = System.currentTimeMillis()) {
        prefs.edit().putLong(KEY_LAST_AUTO_CHECK_MS, nowMs).apply()
    }
}
