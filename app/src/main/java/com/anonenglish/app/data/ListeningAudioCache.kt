package com.anonenglish.app.data

import android.content.Context
import com.anonenglish.app.model.ExamPaper
import com.anonenglish.app.model.Level
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest
import okhttp3.Call
import java.util.concurrent.TimeUnit

// Size estimates from the bundled catalog's HTTP headers. Actual downloads use the
// server's current Content-Length, since the publisher can replace a recording.
private val trackSizeEstimate = mapOf(
    "cet4-202506-1" to 11337330L,
    "cet4-202506-3" to 11337330L,
    "cet4-202506-2" to 11414799L,
    "cet4-202412-1" to 7025520L,
    "cet4-202412-2" to 10819336L,
    "cet4-202412-3" to 10819336L,
    "cet4-202406-1" to 22562096L,
    "cet4-202406-2" to 22652772L,
    "cet4-202406-3" to 22652772L,
    "cet4-202312-1" to 24187048L,
    "cet6-202512-2" to 25163452L,
    "cet6-202506-1" to 18857236L,
    "cet6-202506-3" to 18857236L,
    "cet6-202506-2" to 18973052L,
    "cet6-202412-1" to 14178683L,
    "cet6-202412-3" to 14178683L,
    "cet6-202412-2" to 12833063L,
    "cet6-202406-1" to 19814544L,
    "cet6-202406-3" to 19814544L,
    "cet6-202406-2" to 18757877L
)

internal fun Context.onWifi(): Boolean = runCatching {
    val manager = getSystemService(android.net.ConnectivityManager::class.java) ?: return false
    val network = manager.activeNetwork ?: return false
    manager.getNetworkCapabilities(network)?.hasTransport(android.net.NetworkCapabilities.TRANSPORT_WIFI) == true
}.getOrDefault(false)

enum class TrackCacheStatus {
    NOT_DOWNLOADED,
    DOWNLOADING,
    DOWNLOADED,
    FAILED
}

data class ListeningTrackItem(
    val url: String,
    val level: Level,
    val title: String,
    val subtitle: String,
    val paperIds: List<String>,
    val status: TrackCacheStatus = TrackCacheStatus.NOT_DOWNLOADED,
    val downloadedBytes: Long = 0L,
    val totalBytes: Long = -1L,
    val fileSizeBytes: Long = 0L,
    val errorMessage: String? = null
) {
    val estimateBytes: Long get() = paperIds.firstNotNullOfOrNull { trackSizeEstimate[it] } ?: 0L
    val progress: Float
        get() = if (totalBytes > 0L) (downloadedBytes.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f) else 0f
}

data class ListeningCacheOverview(
    val tracks: List<ListeningTrackItem> = emptyList(),
    val downloadedCount: Int = 0,
    val totalCount: Int = 0,
    val totalBytes: Long = 0L,
    val activeDownloads: Int = 0,
    val batchLevels: Set<Level> = emptySet()
)

fun formatStorageBytes(bytes: Long): String {
    val safe = bytes.coerceAtLeast(0L)
    return when {
        safe < 1024L -> "$safe B"
        safe < 1024L * 1024L -> "%.1f KB".format(safe / 1024.0)
        else -> "%.1f MB".format(safe / (1024.0 * 1024.0))
    }
}

internal fun isLikelyListeningMp3Header(header: ByteArray, length: Int): Boolean {
    if (length < 4) return false
    var first = 0
    while (first < length && header[first].toInt().toChar().isWhitespace()) first++
    if (first < length) {
        val c = header[first].toInt().toChar()
        if (c == '<' || c == '{' || c == '[') return false
    }
    val b0 = header[0].toInt() and 0xFF
    val b1 = header[1].toInt() and 0xFF
    val b2 = header[2].toInt() and 0xFF
    val isId3 = b0 == 'I'.code && b1 == 'D'.code && b2 == '3'.code
    val isMpegSync = b0 == 0xFF && (b1 and 0xE0) == 0xE0
    return isId3 || isMpegSync
}

