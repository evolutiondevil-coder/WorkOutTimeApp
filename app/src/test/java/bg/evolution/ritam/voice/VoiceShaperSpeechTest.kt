package bg.evolution.ritam.voice

import bg.evolution.ritam.core.VoicePreset
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Reshapes a recorded sentence into every voice, for listening and measuring. Runs only when
 * RITAM_SPEECH names a 16-bit WAV file; writes app/build/voice/<voice>.wav.
 */
class VoiceShaperSpeechTest {
    @Test fun reshapeIntoEveryVoice() {
        val path = System.getenv("RITAM_SPEECH")
        assumeTrue(path != null)
        val pcm = Wav.read(File(path!!)) ?: error("Not a 16-bit WAV: $path")
        val out = File("build/voice").apply { mkdirs() }
        for (v in VoicePreset.entries) {
            val shaped = VoiceShaper.shape(pcm, v.formant)
            File(out, "${v.name.lowercase()}.wav").writeBytes(wav(shaped))
        }
    }

    private fun wav(p: Pcm): ByteArray {
        val data = p.samples.size * 2
        val b = ByteBuffer.allocate(44 + data).order(ByteOrder.LITTLE_ENDIAN)
        b.put("RIFF".toByteArray()).putInt(36 + data).put("WAVE".toByteArray())
        b.put("fmt ".toByteArray()).putInt(16).putShort(1).putShort(1).putInt(p.sampleRate).putInt(p.sampleRate * 2).putShort(2).putShort(16)
        b.put("data".toByteArray()).putInt(data)
        p.samples.forEach { b.putShort(it) }
        return b.array()
    }
}
