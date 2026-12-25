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
    val isOfflineCached: Boolean = false
)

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
class ExamAudioPlayer(context: Context) {
    private val app = context.applicationContext
    private val prefs = app.getSharedPreferences("exam_audio", 0)
    private val processor = ExamProcessor(NoiseMode.entries.find { it.name == prefs.getString("mode", null) } ?: NoiseMode.LIGHT)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val _state = MutableStateFlow(ExamAudioState(noise = processor.mode))
    val state: StateFlow<ExamAudioState> = _state.asStateFlow()
    private var player: ExoPlayer? = null
    private var currentUrl: String? = null
    private var currentSourceUri: String? = null
    private var ticker: Job? = null

    fun refreshCacheStatus(url: String) {
        val cached = ListeningAudioCacheManager.cachedFile(app, url) != null
        _state.value = _state.value.copy(isOfflineCached = cached)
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
        val status = when {
            p.playerError != null -> AudioStatus.ERROR
            p.isPlaying -> AudioStatus.PLAYING
            p.playWhenReady && p.playbackState == Player.STATE_BUFFERING -> AudioStatus.PREPARING
            else -> AudioStatus.PAUSED
        }
        _state.value = _state.value.copy(
            status = status, durationMs = p.duration.coerceAtLeast(0).toInt(),
            positionMs = p.currentPosition.coerceAtLeast(0).toInt(),
            error = if (status == AudioStatus.ERROR) {
                if (_state.value.isOfflineCached) "离线音频播放异常，可在设置中删除后重新下载。"
                else "听力加载失败，请检查网络或前往「设置 → 真题听力离线缓存」下载后重试。仍可对照选项练习。"
            } else null
        )
        if (status != AudioStatus.PLAYING) {
            ticker?.cancel()
        } else if (ticker?.isActive != true) {
            ticker = scope.launch {
                while (isActive) {
                    delay(400)
                    _state.value = _state.value.copy(positionMs = p.currentPosition.toInt())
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

    fun playFrom(url: String, startSec: Float) = start(url, (startSec * 1000).toLong().coerceAtLeast(0))

    private fun start(url: String, target: Long?) {
        runCatching {
            val p = player ?: newPlayer().also { player = it }
            val localFile = ListeningAudioCacheManager.cachedFile(app, url)
            val resolvedUri = if (localFile != null) Uri.fromFile(localFile) else Uri.parse(url)
            val uriString = resolvedUri.toString()
            _state.value = _state.value.copy(isOfflineCached = localFile != null)
            if (url != currentUrl || uriString != currentSourceUri) {
                p.setMediaItem(MediaItem.fromUri(resolvedUri), target ?: 0L)
                currentUrl = url
                currentSourceUri = uriString
            } else if (target != null || p.playbackState == Player.STATE_ENDED) {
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
            _state.value = _state.value.copy(status = AudioStatus.ERROR, error = "无法初始化听力，请重试。")
        }
    }

    fun seekTo(ms: Int) {
        player?.seekTo(ms.coerceIn(0, state.value.durationMs).toLong())
    }

    fun setRate(rate: Float) {
        _state.value = state.value.copy(rate = rate)
        player?.setPlaybackSpeed(rate)
    }

    fun setNoise(mode: NoiseMode) {
        processor.mode = mode
        _state.value = state.value.copy(noise = mode)
        prefs.edit().putString("mode", mode.name).apply()
    }

    fun pause() {
        player?.pause()
    }

    fun release() {
        scope.cancel()
        val previous = player
        player = null
        previous?.release()
    }
}
