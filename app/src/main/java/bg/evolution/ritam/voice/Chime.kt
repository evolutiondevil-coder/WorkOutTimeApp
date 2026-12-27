package bg.evolution.ritam.voice

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin

/** Short, soft sounds synthesised on the phone (no audio files): bells instead of harsh beeps. */
enum class Sound(
    val notes: List<Pair<Double, Int>>, val gain: Float,
    /** How long it rings after the last note, and how fast it fades. */
    val ringMs: Int = 550, val fade: Double = 7.5,
) {
    /** Countdown "3, 2, 1". */
    TICK(listOf(880.0 to 0), 0.55f),
    /** Start / work phase begins: rising fifth. */
    GO(listOf(784.0 to 0, 1175.0 to 110), 0.7f),
    /** Rest begins: gentle falling third. */
    REST(listOf(659.0 to 0, 523.0 to 140), 0.55f),
    /** Lap or milestone. */
    MARK(listOf(1047.0 to 0), 0.45f),
    /** Workout complete: major arpeggio. */
    FINISH(listOf(523.0 to 0, 659.0 to 120, 784.0 to 240, 1047.0 to 360), 0.65f),
    /** Breathing: breathe in, a slow low rise. */
    BREATH_IN(listOf(392.0 to 0, 523.0 to 220), 0.42f),
    /** Breathing: hold, one soft note. */
    BREATH_HOLD(listOf(587.0 to 0), 0.3f),
    /** Breathing: breathe out, a slow fall. */
    BREATH_OUT(listOf(523.0 to 0, 392.0 to 220), 0.42f),
    /** A pose begins: a singing bowl. */
    POSE_ON(listOf(293.7 to 0, 440.0 to 30), 0.55f, ringMs = 1_900, fade = 2.2),
    /** A pose ends: two lower strokes of it. */
    POSE_OFF(listOf(440.0 to 0, 293.7 to 420), 0.5f, ringMs = 1_600, fade = 2.6),
}

class Chime {
    private val rate = 44_100
    private val tracks = HashMap<Sound, AudioTrack>()

    /** As loud as the phone's media volume, like the voice, and not as its ringtone. */
    private val attributes = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE)
        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
        .build()

    /** A bell-like tone: a sine with a few soft overtones and an exponential fade. */
    private fun render(sound: Sound): ShortArray {
        val lastStart = sound.notes.maxOf { it.second }
        val length = (rate * ((lastStart + sound.ringMs) / 1000.0)).toInt()
        val buf = FloatArray(length)
        for ((freq, startMs) in sound.notes) {
            val start = rate * startMs / 1000
            for (i in 0 until length - start) {
                val t = i.toDouble() / rate
                val attack = min(1.0, t / 0.004)
                val env = attack * exp(-t * sound.fade)
                val v = sin(2 * PI * freq * t) + 0.28 * sin(2 * PI * freq * 2 * t) * exp(-t * 6) + 0.1 * sin(2 * PI * freq * 3 * t) * exp(-t * 12)
                buf[start + i] += (v * env).toFloat()
            }
        }
        val peak = buf.maxOf { kotlin.math.abs(it) }.coerceAtLeast(1e-3f)
        return ShortArray(length) { i -> (buf[i] / peak * sound.gain * Short.MAX_VALUE).toInt().toShort() }
    }

    internal fun track(sound: Sound): AudioTrack = tracks.getOrPut(sound) {
        val pcm = render(sound)
        AudioTrack.Builder()
            .setAudioAttributes(attributes)
            .setAudioFormat(AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT).setSampleRate(rate).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
            .setTransferMode(AudioTrack.MODE_STATIC)
            .setBufferSizeInBytes(pcm.size * 2)
            .build()
            .also { it.write(pcm, 0, pcm.size) }
    }

    /** Plays [sound] at [volume], from 0 to 1 as set in Settings. */
    fun play(sound: Sound, volume: Float) {
        runCatching {
            val t = track(sound)
            if (t.playState == AudioTrack.PLAYSTATE_PLAYING) t.stop()
            t.reloadStaticData()
            t.setVolume(gain(volume))
            t.play()
        }
    }

    companion object {
        /** Half of [volume] sounds half as loud, which is 10 dB less. */
        fun gain(volume: Float): Float = volume.coerceIn(0f, 1f).pow(1.66f)
    }
}

/** Short vibrations, so phase changes are felt even with loud music. */
class Haptics(context: Context) {
    private val vibrator: Vibrator? = if (Build.VERSION.SDK_INT >= 31) {
        context.getSystemService(VibratorManager::class.java)?.defaultVibrator
    } else {
        @Suppress("DEPRECATION") context.getSystemService(Vibrator::class.java)
    }

    fun tick() = vibrate(longArrayOf(0, 40))
    fun phase() = vibrate(longArrayOf(0, 120, 90, 120))
    fun finish() = vibrate(longArrayOf(0, 200, 100, 200, 100, 400))
    /** Breathing, felt in the pocket: in is one short buzz, hold two taps, out one long buzz. */
    fun breathIn() = vibrate(longArrayOf(0, 80))
    fun breathHold() = vibrate(longArrayOf(0, 30, 90, 30))
    fun breathOut() = vibrate(longArrayOf(0, 260))

    private fun vibrate(pattern: LongArray) {
        val v = vibrator ?: return
        if (!v.hasVibrator()) return
        runCatching { v.vibrate(VibrationEffect.createWaveform(pattern, -1)) }
    }
}
