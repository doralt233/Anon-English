package com.anonenglish.app.data

import android.content.Context
import com.anonenglish.app.model.ExamPaper
import com.anonenglish.app.model.Level
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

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
    val progress: Float
        get() = if (totalBytes > 0L) (downloadedBytes.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f) else 0f
}

data class ListeningCacheOverview(
    val tracks: List<ListeningTrackItem> = emptyList(),
    val downloadedCount: Int = 0,
    val totalCount: Int = 0,
    val totalBytes: Long = 0L,
    val activeDownloads: Int = 0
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
    private val client: OkHttpClient = defaultClient
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val activeJobs = ConcurrentHashMap<String, Job>()
    private val batchJobs = ConcurrentHashMap<Level, Job>()
    private val stateLock = Any()
    private val trackMeta = linkedMapOf<String, ListeningTrackItem>()

    private val _overview = MutableStateFlow(ListeningCacheOverview())
    val overview: StateFlow<ListeningCacheOverview> = _overview.asStateFlow()

    fun fileFor(url: String): File = fileForUrl(cacheRoot, url)

    fun cachedFile(url: String): File? {
        if (url.isBlank()) return null
        val file = fileFor(url)
        return file.takeIf { it.isFile && it.length() >= MIN_AUDIO_BYTES }
    }

    fun isCached(url: String): Boolean = cachedFile(url) != null

    fun ensureCatalogLoaded(cet4Papers: List<ExamPaper>, cet6Papers: List<ExamPaper>) {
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
                    activeJobs.containsKey(url) && existing?.status == TrackCacheStatus.DOWNLOADING -> TrackCacheStatus.DOWNLOADING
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
        if (url.isBlank()) return
        if (cachedFile(url) != null) {
            refreshDiskStatus()
            return
        }
        if (activeJobs.containsKey(url)) return
        val job = scope.launch {
            try {
                performDownload(url)
            } finally {
                activeJobs.remove(url)
                synchronized(stateLock) { publishLocked() }
            }
        }
        activeJobs[url] = job
        synchronized(stateLock) {
            trackMeta[url]?.let {
                trackMeta[url] = it.copy(
                    status = TrackCacheStatus.DOWNLOADING,
                    downloadedBytes = 0L,
                    totalBytes = -1L,
                    errorMessage = null
                )
            }
            publishLocked()
        }
    }

    fun downloadAllForLevel(level: Level) {
        batchJobs[level]?.cancel()
        batchJobs[level] = scope.launch {
            val pendingUrls = synchronized(stateLock) {
                trackMeta.values
                    .filter { it.level == level && cachedFile(it.url) == null }
                    .map { it.url }
            }
            for (url in pendingUrls) {
                if (!isActive) break
                if (cachedFile(url) != null) continue
                download(url)
                activeJobs[url]?.join()
            }
        }
    }

    fun cancel(url: String) {
        activeJobs.remove(url)?.cancel()
        runCatching { partFileFor(url).delete() }
        synchronized(stateLock) {
            trackMeta[url]?.let {
                val disk = cachedFile(url)
                trackMeta[url] = if (disk != null) {
                    it.copy(status = TrackCacheStatus.DOWNLOADED, fileSizeBytes = disk.length(), errorMessage = null)
                } else {
                    it.copy(status = TrackCacheStatus.NOT_DOWNLOADED, downloadedBytes = 0L, totalBytes = -1L, errorMessage = null)
                }
            }
            publishLocked()
        }
    }

    fun delete(url: String) {
        activeJobs.remove(url)?.cancel()
        runCatching { fileFor(url).delete() }
        runCatching { partFileFor(url).delete() }
        synchronized(stateLock) {
            trackMeta[url]?.let {
                trackMeta[url] = it.copy(
                    status = TrackCacheStatus.NOT_DOWNLOADED,
                    downloadedBytes = 0L,
                    totalBytes = -1L,
                    fileSizeBytes = 0L,
                    errorMessage = null
                )
            }
            publishLocked()
        }
    }

    fun clearAll() {
        batchJobs.values.forEach { it.cancel() }
        batchJobs.clear()
        activeJobs.values.forEach { it.cancel() }
        activeJobs.clear()
        runCatching {
            if (cacheRoot.isDirectory) {
                cacheRoot.listFiles()?.forEach { f ->
                    if (f.isFile) f.delete()
                }
            }
        }
        synchronized(stateLock) {
            for ((url, item) in trackMeta.entries.toList()) {
                trackMeta[url] = item.copy(
                    status = TrackCacheStatus.NOT_DOWNLOADED,
                    downloadedBytes = 0L,
                    totalBytes = -1L,
                    fileSizeBytes = 0L,
                    errorMessage = null
                )
            }
            publishLocked()
        }
    }

    private fun partFileFor(url: String): File {
        val target = fileFor(url)
        return File(target.parentFile, "${target.name}.part")
    }

    private suspend fun performDownload(url: String) {
        val target = fileFor(url)
        val part = partFileFor(url)
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", "AnonEnglish/1.2 Android")
            .build()
        val call = client.newCall(request)
        try {
            cacheRoot.mkdirs()
            val response = call.execute()
            response.use { resp ->
                if (!resp.isSuccessful) {
                    markFailed(url, "服务器返回 ${resp.code}，请稍后重试")
                    return
                }
                val body = resp.body ?: run {
                    markFailed(url, "音频内容为空")
                    return
                }
                val total = body.contentLength()
                var downloaded = 0L
                var lastEmit = 0L
                val header = ByteArray(16)
                var headerFilled = 0
                body.byteStream().use { input ->
                    FileOutputStream(part).use { out ->
                        val buf = ByteArray(16 * 1024)
                        while (true) {
                            currentCoroutineContext().ensureActive()
                            val n = input.read(buf)
                            if (n < 0) break
                            if (headerFilled < header.size) {
                                val take = minOf(n, header.size - headerFilled)
                                System.arraycopy(buf, 0, header, headerFilled, take)
                                headerFilled += take
                            }
                            out.write(buf, 0, n)
                            downloaded += n
                            val now = System.currentTimeMillis()
                            if (now - lastEmit >= 120L) {
                                lastEmit = now
                                updateProgress(url, downloaded, total)
                            }
                        }
                        out.flush()
                    }
                }
                if (downloaded < MIN_AUDIO_BYTES || !isLikelyListeningMp3Header(header, headerFilled)) {
                    runCatching { part.delete() }
                    markFailed(url, "下载内容不是有效的 MP3 音频")
                    return
                }
                if (target.exists()) target.delete()
                if (!part.renameTo(target)) {
                    part.copyTo(target, overwrite = true)
                    part.delete()
                }
                synchronized(stateLock) {
                    trackMeta[url]?.let {
                        trackMeta[url] = it.copy(
                            status = TrackCacheStatus.DOWNLOADED,
                            downloadedBytes = target.length(),
                            totalBytes = target.length(),
                            fileSizeBytes = target.length(),
                            errorMessage = null
                        )
                    }
                    publishLocked()
                }
            }
        } catch (cancel: CancellationException) {
            runCatching { call.cancel() }
            runCatching { part.delete() }
            throw cancel
        } catch (_: Exception) {
            runCatching { part.delete() }
            markFailed(url, "网络不稳定，下载中断，请重试")
        }
    }

    private fun updateProgress(url: String, downloaded: Long, total: Long) {
        synchronized(stateLock) {
            trackMeta[url]?.let {
                if (it.status == TrackCacheStatus.DOWNLOADING) {
                    trackMeta[url] = it.copy(downloadedBytes = downloaded, totalBytes = total)
                    publishLocked()
                }
            }
        }
    }

    private fun markFailed(url: String, message: String) {
        synchronized(stateLock) {
            trackMeta[url]?.let {
                trackMeta[url] = it.copy(
                    status = TrackCacheStatus.FAILED,
                    downloadedBytes = 0L,
                    totalBytes = -1L,
                    errorMessage = message
                )
            }
            publishLocked()
        }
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
            activeDownloads = activeJobs.size
        )
    }

    companion object {
        internal const val MIN_AUDIO_BYTES = 16_384L

        private val defaultClient: OkHttpClient by lazy {
            OkHttpClient.Builder()
                .connectTimeout(15, TimeUnit.SECONDS)
                .readTimeout(30, TimeUnit.SECONDS)
                .followRedirects(true)
                .build()
        }

        fun fileForUrl(root: File, url: String): File {
            val digest = MessageDigest.getInstance("SHA-256").digest(url.trim().toByteArray(Charsets.UTF_8))
            val hex = digest.take(8).joinToString("") { "%02x".format(it) }
            return File(root, "cet_$hex.mp3")
        }

        fun cachedFile(context: Context, url: String): File? {
            if (url.isBlank()) return null
            val root = File(context.applicationContext.filesDir, "listening_audio")
            val file = fileForUrl(root, url)
            return file.takeIf { it.isFile && it.length() >= MIN_AUDIO_BYTES }
        }
    }
}