class ListeningAudioCacheManager(
    context: Context,
    private val cacheRoot: File = File(context.applicationContext.filesDir, "listening_audio"),
    private val client: OkHttpClient = defaultClient,
    private val canDecode: (File) -> Boolean = ::canDecodeListeningMp3
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val app = context.applicationContext
    private class Transfer(val call: Call, val batch: Level?, val wifiOnly: Boolean) {
        lateinit var job: Job
    }
    // All state changes, including publishing the final file, check ownership under stateLock.
    private val activeJobs = mutableMapOf<String, Transfer>()
    private val batchJobs = mutableMapOf<Level, Job>()
    private val stateLock = Any()
    private val trackMeta = linkedMapOf<String, ListeningTrackItem>()
    private val downloadPermits = Semaphore(2)
    private val decodeLock = Mutex()
    @Volatile private var cleanedOrphans = false

    private val _overview = MutableStateFlow(ListeningCacheOverview())
    val overview: StateFlow<ListeningCacheOverview> = _overview.asStateFlow()

    fun fileFor(url: String): File = fileForUrl(cacheRoot, url)

    fun cachedFile(url: String): File? {
        if (url.isBlank()) return null
        val file = fileFor(url)
        return file.takeIf(::validFile)
    }

    fun isCached(url: String): Boolean = cachedFile(url) != null

    fun ensureCatalogLoaded(cet4Papers: List<ExamPaper>, cet6Papers: List<ExamPaper>) {
        if (!cleanedOrphans) {
            cleanedOrphans = true
            cleanupOrphanParts()
        }
        synchronized(stateLock) {
            val allPapers = cet4Papers + cet6Papers
            val grouped = linkedMapOf<String, MutableList<ExamPaper>>()
            for (p in allPapers) {
                val url = p.listening.audioUrl.trim()
                if (url.isNotEmpty()) grouped.getOrPut(url) { mutableListOf() }.add(p)
            }
            val next = linkedMapOf<String, ListeningTrackItem>()
            for ((url, group) in grouped) {
                val first = group.first()
                val existing = trackMeta[url]
                val sets = group.map { it.setNo }.distinct().sorted()
                val setLabel = if (sets.size == 1) "第${sets.first()}套" else "第${sets.joinToString("/")}套共用"
                val title = "${first.examLevel.title} · ${first.shortPeriod} $setLabel"
                val subtitle = if (group.size > 1) {
                    "共享原声 · 共 ${group.size} 套卷可用（25 题）"
                } else {
                    "${first.title}（25 题）"
                }
                val diskFile = cachedFile(url)
                val status = when {
                    activeJobs.containsKey(url) -> TrackCacheStatus.DOWNLOADING
                    diskFile != null -> TrackCacheStatus.DOWNLOADED
                    existing?.status == TrackCacheStatus.FAILED -> TrackCacheStatus.FAILED
                    else -> TrackCacheStatus.NOT_DOWNLOADED
                }
                next[url] = ListeningTrackItem(
                    url = url,
                    level = first.examLevel,
                    title = title,
                    subtitle = subtitle,
                    paperIds = group.map { it.id },
                    status = status,
                    downloadedBytes = if (status == TrackCacheStatus.DOWNLOADING) existing?.downloadedBytes ?: 0L else 0L,
                    totalBytes = if (status == TrackCacheStatus.DOWNLOADING) existing?.totalBytes ?: -1L else -1L,
                    fileSizeBytes = diskFile?.length() ?: 0L,
                    errorMessage = if (status == TrackCacheStatus.FAILED) existing?.errorMessage else null
                )
            }
            trackMeta.clear()
            trackMeta.putAll(next)
            publishLocked()
        }
    }

    fun refreshDiskStatus() {
        synchronized(stateLock) {
            for ((url, item) in trackMeta.entries.toList()) {
                if (activeJobs.containsKey(url)) continue
                val disk = cachedFile(url)
                trackMeta[url] = if (disk != null) {
                    item.copy(
                        status = TrackCacheStatus.DOWNLOADED,
                        fileSizeBytes = disk.length(),
                        downloadedBytes = disk.length(),
                        totalBytes = disk.length(),
                        errorMessage = null
                    )
                } else if (item.status == TrackCacheStatus.DOWNLOADED) {
                    item.copy(
                        status = TrackCacheStatus.NOT_DOWNLOADED,
                        fileSizeBytes = 0L,
                        downloadedBytes = 0L,
                        totalBytes = -1L,
                        errorMessage = null
                    )
                } else item
            }
            publishLocked()
        }
    }

    fun download(url: String) {
        synchronized(stateLock) { startLocked(url, null, false) }
    }

    private fun startLocked(url: String, level: Level?, wifiOnly: Boolean): Job? {
        if (url.isBlank() || cachedFile(url) != null) return null
        activeJobs[url]?.let { return it.job }
        val request = runCatching {
            Request.Builder().url(url).header("User-Agent", "AnonEnglish Android").build()
        }.getOrElse {
            failedLocked(url, "音频地址格式无效")
            return null
        }
        val owner = Transfer(client.newCall(request), level, wifiOnly)
        owner.job = scope.launch(start = CoroutineStart.LAZY) {
            try {
                performDownload(url, owner)
            } finally {
                synchronized(stateLock) {
                    if (activeJobs[url] === owner) {
                        activeJobs.remove(url)
                        publishLocked()
                    }
                }
            }
        }
        activeJobs[url] = owner
        trackMeta[url]?.let {
            trackMeta[url] = it.copy(status = TrackCacheStatus.DOWNLOADING, downloadedBytes = 0,
                totalBytes = -1, errorMessage = null)
        }
        publishLocked()
        owner.job.start()
        return owner.job
    }

    fun downloadAllForLevel(level: Level, wifiOnly: Boolean = false) {
        synchronized(stateLock) {
            if (level in batchJobs) return
            val pending = trackMeta.values.filter {
                it.level == level && it.status != TrackCacheStatus.DOWNLOADED
            }.map { it.url }
            val batch = scope.launch(start = CoroutineStart.LAZY) {
                val job = currentCoroutineContext().job
                try {
                    for (url in pending) {
                        ensureActive()
                        if (wifiOnly && !app.onWifi()) {
                            synchronized(stateLock) {
                                if (batchJobs[level] === job && url !in activeJobs) {
                                    failedLocked(url, "Wi-Fi 不可用，批量下载已停止")
                                }
                            }
                            break
                        }
                        val transfer = synchronized(stateLock) {
                            if (batchJobs[level] !== job) return@launch
                            startLocked(url, level, wifiOnly)
                        }
                        transfer?.join()
                        if (wifiOnly && !app.onWifi()) break
                    }
                } finally {
                    synchronized(stateLock) {
                        if (batchJobs[level] === job) batchJobs.remove(level)
                        publishLocked()
                    }
                }
            }
            batchJobs[level] = batch
            publishLocked()
            batch.start()
        }
    }

    fun cancelBatch(level: Level) {
        synchronized(stateLock) {
            batchJobs.remove(level)?.cancel()
            activeJobs.filterValues { it.batch == level }.keys.forEach { resetLocked(it, false) }
            publishLocked()
        }
    }

    private fun resetLocked(url: String, delete: Boolean) {
        activeJobs.remove(url)?.let {
            it.job.cancel()
            it.call.cancel()
        }
        if (delete) fileFor(url).delete()
        val disk = cachedFile(url)
        trackMeta[url]?.let {
            trackMeta[url] = it.copy(
                status = if (disk == null) TrackCacheStatus.NOT_DOWNLOADED else TrackCacheStatus.DOWNLOADED,
                downloadedBytes = 0, totalBytes = -1, fileSizeBytes = disk?.length() ?: 0, errorMessage = null
            )
        }
    }

    fun cancel(url: String) = synchronized(stateLock) {
        resetLocked(url, false)
        publishLocked()
    }

    fun delete(url: String) = synchronized(stateLock) {
        resetLocked(url, true)
        publishLocked()
    }

    fun clearAll() = synchronized(stateLock) {
        batchJobs.values.forEach { it.cancel() }
        batchJobs.clear()
        (activeJobs.keys + trackMeta.keys).forEach { resetLocked(it, true) }
        cacheRoot.listFiles()?.filter { it.isFile && (it.name.startsWith("cet_") || it.extension == "part") }
            ?.forEach { it.delete() }
        publishLocked()
    }

    private fun cleanupOrphanParts() {
        val hasActive = synchronized(stateLock) { activeJobs.isNotEmpty() }
        if (hasActive) return
        cacheRoot.listFiles()?.filter { it.isFile && it.extension == "part" }?.forEach { runCatching { it.delete() } }
    }

    private suspend fun performDownload(url: String, owner: Transfer) = downloadPermits.withPermit {
        val target = fileFor(url)
        var part: File? = null
        fun fail(message: String) = synchronized(stateLock) {
            if (activeJobs[url] === owner) failedLocked(url, message)
        }
        try {
            if (owner.wifiOnly && !app.onWifi()) return@withPermit fail("Wi-Fi 已断开，下载已停止")
            owner.call.execute().use { response ->
                if (response.code != 200) return@withPermit fail("服务器返回 ${response.code}，请稍后重试")
                val contentType = response.header("Content-Type").orEmpty().lowercase()
                if (contentType.startsWith("text/") || contentType.contains("application/json") ||
                    contentType.contains("text/html")) {
                    return@withPermit fail("服务器返回了非音频内容，请稍后重试")
                }
                val body = response.body ?: return@withPermit fail("音频内容为空")
                val total = body.contentLength()
                if (total > MAX_AUDIO_BYTES) return@withPermit fail("音频体积异常，已取消下载")
                cacheRoot.mkdirs()
                if (total > 0 && cacheRoot.usableSpace < total) return@withPermit fail("可用空间不足")
                val temp = File.createTempFile(target.name, ".part", cacheRoot)
                part = temp
                var downloaded = 0L
                var lastEmit = 0L
                val context = currentCoroutineContext()
                body.byteStream().use { input ->
                    FileOutputStream(temp).use { out ->
                        val buffer = ByteArray(32 * 1024)
                        while (true) {
                            context.ensureActive()
                            val n = input.read(buffer)
                            if (n < 0) break
                            downloaded += n
                            if (downloaded > MAX_AUDIO_BYTES) return@withPermit fail("音频体积超出上限，已取消下载")
                            out.write(buffer, 0, n)
                            val now = android.os.SystemClock.elapsedRealtime()
                            if (now - lastEmit >= 250L) {
                                lastEmit = now
                                if (owner.wifiOnly && !app.onWifi()) return@withPermit fail("Wi-Fi 已断开，下载已停止")
                                synchronized(stateLock) {
                                    if (activeJobs[url] !== owner) return@withPermit
                                    trackMeta[url]?.let { trackMeta[url] = it.copy(downloadedBytes = downloaded, totalBytes = total) }
                                    publishLocked()
                                }
                            }
                        }
                    }
                }
                if ((total >= 0 && downloaded != total) || !validFile(temp)) return@withPermit fail("音频不完整或格式异常，请重新下载")
                context.ensureActive()
                val decodable = decodeLock.withLock { canDecode(temp) }
                if (!decodable) return@withPermit fail("手机无法解码这段录音，请重试或使用在线播放")
                context.ensureActive()
                if (owner.wifiOnly && !app.onWifi()) return@withPermit fail("Wi-Fi 已断开，下载已停止")
                synchronized(stateLock) {
                    if (activeJobs[url] !== owner || !owner.job.isActive) return@withPermit
                    // Same directory, so a reader only ever sees a complete file.
                    if (!temp.renameTo(target)) return@withPermit fail("无法保存音频，请检查可用空间")
                    trackMeta[url]?.let {
                        trackMeta[url] = it.copy(status = TrackCacheStatus.DOWNLOADED,
                            downloadedBytes = downloaded, totalBytes = downloaded, fileSizeBytes = downloaded,
                            errorMessage = null)
                    }
                    publishLocked()
                }
            }
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (_: Exception) {
            fail("下载中断，请检查网络或可用空间后重试")
        } finally {
            part?.delete()
        }
    }

    private fun failedLocked(url: String, message: String) {
        trackMeta[url]?.let {
            trackMeta[url] = it.copy(status = TrackCacheStatus.FAILED, downloadedBytes = 0,
                totalBytes = -1, errorMessage = message)
        }
        publishLocked()
    }

    private fun publishLocked() {
        val list = trackMeta.values.toList()
        val downloaded = list.filter { it.status == TrackCacheStatus.DOWNLOADED }
        val bytes = downloaded.sumOf { it.fileSizeBytes }
        _overview.value = ListeningCacheOverview(
            tracks = list,
            downloadedCount = downloaded.size,
            totalCount = list.size,
            totalBytes = bytes,
            activeDownloads = activeJobs.size,
            batchLevels = batchJobs.keys.toSet()
        )
    }

    companion object {
        internal const val MIN_AUDIO_BYTES = 16_384L
        internal const val MAX_AUDIO_BYTES = 100L * 1024 * 1024

        private val defaultClient: OkHttpClient by lazy {
            OkHttpClient.Builder()
                .connectTimeout(15, TimeUnit.SECONDS)
                .readTimeout(30, TimeUnit.SECONDS)
                .followSslRedirects(false)
                .followRedirects(true)
                .build()
        }

        fun fileForUrl(root: File, url: String): File {
            val digest = MessageDigest.getInstance("SHA-256").digest(url.trim().toByteArray(Charsets.UTF_8))
            val hex = digest.take(8).joinToString("") { "%02x".format(it) }
            return File(root, "cet_$hex.mp3")
        }

        private fun validFile(file: File): Boolean = runCatching {
            if (!file.isFile || file.length() < MIN_AUDIO_BYTES) return false
            val header = ByteArray(16)
            file.inputStream().use { isLikelyListeningMp3Header(header, it.read(header)) }
        }.getOrDefault(false)

        fun cachedFile(context: Context, url: String): File? {
            if (url.isBlank()) return null
            val root = File(context.applicationContext.filesDir, "listening_audio")
            val file = fileForUrl(root, url)
            return file.takeIf(::validFile)
        }
    }
}
