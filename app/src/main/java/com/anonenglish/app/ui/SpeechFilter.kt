package com.anonenglish.app.ui

import kotlin.math.*

enum class NoiseMode(val label: String) { ORIGINAL("原声"), LIGHT("轻降噪"), STRONG("强降噪") }

/** One instance per channel. No lookahead, frame drops or changes to the audio clock. */
internal class SpeechFilter(sampleRate: Int) {
    private val light = Band(sampleRate, 90.0, 7300.0)
    private val strong = Band(sampleRate, 125.0, 5400.0)
    private val attack = 1 - exp(-1.0 / (sampleRate * .001))
    private val release = 1 - exp(-1.0 / (sampleRate * .075))
    private val step = 1.0 / (sampleRate * .008)
    private var envelope = 0.0
    private var wet = 0.0
    private var strength = 0.0

    fun process(sample: Short, mode: NoiseMode): Short {
        val x = sample.toDouble()
        val a = light.apply(x)
        val b = strong.apply(x)
        // Crossfade changes. Keep the filters warm even in bypass.
        wet = if (mode == NoiseMode.ORIGINAL) max(0.0, wet - step) else min(1.0, wet + step)
        strength = if (mode == NoiseMode.STRONG) min(1.0, strength + step) else max(0.0, strength - step)
        val magnitude = abs(a)
        envelope += (magnitude - envelope) * if (magnitude > envelope) attack else release
        if (wet == 0.0) return sample
        // A soft knee below speech level reduces hiss in pauses without muting quiet consonants.
        val t = ((envelope - 70) / (330 + strength * 220)).coerceIn(0.0, 1.0)
        val gain = 1 - (.65 + .20 * strength) * (1 - t * t * (3 - 2 * t))
        val filtered = (a + strength * (b - a)) * gain
        return (x + wet * (filtered - x)).roundToInt().coerceIn(-32768, 32767).toShort()
    }

    private class Band(rate: Int, low: Double, high: Double) {
        val hp = Butterworth(rate, low, true)
        val lp = Butterworth(rate, min(high, rate * .45), false)
        fun apply(x: Double) = lp.apply(hp.apply(x))
    }

    private class Butterworth(rate: Int, hz: Double, highPass: Boolean) {
        val k = tan(PI * hz / rate)
        val norm = 1 / (1 + sqrt(2.0) * k + k * k)
        val b0 = if (highPass) norm else k * k * norm
        val b1 = if (highPass) -2 * b0 else 2 * b0
        val a1 = 2 * (k * k - 1) * norm
        val a2 = (1 - sqrt(2.0) * k + k * k) * norm
        var z1 = 0.0
        var z2 = 0.0
        fun apply(x: Double): Double {
            val y = b0 * x + z1
            z1 = b1 * x - a1 * y + z2
            z2 = b0 * x - a2 * y
            return y
        }
    }
}
