package com.anonenglish.app.ui

import android.content.Context
import android.net.Uri
import com.anonenglish.app.data.ListeningAudioCacheManager
import com.anonenglish.app.ui.components.withFeedback
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.media3.common.*
import androidx.media3.common.audio.AudioProcessor.AudioFormat
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import java.nio.ByteBuffer
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class AudioStatus { IDLE, PREPARING, PLAYING, PAUSED, ERROR }

data class ExamAudioState(
    val status: AudioStatus = AudioStatus.IDLE,
    val positionMs: Int = 0,
    val durationMs: Int = 0,
    val rate: Float = 1f,
    val error: String? = null,
    val noise: NoiseMode = NoiseMode.LIGHT,
    val isOfflineCached: Boolean = false,
    val loopStart: Int? = null,
    val loopEnd: Int? = null
) {
    val canMarkLoop: Boolean get() = when {
        loopEnd != null -> true
        loopStart == null -> durationMs - positionMs >= 1000
        else -> positionMs <= durationMs && positionMs - loopStart >= 1000
    }

    internal fun nextMarker() = when {
        !canMarkLoop -> this
        loopStart == null -> copy(loopStart = positionMs)
        loopEnd == null -> copy(loopEnd = positionMs, positionMs = loopStart)
        else -> clearLoop()
    }

    internal fun clearLoop() = copy(loopStart = null, loopEnd = null)

    internal fun seek(position: Int): ExamAudioState {
        val target = position.coerceIn(0, durationMs.takeIf { it > 0 } ?: Int.MAX_VALUE)
        val outside = loopStart != null && loopEnd != null && target !in loopStart until loopEnd
        return (if (outside) clearLoop() else this).copy(positionMs = target)
    }
}

@Composable
internal fun NoiseSelector(mode: NoiseMode, change: (NoiseMode) -> Unit) {
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        NoiseMode.entries.forEach { option ->
            FilterChip(mode == option, withFeedback { change(option) }, { Text(option.label) })
        }
    }
}

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
internal class ExamProcessor(@Volatile var mode: NoiseMode) : BaseAudioProcessor() {
    private var filters = emptyArray<SpeechFilter>()

    override fun onConfigure(inputAudioFormat: AudioFormat): AudioFormat =
        if (inputAudioFormat.encoding == C.ENCODING_PCM_16BIT) inputAudioFormat else AudioFormat.NOT_SET

    override fun onFlush() {
        val format = inputAudioFormat
        filters = Array(format.channelCount.coerceAtLeast(0)) { SpeechFilter(format.sampleRate) }
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val out = replaceOutputBuffer(inputBuffer.remaining())
        val selected = mode
        val frameSize = filters.size * 2
        require(frameSize > 0 && inputBuffer.remaining() % frameSize == 0)
        while (inputBuffer.hasRemaining()) {
            for (filter in filters) out.putShort(filter.process(inputBuffer.short, selected))
        }
        out.flip()
    }
}

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
class ExamAudioPlayer(context: Context, private val practiceId: String? = null) {
    private val app = context.applicationContext
    private val prefs = app.getSharedPreferences("exam_audio", 0)
    private val processor = ExamProcessor(NoiseMode.entries.find { it.name == prefs.getString("mode", null) } ?: NoiseMode.LIGHT)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val positionKey = practiceId?.let { "position_$it" }
    private val restored = positionKey?.let { prefs.getInt(it, 0).coerceAtLeast(0) } ?: 0
    private var lastSaved = restored
    private val _state = MutableStateFlow(ExamAudioState(
        noise = processor.mode, positionMs = restored,
        status = if (restored > 0) AudioStatus.PAUSED else AudioStatus.IDLE,
        rate = if (practiceId != null) prefs.getFloat("practiceSpeed", 1f).coerceIn(.75f, 1.25f) else 1f
    ))
    val state: StateFlow<ExamAudioState> = _state.asStateFlow()
    private var player: ExoPlayer? = null
    private var currentUrl: String? = null
    private var currentSourceUri: String? = null
    private var ticker: Job? = null
    private var startSeq = 0
    private var hasPreparedCurrent = false

    fun refreshCacheStatus(url: String) {
        scope.launch {
            val cached = withContext(Dispatchers.IO) { ListeningAudioCacheManager.cachedFile(app, url) != null }
            _state.value = _state.value.copy(isOfflineCached = cached)
        }
    }

    private fun newPlayer(): ExoPlayer {
        val factory = object : DefaultRenderersFactory(app) {
            override fun buildAudioSink(context: Context, enableFloatOutput: Boolean,
                                        enableAudioTrackPlaybackParams: Boolean): AudioSink =
                DefaultAudioSink.Builder(context).setAudioProcessors(arrayOf(processor)).build()
        }
        return ExoPlayer.Builder(app, factory).build().apply {
            setAudioAttributes(AudioAttributes.Builder().setUsage(C.USAGE_MEDIA)
                .setContentType(C.AUDIO_CONTENT_TYPE_SPEECH).build(), true)
            addListener(object : Player.Listener {
                override fun onEvents(source: Player, events: Player.Events) {
                    if (source === player) sync(source)
                }
            })
        }
    }

