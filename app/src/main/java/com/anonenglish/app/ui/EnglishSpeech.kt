package com.anonenglish.app.ui

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.widget.Toast
import com.anonenglish.app.model.Accent
import com.anonenglish.app.model.LessonLine
import com.anonenglish.app.model.SentencePlayer
import java.util.Locale
import java.util.concurrent.Executors
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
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

internal data class Clip(val offset: Long, val length: Long)

data class TtsEngineInfo(
    val packageName: String,
    val label: String
)

data class VoiceDiagnostics(
    val offlineLoaded: Boolean = false,
    val offlineCount: Int = 0,
    val ttsReady: Boolean = false,
    val ttsFailed: Boolean = false,
    val usAvailable: Boolean = false,
    val ukAvailable: Boolean = false,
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
        var packed: Boolean = false,
        var system: Boolean = false
    )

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
            selectedEngine = voicePrefs.getString("tts_engine", "").orEmpty()
        )
    )
    val diagnostics: StateFlow<VoiceDiagnostics> = _diagnostics.asStateFlow()

    init {
        // Warm up the offline voice index off the main thread so the first tap speaks immediately.
        scope.launch(Dispatchers.IO) {
            val map = runCatching { OfflineVoices.load(app) }.getOrNull()
            if (map != null) {
                _diagnostics.value = _diagnostics.value.copy(
                    offlineLoaded = true,
                    offlineCount = map.size
                )
            }
        }
    }

    private fun preferOffline(): Boolean = voicePrefs.getBoolean("offline", false)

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
        if (locale.language == "en" && (preferOffline() || englishTtsUnavailable)) {
            tryPack(r)
        } else {
            system(r)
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
        val usOk = runCatching { tts.isLanguageAvailable(Locale.US) >= TextToSpeech.LANG_AVAILABLE }.getOrDefault(false)
        val ukOk = runCatching { tts.isLanguageAvailable(Locale.UK) >= TextToSpeech.LANG_AVAILABLE }.getOrDefault(false)
        val enOk = usOk || ukOk || runCatching { tts.isLanguageAvailable(Locale.ENGLISH) >= TextToSpeech.LANG_AVAILABLE }.getOrDefault(false)
        val zhOk = runCatching {
            tts.isLanguageAvailable(Locale.CHINA) >= TextToSpeech.LANG_AVAILABLE ||
                tts.isLanguageAvailable(Locale.CHINESE) >= TextToSpeech.LANG_AVAILABLE
        }.getOrDefault(false)
        englishTtsUnavailable = !enOk
        val installedEngines = runCatching {
            tts.engines.orEmpty().map { TtsEngineInfo(it.name.orEmpty(), it.label.orEmpty().ifBlank { it.name.orEmpty() }) }
                .filter { it.packageName.isNotBlank() }
                .distinctBy { it.packageName }
        }.getOrDefault(emptyList())
        _diagnostics.value = _diagnostics.value.copy(
            ttsReady = true,
            ttsFailed = false,
            usAvailable = usOk,
            ukAvailable = ukOk,
            zhAvailable = zhOk,
            availableEngines = installedEngines,
            lastErrorCategory = if (!enOk) "系统引擎暂不支持英语（已自动走内置美音）" else ""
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
        var chosenLocale: Locale? = null
        val accepted = runCatching {
            val matched = voiceChoices(r.locale).firstOrNull {
                tts.setLanguage(it) >= TextToSpeech.LANG_AVAILABLE
            } ?: return@runCatching false
            chosenLocale = matched
            tts.setSpeechRate(r.rate.coerceIn(0.5f, 2.0f)) != TextToSpeech.ERROR &&
                tts.speak(r.text, TextToSpeech.QUEUE_FLUSH, null, r.id) == TextToSpeech.SUCCESS
        }.getOrDefault(false)
        if (!accepted) {
            if (r.locale.language == "en" && chosenLocale == null) englishTtsUnavailable = true
            tryPack(r)
        } else {
            val label = when (chosenLocale?.country) {
                "GB" -> "系统英音"
                "US" -> "系统美音"
                "CN" -> "系统中文"
                else -> "系统语音"
            }
            _diagnostics.value = _diagnostics.value.copy(lastSource = label)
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
}
