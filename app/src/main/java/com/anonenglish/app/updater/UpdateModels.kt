package com.anonenglish.app.updater

data class ReleaseInfo(
    val version: String,
    val name: String,
    val body: String,
    val htmlUrl: String,
    val apkUrl: String? = null,
    val apkMirrors: List<String> = emptyList(),
    val apkSha256: String? = null,
    val apkName: String? = null,
    val apkSizeBytes: Long? = null,
    val publishedAt: String? = null,
)

enum class UpdateSource { MIRROR, RAW, FASTLY, CDN, API }

sealed interface UpdateCheckResult {
    data class UpdateAvailable(
        val release: ReleaseInfo,
        val source: UpdateSource,
    ) : UpdateCheckResult

    data class UpToDate(
        val currentVersion: String,
        val latestVersion: String,
        val source: UpdateSource,
    ) : UpdateCheckResult

    data class Error(val message: String) : UpdateCheckResult
}

enum class DownloadStage { CONNECTING, DOWNLOADING, VERIFYING }

sealed interface UpdateDownloadState {
    data object Idle : UpdateDownloadState

    data class Running(
        val progress: Int, // 0..100, -1 indicates unknown total size
        val downloadedBytes: Long,
        val totalBytes: Long,
        val sourceLabel: String,
        val attempt: Int,
        val totalAttempts: Int,
        val stage: DownloadStage,
    ) : UpdateDownloadState

    data class PermissionRequired(
        val apkFilePath: String,
        val verifiedSha256: Boolean,
    ) : UpdateDownloadState

    data class ReadyToInstall(
        val apkFilePath: String,
        val verifiedSha256: Boolean,
        val usedUrl: String,
    ) : UpdateDownloadState

    data class Failed(
        val message: String,
        val fallbackUrl: String?,
    ) : UpdateDownloadState
}

object VersionUtils {
    private val SHA256_REGEX = Regex("^[0-9a-f]{64}$")

    fun normalizeVersion(raw: String?): String {
        val trimmed = raw?.trim().orEmpty()
        if (trimmed.isEmpty()) return ""
        return if (trimmed.startsWith("v", ignoreCase = true)) {
            "v${trimmed.substring(1)}"
        } else {
            "v$trimmed"
        }
    }

    /** Preserves three-part semver style (e.g. v1.0.0) matching GitHub tags. */
    fun formatDisplayVersion(raw: String?): String = normalizeVersion(raw)

    fun normalizeSha256(raw: String?): String? {
        val cleaned = raw?.trim()?.lowercase().orEmpty()
        return cleaned.takeIf { SHA256_REGEX.matches(it) }
    }

    private fun parseParts(raw: String): List<Int> {
        val core = raw.trim()
            .removePrefix("v")
            .removePrefix("V")
            .substringBefore('-')
            .substringBefore('+')
        return core.split('.').map { it.toIntOrNull() ?: 0 }
    }

    /** Returns 1 if a > b, -1 if a < b, 0 if equal. */
    fun compareVersions(a: String, b: String): Int {
        val pa = parseParts(a)
        val pb = parseParts(b)
        val len = maxOf(pa.size, pb.size)
        for (i in 0 until len) {
            val na = pa.getOrElse(i) { 0 }
            val nb = pb.getOrElse(i) { 0 }
            if (na != nb) return na.compareTo(nb)
        }
        return 0
    }

    fun shouldPromptUpdate(
        latestVersion: String,
        currentVersion: String,
        skippedVersion: String?,
        isManual: Boolean,
    ): Boolean {
        if (compareVersions(latestVersion, currentVersion) <= 0) return false
        if (!isManual && !skippedVersion.isNullOrBlank() &&
            compareVersions(latestVersion, skippedVersion) <= 0
        ) {
            return false
        }
        return true
    }
}
