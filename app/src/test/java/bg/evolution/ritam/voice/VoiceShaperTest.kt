package bg.evolution.ritam.voice

import com.google.common.truth.Truth.assertThat
import org.junit.Test
import kotlin.math.PI
import kotlin.math.roundToInt
import kotlin.math.sin

class VoiceShaperTest {
    private val rate = 16_000

    private fun tone(hz: Double, seconds: Double) =
        Pcm(ShortArray((rate * seconds).toInt()) { (sin(2 * PI * hz * it / rate) * 12_000).roundToInt().toShort() }, rate)

    /** The frequency of a steady tone, from its zero crossings in the middle half of the sound. */
    private fun frequency(p: Pcm): Double {
        val from = p.samples.size / 4
        val to = p.samples.size * 3 / 4
        var crossings = 0
        for (i in from + 1 until to) if ((p.samples[i - 1] < 0) != (p.samples[i] < 0)) crossings++
        return crossings / 2.0 / ((to - from).toDouble() / rate)
    }

    @Test fun lowersEveryFrequencyButKeepsTheLength() {
        val input = tone(220.0, 1.2)
        val out = VoiceShaper.change(input, 1f, 0.8f)
        assertThat(out.samples.size).isEqualTo(input.samples.size)
        assertThat(out.sampleRate).isEqualTo(rate)
        assertThat(frequency(out)).isWithin(6.0).of(220.0 * 0.8)
    }

    @Test fun speaksFasterAtTheSamePitch() {
        val input = tone(200.0, 1.2)
        val out = VoiceShaper.change(input, 1.5f, 1f)
        assertThat(out.samples.size).isEqualTo((input.samples.size / 1.5f).roundToInt())
        assertThat(frequency(out)).isWithin(5.0).of(200.0)
    }

    @Test fun speaksSlowerAndHigherAtOnce() {
        val input = tone(200.0, 1.2)
        val out = VoiceShaper.change(input, 0.8f, 1.2f)
        assertThat(out.samples.size).isEqualTo((input.samples.size / 0.8f).roundToInt())
        assertThat(frequency(out)).isWithin(6.0).of(240.0)
    }

    @Test fun raisesForALighterVoice() {
        val out = VoiceShaper.change(tone(200.0, 1.0), 1f, 1.1f)
        assertThat(frequency(out)).isWithin(6.0).of(220.0)
    }

    @Test fun leavesTheSoundAloneWithoutAChange() {
        val input = tone(180.0, 0.5)
        assertThat(VoiceShaper.change(input, 1f, 1f)).isSameInstanceAs(input)
    }

    @Test fun timeScaleKeepsThePitch() {
        val x = FloatArray(rate) { (sin(2 * PI * 150.0 * it / rate) * 0.5).toFloat() }
        val y = VoiceShaper.timeScale(x, 0.75f, rate)
        assertThat(y.size).isEqualTo((rate * 0.75f).roundToInt())
        val shorts = Pcm(ShortArray(y.size) { (y[it] * 20_000).roundToInt().toShort() }, rate)
        assertThat(frequency(shorts)).isWithin(5.0).of(150.0)
    }

    @Test fun neverClips() {
        val loud = Pcm(ShortArray(rate) { (sin(2 * PI * 300.0 * it / rate) * 32_000).roundToInt().toShort() }, rate)
        val out = VoiceShaper.change(loud, 1f, 0.85f)
        assertThat(out.samples.maxOf { it.toInt() }).isLessThan(32_767)
        assertThat(out.samples.minOf { it.toInt() }).isGreaterThan(-32_768)
    }
}
