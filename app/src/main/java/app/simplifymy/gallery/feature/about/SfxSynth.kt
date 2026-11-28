package app.simplifymy.gallery.feature.about

import java.util.concurrent.ConcurrentLinkedQueue
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin

private const val SILENCE = 0.001f
private const val FILTER_REFRESH = 16
private const val QUACK_GAP_SECONDS = 0.19f

internal class SfxSynth(private val sampleRate: Int) {

    private abstract class Voice(var delay: Int) {
        var alive = true
        abstract fun next(): Float
    }

    private class Biquad(private val sampleRate: Int) {
        private var b0 = 0f
        private var b1 = 0f
        private var b2 = 0f
        private var a1 = 0f
        private var a2 = 0f
        private var x1 = 0f
        private var x2 = 0f
        private var y1 = 0f
        private var y2 = 0f

        fun tune(filter: NoiseFilter, hz: Float, q: Float) {
            val w = 2 * PI * min(hz, sampleRate * 0.45f) / sampleRate
            val c = cos(w).toFloat()
            val alpha = sin(w).toFloat() / (2 * q)
            val a0 = 1 + alpha
            when (filter) {
                NoiseFilter.LowPass -> {
                    b0 = (1 - c) / 2 / a0
                    b1 = (1 - c) / a0
                    b2 = b0
                }
                NoiseFilter.HighPass -> {
                    b0 = (1 + c) / 2 / a0
                    b1 = -(1 + c) / a0
                    b2 = b0
                }
                NoiseFilter.BandPass -> {
                    b0 = alpha / a0
                    b1 = 0f
                    b2 = -alpha / a0
                }
            }
            a1 = -2 * c / a0
            a2 = (1 - alpha) / a0
        }

        fun process(x: Float): Float {
            val y = b0 * x + b1 * x1 + b2 * x2 - a1 * y1 - a2 * y2
            x2 = x1
            x1 = x
            y2 = y1
            y1 = y
            return y
        }
    }

    private val pending = ConcurrentLinkedQueue<Voice>()
    private val voices = ArrayList<Voice>()
    private var seed = 0x2F6E2B1

    private fun white(): Float {
        seed = seed xor (seed shl 13)
        seed = seed xor (seed ushr 17)
        seed = seed xor (seed shl 5)
        return seed / 2147483648f
    }

    private fun glide(from: Float, to: Float, progress: Float): Float = from * (to / from).pow(progress.coerceIn(0f, 1f))

    fun tone(wave: Wave, volume: Float, sweep: FloatArray) {
        val points = sweep.size / 2
        if (points == 0) return
        val end = sweep[(points - 1) * 2]
        val rate = sampleRate.toFloat()
        pending += object : Voice(0) {
            var frame = 0
            var phase = 0f
            var segment = 0
            override fun next(): Float {
                val t = frame++ / rate
                while (segment < points - 2 && t >= sweep[(segment + 1) * 2]) segment++
                val hz = if (points == 1) sweep[1] else {
                    val t0 = sweep[segment * 2]
                    val t1 = sweep[segment * 2 + 2]
                    glide(sweep[segment * 2 + 1], sweep[segment * 2 + 3], (t - t0) / (t1 - t0))
                }
                phase += hz / rate
                phase -= phase.toInt()
                val shape = when (wave) {
                    Wave.Sine -> sin(phase * 2 * PI).toFloat()
                    Wave.Triangle -> 1 - 4 * abs(phase - 0.5f)
                    Wave.Square -> if (phase < 0.5f) 1f else -1f
                    Wave.Sawtooth -> 2 * phase - 1
                }
                if (t > end + 0.02f) alive = false
                return shape * glide(volume, SILENCE, t / (end + 0.01f))
            }
        }
    }

    fun noise(filter: NoiseFilter, fromHz: Float, toHz: Float, seconds: Float, volume: Float) {
        val rate = sampleRate.toFloat()
        val biquad = Biquad(sampleRate)
        pending += object : Voice(0) {
            var frame = 0
            override fun next(): Float {
                val t = frame / rate
                if (frame % FILTER_REFRESH == 0) biquad.tune(filter, glide(fromHz, toHz, t / (seconds * 0.85f)), 1f)
                frame++
                if (t > seconds + 0.05f) alive = false
                return biquad.process(white()) * glide(volume, SILENCE, t / seconds)
            }
        }
    }

    fun quack(pitch: Float, times: Int) {
        val rate = sampleRate.toFloat()
        for (index in 0 until times) {
            val last = index == times - 1
            val seconds = if (last) 0.2f else 0.14f
            val tune = pitch * if (last) 0.92f else 1f
            val throat = Biquad(sampleRate).apply { tune(NoiseFilter.BandPass, 1100 * pitch, 5f) }
            val beak = Biquad(sampleRate).apply { tune(NoiseFilter.BandPass, 2500 * pitch, 7f) }
            pending += object : Voice((index * QUACK_GAP_SECONDS * rate).toInt()) {
                var frame = 0
                var phase = 0f
                override fun next(): Float {
                    val t = frame++ / rate
                    val rise = seconds * 0.25f
                    val hz = if (t < rise) (430 + 90 * t / rise) * tune else glide(520 * tune, 330 * tune, (t - rise) / (seconds - rise))
                    phase += hz / rate
                    phase -= phase.toInt()
                    val saw = 2 * phase - 1
                    val hold = seconds * 0.6f
                    val level = when {
                        t < 0.015f -> glide(0.0001f, 0.9f, t / 0.015f)
                        t < hold -> glide(0.9f, 0.5f, (t - 0.015f) / (hold - 0.015f))
                        else -> glide(0.5f, SILENCE, (t - hold) / (seconds - hold))
                    }
                    if (t > seconds + 0.02f) alive = false
                    return (throat.process(saw) + beak.process(saw) * 0.45f) * 2.4f * level
                }
            }
        }
    }

    fun mix(out: FloatArray, frames: Int, gain: Float) {
        while (true) voices += pending.poll() ?: break
        if (voices.isEmpty()) return
        for (voice in voices) {
            var frame = 0
            if (voice.delay > 0) {
                val skipped = min(voice.delay, frames)
                voice.delay -= skipped
                frame = skipped
            }
            while (frame < frames && voice.alive) {
                val value = voice.next() * gain
                out[frame * 2] += value
                out[frame * 2 + 1] += value
                frame++
            }
        }
        voices.removeAll { !it.alive }
    }
}
