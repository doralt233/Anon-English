package com.anonenglish.app.ui

import android.app.*
import android.content.*
import android.media.*
import android.os.*

import com.anonenglish.app.data.local.WordEntity
import com.anonenglish.app.model.Accent
import java.util.Locale
import kotlinx.coroutines.flow.MutableStateFlow

internal data class Playlist(val words: List<WordEntity>, val accent: Accent, val mode: Int,
                             val gap: Int, val loop: Boolean, val minutes: Int) {
    fun lines(index: Int): List<Pair<String, Locale>> {
        val w = words[index]
        val en = w.english to accent.locale
        return when(mode) {
            0 -> listOf(en,w.meaning to Locale.CHINA,en)
            1 -> listOf(en,w.example to accent.locale,w.translation to Locale.CHINA).filter { it.first.isNotBlank() }
            else -> listOf(en)
        }
    }
}

internal data class RadioState(val text: String = "准备播放", val running: Boolean = false, val paused: Boolean = false)
class VocabRadio : Service() {
    companion object {
        internal val state = MutableStateFlow(RadioState())
        private var pending: Playlist? = null
        internal fun start(c: Context, list: Playlist) {
            if (list.words.isEmpty()) return
            pending = list
            c.startForegroundService(Intent(c,VocabRadio::class.java).setAction("play"))
        }
    }
    private val handler = Handler(Looper.getMainLooper())
    private val timer = Runnable { finish("定时结束") }
    private val audio by lazy { getSystemService(AudioManager::class.java)!! }
    private val usage = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build()
    private val focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN).setAudioAttributes(usage)
        .setOnAudioFocusChangeListener { if (it < 0 && state.value.running) pause() }.build()
    private val lock by lazy { getSystemService(PowerManager::class.java)!!.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK,"Anon:Radio") }
    private val voice by lazy { EnglishSpeech(this, quiet = true) }
    private var skippedTranslation = false
    private var consecutiveEnglishFails = 0
    private lateinit var queue: Playlist
    private var index = 0
    private var part = 0
    private var serial = 0
    private val notification by lazy { getSystemService(NotificationManager::class.java)!! }
    private fun button(icon:Int,title:String,action:String) = Notification.Action.Builder(android.graphics.drawable.Icon.createWithResource(this,icon),title,control(action)).build()
    private fun control(action: String) = PendingIntent.getService(this,0,Intent(this,VocabRadio::class.java).setAction(action),PendingIntent.FLAG_IMMUTABLE)
    private fun display(paused: Boolean = false) {
        val title = "${index+1} / ${queue.words.size}   " + queue.words[index].english
        state.value = RadioState(title,true,paused)
        val note = Notification.Builder(this,"radio").setSmallIcon(android.R.drawable.ic_media_play)
            .setContentTitle("单词随身听" + if (paused) " · 已暂停" else "").setContentText(title)
            .setContentIntent(launchApp()).setOngoing(true).setOnlyAlertOnce(true)
            .addAction(button(android.R.drawable.ic_media_pause,if(paused) "继续" else "暂停","toggle"))
            .addAction(button(android.R.drawable.ic_media_next,"下一词","next"))
            .addAction(button(android.R.drawable.ic_delete,"停止","stop")).build()
        startForeground(82,note)
    }
    private fun cancelLine() { serial++; voice.stop() }
    private fun pause() {
        cancelLine()
        display(true)
        audio.abandonAudioFocusRequest(focus)
        if (lock.isHeld) lock.release()
    }
    private fun finish(message: String) {
        cancelLine()
        state.value = RadioState(message)
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }
    private fun next() {
        cancelLine()
        part = 0
        index++
        if (index >= queue.words.size) {
            if (!queue.loop) return finish("本组播放完毕")
            index = 0
        }
        display(state.value.paused)
        read()
    }
    private fun read() {
        if (state.value.paused || !state.value.running) return
        val (text,lang) = queue.lines(index)[part]
        val id = ++serial
        voice.start(text,lang,1f) { success ->
            if (serial != id) return@start
            if (success && lang.language == "en") consecutiveEnglishFails = 0
            if (!success && lang.language == "en" && part == 0) {
                consecutiveEnglishFails++
                val stopThreshold = minOf(3, queue.words.size)
                if (consecutiveEnglishFails >= stopThreshold) {
                    finish("没有可用读音，请在设置中检查系统语音或开启联网缓存发音")
                    return@start
                }
            }
            if (!success && !skippedTranslation) {
                skippedTranslation = true
                android.widget.Toast.makeText(this,"部分片段缺少语音，已自动跳过继续播放",android.widget.Toast.LENGTH_SHORT).show()
            }
            handler.postDelayed({
                if (serial == id) {
                    if (++part == queue.lines(index).size) next() else read()
                }
            },if (success) queue.gap * 1000L else 0L)
        }
    }
    private fun resumePlay() {
        display()
        if (audio.requestAudioFocus(focus) != AudioManager.AUDIOFOCUS_REQUEST_GRANTED) return pause()
        if (!lock.isHeld) lock.acquire(queue.minutes * 60000L)
        read()
    }
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == "play" && pending != null) {
            cancelLine()
            handler.removeCallbacks(timer)
            if (lock.isHeld) lock.release()
            queue = pending!!
            pending = null
            index = 0
            part = 0
            skippedTranslation = false
            consecutiveEnglishFails = 0
            notification.createNotificationChannel(NotificationChannel("radio","单词随身听",NotificationManager.IMPORTANCE_LOW))
            handler.postDelayed(timer, queue.minutes * 60000L)
            resumePlay()
        } else if (!::queue.isInitialized) stopSelf()
        else when(intent?.action) {
            "toggle" -> if (state.value.paused) resumePlay() else pause()
            "next" -> next()
            "stop" -> finish("已停止")
        }
        return START_NOT_STICKY
    }
    override fun onBind(intent: Intent?) = null
    override fun onDestroy() {
        serial++
        handler.removeCallbacksAndMessages(null)
        voice.release()
        if (lock.isHeld) lock.release()
        audio.abandonAudioFocusRequest(focus)
        if (state.value.running) state.value = RadioState()
        super.onDestroy()
    }
}
