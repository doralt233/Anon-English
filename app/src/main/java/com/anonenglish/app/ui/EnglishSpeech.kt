package com.anonenglish.app.ui

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import android.widget.Toast
import com.anonenglish.app.model.*
import com.anonenglish.app.data.onWifi
import java.io.File
import java.security.MessageDigest
import java.util.Locale
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import okhttp3.OkHttpClient
import okhttp3.Request as HttpRequest
import kotlin.coroutines.resume

internal fun voiceChoices(locale: Locale) = when (locale.language) {
    "en" -> listOf(locale, Locale.US, Locale.UK, Locale.ENGLISH)
    "zh" -> listOf(locale, Locale.CHINESE)
    else -> listOf(locale)
}.distinct()

internal fun normalizeVoiceKey(text: String): String =
    text.trim()
        .replace('\u2019', '\'')
        .replace('\u2018', '\'')
        .replace('\u201C', '"')
        .replace('\u201D', '"')
        .replace(Regex("\\s+"), " ")
        .lowercase(Locale.ROOT)

private val hasAsciiLetterRegex = Regex("[A-Za-z]")
private val hasCjkRegex = Regex("[\\u4E00-\\u9FFF]")

internal fun isOnlinePronunciationCandidate(text: String, locale: Locale): Boolean {
    if (!locale.language.equals("en", ignoreCase = true)) return false
    val cleaned = normalizeVoiceKey(text).trim()
    if (cleaned.isEmpty() || cleaned.length > 1200) return false
    if (!hasAsciiLetterRegex.containsMatchIn(cleaned) || hasCjkRegex.containsMatchIn(cleaned)) return false
    return true
}

internal fun onlinePronunciationUrl(
    text: String,
    accent: Accent,
    source: VoiceSourceOption = builtInVoiceSources.first()
): String = renderVoiceUrl(source.templateFor(accent), normalizeVoiceKey(text).trimEnd('.', '!', '?', ',', ';', ':').trim(), accent)
    ?: renderVoiceUrl(builtInVoiceSources.first().templateFor(accent), normalizeVoiceKey(text), accent).orEmpty()

internal fun isLikelyAudioPayload(bytes: ByteArray): Boolean {
    if (bytes.size < 256 || bytes.size > 2 * 1024 * 1024) return false
    var first = 0
    while (first < bytes.size && bytes[first].toInt().toChar().isWhitespace()) first++
    if (first >= bytes.size) return false
    val lead = bytes[first].toInt().toChar()
    if (lead == '<' || lead == '{' || lead == '[') return false
    val b0 = bytes[0].toInt() and 0xFF
    val b1 = bytes[1].toInt() and 0xFF
    val b2 = bytes[2].toInt() and 0xFF
    val b3 = bytes[3].toInt() and 0xFF
    val isId3 = b0 == 'I'.code && b1 == 'D'.code && b2 == '3'.code
    val isMpegSync = b0 == 0xFF && (b1 and 0xE0) == 0xE0
    val isOgg = b0 == 'O'.code && b1 == 'g'.code && b2 == 'g'.code && b3 == 'S'.code
    val isRiff = b0 == 'R'.code && b1 == 'I'.code && b2 == 'F'.code && b3 == 'F'.code
    val isFlac = b0 == 'f'.code && b1 == 'L'.code && b2 == 'a'.code && b3 == 'C'.code
    return isId3 || isMpegSync || isOgg || isRiff || isFlac
}

internal fun selectMatchingVoice(voices: Collection<Voice>, locale: Locale): Voice? {
    val targetLang = locale.language.lowercase(Locale.ROOT)
    val targetCountry = locale.country.uppercase(Locale.ROOT)
    val installed = voices.filter { v ->
        val features = runCatching { v.features }.getOrNull().orEmpty()
        TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED !in features &&
            v.locale?.language.orEmpty().equals(targetLang, ignoreCase = true)
    }
    if (installed.isEmpty()) return null
    val matching = if (targetCountry.isNotEmpty()) {
        installed.filter { it.locale?.country.orEmpty().equals(targetCountry, ignoreCase = true) }
    } else {
        installed
    }
    if (matching.isEmpty()) return null
    return matching.sortedWith(
        compareBy<Voice>(
            { if (it.isNetworkConnectionRequired) 1 else 0 },
            { -it.quality },
            { it.latency },
            { it.name.orEmpty() }
        )
    ).firstOrNull()
}

internal enum class SpeechRoute {
    SYSTEM_EXACT,
    ONLINE_CACHE,
    SYSTEM_FALLBACK,
    UNAVAILABLE
}

internal fun decideSpeechRoute(
    locale: Locale,
    text: String,
    ttsFailed: Boolean,
    usAvailable: Boolean,
    ukAvailable: Boolean,
    genericEnAvailable: Boolean,
    zhAvailable: Boolean,
    tryWordCache: Boolean
): SpeechRoute {
    if (locale.language.equals("zh", ignoreCase = true)) {
        return if (!ttsFailed && zhAvailable) SpeechRoute.SYSTEM_EXACT else SpeechRoute.UNAVAILABLE
    }
    if (!locale.language.equals("en", ignoreCase = true)) {
        return if (!ttsFailed) SpeechRoute.SYSTEM_EXACT else SpeechRoute.UNAVAILABLE
    }
    val exactSystemAvailable = when (locale.country.uppercase(Locale.ROOT)) {
        "GB" -> !ttsFailed && ukAvailable
        "US" -> !ttsFailed && usAvailable
        else -> !ttsFailed && genericEnAvailable
    }
    if (exactSystemAvailable) return SpeechRoute.SYSTEM_EXACT
    if (tryWordCache && isOnlinePronunciationCandidate(text, locale)) {
        return SpeechRoute.ONLINE_CACHE
    }
    if (!ttsFailed && genericEnAvailable) return SpeechRoute.SYSTEM_FALLBACK
    return SpeechRoute.UNAVAILABLE
}

