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
import com.anonenglish.app.model.Accent
import com.anonenglish.app.model.LessonLine
import com.anonenglish.app.model.SentencePlayer
import java.io.File
import java.net.URLEncoder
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

private val onlineCandidateRegex = Regex("^[A-Za-z][A-Za-z'\\- ]{0,58}[A-Za-z.!?]?$")

internal fun isOnlinePronunciationCandidate(text: String, locale: Locale): Boolean {
    if (!locale.language.equals("en", ignoreCase = true)) return false
    val cleaned = normalizeVoiceKey(text).trimEnd('.', '!', '?', ',', ';', ':').trim()
    if (cleaned.isEmpty() || cleaned.length > 60) return false
    val wordCount = cleaned.split(' ').count { it.isNotBlank() }
    if (wordCount !in 1..4) return false
    return onlineCandidateRegex.matches(cleaned)
}

internal fun onlinePronunciationUrl(text: String, accent: Accent): String {
    val cleaned = normalizeVoiceKey(text).trimEnd('.', '!', '?', ',', ';', ':').trim()
    val encoded = URLEncoder.encode(cleaned, Charsets.UTF_8.name())
    val type = if (accent == Accent.UK) 1 else 2
    return "https://dict.youdao.com/dictvoice?audio=$encoded&type=$type"
}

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

internal data class OnlineAudioHit(val file: File, val fromCache: Boolean)

internal class OnlinePronunciationCache(
    private val rootDir: File,
    private val fetcher: (String) -> ByteArray? = defaultFetcher
) {
    fun cacheFileFor(text: String, accent: Accent): File {
        val cleaned = normalizeVoiceKey(text).trimEnd('.', '!', '?', ',', ';', ':').trim()
        val digest = MessageDigest.getInstance("SHA-256").digest(cleaned.toByteArray(Charsets.UTF_8))
        val hex = digest.take(12).joinToString("") { "%02x".format(it) }
        val sub = File(rootDir, if (accent == Accent.UK) "uk" else "us")
        return File(sub, "$hex.mp3")
    }

    fun cachedCount(): Int {
        if (!rootDir.isDirectory) return 0
        val uk = File(rootDir, "uk").listFiles { f -> f.isFile && f.extension == "mp3" }?.size ?: 0
        val us = File(rootDir, "us").listFiles { f -> f.isFile && f.extension == "mp3" }?.size ?: 0
        return uk + us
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

    fun getOrFetch(text: String, accent: Accent): OnlineAudioHit? {
        val target = cacheFileFor(text, accent)
        if (target.isFile && target.length() >= 256L) {
            runCatching { target.setLastModified(System.currentTimeMillis()) }
            return OnlineAudioHit(target, fromCache = true)
        }
        val url = onlinePronunciationUrl(text, accent)
        val payload = runCatching { fetcher(url) }.getOrNull() ?: return null
        if (!isLikelyAudioPayload(payload)) return null
        val parent = target.parentFile ?: return null
        parent.mkdirs()
        val part = File(parent, "${target.name}.${System.nanoTime()}.part")
        return try {
            part.writeBytes(payload)
            if (target.exists()) target.delete()
            if (!part.renameTo(target)) {
                part.copyTo(target, overwrite = true)
                part.delete()
            }
            trimIfOversized()
            OnlineAudioHit(target, fromCache = false)
        } catch (_: Exception) {
            runCatching { part.delete() }
            null
        }
    }

    private fun trimIfOversized(maxFiles: Int = 1200) {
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
                .readTimeout(3500, TimeUnit.MILLISECONDS)
                .callTimeout(5000, TimeUnit.MILLISECONDS)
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
                resp.body?.bytes()
            }
        }
    }
}

internal data class Clip(val offset: Long, val length: Long)

data class TtsEngineInfo(
    val packageName: String,
    val label: String
)

data class VoiceDiagnostics(
    val offlineLoaded: Boolean = false,
    val offlineCount: Int = 0,
    val onlineEnabled: Boolean = true,
    val onlineCacheCount: Int = 0,
    val ttsReady: Boolean = false,
    val ttsFailed: Boolean = false,
    val usAvailable: Boolean = false,
    val ukAvailable: Boolean = false,
    val genericEnAvailable: Boolean = false,
    val zhAvailable: Boolean = false,
    val lastSource: String = "",
    val selectedEngine: String = "",
    val availableEngines: List<TtsEngineInfo> = emptyList(),
    val lastErrorCategory: String = ""
)

