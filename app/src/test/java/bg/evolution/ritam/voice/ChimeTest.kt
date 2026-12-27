package bg.evolution.ritam.voice

import android.app.Application
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.AudioTrack
import com.google.common.collect.Range
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.util.ReflectionHelpers
import kotlin.math.log10

/**
 * The sound signals: as loud as asked, on the volume the voice and the music use.
 * Without the app: it would be left half started for the next test.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class ChimeTest {
    @Test fun halfTheSliderIsHalfAsLoud() {
        fun db(v: Float) = 20 * log10(Chime.gain(v))
        assertThat(Chime.gain(1f)).isEqualTo(1f)
        assertThat(db(0.5f)).isWithin(0.1f).of(-10f)
        assertThat(db(0.1f)).isIn(Range.closed(-35f, -30f))
        assertThat(Chime.gain(0f)).isEqualTo(0f)
        assertThat(Chime.gain(3f)).isEqualTo(1f)
        for (i in 1..100) assertWithMessage("$i%").that(Chime.gain(i / 100f)).isGreaterThan(Chime.gain((i - 1) / 100f))
    }

    @Test fun everySignalPlaysAtTheGivenVolumeOnTheMediaStream() {
        val chime = Chime()
        for (sound in Sound.entries) for (volume in listOf(1f, 0.3f, 0.6f)) {
            chime.play(sound, Melody.SOFT, volume)
            val track = chime.track(sound, Melody.SOFT)
            assertWithMessage("$sound").that(ReflectionHelpers.getField<AudioAttributes>(track, "mAttributes").volumeControlStream).isEqualTo(AudioManager.STREAM_MUSIC)
            assertWithMessage("$sound $volume").that(ReflectionHelpers.getField<Float>(track, "mLeftVolume")).isEqualTo(Chime.gain(volume))
            assertThat(ReflectionHelpers.getField<AudioAttributes>(track, "mAttributes").contentType).isEqualTo(AudioAttributes.CONTENT_TYPE_SONIFICATION)
        }
    }

    /** Players are scarce on a phone: another melody lets go of those before it. */
    @Test fun anotherMelodyReplacesTheOneBefore() {
        val chime = Chime()
        val soft = Sound.entries.map { chime.track(it, Melody.SOFT) }
        assertThat(chime.track(Sound.TICK, Melody.SOFT)).isSameInstanceAs(soft.first())
        val harp = chime.track(Sound.TICK, Melody.HARP)
        assertThat(harp).isNotSameInstanceAs(soft.first())
        assertThat(harp.state).isNotEqualTo(AudioTrack.STATE_UNINITIALIZED)
        for (t in soft) assertThat(t.state).isEqualTo(AudioTrack.STATE_UNINITIALIZED)
    }
}