internal data class OnlineAudioHit(
    val file: File,
    val fromCache: Boolean,
    val sourceId: String = "youdao",
    val sourceName: String = "有道词典语音"
)

internal class OnlinePronunciationCache(
    private val rootDir: File,
    private val fetcher: (String) -> ByteArray? = defaultFetcher
) {
    private fun safeSourceKey(sourceId: String): String =
        sourceId.trim().lowercase(Locale.ROOT).replace(Regex("[^a-z0-9_-]"), "_").ifBlank { "youdao" }

    private fun cacheFileFor(text: String, accent: Accent, source: VoiceSourceOption): File {
        val cleaned = normalizeVoiceKey(text).trimEnd('.', '!', '?', ',', ';', ':').trim()
        // Preserve existing built-in cache names. A custom ID can be edited or reused.
        val builtin = builtInVoiceSources.any { it.id == source.id && it.templateFor(accent) == source.templateFor(accent) }
        val keyText = if (builtin) cleaned else "${source.templateFor(accent)}\u0000$cleaned"
        val digest = MessageDigest.getInstance("SHA-256").digest(keyText.toByteArray(Charsets.UTF_8))
        val hex = digest.take(12).joinToString("") { "%02x".format(it) }
        val sub = File(rootDir, if (accent == Accent.UK) "uk" else "us")
        val key = safeSourceKey(source.id)
        val fileName = if (key == "youdao") "$hex.mp3" else "${key}_$hex.mp3"
        return File(sub, fileName)
    }

    fun getCached(
        text: String,
        accent: Accent,
        source: VoiceSourceOption = builtInVoiceSources.first(),
        touch: Boolean = true
    ): OnlineAudioHit? {
        val target = cacheFileFor(text, accent, source)
        if (target.isFile && target.length() >= 256L) {
            if (touch) runCatching { target.setLastModified(System.currentTimeMillis()) }
            return OnlineAudioHit(target, fromCache = true, sourceId = source.id, sourceName = source.name)
        }
        return null
    }

    fun getAnyCached(text: String, accent: Accent, sources: List<VoiceSourceOption>): OnlineAudioHit? {
        for (src in sources) {
            getCached(text, accent, src)?.let { return it }
        }
        return null
    }

    fun cachedCount(): Int {
        if (!rootDir.isDirectory) return 0
        val uk = File(rootDir, "uk").listFiles { f -> f.isFile && f.extension == "mp3" }?.size ?: 0
        val us = File(rootDir, "us").listFiles { f -> f.isFile && f.extension == "mp3" }?.size ?: 0
        return uk + us
    }

    fun cachedBytes(): Long {
        if (!rootDir.isDirectory) return 0L
        return listOf("uk", "us").sumOf { dir ->
            File(rootDir, dir).listFiles { f -> f.isFile && f.extension == "mp3" }?.sumOf { it.length() } ?: 0L
        }
    }

    fun clear(): Int {
        if (!rootDir.isDirectory) return 0
        var removed = 0
        for (dirName in listOf("uk", "us")) {
            val dir = File(rootDir, dirName)
            dir.listFiles()?.forEach { f ->
                if (f.isFile && f.delete()) removed++
            }
        }
        return removed
    }

    fun getOrFetch(text: String, accent: Accent, allowNetwork: Boolean = true): OnlineAudioHit? =
        getOrFetchWithFallback(text, accent, listOf(builtInVoiceSources.first()), allowNetwork)

    fun getOrFetchWithFallback(
        text: String,
        accent: Accent,
        sources: List<VoiceSourceOption>,
        allowNetwork: Boolean = true,
        stillAllowed: () -> Boolean = { true }
    ): OnlineAudioHit? {
        val ordered = if (sources.isEmpty()) listOf(builtInVoiceSources.first()) else sources
        val primary = ordered.first()
        // 1. Prefer an existing local cache hit for the selected primary source.
        getCached(text, accent, primary)?.let { return it }
        // 2. If offline, fall back to any cached backup source.
        if (!allowNetwork) {
            return getAnyCached(text, accent, ordered.drop(1))
        }
        // 3. Try fetching along the source chain; if a backup already has a local cache hit, use it before hitting network.
        for (src in ordered) {
            if (src.id != primary.id) {
                getCached(text, accent, src)?.let { return it }
            }
            val cleaned = normalizeVoiceKey(text).trimEnd('.', '!', '?', ',', ';', ':').trim()
            val url = renderVoiceUrl(src.templateFor(accent), cleaned, accent) ?: continue
            if (!stillAllowed()) return null
            val payload = runCatching { fetcher(url) }.getOrNull() ?: continue
            if (!stillAllowed()) return null
            if (!isLikelyAudioPayload(payload)) continue
            val target = cacheFileFor(text, accent, src)
            val parent = target.parentFile ?: continue
            parent.mkdirs()
            val part = File(parent, "${target.name}.${System.nanoTime()}.part")
            val saved = try {
                part.writeBytes(payload)
                check(part.renameTo(target))
                trimIfOversized()
                OnlineAudioHit(target, fromCache = false, sourceId = src.id, sourceName = src.name)
            } catch (_: Exception) {
                runCatching { part.delete() }
                null
            }
            if (saved != null) return saved
        }
        return null
    }

    private fun trimIfOversized(maxFiles: Int = 1800) {
        val all = listOf("uk", "us")
            .flatMap { File(rootDir, it).listFiles { f -> f.isFile && f.extension == "mp3" }?.toList().orEmpty() }
        if (all.size <= maxFiles) return
        all.sortedBy { it.lastModified() }
            .take(all.size - (maxFiles - 200))
            .forEach { runCatching { it.delete() } }
    }

    companion object {
        private val client: OkHttpClient by lazy {
            OkHttpClient.Builder()
                .connectTimeout(2500, TimeUnit.MILLISECONDS)
                .readTimeout(4500, TimeUnit.MILLISECONDS)
                .callTimeout(6500, TimeUnit.MILLISECONDS)
                .followSslRedirects(false)
                .followRedirects(true)
                .build()
        }

        val defaultFetcher: (String) -> ByteArray? = { url ->
            val req = HttpRequest.Builder()
                .url(url)
                .header("User-Agent", "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 Chrome/126.0 Mobile Safari/537.36")
                .header("Accept", "audio/mpeg, audio/*;q=0.9, */*;q=0.5")
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use null
                val body = resp.body ?: return@use null
                val limit = 2L * 1024 * 1024
                if (body.contentLength() > limit) return@use null
                val stream = body.source()
                if (stream.request(limit + 1)) null else stream.readByteArray()
            }
        }
    }
}

