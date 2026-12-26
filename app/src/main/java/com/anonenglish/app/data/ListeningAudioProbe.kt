package com.anonenglish.app.data

import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.os.SystemClock
import java.io.File

/**
 * Verify a newly downloaded MP3 on the IO worker, before publishing it to offline readers.
 * Decode only until the first non-empty PCM buffer. No playback, audio focus or UI thread work.
 */
internal fun canDecodeListeningMp3(file: File): Boolean = try {
    val extractor = MediaExtractor()
    try {
        extractor.setDataSource(file.absolutePath)
        val track = (0 until extractor.trackCount).firstOrNull {
            extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME) == MediaFormat.MIMETYPE_AUDIO_MPEG
        }
        track != null && extractor.decodeFirstFrame(track)
    } finally {
        extractor.release()
    }
} catch (_: Exception) {
    false
}

private fun MediaExtractor.decodeFirstFrame(track: Int): Boolean {
    selectTrack(track)
    val decoder = MediaCodec.createDecoderByType(MediaFormat.MIMETYPE_AUDIO_MPEG)
    try {
        decoder.configure(getTrackFormat(track), null, null, 0)
        decoder.start()
        val info = MediaCodec.BufferInfo()
        val deadline = SystemClock.elapsedRealtime() + 1_500L
        var ended = false
        repeat(80) {
            if (SystemClock.elapsedRealtime() >= deadline) return false
            if (!ended) {
                val input = decoder.dequeueInputBuffer(5_000)
                if (input >= 0) {
                    val data = decoder.getInputBuffer(input) ?: return false
                    val count = readSampleData(data, 0)
                    if (count < 0) {
                        ended = true
                        decoder.queueInputBuffer(input, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                    } else {
                        decoder.queueInputBuffer(input, 0, count, sampleTime.coerceAtLeast(0L), 0)
                        advance()
                    }
                }
            }
            val output = decoder.dequeueOutputBuffer(info, 10_000)
            if (output >= 0) {
                decoder.releaseOutputBuffer(output, false)
                if (info.size > 0 && info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG == 0) return true
                if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) return false
            }
        }
        return false
    } finally {
        decoder.release()
    }
}