internal object OfflineVoices {
    @Volatile private var index: Map<String, Clip>? = null
    private val lookupCache = java.util.concurrent.ConcurrentHashMap<String, Clip>()

    @Synchronized fun load(c: Context): Map<String, Clip> {
        index?.let { return it }
        val entries = HashMap<String, Clip>(20000)
        runCatching {
            c.assets.open("voice.tsv").bufferedReader().useLines { lines ->
                lines.forEach { row ->
                    val parts = row.split('\t', limit = 3)
                    if (parts.size == 3) {
                        val off = parts[0].toLongOrNull() ?: return@forEach
                        val len = parts[1].toLongOrNull() ?: return@forEach
                        entries[parts[2]] = Clip(off, len)
                    }
                }
            }
        }
        index = entries
        return entries
    }

    fun find(c: Context, rawText: String): Clip? {
        val exact = rawText.trim().lowercase(Locale.ROOT)
        if (exact.isEmpty()) return null
        lookupCache[exact]?.let { return it }
        val map = load(c)
        val hit = map[exact]
            ?: run {
                val norm = normalizeVoiceKey(rawText)
                map[norm] ?: map[norm.trimEnd('.', '!', '?', ' ')]
            }
        if (hit != null && lookupCache.size < 256) lookupCache[exact] = hit
        return hit
    }

    fun count(): Int = index?.size ?: 0
    fun isLoaded(): Boolean = index != null
}

