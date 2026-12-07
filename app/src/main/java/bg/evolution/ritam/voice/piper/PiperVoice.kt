package bg.evolution.ritam.voice.piper

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import bg.evolution.ritam.voice.Pcm
import org.json.JSONObject
import java.io.Closeable
import java.io.File
import java.nio.FloatBuffer
import java.nio.LongBuffer
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * A Piper voice (VITS) running on the phone with ONNX Runtime: phoneme ids in, speech out.
 * Each sentence is made on its own, as Piper does, and the sentences are joined with a short
 * pause.
 */
class PiperVoice(model: File, configJson: String, private val text: PiperText) : Closeable {
    private val env = OrtEnvironment.getEnvironment()
    private val session: OrtSession
    val sampleRate: Int
    private val noiseScale: Float
    private val lengthScale: Float
    private val noiseW: Float

    init {
        val config = JSONObject(configJson)
        sampleRate = config.getJSONObject("audio").getInt("sample_rate")
        val inference = config.optJSONObject("inference") ?: JSONObject()
        noiseScale = inference.optDouble("noise_scale", 0.667).toFloat()
        lengthScale = inference.optDouble("length_scale", 1.0).toFloat()
        noiseW = inference.optDouble("noise_w", 0.8).toFloat()
        // No usage reports to Microsoft (the app also removes ONNX Runtime's start-up reporter).
        runCatching { env.setTelemetry(false) }
        val options = OrtSession.SessionOptions().apply {
            setOptimizationLevel(OrtSession.SessionOptions.OptLevel.ALL_OPT)
            setIntraOpNumThreads(Runtime.getRuntime().availableProcessors().coerceIn(1, 4))
        }
        session = env.createSession(model.path, options)
    }

    /** [sentence] at [rate] (1 = the voice's own pace), as 16-bit sound. */
    @Synchronized
    fun speak(sentence: String, rate: Float = 1f): Pcm {
        val gap = ShortArray((sampleRate * SENTENCE_GAP_S).roundToInt())
        val parts = text.phonemes(sentence).map { synth(text.ids(it), lengthScale / rate.coerceIn(0.5f, 2f)) }
        val total = parts.sumOf { it.size } + gap.size * (parts.size - 1).coerceAtLeast(0)
        val out = ShortArray(total)
        var at = 0
        parts.forEachIndexed { i, p ->
            if (i > 0) at += gap.size
            p.copyInto(out, at)
            at += p.size
        }
        return Pcm(out, sampleRate)
    }

    private fun synth(ids: LongArray, length: Float): ShortArray {
        OnnxTensor.createTensor(env, LongBuffer.wrap(ids), longArrayOf(1, ids.size.toLong())).use { input ->
            OnnxTensor.createTensor(env, LongBuffer.wrap(longArrayOf(ids.size.toLong())), longArrayOf(1)).use { lengths ->
                OnnxTensor.createTensor(env, FloatBuffer.wrap(floatArrayOf(noiseScale, length, noiseW)), longArrayOf(3)).use { scales ->
                    session.run(mapOf("input" to input, "input_lengths" to lengths, "scales" to scales)).use { result ->
                        val buf = (result[0] as OnnxTensor).floatBuffer
                        val audio = FloatArray(buf.remaining()).also { buf.get(it) }
                        return toShorts(audio)
                    }
                }
            }
        }
    }

    /** Waits for a sentence being made, so the model isn't closed under it. */
    @Synchronized
    override fun close() {
        session.close()
    }

    companion object {
        private const val SENTENCE_GAP_S = 0.12f

        /** As Piper does: each sentence scaled so its loudest sample sits just below full scale. */
        internal fun toShorts(audio: FloatArray): ShortArray {
            var peak = 0.01f
            for (v in audio) peak = maxOf(peak, abs(v))
            val gain = 0.95f / peak
            return ShortArray(audio.size) { (audio[it] * gain * 32767f).roundToInt().coerceIn(-32768, 32767).toShort() }
        }
    }
}