    private fun sync(p: Player) {
        val loop = state.value
        if (p.playbackState == Player.STATE_ENDED && p.playWhenReady && p.playerError == null &&
            loop.loopStart != null && loop.loopEnd != null && loop.loopStart < p.duration
        ) {
            p.seekTo(loop.loopStart.toLong())
            return
        }
        val status = when {
            p.playerError != null -> AudioStatus.ERROR
            p.isPlaying -> AudioStatus.PLAYING
            p.playWhenReady && p.playbackState == Player.STATE_BUFFERING -> AudioStatus.PREPARING
            else -> AudioStatus.PAUSED
        }
        if (p.playerError == null && p.playbackState == Player.STATE_READY) {
            hasPreparedCurrent = true
        }
        val keepSavedPosition = status == AudioStatus.ERROR ||
            (p.playbackState == Player.STATE_IDLE && !hasPreparedCurrent)
        val nextPosition = if (keepSavedPosition) _state.value.positionMs
            else p.currentPosition.coerceAtLeast(0).toInt()
        val nextDuration = if (p.duration != C.TIME_UNSET && p.duration > 0) p.duration.toInt()
            else _state.value.durationMs
        _state.value = _state.value.copy(
            status = status,
            durationMs = nextDuration,
            positionMs = nextPosition,
            error = if (status == AudioStatus.ERROR) {
                if (_state.value.isOfflineCached) "离线音频播放异常，可在设置中删除后重新下载。"
                else "听力加载失败，请检查网络或前往「设置 → 真题听力离线缓存」下载后重试。仍可对照选项练习。"
            } else null
        )
        if (status != AudioStatus.PLAYING) {
            if (p.playbackState == Player.STATE_ENDED) savePosition()
            ticker?.cancel()
        } else if (ticker?.isActive != true) {
            ticker = scope.launch {
                while (isActive) {
                    val remaining = state.value.loopEnd?.let { it - p.currentPosition }
                    delay(if (remaining == null) 400L else (remaining / state.value.rate).toLong().coerceIn(40L, 400L))
                    val current = p.currentPosition.toInt()
                    val from = state.value.loopStart
                    val to = state.value.loopEnd
                    if (from != null && to != null && current >= to) {
                        p.seekTo(from.toLong())
                        _state.value = state.value.copy(positionMs = from)
                    } else {
                        _state.value = _state.value.copy(positionMs = current)
                        if (kotlin.math.abs(current - lastSaved) >= 5000) savePosition()
                    }
                }
            }
        }
    }

    fun playOrToggle(url: String) {
        val p = player
        if (url == currentUrl && p != null && p.playWhenReady &&
            p.playerError == null && p.playbackState != Player.STATE_ENDED) pause()
        else start(url, null)
    }

    fun playFrom(url: String, startSec: Float) {
        clearLoop()
        start(url, (startSec * 1000).toLong().coerceAtLeast(0))
    }

    private fun start(url: String, target: Long?) {
        val seq = ++startSeq
        scope.launch {
            val localFile = withContext(Dispatchers.IO) { ListeningAudioCacheManager.cachedFile(app, url) }
            if (seq != startSeq) return@launch
            runCatching {
                val p = player ?: newPlayer().also { player = it }
                val resolvedUri = if (localFile != null) Uri.fromFile(localFile) else Uri.parse(url)
                val uriString = resolvedUri.toString()
                _state.value = _state.value.copy(isOfflineCached = localFile != null)
                if (url != currentUrl) {
                    clearLoop()
                }
                if (url != currentUrl || uriString != currentSourceUri) {
                    val startAt = if (currentUrl == null && practiceId != null || currentUrl == url)
                        state.value.positionMs.toLong() else 0L
                    hasPreparedCurrent = false
                    p.setMediaItem(MediaItem.fromUri(resolvedUri), target ?: startAt)
                    currentUrl = url
                    currentSourceUri = uriString
                } else if (target != null || p.playbackState == Player.STATE_ENDED) {
                    if (target == null && p.playbackState == Player.STATE_ENDED) clearLoop()
                    p.seekTo(target ?: 0L)
                }
                if (p.playbackState == Player.STATE_IDLE) p.prepare()
                p.setPlaybackSpeed(state.value.rate)
                p.play()
                sync(p)
            }.onFailure {
                ticker?.cancel()
                player?.release()
                player = null
                currentUrl = null
                currentSourceUri = null
                hasPreparedCurrent = false
                _state.value = _state.value.copy(status = AudioStatus.ERROR, error = "无法初始化听力，请重试。")
            }
        }
    }

    fun seekTo(ms: Int) {
        val next = state.value.seek(ms)
        _state.value = next
        player?.seekTo(next.positionMs.toLong())
        savePosition(forceFromState = true)
    }

    fun markLoop() {
        val before = state.value
        val next = before.nextMarker()
        _state.value = next
        if (before.loopEnd == null && next.loopEnd != null) seekTo(next.positionMs)
    }

    fun clearLoop() {
        _state.value = state.value.clearLoop()
    }

    private fun savePosition(forceFromState: Boolean = false) {
        val key = positionKey ?: return
        val p = player
        if (!forceFromState && (state.value.status == AudioStatus.ERROR || p?.playerError != null ||
                (p != null && p.playbackState == Player.STATE_IDLE && !hasPreparedCurrent))) {
            return
        }
        val duration = state.value.durationMs
        val ms = if (forceFromState || p == null) state.value.positionMs else p.currentPosition.toInt()
        val value = if (ms < 500 || duration > 0 && ms >= duration - 1500) 0 else ms
        if (lastSaved == value) return
        lastSaved = value
        prefs.edit().putInt(key, value).apply()
    }

    fun setRate(rate: Float) {
        _state.value = state.value.copy(rate = rate)
        if (practiceId != null) prefs.edit().putFloat("practiceSpeed", rate).apply()
        player?.setPlaybackSpeed(rate)
    }

    fun setNoise(mode: NoiseMode) {
        processor.mode = mode
        _state.value = state.value.copy(noise = mode)
        prefs.edit().putString("mode", mode.name).apply()
    }

    fun pause() {
        player?.pause()
        savePosition()
    }

    fun release() {
        savePosition()
        scope.cancel()
        val previous = player
        player = null
        previous?.release()
    }
}