class EnglishSpeech(context: Context, private val quiet: Boolean = false) : SentencePlayer {
    private val app = context.applicationContext
    private val voicePrefs = app.getSharedPreferences("voice", 0)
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
        var online: Boolean = false,
        var packed: Boolean = false,
        var system: Boolean = false
    )

    private val onlineCache = OnlinePronunciationCache(File(app.cacheDir, "online_pronunciation"))
    private var current: Request? = null
    private var ready = false
    private var failed = false
    private var englishTtsUnavailable = false
    private var engine: TextToSpeech? = null
    private var player: MediaPlayer? = null
    private var sequence = 0L
    private var accent = Accent.US
    private var generation = 0
    private val timeout = Runnable { current?.let { tryPack(it) } }

    private val _diagnostics = MutableStateFlow(
        VoiceDiagnostics(
            offlineLoaded = OfflineVoices.isLoaded(),
            offlineCount = OfflineVoices.count(),
            onlineEnabled = voicePrefs.getBoolean(KEY_ONLINE_PRONUNCIATION, true),
            selectedEngine = voicePrefs.getString("tts_engine", "").orEmpty()
        )
    )
    val diagnostics: StateFlow<VoiceDiagnostics> = _diagnostics.asStateFlow()

    init {
        // Warm up the offline voice index and online cache count off the main thread.
        scope.launch(Dispatchers.IO) {
            val map = runCatching { OfflineVoices.load(app) }.getOrNull()
            val cached = runCatching { onlineCache.cachedCount() }.getOrDefault(0)
            _diagnostics.value = _diagnostics.value.copy(
                offlineLoaded = map != null || _diagnostics.value.offlineLoaded,
                offlineCount = map?.size ?: _diagnostics.value.offlineCount,
                onlineCacheCount = cached
            )
        }
    }

    private fun preferOffline(): Boolean = voicePrefs.getBoolean("offline", false)

    fun isOnlinePronunciationEnabled(): Boolean = voicePrefs.getBoolean(KEY_ONLINE_PRONUNCIATION, true)

    fun setOnlinePronunciationEnabled(enabled: Boolean) {
        voicePrefs.edit().putBoolean(KEY_ONLINE_PRONUNCIATION, enabled).apply()
        _diagnostics.value = _diagnostics.value.copy(onlineEnabled = enabled)
    }

    fun clearOnlineCache() {
        scope.launch(Dispatchers.IO) {
            onlineCache.clear()
            _diagnostics.value = _diagnostics.value.copy(onlineCacheCount = 0)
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
        engine?.shutdown()
        engine = null
        ready = false
        failed = false
        englishTtsUnavailable = false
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
            start(sentence.en, accent.locale, rate) { continuation.resume(it) }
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
        when {
            locale.language == "en" && preferOffline() -> tryPack(r)
            isOnlinePronunciationEnabled() && allowLiveOnlineFetch() && isOnlinePronunciationCandidate(trimmed, locale) ->
                tryOnline(r)
            locale.language == "en" && englishTtsUnavailable -> tryPack(r)
            else -> system(r)
        }
    }

    private fun tryOnline(r: Request) {
        if (r.online) return fallbackAfterOnline(r)
        r.online = true
        val targetAccent = if (r.locale.country.equals("GB", ignoreCase = true)) Accent.UK else Accent.US
        scope.launch {
            val hit = withContext(Dispatchers.IO) {
                runCatching { onlineCache.getOrFetch(r.text, targetAccent) }.getOrNull()
            }
            if (current !== r) return@launch
            if (hit == null) {
                fallbackAfterOnline(r)
                return@launch
            }
            val preparedPlayer = withContext(Dispatchers.IO) {
                runCatching {
                    val p = MediaPlayer()
                    p.setAudioAttributes(attributes)
                    p.setDataSource(hit.file.absolutePath)
                    p
                }.getOrNull()
            }
            if (current !== r) {
                releasePlayerAsync(preparedPlayer)
                return@launch
            }
            if (preparedPlayer == null) {
                fallbackAfterOnline(r)
                return@launch
            }
            val sourceLabel = when {
                targetAccent == Accent.UK && hit.fromCache -> "联网真人英音（已缓存）"
                targetAccent == Accent.UK -> "联网真人英音"
                hit.fromCache -> "联网真人美音（已缓存）"
                else -> "联网真人美音"
            }
            val cachedNow = withContext(Dispatchers.IO) { runCatching { onlineCache.cachedCount() }.getOrDefault(_diagnostics.value.onlineCacheCount) }
            try {
                val old = player
                player = preparedPlayer
                releasePlayerAsync(old)
                preparedPlayer.setOnErrorListener { mp, _, _ ->
                    if (player !== mp) releasePlayerAsync(mp)
                    if (current === r) fallbackAfterOnline(r)
                    true
                }
                preparedPlayer.setOnCompletionListener { finish(r, true) }
                preparedPlayer.setOnPreparedListener { mp ->
                    if (current !== r) {
                        if (player === mp) player = null
                        releasePlayerAsync(mp)
                        return@setOnPreparedListener
                    }
                    runCatching {
                        if (r.rate != 1f) {
                            runCatching { mp.playbackParams = mp.playbackParams.setSpeed(r.rate.coerceIn(0.5f, 2.0f)) }
                        }
                        _diagnostics.value = _diagnostics.value.copy(
                            lastSource = sourceLabel,
                            onlineCacheCount = cachedNow,
                            lastErrorCategory = ""
                        )
                        mp.start()
                    }.onFailure {
                        fallbackAfterOnline(r)
                    }
                }
                preparedPlayer.prepareAsync()
            } catch (_: Exception) {
                fallbackAfterOnline(r)
            }
        }
    }

    private fun fallbackAfterOnline(r: Request) {
        if (current !== r) return
        val old = player
        player = null
        releasePlayerAsync(old)
        if (!failed && !englishTtsUnavailable) system(r) else tryPack(r)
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
                lastErrorCategory = "系统语音引擎初始化失败"
            )
            false
        }
    }

    private fun system(r: Request) {
        if (r.system) return finish(r, false)
        r.system = true
        if (failed || (r.locale.language == "en" && englishTtsUnavailable)) return tryPack(r)
        val waitMs = if (ready) 1200L else 2200L
        main.postDelayed(timeout, waitMs)
        if (ready) return pronounce(r)
        if (!initEngineIfNeeded()) tryPack(r)
    }

    private fun initialized(status: Int) {
        val tts = engine ?: return
        if (status != TextToSpeech.SUCCESS) {
            failed = true
            _diagnostics.value = _diagnostics.value.copy(ttsReady = false, ttsFailed = true)
            current?.takeIf { it.system }?.let(::tryPack)
            return
        }
        ready = true
        tts.setAudioAttributes(attributes)
        val installedVoices = runCatching { tts.voices.orEmpty() }.getOrDefault(emptyList())
        val usOk = selectMatchingVoice(installedVoices, Locale.US) != null ||
            runCatching { tts.isLanguageAvailable(Locale.US) >= TextToSpeech.LANG_COUNTRY_AVAILABLE }.getOrDefault(false)
        val ukOk = selectMatchingVoice(installedVoices, Locale.UK) != null ||
            runCatching { tts.isLanguageAvailable(Locale.UK) >= TextToSpeech.LANG_COUNTRY_AVAILABLE }.getOrDefault(false)
        val genericEnOk = usOk || ukOk ||
            runCatching { tts.isLanguageAvailable(Locale.ENGLISH) >= TextToSpeech.LANG_AVAILABLE }.getOrDefault(false)
        val zhOk = runCatching {
            tts.isLanguageAvailable(Locale.CHINA) >= TextToSpeech.LANG_AVAILABLE ||
                tts.isLanguageAvailable(Locale.CHINESE) >= TextToSpeech.LANG_AVAILABLE
        }.getOrDefault(false)
        englishTtsUnavailable = !genericEnOk
        val installedEngines = runCatching {
            tts.engines.orEmpty().map { TtsEngineInfo(it.name.orEmpty(), it.label.orEmpty().ifBlank { it.name.orEmpty() }) }
                .filter { it.packageName.isNotBlank() }
                .distinctBy { it.packageName }
        }.getOrDefault(emptyList())
        val statusTip = when {
            !genericEnOk -> "系统引擎暂不支持英语（单词走联网真人，长句自动走内置美音）"
            usOk && !ukOk -> "系统语音仅含美音（无独立英音包；单词可用联网真人英音）"
            !usOk && !ukOk && genericEnOk -> "系统仅含通用英语包（未区分英美；单词可用联网真人）"
            else -> ""
        }
        _diagnostics.value = _diagnostics.value.copy(
            ttsReady = true,
            ttsFailed = false,
            usAvailable = usOk,
            ukAvailable = ukOk,
            genericEnAvailable = genericEnOk,
            zhAvailable = zhOk,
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
                    current?.takeIf { it.id == id && it.system }?.let { finish(it, true) }
                }
            }
            @Deprecated("Required by TTS")
            override fun onError(id: String?) {
                main.post {
                    current?.takeIf { it.id == id && it.system }?.let(::tryPack)
                }
            }
            override fun onError(utteranceId: String?, errorCode: Int) {
                main.post {
                    current?.takeIf { it.id == utteranceId && it.system }?.let(::tryPack)
                }
            }
            override fun onStop(utteranceId: String?, interrupted: Boolean) {
                main.post {
                    if (!interrupted) {
                        current?.takeIf { it.id == utteranceId && it.system }?.let { finish(it, false) }
                    }
                }
            }
        })
        current?.takeIf { it.system }?.let(::pronounce)
    }

    private fun pronounce(r: Request) {
        val tts = engine ?: return
        var resolvedLabel = "系统语音"
        var hadAnyLocale = false
        val accepted = runCatching {
            val voices = runCatching { tts.voices.orEmpty() }.getOrDefault(emptyList())
            val exactVoice = selectMatchingVoice(voices, r.locale)
            val bound = when {
                exactVoice != null -> {
                    tts.setLanguage(exactVoice.locale)
                    tts.setVoice(exactVoice) == TextToSpeech.SUCCESS
                }
                r.locale.country.isNotEmpty() &&
                    tts.isLanguageAvailable(r.locale) >= TextToSpeech.LANG_COUNTRY_AVAILABLE -> {
                    tts.setLanguage(r.locale) >= TextToSpeech.LANG_COUNTRY_AVAILABLE
                }
                else -> false
            }
            if (bound) {
                hadAnyLocale = true
                resolvedLabel = when (r.locale.country.uppercase(Locale.ROOT)) {
                    "GB" -> "系统英音"
                    "US" -> "系统美音"
                    "CN" -> "系统中文"
                    else -> "系统语音"
                }
            } else {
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
                hadAnyLocale = true
                resolvedLabel = when {
                    r.locale.country.equals("GB", true) && fallback.country.equals("US", true) ->
                        "系统美音（本机缺英音包）"
                    r.locale.country.equals("US", true) && fallback.country.equals("GB", true) ->
                        "系统英音（本机缺美音包）"
                    r.locale.language == "en" -> "系统通用英语（未分英美）"
                    r.locale.language == "zh" -> "系统中文"
                    else -> "系统语音"
                }
            }
            tts.setSpeechRate(r.rate.coerceIn(0.5f, 2.0f)) != TextToSpeech.ERROR &&
                tts.speak(r.text, TextToSpeech.QUEUE_FLUSH, null, r.id) == TextToSpeech.SUCCESS
        }.getOrDefault(false)
        if (!accepted) {
            if (r.locale.language == "en" && !hadAnyLocale) englishTtsUnavailable = true
            tryPack(r)
        } else {
            _diagnostics.value = _diagnostics.value.copy(lastSource = resolvedLabel)
        }
    }

    private fun tryPack(r: Request) {
        main.removeCallbacks(timeout)
        if (r.packed || r.locale.language != "en") return finish(r, false)
        r.packed = true
        if (r.system) {
            if (ready) runCatching { engine?.stop() }
            // Ignore asynchronous callbacks from the previous utterance.
            current = r.copy(id = (++sequence).toString(), system = false)
        }
        val active = current ?: return
        val attempted = r.system
        scope.launch {
            val clip = withContext(Dispatchers.IO) {
                runCatching { OfflineVoices.find(app, active.text) }.getOrNull()
            }
            if (OfflineVoices.isLoaded() && !_diagnostics.value.offlineLoaded) {
                _diagnostics.value = _diagnostics.value.copy(
                    offlineLoaded = true,
                    offlineCount = OfflineVoices.count()
                )
            }
            if (current !== active) return@launch
            if (clip == null) {
                if (!attempted && !failed && !englishTtsUnavailable) {
                    system(active)
                } else {
                    _diagnostics.value = _diagnostics.value.copy(lastErrorCategory = "离线词库未收录该句，且系统无可用英语语音")
                    finish(active, false)
                }
                return@launch
            }
            val preparedPlayer = withContext(Dispatchers.IO) {
                runCatching {
                    val p = MediaPlayer()
                    p.setAudioAttributes(attributes)
                    app.assets.openFd("voice.pack").use { fd ->
                        p.setDataSource(fd.fileDescriptor, fd.startOffset + clip.offset, clip.length)
                    }
                    p
                }.getOrNull()
            }
            if (current !== active) {
                releasePlayerAsync(preparedPlayer)
                return@launch
            }
            if (preparedPlayer == null) {
                _diagnostics.value = _diagnostics.value.copy(lastErrorCategory = "离线媒体播放器初始化失败")
                if (!attempted && !failed && !englishTtsUnavailable) system(active) else finish(active, false)
                return@launch
            }
            try {
                val old = player
                player = preparedPlayer
                releasePlayerAsync(old)
                preparedPlayer.setOnErrorListener { mp, _, _ ->
                    if (player !== mp) releasePlayerAsync(mp)
                    _diagnostics.value = _diagnostics.value.copy(lastErrorCategory = "离线音频媒体播放失败")
                    finish(active, false)
                    true
                }
                preparedPlayer.setOnCompletionListener { finish(active, true) }
                preparedPlayer.setOnPreparedListener { mp ->
                    if (current !== active) {
                        if (player === mp) player = null
                        releasePlayerAsync(mp)
                        return@setOnPreparedListener
                    }
                    runCatching {
                        if (active.rate != 1f) {
                            mp.playbackParams = mp.playbackParams.setSpeed(active.rate.coerceIn(0.5f, 2.0f))
                        }
                        _diagnostics.value = _diagnostics.value.copy(lastSource = "内置离线美音", lastErrorCategory = "")
                        mp.start()
                    }.onFailure {
                        _diagnostics.value = _diagnostics.value.copy(lastErrorCategory = "离线音频启动播放失败")
                        finish(active, false)
                    }
                }
                preparedPlayer.prepareAsync()
            } catch (_: Exception) {
                _diagnostics.value = _diagnostics.value.copy(lastErrorCategory = "离线音频媒体播放异常")
                finish(active, false)
            }
        }
    }

    private fun finish(r: Request, success: Boolean) {
        if (current !== r) return
        current = null
        main.removeCallbacks(timeout)
        val old = player
        player = null
        releasePlayerAsync(old)
        abandonTransientFocus()
        if (!success && !quiet) {
            Toast.makeText(app, "这段内容没有可用读音，可在设置中检查或切换内置美音", Toast.LENGTH_SHORT).show()
        }
        r.done(success)
    }

    override fun stop() {
        val r = current ?: return
        current = null
        main.removeCallbacks(timeout)
        val old = player
        player = null
        releasePlayerAsync(old)
        if (ready && r.system) runCatching { engine?.stop() }
        abandonTransientFocus()
        r.done(false)
    }

    fun release() {
        stop()
        generation++
        scope.cancel()
        runCatching { engine?.shutdown() }
        engine = null
        ready = false
        main.removeCallbacksAndMessages(null)
        releaseExecutor.shutdown()
    }

    companion object {
        private const val KEY_ONLINE_PRONUNCIATION = "online_pronunciation"
    }
}
