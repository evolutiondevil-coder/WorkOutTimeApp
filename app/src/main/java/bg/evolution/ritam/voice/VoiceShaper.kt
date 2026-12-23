package bg.evolution.ritam.voice

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.roundToInt

/** Mono 16-bit sound. */
class Pcm(val samples: ShortArray, val sampleRate: Int) {
    val durationMs: Long get() = samples.size * 1000L / sampleRate
}

/**
 * Changes how fast and how high a voice speaks, each without the other.
 *
 * Playing a recording slower lowers it but also makes it longer. So the speech is first stretched
 * or shortened with WSOLA, which cuts and joins whole periods of the waveform and keeps its
 * frequencies, and then played back to the length it should have.
 */
object VoiceShaper {
    /** [pcm] said [rate] times as fast and [pitch] times as high. */
    fun change(pcm: Pcm, rate: Float, pitch: Float): Pcm {
        val samePitch = abs(pitch - 1f) < 0.005f
        if (pcm.samples.size < pcm.sampleRate / 20 || (samePitch && abs(rate - 1f) < 0.005f)) return pcm
        val x = FloatArray(pcm.samples.size) { pcm.samples[it] / 32768f }
        val stretched = timeScale(x, (if (samePitch) 1f else pitch) / rate, pcm.sampleRate)
        val y = if (samePitch) stretched else resample(stretched, (x.size / rate).roundToInt())
        return Pcm(toShorts(y), pcm.sampleRate)
    }

    /**
     * WSOLA: returns about `x.size * ratio` samples with the same frequencies. Each new frame is
     * taken from near where it should come from, at the offset that best continues the waveform
     * of the frame before, so the joins don't break the pitch periods.
     */
    fun timeScale(x: FloatArray, ratio: Float, sampleRate: Int): FloatArray {
        val win = (sampleRate * 0.03f).roundToInt() and 1.inv()
        val hs = win / 2
        val ha = hs / ratio
        val tol = (sampleRate * 0.009f).roundToInt()
        val window = FloatArray(win) { (0.5 - 0.5 * cos(2 * PI * it / win)).toFloat() }
        val outLen = (x.size * ratio).roundToInt()
        val out = FloatArray(outLen + win)
        fun at(i: Int) = if (i in x.indices) x[i] else 0f
        var prev = 0
        var k = 0
        while (k * hs < outLen) {
            val nominal = (k * ha).roundToInt()
            val pos = if (k == 0) 0 else {
                val natural = prev + hs
                var best = nominal
                var bestScore = Float.NEGATIVE_INFINITY
                var d = -tol
                while (d <= tol) {
                    val cand = nominal + d
                    if (cand >= 0) {
                        var score = 0f
                        var n = 0
                        while (n < hs) {
                            score += at(cand + n) * at(natural + n)
                            n += 2
                        }
                        if (score > bestScore) { bestScore = score; best = cand }
                    }
                    d++
                }
                best
            }
            val o = k * hs
            for (n in 0 until win) out[o + n] += at(pos + n) * window[n]
            prev = pos
            k++
        }
        return out.copyOf(outLen)
    }

    /** Stretches or squeezes [x] to [length] samples (Catmull-Rom interpolation). */
    fun resample(x: FloatArray, length: Int): FloatArray {
        if (x.isEmpty() || length <= 0) return FloatArray(length.coerceAtLeast(0))
        val step = x.size.toDouble() / length
        fun at(i: Int) = x[i.coerceIn(0, x.size - 1)]
        return FloatArray(length) { i ->
            val p = i * step
            val j = floor(p).toInt()
            val t = (p - j).toFloat()
            val p0 = at(j - 1); val p1 = at(j); val p2 = at(j + 1); val p3 = at(j + 2)
            0.5f * (2 * p1 + (-p0 + p2) * t + (2 * p0 - 5 * p1 + 4 * p2 - p3) * t * t + (-p0 + 3 * p1 - 3 * p2 + p3) * t * t * t)
        }
    }

    private fun toShorts(y: FloatArray): ShortArray {
        var peak = 0f
        for (v in y) peak = maxOf(peak, abs(v))
        val gain = if (peak > 0.98f) 0.98f / peak else 1f
        return ShortArray(y.size) { (y[it] * gain * 32767f).roundToInt().coerceIn(-32768, 32767).toShort() }
    }
}
