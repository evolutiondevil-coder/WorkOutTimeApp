package bg.evolution.ritam.voice

import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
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
 * Changes the size of the speaker's vocal tract without changing how long the speech takes.
 *
 * A lower voice alone still sounds like the same woman speaking low: what makes a voice sound
 * male is that the resonances of the throat and mouth (the formants) sit lower too. Playing a
 * recording slower lowers everything — pitch and formants — but also makes it longer, so the
 * speech is first shortened by the same amount with WSOLA (which cuts and joins whole periods of
 * the waveform, keeping its frequencies) and then played slower back to its own length.
 * The speech engine's own pitch setting then puts the voice exactly where it should be.
 */
object VoiceShaper {
    /** Scales every formant by [formant] (below 1: a larger, male speaker), keeping the length. */
    fun shape(pcm: Pcm, formant: Float): Pcm {
        if (abs(formant - 1f) < 0.005f || pcm.samples.size < pcm.sampleRate / 20) return pcm
        val x = FloatArray(pcm.samples.size) { pcm.samples[it] / 32768f }
        val squeezed = timeScale(x, formant, pcm.sampleRate)
        val y = resample(squeezed, x.size)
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

/** Reads the 16-bit WAV files that speech engines write with synthesizeToFile. */
object Wav {
    fun read(file: File): Pcm? = runCatching {
        RandomAccessFile(file, "r").use { f ->
            val bytes = ByteArray(f.length().toInt())
            f.readFully(bytes)
            parse(bytes)
        }
    }.getOrNull()

    fun parse(bytes: ByteArray): Pcm? {
        val b = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        if (bytes.size < 12 || String(bytes, 0, 4) != "RIFF" || String(bytes, 8, 4) != "WAVE") return null
        var pos = 12
        var rate = 0
        var channels = 1
        var bits = 16
        while (pos + 8 <= bytes.size) {
            val id = String(bytes, pos, 4)
            var size = b.getInt(pos + 4)
            val body = pos + 8
            if (id == "fmt ") {
                channels = b.getShort(body + 2).toInt()
                rate = b.getInt(body + 4)
                bits = b.getShort(body + 14).toInt()
            } else if (id == "data") {
                // Engines that stream to the file may leave the size at zero.
                if (size <= 0 || body + size > bytes.size) size = bytes.size - body
                if (rate <= 0 || bits != 16 || channels < 1) return null
                val frames = size / (2 * channels)
                val out = ShortArray(frames) { i -> b.getShort(body + i * 2 * channels) }
                return Pcm(out, rate)
            }
            pos = body + size + (size and 1)
        }
        return null
    }
}
