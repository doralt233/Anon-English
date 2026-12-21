package com.anonenglish.app

import com.anonenglish.app.ui.*
import com.anonenglish.app.model.*
import kotlin.math.*
import org.junit.Test
import org.junit.Assert.*

class ExamAudioTest {
    private fun gain(hz: Int, amplitude: Int, mode: NoiseMode): Double {
        val filter = SpeechFilter(24000)
        val input = ShortArray(24000) { (amplitude * sin(it * hz * PI / 12000)).toInt().toShort() }
        val output = input.map { filter.process(it, mode) }
        return sqrt(output.drop(12000).sumOf { it.toDouble() * it } / input.drop(12000).sumOf { it.toDouble() * it })
    }

    @Test fun preserveSpeechReduceHumAndHiss() {
        for (mode in listOf(NoiseMode.LIGHT, NoiseMode.STRONG)) {
            assertTrue(gain(60, 5000, mode) < .45)
            assertTrue(gain(1000, 5000, mode) in .98..1.02)
            assertTrue(gain(10000, 5000, mode) < .25)
            assertTrue(gain(1000, 70, mode) < .4)
        }
    }

    @Test fun bypassIsBitExact() {
        val filter = SpeechFilter(44100)
        for (sample in -32768..32767) check(filter.process(sample.toShort(), NoiseMode.ORIGINAL).toInt() == sample)
        repeat(1000) { filter.process(1000, NoiseMode.STRONG) }
        repeat(500) { filter.process(1000, NoiseMode.ORIGINAL) }
        assertEquals(1000, filter.process(1000, NoiseMode.ORIGINAL).toInt())
    }

    @Test fun savedKeyCannotMoveToDifferentPortOrHttp() {
        val saved = SavedProviderProfile("https://example.com:9443/v1", "fixture", "example")
        val cfg = AiConfig(baseUrl = "https://other.example", apiKey = "", saveProviderKeysLocally = true,
            savedProviders = mapOf("test" to saved))
        fun key(url: String) = cfg.switchToProvider(AiProviderPreset("test", "Example", url, emptyList())).apiKey
        assertEquals("", key("https://example.com"))
        assertEquals("", key("http://example.com:9443"))
        assertEquals("fixture", key("https://example.com:9443/v1"))
    }
}
