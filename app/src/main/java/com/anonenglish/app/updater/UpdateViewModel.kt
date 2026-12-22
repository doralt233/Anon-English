package com.anonenglish.app.updater

import android.app.Application
import android.os.Build
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File

data class UpdateUiState(
    val currentVersion: String,
    val releasesPageUrl: String,
    val autoCheckEnabled: Boolean = true,
    val checking: Boolean = false,
    val statusText: String? = null,
    val statusIsError: Boolean = false,
    val promptRelease: ReleaseInfo? = null,
    val promptWasSkipped: Boolean = false,
    val downloadState: UpdateDownloadState = UpdateDownloadState.Idle,
)

class UpdateViewModel internal constructor(
    application: Application,
    private val updater: GithubUpdater,
    private val prefs: UpdatePrefs,
) : AndroidViewModel(application) {
    constructor(application: Application) : this(
        application = application,
        updater = GithubUpdater(application.applicationContext),
        prefs = UpdatePrefs(application.applicationContext),
    )

    private val _uiState = MutableStateFlow(
        UpdateUiState(
            currentVersion = updater.currentVersion,
            releasesPageUrl = updater.releasesPageUrl,
            autoCheckEnabled = prefs.autoCheckEnabled,
        )
    )
    val uiState: StateFlow<UpdateUiState> = _uiState.asStateFlow()

    private var checkJob: Job? = null
    private var downloadJob: Job? = null

    fun setAutoCheckEnabled(enabled: Boolean) {
        prefs.autoCheckEnabled = enabled
        _uiState.update { it.copy(autoCheckEnabled = enabled) }
    }

    /** Silent cold-start check with 6-hour cooldown. Never disrupts offline users or tests. */
    fun checkSilentlyIfDue() {
        if (Build.FINGERPRINT.equals("robolectric", ignoreCase = true)) return
        if (!prefs.isAutoCheckDue()) return
        if (checkJob?.isActive == true || downloadJob?.isActive == true) return
        checkJob = viewModelScope.launch {
            val result = updater.checkForUpdates()
            if (result !is UpdateCheckResult.Error) {
                prefs.markAutoCheckDone()
            }
            if (result is UpdateCheckResult.UpdateAvailable) {
                val skipped = prefs.skippedVersion
                if (VersionUtils.shouldPromptUpdate(
                        latestVersion = result.release.version,
                        currentVersion = updater.currentVersion,
                        skippedVersion = skipped,
                        isManual = false,
                    )
                ) {
                    _uiState.update {
                        it.copy(
                            promptRelease = result.release,
                            promptWasSkipped = false,
                            downloadState = UpdateDownloadState.Idle,
                        )
                    }
                }
            }
        }
    }

    /** Manual check initiated from Settings: bypasses cooldown and skippedVersion filter. */
    fun checkManually() {
        if (checkJob?.isActive == true) return
        _uiState.update { it.copy(checking = true, statusText = "正在检查更新…", statusIsError = false) }
        checkJob = viewModelScope.launch {
            try {
                when (val result = updater.checkForUpdates()) {
                    is UpdateCheckResult.UpdateAvailable -> {
                        prefs.markAutoCheckDone()
                        val wasSkipped = prefs.skippedVersion?.let {
                            VersionUtils.compareVersions(result.release.version, it) <= 0
                        } == true
                        _uiState.update {
                            it.copy(
                                checking = false,
                                statusText = "发现新版本 ${result.release.version}",
                                statusIsError = false,
                                promptRelease = result.release,
                                promptWasSkipped = wasSkipped,
                                downloadState = if (downloadJob?.isActive == true) it.downloadState else UpdateDownloadState.Idle,
                            )
                        }
                    }
                    is UpdateCheckResult.UpToDate -> {
                        prefs.markAutoCheckDone()
                        _uiState.update {
                            it.copy(
                                checking = false,
                                statusText = "当前已是最新版本（${result.currentVersion}）",
                                statusIsError = false,
                            )
                        }
                    }
                    is UpdateCheckResult.Error -> {
                        _uiState.update {
                            it.copy(
                                checking = false,
                                statusText = result.message,
                                statusIsError = true,
                            )
                        }
                    }
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Exception) {
                _uiState.update {
                    it.copy(
                        checking = false,
                        statusText = "检查更新失败，请稍后再试或前往发布页",
                        statusIsError = true,
                    )
                }
            }
        }
    }

    fun startDownload() {
        val release = _uiState.value.promptRelease ?: return
        if (downloadJob?.isActive == true) return
        downloadJob = viewModelScope.launch {
            try {
                updater.downloadAndInstall(release) { dlState ->
                    _uiState.update { it.copy(downloadState = dlState) }
                }
            } catch (ce: CancellationException) {
                _uiState.update { it.copy(downloadState = UpdateDownloadState.Idle) }
                throw ce
            }
        }
    }

    fun cancelDownload() {
        downloadJob?.cancel()
        downloadJob = null
        _uiState.update { it.copy(downloadState = UpdateDownloadState.Idle) }
    }

    fun retryInstallAfterPermission() {
        val path = when (val s = _uiState.value.downloadState) {
            is UpdateDownloadState.PermissionRequired -> s.apkFilePath
            is UpdateDownloadState.ReadyToInstall -> s.apkFilePath
            else -> return
        }
        val verified = when (val s = _uiState.value.downloadState) {
            is UpdateDownloadState.PermissionRequired -> s.verifiedSha256
            is UpdateDownloadState.ReadyToInstall -> s.verifiedSha256
            else -> false
        }
        if (downloadJob?.isActive == true) return
        downloadJob = viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            val file = File(path)
            try {
                val res = updater.launchInstaller(file)
                _uiState.update {
                    it.copy(
                        downloadState = if (res == GithubUpdater.InstallLaunchResult.PERMISSION_REQUIRED) {
                            UpdateDownloadState.PermissionRequired(path, verified)
                        } else {
                            UpdateDownloadState.ReadyToInstall(path, verified, usedUrl = "")
                        }
                    )
                }
            } catch (e: Exception) {
                val fallback = _uiState.value.promptRelease?.let { updater.buildApkCandidateUrls(it).firstOrNull() ?: it.htmlUrl }
                _uiState.update {
                    it.copy(downloadState = UpdateDownloadState.Failed(e.message ?: "无法调起安装器", fallback))
                }
            }
        }
    }

    fun skipCurrentPromptVersion() {
        val release = _uiState.value.promptRelease ?: return
        prefs.skippedVersion = release.version
        dismissDialog()
    }

    fun dismissDialog() {
        if (downloadJob?.isActive == true) return
        _uiState.update {
            it.copy(
                promptRelease = null,
                promptWasSkipped = false,
                downloadState = UpdateDownloadState.Idle,
            )
        }
    }

    fun preferredBrowserUrl(release: ReleaseInfo): String =
        updater.buildApkCandidateUrls(release).firstOrNull() ?: release.htmlUrl
}
