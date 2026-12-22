package com.anonenglish.app.updater

import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import com.anonenglish.app.BuildConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.Closeable
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.util.Locale

internal data class HttpTextResponse(
    val status: Int,
    val body: String? = null,
    val timedOut: Boolean = false,
) {
    val isSuccess: Boolean get() = status in 200..299
}

internal class OpenedDownloadStream(
    val inputStream: InputStream,
    val contentLength: Long,
    private val closer: () -> Unit,
) : Closeable {
    override fun close() = closer()
}

class GithubUpdater internal constructor(
    private val context: Context,
    private val owner: String = DEFAULT_OWNER,
    private val repo: String = DEFAULT_REPO,
    private val branch: String = DEFAULT_BRANCH,
    private val appName: String = DEFAULT_APP_NAME,
    private val currentVersionRaw: String = BuildConfig.VERSION_NAME,
    private val networkChecker: (() -> Boolean)? = null,
    private val textFetcher: (suspend (url: String, timeoutMs: Int, accept: String) -> HttpTextResponse)? = null,
    private val streamOpener: (suspend (url: String) -> OpenedDownloadStream)? = null,
    private val installerInvoker: ((File) -> InstallLaunchResult)? = null,
) {
    constructor(
        context: Context,
        owner: String = DEFAULT_OWNER,
        repo: String = DEFAULT_REPO,
        branch: String = DEFAULT_BRANCH,
        appName: String = DEFAULT_APP_NAME,
        currentVersionRaw: String = BuildConfig.VERSION_NAME,
    ) : this(
        context = context,
        owner = owner,
        repo = repo,
        branch = branch,
        appName = appName,
        currentVersionRaw = currentVersionRaw,
        networkChecker = null,
        textFetcher = null,
        streamOpener = null,
        installerInvoker = null,
    )

    companion object {
        const val DEFAULT_OWNER = "doralt233"
        const val DEFAULT_REPO = "Anon-English"
        const val DEFAULT_BRANCH = "main"
        const val DEFAULT_APP_NAME = "AnonEnglish"

        private const val MAX_REDIRECTS = 6
        private const val CHECK_TIMEOUT_MS = 5_000
        private const val DOWNLOAD_CONNECT_TIMEOUT_MS = 10_000
        private const val DOWNLOAD_READ_TIMEOUT_MS = 20_000
        private const val MAX_MANIFEST_BYTES = 256 * 1024

        val DEFAULT_MIRROR_PREFIXES = listOf(
            "https://gh-proxy.org/",
            "https://edgeone.gh-proxy.org/",
            "https://ghproxy.vip/",
            "https://wget.la/",
        )
    }

    private val rawVersionUrl =
        "https://raw.githubusercontent.com/$owner/$repo/$branch/version.json"
    private val fastlyCdnUrl =
        "https://fastly.jsdelivr.net/gh/$owner/$repo@$branch/version.json"
    private val jsdelivrCdnUrl =
        "https://cdn.jsdelivr.net/gh/$owner/$repo@$branch/version.json"
    private val latestApiUrl =
        "https://api.github.com/repos/$owner/$repo/releases/latest"
    val releasesPageUrl: String =
        "https://github.com/$owner/$repo/releases"

    private val userAgent =
        "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 Chrome/126.0 Mobile Safari/537.36 $appName/$currentVersionRaw"

    val currentVersion: String = VersionUtils.formatDisplayVersion(currentVersionRaw)

    fun isNetworkAvailable(): Boolean {
        networkChecker?.let { return it() }
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            ?: return true
        val network = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(network) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }

    /**
     * Two-wave concurrent version check:
     * Wave 1 probes low-cache mirrors + raw.githubusercontent.com concurrently and picks the highest semver.
     * Wave 2 runs only if all Wave 1 sources fail, falling back to jsDelivr CDN + GitHub Releases API.
     */
    suspend fun checkForUpdates(timeoutMs: Int = CHECK_TIMEOUT_MS): UpdateCheckResult =
        withContext(Dispatchers.IO) {
            if (!isNetworkAvailable()) {
                return@withContext UpdateCheckResult.Error("当前处于离线状态，无法连接更新服务")
            }

            val bust = "?t=${System.currentTimeMillis()}"
            val wave1Sources = listOf(
                "https://gh-proxy.org/$rawVersionUrl$bust" to UpdateSource.MIRROR,
                "https://edgeone.gh-proxy.org/$rawVersionUrl$bust" to UpdateSource.MIRROR,
                "https://wget.la/$rawVersionUrl$bust" to UpdateSource.MIRROR,
                "https://ghproxy.vip/$rawVersionUrl$bust" to UpdateSource.MIRROR,
                "$rawVersionUrl$bust" to UpdateSource.RAW,
            )

            val wave1Best = probeStaticWave(wave1Sources, timeoutMs)
            if (wave1Best != null) {
                return@withContext buildCheckResult(wave1Best.first, wave1Best.second)
            }

            val wave2Sources = listOf(
                "$fastlyCdnUrl$bust" to UpdateSource.FASTLY,
                "$jsdelivrCdnUrl$bust" to UpdateSource.CDN,
            )

            val (wave2Static, apiRes) = coroutineScope {
                val staticDeferred = async { probeStaticWave(wave2Sources, timeoutMs) }
                val apiDeferred = async {
                    fetchText(
                        url = latestApiUrl,
                        timeoutMs = timeoutMs,
                        accept = "application/vnd.github+json",
                    )
                }
                staticDeferred.await() to apiDeferred.await()
            }

            val wave2Candidates = mutableListOf<Pair<ReleaseInfo, UpdateSource>>()
            if (wave2Static != null) wave2Candidates += wave2Static
            if (apiRes.isSuccess && !apiRes.body.isNullOrBlank()) {
                parseGithubReleaseApi(apiRes.body)?.let {
                    wave2Candidates += it to UpdateSource.API
                }
            }

            val wave2Best = pickHighest(wave2Candidates)
            if (wave2Best != null) {
                return@withContext buildCheckResult(wave2Best.first, wave2Best.second)
            }

            when {
                apiRes.status == 403 || apiRes.status == 429 ->
                    UpdateCheckResult.Error("当前出口网络访问 GitHub 受限，请稍后再试或前往发布页")
                apiRes.timedOut ->
                    UpdateCheckResult.Error("连接更新源超时，请稍后再试或前往发布页")
                else ->
                    UpdateCheckResult.Error("无法连接更新源，请检查网络或前往 GitHub 发布页")
            }
        }

    fun buildApkCandidateUrls(release: ReleaseInfo): List<String> {
        val origin = release.apkUrl?.trim().orEmpty()
        val result = LinkedHashSet<String>()

        fun addIfHttp(url: String) {
            val trimmed = url.trim()
            if (trimmed.startsWith("http://") || trimmed.startsWith("https://")) {
                result.add(trimmed)
            }
        }

        if (release.apkMirrors.isNotEmpty()) {
            for (entry in release.apkMirrors) {
                val trimmed = entry.trim()
                if (trimmed.endsWith(".apk", ignoreCase = true) ||
                    (origin.isNotEmpty() && trimmed.contains(origin))
                ) {
                    addIfHttp(trimmed)
                } else if (origin.isNotEmpty()) {
                    val prefix = if (trimmed.endsWith("/")) trimmed else "$trimmed/"
                    addIfHttp("$prefix$origin")
                }
            }
        } else if (origin.isNotEmpty() && isGithubHost(origin)) {
            for (prefix in DEFAULT_MIRROR_PREFIXES) {
                addIfHttp("$prefix$origin")
            }
        }

        if (origin.isNotEmpty()) {
            addIfHttp(origin)
        }
        return result.toList()
    }

    fun getSourceLabel(url: String?): String {
        if (url.isNullOrBlank()) return "默认线路"
        return try {
            val host = URI(url).host?.lowercase(Locale.ROOT).orEmpty()
            when {
                host == "gh-proxy.org" -> "加速线路 (gh-proxy)"
                host == "edgeone.gh-proxy.org" -> "加速线路 (EdgeOne)"
                host == "ghproxy.vip" -> "加速线路 (ghproxy.vip)"
                host == "wget.la" -> "加速线路 (wget.la)"
                host == "github.com" || host.endsWith(".githubusercontent.com") -> "GitHub 官方直连"
                host.isNotEmpty() -> "镜像线路 ($host)"
                else -> "默认线路"
            }
        } catch (_: Exception) {
            "默认线路"
        }
    }

    /**
     * Downloads APK across candidate mirrors with streaming PK magic + SHA-256 verification.
     * Supports immediate coroutine cancellation with .part cleanup.
     */
    suspend fun downloadAndInstall(
        release: ReleaseInfo,
        onState: (UpdateDownloadState) -> Unit,
    ): UpdateDownloadState = withContext(Dispatchers.IO) {
        val candidates = buildApkCandidateUrls(release)
        if (candidates.isEmpty()) {
            val failed = UpdateDownloadState.Failed("未找到有效的安装包下载地址", release.htmlUrl)
            onState(failed)
            return@withContext failed
        }

        val expectedSha256 = VersionUtils.normalizeSha256(release.apkSha256)
        val targetFile = resolveUpdateFile(release.apkName ?: "$appName-${release.version}.apk")
        val tempFile = File(targetFile.parentFile, "${targetFile.name}.part")
        cleanupOldUpdates(targetFile.parentFile, keep = tempFile)

        var lastError: Exception? = null
        var usedUrl: String? = null

        for ((index, url) in candidates.withIndex()) {
            ensureActive()
            val attempt = index + 1
            val label = getSourceLabel(url)
            try {
                downloadSingleUrl(
                    sourceUrl = url,
                    tempFile = tempFile,
                    expectedSha256 = expectedSha256,
                    sourceLabel = label,
                    attempt = attempt,
                    totalAttempts = candidates.size,
                    onState = onState,
                )
                usedUrl = url
                break
            } catch (ce: CancellationException) {
                tempFile.delete()
                onState(UpdateDownloadState.Idle)
                throw ce
            } catch (e: Exception) {
                tempFile.delete()
                lastError = e
            }
        }

        if (usedUrl == null) {
            val msg = lastError?.message ?: "所有下载线路均失败，请改用浏览器下载"
            val failed = UpdateDownloadState.Failed(msg, candidates.firstOrNull() ?: release.htmlUrl)
            onState(failed)
            return@withContext failed
        }

        if (targetFile.exists()) targetFile.delete()
        if (!tempFile.renameTo(targetFile)) {
            tempFile.delete()
            val failed = UpdateDownloadState.Failed("保存安装包失败，请检查存储空间", candidates.firstOrNull())
            onState(failed)
            return@withContext failed
        }

        val installOutcome = try {
            invokeInstaller(targetFile)
        } catch (e: Exception) {
            val failed = UpdateDownloadState.Failed(
                e.message ?: "无法调起系统安装器，请稍后重试或改用浏览器安装",
                candidates.firstOrNull() ?: release.htmlUrl,
            )
            onState(failed)
            return@withContext failed
        }
        val finalState = if (installOutcome == InstallLaunchResult.PERMISSION_REQUIRED) {
            UpdateDownloadState.PermissionRequired(
                apkFilePath = targetFile.absolutePath,
                verifiedSha256 = expectedSha256 != null,
            )
        } else {
            UpdateDownloadState.ReadyToInstall(
                apkFilePath = targetFile.absolutePath,
                verifiedSha256 = expectedSha256 != null,
                usedUrl = usedUrl,
            )
        }
        onState(finalState)
        finalState
    }

    enum class InstallLaunchResult { INSTALLING, PERMISSION_REQUIRED }

    private fun invokeInstaller(apkFile: File): InstallLaunchResult =
        installerInvoker?.invoke(apkFile) ?: launchInstaller(apkFile)

    @Suppress("DEPRECATION")
    fun launchInstaller(apkFile: File): InstallLaunchResult {
        require(isValidApkZip(apkFile)) { "安装包不存在或已损坏，请重新下载" }
        val pm = context.packageManager
        val flags = android.content.pm.PackageManager.GET_SIGNATURES
        val archive = pm.getPackageArchiveInfo(apkFile.absolutePath, flags)
        require(archive != null && archive.packageName == context.packageName) {
            "安装包损坏或应用名称不匹配，请重新下载。"
        }
        val installed = pm.getPackageInfo(context.packageName, flags)
        val signatures = installed.signatures.orEmpty().toSet()
        require(signatures.isNotEmpty() && signatures == archive.signatures.orEmpty().toSet()) {
            "安装包与当前版本签名不同，不能直接覆盖。请保留原应用并先导出学习备份。"
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
            !context.packageManager.canRequestPackageInstalls()
        ) {
            val permIntent = Intent(
                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:${context.packageName}"),
            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(permIntent)
            return InstallLaunchResult.PERMISSION_REQUIRED
        }

        val contentUri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            apkFile,
        )
        val installIntent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(contentUri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(installIntent)
        return InstallLaunchResult.INSTALLING
    }

    // --- Internal implementation ---

    private suspend fun probeStaticWave(
        sources: List<Pair<String, UpdateSource>>,
        timeoutMs: Int,
    ): Pair<ReleaseInfo, UpdateSource>? = coroutineScope {
        val hits = sources.map { (url, source) ->
            async {
                val res = fetchText(url, timeoutMs, "application/json, text/plain, */*")
                if (!res.isSuccess || res.body.isNullOrBlank()) return@async null
                parseStaticManifest(res.body)?.let { it to source }
            }
        }.awaitAll().filterNotNull()
        pickHighest(hits)
    }

    private fun pickHighest(
        hits: List<Pair<ReleaseInfo, UpdateSource>>,
    ): Pair<ReleaseInfo, UpdateSource>? =
        hits.reduceOrNull { best, cur ->
            if (VersionUtils.compareVersions(cur.first.version, best.first.version) > 0) cur else best
        }

    private fun buildCheckResult(release: ReleaseInfo, source: UpdateSource): UpdateCheckResult =
        if (VersionUtils.compareVersions(release.version, currentVersion) > 0) {
            UpdateCheckResult.UpdateAvailable(release, source)
        } else {
            UpdateCheckResult.UpToDate(currentVersion, release.version, source)
        }

    private suspend fun fetchText(url: String, timeoutMs: Int, accept: String): HttpTextResponse {
        textFetcher?.let { return it(url, timeoutMs, accept) }
        return httpGetText(url, timeoutMs, accept)
    }

    private suspend fun openDownload(sourceUrl: String): OpenedDownloadStream {
        streamOpener?.let { return it(sourceUrl) }
        val conn = openFollowingRedirects(
            startUrl = sourceUrl,
            connectTimeoutMs = DOWNLOAD_CONNECT_TIMEOUT_MS,
            readTimeoutMs = DOWNLOAD_READ_TIMEOUT_MS,
            accept = "application/vnd.android.package-archive, application/octet-stream, */*",
        )
        return OpenedDownloadStream(
            inputStream = conn.inputStream,
            contentLength = conn.contentLengthLong,
            closer = { conn.disconnect() },
        )
    }

    private suspend fun downloadSingleUrl(
        sourceUrl: String,
        tempFile: File,
        expectedSha256: String?,
        sourceLabel: String,
        attempt: Int,
        totalAttempts: Int,
        onState: (UpdateDownloadState) -> Unit,
    ) = coroutineScope {
        if (tempFile.exists()) tempFile.delete()
        onState(
            UpdateDownloadState.Running(
                progress = 0,
                downloadedBytes = 0,
                totalBytes = -1,
                sourceLabel = sourceLabel,
                attempt = attempt,
                totalAttempts = totalAttempts,
                stage = DownloadStage.CONNECTING,
            )
        )

        openDownload(sourceUrl).use { opened ->
            val total = opened.contentLength
            var downloaded = 0L
            var lastPct = -1
            var lastEmit = 0L
            val digest = expectedSha256?.let { MessageDigest.getInstance("SHA-256") }

            onState(
                UpdateDownloadState.Running(
                    progress = 0,
                    downloadedBytes = 0,
                    totalBytes = total,
                    sourceLabel = sourceLabel,
                    attempt = attempt,
                    totalAttempts = totalAttempts,
                    stage = DownloadStage.DOWNLOADING,
                )
            )

            BufferedInputStream(opened.inputStream).use { input ->
                FileOutputStream(tempFile).use { output ->
                    val buf = ByteArray(16 * 1024)
                    while (true) {
                        ensureActive()
                        val read = input.read(buf)
                        if (read == -1) break
                        output.write(buf, 0, read)
                        digest?.update(buf, 0, read)
                        downloaded += read

                        val now = System.currentTimeMillis()
                        val pct = if (total > 0) ((downloaded * 100L) / total).toInt().coerceAtMost(99) else -1
                        if (pct != lastPct || now - lastEmit >= 250L) {
                            lastPct = pct
                            lastEmit = now
                            onState(
                                UpdateDownloadState.Running(
                                    progress = pct,
                                    downloadedBytes = downloaded,
                                    totalBytes = total,
                                    sourceLabel = sourceLabel,
                                    attempt = attempt,
                                    totalAttempts = totalAttempts,
                                    stage = DownloadStage.DOWNLOADING,
                                )
                            )
                        }
                    }
                    output.flush()
                }
            }

            if (!isValidApkZip(tempFile)) {
                throw IOException("返回内容不是有效的 APK 安装包")
            }

            if (digest != null) {
                onState(
                    UpdateDownloadState.Running(
                        progress = 99,
                        downloadedBytes = downloaded,
                        totalBytes = if (total > 0) total else downloaded,
                        sourceLabel = sourceLabel,
                        attempt = attempt,
                        totalAttempts = totalAttempts,
                        stage = DownloadStage.VERIFYING,
                    )
                )
                val actual = digest.digest().joinToString("") { "%02x".format(Locale.ROOT, it) }
                if (actual != expectedSha256) {
                    throw IOException("安装包 SHA-256 校验未通过")
                }
            }
        }
    }

    private fun httpGetText(
        url: String,
        timeoutMs: Int,
        accept: String = "application/json, text/plain, */*",
    ): HttpTextResponse {
        var conn: HttpURLConnection? = null
        return try {
            conn = openFollowingRedirects(url, timeoutMs, timeoutMs, accept)
            val code = conn.responseCode
            val stream = if (code in 200..399) conn.inputStream else conn.errorStream
            val body = stream?.let { raw ->
                BufferedInputStream(raw).use { input ->
                    ByteArrayOutputStream().use { out ->
                        val buf = ByteArray(4096)
                        var total = 0
                        while (total < MAX_MANIFEST_BYTES) {
                            val read = input.read(buf)
                            if (read == -1) break
                            val toWrite = minOf(read, MAX_MANIFEST_BYTES - total)
                            out.write(buf, 0, toWrite)
                            total += toWrite
                        }
                        out.toString(StandardCharsets.UTF_8.name())
                    }
                }
            }.orEmpty()
            HttpTextResponse(status = code, body = body)
        } catch (_: java.net.SocketTimeoutException) {
            HttpTextResponse(status = 0, timedOut = true)
        } catch (_: Exception) {
            HttpTextResponse(status = 0)
        } finally {
            conn?.disconnect()
        }
    }

    private fun openFollowingRedirects(
        startUrl: String,
        connectTimeoutMs: Int,
        readTimeoutMs: Int,
        accept: String,
    ): HttpURLConnection {
        var current = startUrl
        for (i in 0..MAX_REDIRECTS) {
            val url = URL(current)
            val conn = (url.openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = false
                useCaches = false
                connectTimeout = connectTimeoutMs
                readTimeout = readTimeoutMs
                setRequestProperty("User-Agent", userAgent)
                setRequestProperty("Accept", accept)
                setRequestProperty("Cache-Control", "no-cache, no-store")
                setRequestProperty("Pragma", "no-cache")
            }
            val code = conn.responseCode
            if (code in setOf(301, 302, 303, 307, 308)) {
                val location = conn.getHeaderField("Location")?.trim().orEmpty()
                conn.disconnect()
                if (location.isEmpty()) throw IOException("重定向缺少 Location 头")
                current = URL(url, location).toString()
                continue
            }
            if (code !in 200..299) {
                conn.disconnect()
                throw IOException("HTTP $code")
            }
            return conn
        }
        throw IOException("重定向次数过多")
    }

    private fun parseStaticManifest(rawJson: String): ReleaseInfo? {
        return try {
            val obj = JSONObject(rawJson)
            val rawVer = obj.optString("version", "").trim()
            if (rawVer.isEmpty()) return null
            val version = VersionUtils.formatDisplayVersion(rawVer)
            val mirrorsArr = obj.optJSONArray("apkMirrors")
            val mirrors = buildList {
                if (mirrorsArr != null) {
                    for (i in 0 until mirrorsArr.length()) {
                        val item = mirrorsArr.optString(i, "").trim()
                        if (item.startsWith("http://") || item.startsWith("https://")) add(item)
                    }
                }
            }.distinct()

            ReleaseInfo(
                version = version,
                name = obj.optString("name", "").trim().ifEmpty { "$appName $version" },
                body = obj.optString("body", "").trim().ifEmpty { "本次更新包含体验优化与问题修复。" },
                htmlUrl = obj.optString("htmlUrl", "").trim().ifEmpty { "$releasesPageUrl/tag/$version" },
                apkUrl = obj.optString("apkUrl", "").trim().ifEmpty { null },
                apkMirrors = mirrors,
                apkSha256 = VersionUtils.normalizeSha256(obj.optString("apkSha256", "")),
                apkName = obj.optString("apkName", "").trim().ifEmpty { null },
                apkSizeBytes = obj.optLong("apkSizeBytes", -1L).takeIf { it > 0 },
                publishedAt = obj.optString("publishedAt", "").trim().ifEmpty { null },
            )
        } catch (_: Exception) {
            null
        }
    }

    private fun parseGithubReleaseApi(rawJson: String): ReleaseInfo? {
        return try {
            val obj = JSONObject(rawJson)
            val rawTag = obj.optString("tag_name", "").trim()
            if (rawTag.isEmpty()) return null
            val version = VersionUtils.formatDisplayVersion(rawTag)
            val assets = obj.optJSONArray("assets")
            var apkUrl: String? = null
            var apkName: String? = null
            var apkSize: Long? = null
            if (assets != null) {
                for (i in 0 until assets.length()) {
                    val asset = assets.optJSONObject(i) ?: continue
                    val name = asset.optString("name", "")
                    val dl = asset.optString("browser_download_url", "")
                    if (name.endsWith(".apk", ignoreCase = true) && dl.isNotBlank()) {
                        apkUrl = dl
                        apkName = name
                        apkSize = asset.optLong("size", -1L).takeIf { it > 0 }
                        break
                    }
                }
            }
            ReleaseInfo(
                version = version,
                name = obj.optString("name", "").trim().ifEmpty { "$appName $version" },
                body = obj.optString("body", "").trim().ifEmpty { "本次更新包含体验优化与问题修复。" },
                htmlUrl = obj.optString("html_url", "").trim().ifEmpty { releasesPageUrl },
                apkUrl = apkUrl,
                apkName = apkName,
                apkSizeBytes = apkSize,
                publishedAt = obj.optString("published_at", "").trim().ifEmpty { null },
            )
        } catch (_: Exception) {
            null
        }
    }

    private fun isGithubHost(url: String): Boolean = try {
        val host = URI(url).host?.lowercase(Locale.ROOT).orEmpty()
        host == "github.com" || host == "objects.githubusercontent.com" || host == "raw.githubusercontent.com"
    } catch (_: Exception) {
        false
    }

    private fun resolveUpdateFile(rawName: String): File {
        var safe = rawName.trim().replace(Regex("[^a-zA-Z0-9._-]"), "_")
        if (safe.isEmpty()) safe = "$appName-update.apk"
        if (!safe.endsWith(".apk", ignoreCase = true)) safe += ".apk"
        val dir = File(context.cacheDir, "updates").apply { if (!exists()) mkdirs() }
        return File(dir, safe)
    }

    private fun cleanupOldUpdates(dir: File?, keep: File) {
        dir?.listFiles()?.forEach { file ->
            if (file != keep) file.delete()
        }
    }

    private fun isValidApkZip(file: File): Boolean {
        if (!file.exists() || file.length() < 1024L) return false
        return try {
            FileInputStream(file).use { fis ->
                fis.read() == 0x50 && fis.read() == 0x4B // 'P', 'K'
            }
        } catch (_: IOException) {
            false
        }
    }
}
