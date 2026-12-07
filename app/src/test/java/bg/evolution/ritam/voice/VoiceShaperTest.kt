package bg.evolution.ritam.voice

import com.google.common.truth.Truth.assertThat
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder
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
        val out = VoiceShaper.shape(input, 0.8f)
        assertThat(out.samples.size).isEqualTo(input.samples.size)
        assertThat(out.sampleRate).isEqualTo(rate)
        assertThat(frequency(out)).isWithin(6.0).of(220.0 * 0.8)
    }

    @Test fun raisesForALighterVoice() {
        val out = VoiceShaper.shape(tone(200.0, 1.0), 1.1f)
        assertThat(frequency(out)).isWithin(6.0).of(220.0)
    }

    @Test fun leavesTheSoundAloneWithoutAChange() {
        val input = tone(180.0, 0.5)
        assertThat(VoiceShaper.shape(input, 1f)).isSameInstanceAs(input)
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
        val out = VoiceShaper.shape(loud, 0.85f)
        assertThat(out.samples.maxOf { it.toInt() }).isLessThan(32_767)
        assertThat(out.samples.minOf { it.toInt() }).isGreaterThan(-32_768)
    }

    private fun wav(samples: ShortArray, rate: Int, channels: Int = 1, dataSize: Int? = null): ByteArray {
        val data = samples.size * 2
        val b = ByteBuffer.allocate(44 + data).order(ByteOrder.LITTLE_ENDIAN)
        b.put("RIFF".toByteArray()).putInt(36 + data).put("WAVE".toByteArray())
        b.put("fmt ".toByteArray()).putInt(16).putShort(1).putShort(channels.toShort()).putInt(rate)
            .putInt(rate * 2 * channels).putShort((2 * channels).toShort()).putShort(16)
        b.put("data".toByteArray()).putInt(dataSize ?: data)
        samples.forEach { b.putShort(it) }
        return b.array()
    }

    @Test fun readsTheWavThatEnginesWrite() {
        val samples = shortArrayOf(0, 100, -100, 32_000, -32_000)
        val pcm = Wav.parse(wav(samples, 22_050))!!
        assertThat(pcm.sampleRate).isEqualTo(22_050)
        assertThat(pcm.samples.toList()).isEqualTo(samples.toList())
    }

    @Test fun readsAStreamedWavWithoutASize() {
        val pcm = Wav.parse(wav(shortArrayOf(1, 2, 3, 4), 24_000, dataSize = 0))!!
        assertThat(pcm.samples.toList()).containsExactly(1.toShort(), 2.toShort(), 3.toShort(), 4.toShort()).inOrder()
    }

    @Test fun takesTheFirstChannelOfStereo() {
        val pcm = Wav.parse(wav(shortArrayOf(5, 9, 6, 9, 7, 9), 16_000, channels = 2))!!
        assertThat(pcm.samples.toList()).containsExactly(5.toShort(), 6.toShort(), 7.toShort()).inOrder()
    }

    @Test fun rejectsWhatIsNotAWav() {
        assertThat(Wav.parse("hello, this is not sound".toByteArray())).isNull()
        assertThat(Wav.parse(ByteArray(4))).isNull()
    }
}