data class TtsEngineInfo(
    val packageName: String,
    val label: String
)

data class VoiceDiagnostics(
    val onlineEnabled: Boolean = true,
    val onlineCacheCount: Int = 0,
    val onlineCacheBytes: Long = 0L,
    val ttsReady: Boolean = false,
    val ttsFailed: Boolean = false,
    val usAvailable: Boolean = false,
    val ukAvailable: Boolean = false,
    val genericEnAvailable: Boolean = false,
    val zhAvailable: Boolean = false,
    val lastSource: String = "",
    val selectedEngine: String = "",
    val availableEngines: List<TtsEngineInfo> = emptyList(),
    val lastErrorCategory: String = "",
    val cacheClearedEpoch: Int = 0,
    val selectedSourceId: String = "youdao",
    val selectedSourceName: String = "有道词典语音",
    val autoFallbackSources: Boolean = true,
    val availableSources: List<VoiceSourceOption> = builtInVoiceSources,
    val customSources: List<CustomVoiceSource> = emptyList()
)

class EnglishSpeech(context: Context, private val quiet: Boolean = false) : SentencePlayer {
    private val app = context.applicationContext
    private val voicePrefs = app.getSharedPreferences("voice", 0)
    private val sourceStore = VoiceSourceStore(voicePrefs)
    private val audioManager = app.getSystemService(AudioManager::class.java)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val main = Handler(Looper.getMainLooper())
    private val releaseExecutor = Executors.newSingleThreadExecutor { r ->
        Thread(r, "AnonVoiceRelease").apply { isDaemon = true }
    }
    private val attributes = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_MEDIA)
        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
        .build()
    private val focusRequest: AudioFocusRequest? = if (!quiet) {
        AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
            .setAudioAttributes(attributes)
            .build()
    } else null

    private data class Request(
        val id: String,
        val text: String,
        val rate: Float,
        val locale: Locale,
        val done: (Boolean) -> Unit,
        var onlineAttempted: Boolean = false,
        var systemExactAttempted: Boolean = false,
        var systemFallbackAttempted: Boolean = false,
        var waitingInit: Boolean = false,
        var activeSystem: Boolean = false
    )

    private val onlineCache = OnlinePronunciationCache(File(app.cacheDir, "online_pronunciation"))
    @Volatile private var sourceConfig: VoiceSourceConfig = sourceStore.load()
    private var current: Request? = null
    private var onlineJob: Job? = null
    private var prefetchJob: Job? = null
    private var prepareJob: Job? = null
    private var ready = false
    private var failed = false
    private var usAvailable = false
    private var ukAvailable = false
    private var genericEnAvailable = false
    private var zhAvailable = false
    private var engine: TextToSpeech? = null
    private var player: MediaPlayer? = null
    private var sequence = 0L
    private var accent = Accent.US
    private var generation = 0
    private val timeout = Runnable {
        val active = current ?: return@Runnable
        if (active.waitingInit) {
            active.waitingInit = false
            tryOnlineFallback(active)
        } else if (active.activeSystem) {
            onSystemSpeakFailed(active)
        }
    }

    private val _diagnostics = MutableStateFlow(buildInitialDiagnostics())
    val diagnostics: StateFlow<VoiceDiagnostics> = _diagnostics.asStateFlow()

    private fun buildInitialDiagnostics(): VoiceDiagnostics {
        val cfg = sourceConfig
        val sel = cfg.selectedSource()
        return VoiceDiagnostics(
            onlineEnabled = voicePrefs.getBoolean(KEY_ONLINE_PRONUNCIATION, true),
            selectedEngine = voicePrefs.getString("tts_engine", "").orEmpty(),
            selectedSourceId = sel.id,
            selectedSourceName = sel.name,
            autoFallbackSources = cfg.autoFallback,
            availableSources = cfg.allSources(),
            customSources = cfg.customSources
        )
    }

    init {
        refreshCacheMetrics()
        if (allowLiveOnlineFetch()) {
            initEngineIfNeeded()
        }
    }

    private fun refreshCacheMetrics() {
        scope.launch(Dispatchers.IO) {
            val count = runCatching { onlineCache.cachedCount() }.getOrDefault(0)
            val bytes = runCatching { onlineCache.cachedBytes() }.getOrDefault(0L)
            _diagnostics.value = _diagnostics.value.copy(onlineCacheCount = count, onlineCacheBytes = bytes)
        }
    }

    private fun publishSourceConfig(cfg: VoiceSourceConfig) {
        sourceConfig = cfg
        val sel = cfg.selectedSource()
        _diagnostics.value = _diagnostics.value.copy(
            selectedSourceId = sel.id,
            selectedSourceName = sel.name,
            autoFallbackSources = cfg.autoFallback,
            availableSources = cfg.allSources(),
            customSources = cfg.customSources
        )
    }

    fun reloadVoiceSourceConfig() {
        val cfg = sourceStore.load()
        publishSourceConfig(cfg)
        _diagnostics.value = _diagnostics.value.copy(
            onlineEnabled = voicePrefs.getBoolean(KEY_ONLINE_PRONUNCIATION, true)
        )
        refreshCacheMetrics()
    }

    fun selectVoiceSource(sourceId: String) {
        val updated = sourceConfig.copy(selectedSourceId = sourceId)
        sourceStore.save(updated)
        publishSourceConfig(sourceStore.load())
    }

    fun setAutoFallbackSources(enabled: Boolean) {
        val updated = sourceConfig.copy(autoFallback = enabled)
        sourceStore.save(updated)
        publishSourceConfig(sourceStore.load())
    }

    fun saveCustomVoiceSource(source: CustomVoiceSource): Boolean {
        if (!validateVoiceUrlTemplate(source.usUrlTemplate)) return false
        if (source.ukUrlTemplate.isNotBlank() && !validateVoiceUrlTemplate(source.ukUrlTemplate)) return false
        val id = source.id.ifBlank { VoiceSourceStore.newCustomId(sourceConfig.customSources) }
        val clean = source.copy(
            id = id,
            name = source.name.trim().ifBlank { "自定义发音源" },
            usUrlTemplate = source.usUrlTemplate.trim(),
            ukUrlTemplate = source.ukUrlTemplate.trim(),
            note = source.note.trim()
        )
        val others = sourceConfig.customSources.filter { it.id != id }
        val updated = sourceConfig.copy(selectedSourceId = id, customSources = others + clean)
        if (!sourceStore.save(updated)) return false
        publishSourceConfig(sourceStore.load())
        return sourceConfig.selectedSourceId == id
    }

    fun deleteCustomVoiceSource(sourceId: String) {
        val remaining = sourceConfig.customSources.filter { it.id != sourceId }
        val nextSelected = if (sourceConfig.selectedSourceId == sourceId) "youdao" else sourceConfig.selectedSourceId
        val updated = sourceConfig.copy(selectedSourceId = nextSelected, customSources = remaining)
        sourceStore.save(updated)
        publishSourceConfig(sourceStore.load())
    }

    fun isOnlinePronunciationEnabled(): Boolean = voicePrefs.getBoolean(KEY_ONLINE_PRONUNCIATION, true)

    fun setOnlinePronunciationEnabled(enabled: Boolean) {
        if (!enabled) prefetchJob?.cancel()
        voicePrefs.edit().putBoolean(KEY_ONLINE_PRONUNCIATION, enabled).apply()
        _diagnostics.value = _diagnostics.value.copy(onlineEnabled = enabled)
    }

    internal suspend fun cachedWordCount(words: List<String>, target: Accent, source: VoiceSourceOption): Int =
        withContext(Dispatchers.IO) { words.count { onlineCache.getCached(it, target, source, touch = false) != null } }

    internal suspend fun prepareWordAudio(
        words: List<String>,
        target: Accent,
        source: VoiceSourceOption,
        progress: (Int) -> Unit
    ): WordAudioResult {
        prefetchJob?.cancel()
        val job = currentCoroutineContext().job
        prepareJob = job
        return try {
            withContext(Dispatchers.IO) {
                onlineCache.prepareWords(words, target, source,
                    canDownload = {
                        allowLiveOnlineFetch() && isOnlinePronunciationEnabled() && app.onWifi() &&
                            sourceConfig.selectedSource() == source
                    },
                    onProgress = { count -> withContext(Dispatchers.Main.immediate) { progress(count) } }
                )
            }
        } finally {
            if (prepareJob === job) prepareJob = null
            refreshCacheMetrics()
        }
    }

    fun clearOnlineCache() {
        prefetchJob?.cancel()
        prepareJob?.cancel()
        prepareJob = null
        val nextEpoch = _diagnostics.value.cacheClearedEpoch + 1
        _diagnostics.value = _diagnostics.value.copy(cacheClearedEpoch = nextEpoch)
        scope.launch(Dispatchers.IO) {
            onlineCache.clear()
            _diagnostics.value = _diagnostics.value.copy(onlineCacheCount = 0, onlineCacheBytes = 0L)
        }
    }

    private fun allowLiveOnlineFetch(): Boolean =
        !quiet && !Build.FINGERPRINT.equals("robolectric", ignoreCase = true)

    fun changeAccent(value: Accent) {
        if (accent != value) {
            stop()
            accent = value
        }
    }

    fun speak(text: String) = start(text, accent.locale, .88f) {}

    /**
     * Silently prefetches upcoming word pronunciations in the background ONLY when
     * the system TTS lacks the active accent and online pronunciation cache is enabled.
     */
    fun prefetchNextCards(texts: List<String>) {
        if (!allowLiveOnlineFetch() || !isOnlinePronunciationEnabled()) return
        if (!ready && !failed) return
        val targetAccent = accent
        val systemHasTarget = !failed && when (targetAccent) {
            Accent.UK -> ukAvailable
            Accent.US -> usAvailable
        }
        if (systemHasTarget) return
        val cleanTexts = texts.map { it.trim() }
            .filter { it.isNotEmpty() && isOnlinePronunciationCandidate(it, targetAccent.locale) }
            .distinct()
            .take(3)
        if (cleanTexts.isEmpty()) return
        val candidates = sourceConfig.orderedCandidates()
        val maxSeg = candidates.firstOrNull()?.maxSegmentChars ?: 140
        prefetchJob?.cancel()
        prefetchJob = scope.launch(Dispatchers.IO) {
            var fetchedAny = false
            for (t in cleanTexts) {
                if (!isActive) break
                val segs = splitLongSpeechSegments(t, maxSeg).take(2)
                for (seg in segs) {
                    if (!isActive) break
                    if (onlineCache.getCached(seg, targetAccent, candidates.first()) != null) continue
                    val hit = runCatching {
                        onlineCache.getOrFetchWithFallback(seg, targetAccent, candidates) { isActive && isOnlinePronunciationEnabled() }
                    }.getOrNull()
                    if (hit != null && !hit.fromCache) fetchedAny = true
                }
            }
            if (fetchedAny && isActive) {
                val count = runCatching { onlineCache.cachedCount() }.getOrDefault(_diagnostics.value.onlineCacheCount)
                val bytes = runCatching { onlineCache.cachedBytes() }.getOrDefault(_diagnostics.value.onlineCacheBytes)
                _diagnostics.value = _diagnostics.value.copy(onlineCacheCount = count, onlineCacheBytes = bytes)
            }
        }
    }

    private fun selectedEnginePackage(): String = voicePrefs.getString("tts_engine", "").orEmpty().trim()

    fun selectTtsEngine(packageName: String) {
        val clean = packageName.trim()
        voicePrefs.edit().putString("tts_engine", clean).apply()
        _diagnostics.value = _diagnostics.value.copy(selectedEngine = clean, lastErrorCategory = "")
        recheckSystemVoice()
    }

    fun recheckSystemVoice() {
        stop()
        generation++
        runCatching { engine?.shutdown() }
        engine = null
        ready = false
        failed = false
        usAvailable = false
        ukAvailable = false
        genericEnAvailable = false
        zhAvailable = false
        _diagnostics.value = _diagnostics.value.copy(
            ttsReady = false,
            ttsFailed = false,
            usAvailable = false,
            ukAvailable = false,
            genericEnAvailable = false,
            zhAvailable = false,
            selectedEngine = selectedEnginePackage(),
            lastErrorCategory = ""
        )
        initEngineIfNeeded()
    }

    override suspend fun play(sentence: LessonLine, rate: Float): Boolean =
        suspendCancellableCoroutine { continuation ->
            start(sentence.en, accent.locale, rate) { if (continuation.isActive) continuation.resume(it) }
            val id = current?.id
            continuation.invokeOnCancellation {
                main.post { if (current?.id == id && id != null) stop() }
            }
        }

    internal fun start(text: String, locale: Locale, rate: Float, done: (Boolean) -> Unit) {
        stop()
        val trimmed = text.trim()
        if (trimmed.isEmpty()) {
            done(false)
            return
        }
        val r = Request((++sequence).toString(), trimmed, rate, locale, done)
        current = r
        requestTransientFocus()
        if (ready || failed) {
            routeWithKnownSystemState(r)
        } else {
            r.waitingInit = true
            main.postDelayed(timeout, 2200L)
            if (!initEngineIfNeeded()) {
                r.waitingInit = false
                main.removeCallbacks(timeout)
                routeWithKnownSystemState(r)
            }
        }
    }

    private fun routeWithKnownSystemState(r: Request) {
        if (current !== r) return
        val route = decideSpeechRoute(
            locale = r.locale,
            text = r.text,
            ttsFailed = failed,
            usAvailable = usAvailable,
            ukAvailable = ukAvailable,
            genericEnAvailable = genericEnAvailable,
            zhAvailable = zhAvailable,
            // Lookup is on IO and can still use local files after the user turns network access off.
            tryWordCache = !r.onlineAttempted
        )
        when (route) {
            SpeechRoute.SYSTEM_EXACT -> speakWithSystem(r, exactOnly = true)
            SpeechRoute.ONLINE_CACHE -> tryOnlineFallback(r)
            SpeechRoute.SYSTEM_FALLBACK -> speakWithSystem(r, exactOnly = false)
            SpeechRoute.UNAVAILABLE -> {
                _diagnostics.value = _diagnostics.value.copy(
                    lastErrorCategory = if (r.locale.language == "en") {
                        "系统缺少该英语语音，且未能获取联网缓存发音"
                    } else {
                        "系统缺少对应语言语音包"
                    }
                )
                finish(r, false)
            }
        }
    }

    private fun speakWithSystem(r: Request, exactOnly: Boolean) {
        if (current !== r) return
        val tts = engine
        if (failed || !ready || tts == null) {
            onSystemSpeakFailed(r)
            return
        }
        if (exactOnly) {
            if (r.systemExactAttempted) return onSystemSpeakFailed(r)
            r.systemExactAttempted = true
        } else {
            if (r.systemFallbackAttempted) return finish(r, false)
            r.systemFallbackAttempted = true
        }
        r.activeSystem = true
        main.removeCallbacks(timeout)
        main.postDelayed(timeout, 1500L)

        var resolvedLabel = "系统语音"
        val accepted = runCatching {
            val voices = runCatching { tts.voices.orEmpty() }.getOrDefault(emptyList())
            val exactVoice = selectMatchingVoice(voices, r.locale)
            val boundExact = when {
                exactVoice != null -> {
                    tts.setLanguage(exactVoice.locale)
                    tts.setVoice(exactVoice) == TextToSpeech.SUCCESS
                }
                r.locale.country.isNotEmpty() &&
                    tts.isLanguageAvailable(r.locale) >= TextToSpeech.LANG_COUNTRY_AVAILABLE -> {
                    tts.setLanguage(r.locale) >= TextToSpeech.LANG_COUNTRY_AVAILABLE
                }
                r.locale.country.isEmpty() &&
                    tts.isLanguageAvailable(r.locale) >= TextToSpeech.LANG_AVAILABLE -> {
                    tts.setLanguage(r.locale) >= TextToSpeech.LANG_AVAILABLE
                }
                else -> false
            }
            if (boundExact) {
                resolvedLabel = when (r.locale.country.uppercase(Locale.ROOT)) {
                    "GB" -> "系统英音"
                    "US" -> "系统美音"
                    "CN" -> "系统中文"
                    else -> if (r.locale.language == "zh") "系统中文" else "系统语音"
                }
            } else if (!exactOnly) {
                val fallbackChoices = voiceChoices(r.locale).filter { it != r.locale } + listOf(r.locale)
                val fallback = fallbackChoices.firstOrNull { candidate ->
                    val v = selectMatchingVoice(voices, candidate)
                    if (v != null) {
                        tts.setLanguage(v.locale)
                        tts.setVoice(v) == TextToSpeech.SUCCESS
                    } else {
                        tts.setLanguage(candidate) >= TextToSpeech.LANG_AVAILABLE
                    }
                } ?: return@runCatching false
                resolvedLabel = when {
                    r.locale.country.equals("GB", true) && fallback.country.equals("US", true) ->
                        "系统美音（系统缺英音，离线兜底）"
                    r.locale.country.equals("US", true) && fallback.country.equals("GB", true) ->
                        "系统英音（系统缺美音，离线兜底）"
                    r.locale.language == "en" -> "系统通用英语（未分英美）"
                    r.locale.language == "zh" -> "系统中文"
                    else -> "系统语音"
                }
            } else {
                return@runCatching false
            }
            tts.setSpeechRate(r.rate.coerceIn(0.5f, 2.0f)) != TextToSpeech.ERROR &&
                tts.speak(r.text, TextToSpeech.QUEUE_FLUSH, null, r.id) == TextToSpeech.SUCCESS
        }.getOrDefault(false)

        if (!accepted) {
            main.removeCallbacks(timeout)
            r.activeSystem = false
            onSystemSpeakFailed(r)
        } else {
            _diagnostics.value = _diagnostics.value.copy(lastSource = resolvedLabel)
        }
    }

    private fun onSystemSpeakFailed(r: Request) {
        if (current !== r) return
        main.removeCallbacks(timeout)
        if (r.activeSystem) {
            r.activeSystem = false
            if (ready) runCatching { engine?.stop() }
            val next = r.copy(id = (++sequence).toString(), activeSystem = false)
            current = next
            if (!next.onlineAttempted) {
                tryOnlineFallback(next)
            } else if (!next.systemFallbackAttempted && !failed && ready && next.locale.language == "en" && genericEnAvailable) {
                speakWithSystem(next, exactOnly = false)
            } else {
                finish(next, false)
            }
            return
        }
        if (!r.onlineAttempted) {
            tryOnlineFallback(r)
        } else if (!r.systemFallbackAttempted && !failed && ready && r.locale.language == "en" && genericEnAvailable) {
            speakWithSystem(r, exactOnly = false)
        } else {
            finish(r, false)
        }
    }

    private fun tryOnlineFallback(r: Request) {
        if (current !== r) return
        main.removeCallbacks(timeout)
        if (r.onlineAttempted || !isOnlinePronunciationCandidate(r.text, r.locale)) {
            fallbackAfterOnline(r)
            return
        }
        r.onlineAttempted = true
        val targetAccent = if (r.locale.country.equals("GB", ignoreCase = true)) Accent.UK else Accent.US
        val allowNetwork = allowLiveOnlineFetch() && isOnlinePronunciationEnabled()
        val candidates = sourceConfig.orderedCandidates()
        val maxSeg = candidates.firstOrNull()?.maxSegmentChars ?: 140
        val segments = splitLongSpeechSegments(r.text, maxSeg)
        if (segments.isEmpty()) {
            fallbackAfterOnline(r)
            return
        }
        onlineJob?.cancel()
        onlineJob = scope.launch {
            var nextDeferred: Deferred<OnlineAudioHit?>? = null
            try {
                for (index in segments.indices) {
                    if (current !== r) return@launch
                    val hit = if (index == 0) {
                        withContext(Dispatchers.IO) {
                            runCatching {
                                onlineCache.getOrFetchWithFallback(segments[0], targetAccent, candidates, allowNetwork) {
                                    isActive && isOnlinePronunciationEnabled()
                                }
                            }.getOrNull()
                        }
                    } else {
                        nextDeferred?.await()
                    }
                    if (current !== r) return@launch
                    if (hit == null) {
                        fallbackAfterOnline(r)
                        return@launch
                    }
                    // Pre-fetch the next spoken clause while the current clause is playing.
                    nextDeferred = if (index + 1 < segments.size) {
                        val nextText = segments[index + 1]
                        async(Dispatchers.IO) {
                            runCatching {
                                onlineCache.getOrFetchWithFallback(nextText, targetAccent, candidates, allowNetwork) {
                                    isActive && isOnlinePronunciationEnabled()
                                }
                            }.getOrNull()
                        }
                    } else null

                    val accentName = if (targetAccent == Accent.UK) "英音" else "美音"
                    val segSuffix = if (segments.size > 1) "（${index + 1}/${segments.size}段）" else ""
                    val hitLabel = if (hit.fromCache) "${hit.sourceName} · $accentName（本地缓存）$segSuffix"
                    else "${hit.sourceName} · $accentName$segSuffix"

                    val played = playLocalAudioFile(r, hit.file, hitLabel)
                    if (!played) {
                        if (current === r) fallbackAfterOnline(r)
                        return@launch
                    }
                }
                if (current === r) {
                    refreshCacheMetrics()
                    finish(r, true)
                }
            } finally {
                nextDeferred?.cancel()
            }
        }
    }

    private suspend fun playLocalAudioFile(r: Request, file: File, sourceLabel: String): Boolean {
        val preparedPlayer = withContext(Dispatchers.IO) {
            var created: MediaPlayer? = null
            try {
                val mp = MediaPlayer().also { created = it }
                mp.setAudioAttributes(attributes)
                mp.setDataSource(file.absolutePath)
                if (!currentCoroutineContext().isActive) {
                    runCatching { mp.release() }
                    created = null
                    null
                } else {
                    mp
                }
            } catch (ce: CancellationException) {
                runCatching { created?.release() }
                throw ce
            } catch (_: Exception) {
                runCatching { created?.release() }
                null
            }
        }
        if (current !== r) {
            releasePlayerAsync(preparedPlayer)
            return false
        }
        if (preparedPlayer == null) return false

        return suspendCancellableCoroutine { cont ->
            val old = player
            player = preparedPlayer
            releasePlayerAsync(old)
            fun settle(ok: Boolean) {
                if (cont.isActive) cont.resume(ok)
            }
            preparedPlayer.setOnErrorListener { mp, _, _ ->
                if (player === mp) player = null
                releasePlayerAsync(mp)
                settle(false)
                true
            }
            preparedPlayer.setOnCompletionListener { mp ->
                if (player === mp) player = null
                releasePlayerAsync(mp)
                settle(true)
            }
            preparedPlayer.setOnPreparedListener { mp ->
                if (current !== r || !cont.isActive) {
                    if (player === mp) player = null
                    releasePlayerAsync(mp)
                    settle(false)
                    return@setOnPreparedListener
                }
                runCatching {
                    if (r.rate != 1f) {
                        runCatching { mp.playbackParams = mp.playbackParams.setSpeed(r.rate.coerceIn(0.5f, 2.0f)) }
                    }
                    _diagnostics.value = _diagnostics.value.copy(
                        lastSource = sourceLabel,
                        lastErrorCategory = ""
                    )
                    mp.start()
                }.onFailure {
                    if (player === mp) player = null
                    releasePlayerAsync(mp)
                    settle(false)
                }
            }
            cont.invokeOnCancellation {
                if (player === preparedPlayer) player = null
                releasePlayerAsync(preparedPlayer)
            }
            runCatching { preparedPlayer.prepareAsync() }.onFailure {
                if (player === preparedPlayer) player = null
                releasePlayerAsync(preparedPlayer)
                settle(false)
            }
        }
    }

    private fun fallbackAfterOnline(r: Request) {
        if (current !== r) return
        val old = player
        player = null
        releasePlayerAsync(old)
        if (!failed && ready && !r.systemFallbackAttempted && r.locale.language == "en" && genericEnAvailable) {
            speakWithSystem(r, exactOnly = false)
        } else {
            _diagnostics.value = _diagnostics.value.copy(
                lastErrorCategory = if (isOnlinePronunciationEnabled()) "系统缺少该口音，获取发音失败，可在语音设置中切换发音源"
                    else "系统缺少该口音，本机也未缓存该词。可在语音设置中准备离线发音。"
            )
            finish(r, false)
        }
    }

    private fun requestTransientFocus() {
        focusRequest?.let { runCatching { audioManager?.requestAudioFocus(it) } }
    }

    private fun abandonTransientFocus() {
        focusRequest?.let { runCatching { audioManager?.abandonAudioFocusRequest(it) } }
    }

    private fun releasePlayerAsync(target: MediaPlayer?) {
        if (target == null) return
        if (releaseExecutor.isShutdown) {
            runCatching { target.release() }
            return
        }
        runCatching {
            releaseExecutor.execute {
                runCatching {
                    if (target.isPlaying) target.stop()
                }
                runCatching { target.release() }
            }
        }.onFailure { runCatching { target.release() } }
    }

    private fun initEngineIfNeeded(): Boolean {
        if (engine != null) return true
        val token = ++generation
        val customPkg = selectedEnginePackage()
        return try {
            val listener = TextToSpeech.OnInitListener { status ->
                main.post {
                    if (generation == token) initialized(status)
                }
            }
            engine = if (customPkg.isNotEmpty()) TextToSpeech(app, listener, customPkg) else TextToSpeech(app, listener)
            true
        } catch (_: RuntimeException) {
            failed = true
            _diagnostics.value = _diagnostics.value.copy(
                ttsReady = false,
                ttsFailed = true,
                lastErrorCategory = "系统语音引擎初始化失败，将使用联网缓存发音"
            )
            false
        }
    }

    private fun initialized(status: Int) {
        val tts = engine ?: return
        if (status != TextToSpeech.SUCCESS) {
            failed = true
            _diagnostics.value = _diagnostics.value.copy(
                ttsReady = false,
                ttsFailed = true,
                lastErrorCategory = "系统语音不可用，将使用联网缓存发音"
            )
            current?.takeIf { it.waitingInit }?.let { pending ->
                pending.waitingInit = false
                main.removeCallbacks(timeout)
                routeWithKnownSystemState(pending)
            }
            return
        }
        ready = true
        tts.setAudioAttributes(attributes)
        val installedVoices = runCatching { tts.voices.orEmpty() }.getOrDefault(emptyList())
        usAvailable = selectMatchingVoice(installedVoices, Locale.US) != null ||
            runCatching { tts.isLanguageAvailable(Locale.US) >= TextToSpeech.LANG_COUNTRY_AVAILABLE }.getOrDefault(false)
        ukAvailable = selectMatchingVoice(installedVoices, Locale.UK) != null ||
            runCatching { tts.isLanguageAvailable(Locale.UK) >= TextToSpeech.LANG_COUNTRY_AVAILABLE }.getOrDefault(false)
        genericEnAvailable = usAvailable || ukAvailable ||
            runCatching { tts.isLanguageAvailable(Locale.ENGLISH) >= TextToSpeech.LANG_AVAILABLE }.getOrDefault(false)
        zhAvailable = runCatching {
            tts.isLanguageAvailable(Locale.CHINA) >= TextToSpeech.LANG_AVAILABLE ||
                tts.isLanguageAvailable(Locale.CHINESE) >= TextToSpeech.LANG_AVAILABLE
        }.getOrDefault(false)
        val installedEngines = runCatching {
            tts.engines.orEmpty().map { TtsEngineInfo(it.name.orEmpty(), it.label.orEmpty().ifBlank { it.name.orEmpty() }) }
                .filter { it.packageName.isNotBlank() }
                .distinctBy { it.packageName }
        }.getOrDefault(emptyList())
        val statusTip = when {
            !genericEnAvailable -> "系统暂无英语语音，将自动使用联网缓存发音"
            usAvailable && !ukAvailable -> "美音优先走系统语音；系统无独立英音，英音将走联网缓存"
            !usAvailable && ukAvailable -> "英音优先走系统语音；系统无独立美音，美音将走联网缓存"
            !usAvailable && !ukAvailable -> "系统仅含通用英语（未分英美），将按口音优先走联网缓存"
            else -> ""
        }
        _diagnostics.value = _diagnostics.value.copy(
            ttsReady = true,
            ttsFailed = false,
            usAvailable = usAvailable,
            ukAvailable = ukAvailable,
            genericEnAvailable = genericEnAvailable,
            zhAvailable = zhAvailable,
            availableEngines = installedEngines,
            lastErrorCategory = statusTip
        )
        tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(id: String?) {
                main.post {
                    if (current?.id == id) main.removeCallbacks(timeout)
                }
            }
            override fun onDone(id: String?) {
                main.post {
                    current?.takeIf { it.id == id && it.activeSystem }?.let { finish(it, true) }
                }
            }
            @Deprecated("Required by TTS")
            override fun onError(id: String?) {
                main.post {
                    current?.takeIf { it.id == id && it.activeSystem }?.let(::onSystemSpeakFailed)
                }
            }
            override fun onError(utteranceId: String?, errorCode: Int) {
                main.post {
                    current?.takeIf { it.id == utteranceId && it.activeSystem }?.let(::onSystemSpeakFailed)
                }
            }
            override fun onStop(utteranceId: String?, interrupted: Boolean) {
                main.post {
                    if (!interrupted) {
                        current?.takeIf { it.id == utteranceId && it.activeSystem }?.let { finish(it, false) }
                    }
                }
            }
        })
        current?.takeIf { it.waitingInit }?.let { pending ->
            pending.waitingInit = false
            main.removeCallbacks(timeout)
            routeWithKnownSystemState(pending)
        }
    }

    private fun finish(r: Request, success: Boolean) {
        if (current !== r) return
        current = null
        onlineJob?.cancel()
        onlineJob = null
        main.removeCallbacks(timeout)
        val old = player
        player = null
        releasePlayerAsync(old)
        abandonTransientFocus()
        if (!success && !quiet) {
            Toast.makeText(app, "这段内容没有可用读音，可在设置中检查系统语音或切换发音源", Toast.LENGTH_SHORT).show()
        }
        r.done(success)
    }

    override fun stop() {
        onlineJob?.cancel()
        onlineJob = null
        val r = current ?: return
        current = null
        main.removeCallbacks(timeout)
        val old = player
        player = null
        releasePlayerAsync(old)
        if (ready && r.activeSystem) runCatching { engine?.stop() }
        abandonTransientFocus()
        r.done(false)
    }

    fun release() {
        stop()
        prefetchJob?.cancel()
        prefetchJob = null
        generation++
        scope.cancel()
        runCatching { engine?.shutdown() }
        engine = null
        ready = false
        main.removeCallbacksAndMessages(null)
        releaseExecutor.shutdown()
    }

    companion object {
        const val KEY_ONLINE_PRONUNCIATION = "online_pronunciation"
    }
}
