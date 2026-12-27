package bg.evolution.ritam.voice

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import kotlinx.coroutines.delay
import kotlin.math.pow

/** Plays the sound signals, in the [Melody] and as loud as set in Settings. Used on the main thread. */
class Chime {
    private val tracks = HashMap<Sound, AudioTrack>()
    /** What [tracks] are of. */
    private var melody: Melody? = null

    /** As loud as the phone's media volume, like the voice, and not as its ringtone. */
    private val attributes = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE)
        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
        .build()

    internal fun track(sound: Sound, melody: Melody): AudioTrack {
        if (melody != this.melody) {
            // A phone has only so many of these: those of the melody before are let go.
            tracks.values.forEach { t -> runCatching { t.release() } }
            tracks.clear()
            this.melody = melody
        }
        return tracks.getOrPut(sound) {
            val pcm = melody.render(sound)
            AudioTrack.Builder()
                .setAudioAttributes(attributes)
                .setAudioFormat(AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT).setSampleRate(Melody.RATE).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
                .setTransferMode(AudioTrack.MODE_STATIC)
                .setBufferSizeInBytes(pcm.size * 2)
                .build()
                .also { it.write(pcm, 0, pcm.size) }
        }
    }

    /** Plays [sound] in [melody] at [volume], from 0 to 1. */
    fun play(sound: Sound, melody: Melody, volume: Float) {
        runCatching {
            val t = track(sound, melody)
            if (t.playState == AudioTrack.PLAYSTATE_PLAYING) t.stop()
            t.reloadStaticData()
            t.setVolume(gain(volume))
            t.play()
        }
    }

    /** What [melody] is like: the last second of a countdown, then the start. */
    suspend fun preview(melody: Melody, volume: Float) {
        play(Sound.TICK, melody, volume)
        delay(700)
        play(Sound.GO, melody, volume)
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
