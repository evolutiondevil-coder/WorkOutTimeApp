package bg.evolution.ritam.voice

import android.content.Context
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import bg.evolution.ritam.core.I18n
import bg.evolution.ritam.core.Lang
import bg.evolution.ritam.core.VoicePreset
import bg.evolution.ritam.data.AppSettings
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowAudioTrack
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.TimeUnit

/** The coach in Bulgarian: the recorded voices, with no speech engine on the phone. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class VoiceCoachTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val settings = MutableStateFlow(AppSettings())
    private val coach by lazy { VoiceCoach(context, settings, scope) }

    /** What came out of the speaker, and what the screen showed meanwhile. */
    private val sound = ByteArrayOutputStream()
    private val shown = ArrayList<Pair<String?, VoicePreset?>>()
    private val speaker = ShadowAudioTrack.OnAudioDataWrittenListener { _, bytes, _ ->
        synchronized(sound) {
            sound.write(bytes)
            val now = coach.state.value.let { it.speaking to it.speakingVoice }
            if (shown.lastOrNull() != now) shown += now
        }
        Thread.sleep(10)
    }

    @Before fun start() {
        I18n.lang = Lang.BG
        ShadowAudioTrack.addAudioDataListener(speaker)
    }

    @After fun end() {
        coach.shutdown()
        scope.cancel()
        ShadowAudioTrack.removeAudioDataListener(speaker)
    }

    /** Lets time pass, also on the phone's clock, until [check] holds. */
    private fun until(check: () -> Boolean): Boolean {
        repeat(1_000) {
            if (check()) return true
            shadowOf(Looper.getMainLooper()).idleFor(20, TimeUnit.MILLISECONDS)
            Thread.sleep(10)
        }
        return check()
    }

    private fun shownTexts() = synchronized(sound) { shown.map { it.first } }

    /** The sound that was played, without the silence between and after the sentences. */
    private fun played(): List<Short> {
        val b = synchronized(sound) { ByteBuffer.wrap(sound.toByteArray()) }.order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
        return List(b.remaining()) { b.get(it) }.filter { it != 0.toShort() }
    }

    private fun recorded(voice: VoicePreset, vararg texts: String) =
        texts.flatMap { VoiceBank.of(context, voice)!!.say(it).samples.toList() }.filter { it != 0.toShort() }

    @Test fun isReadyWithoutAnEngine() {
        assertThat(coach.state.value.status).isEqualTo(VoiceState.Status.READY)
        coach.warmUp()
        assertThat(coach.state.value.engine).isNull()
        assertThat(coach.state.value.status).isEqualTo(VoiceState.Status.READY)
    }

    @Test fun playsTheSentencesInOrderInTheChosenVoice() {
        coach.speak("Пауза.", VoicePreset.BORIS)
        coach.speak("Продължаваме.", VoicePreset.BORIS)
        assertThat(until { "Продължаваме." in shownTexts() && coach.state.value.speaking == null }).isTrue()
        assertThat(shown).containsExactly("Пауза." to VoicePreset.BORIS, "Продължаваме." to VoicePreset.BORIS).inOrder()
        assertThat(played()).isEqualTo(recorded(VoicePreset.BORIS, "Пауза.", "Продължаваме."))
    }

    @Test fun theCountdownDropsWhatWaits() {
        coach.speak("Здравей! Аз съм твоят треньор.", VoicePreset.BORIS)
        assertThat(until { shownTexts().isNotEmpty() }).isTrue()
        coach.speak("Пулс: сто и двадесет.", VoicePreset.BORIS)
        coach.speak("Три", VoicePreset.BORIS, flush = true)
        assertThat(until { "Три" in shownTexts() && coach.state.value.speaking == null }).isTrue()
        assertThat(shownTexts()).containsExactly("Здравей! Аз съм твоят треньор.", "Три").inOrder()
        // The first sentence stopped where it was.
        assertThat(played().size).isLessThan(recorded(VoicePreset.BORIS, "Здравей! Аз съм твоят треньор.", "Три").size)
        assertThat(played().takeLast(1_000)).isEqualTo(recorded(VoicePreset.BORIS, "Три").takeLast(1_000))
    }

    @Test fun isSilentWhenTurnedOffButPreviewsStillSpeak() {
        settings.value = settings.value.copy(voiceEnabled = false)
        coach.speak("Пауза.", VoicePreset.BORIS)
        coach.preview("Продължаваме.", VoicePreset.RAYA)
        assertThat(until { shownTexts().isNotEmpty() && coach.state.value.speaking == null }).isTrue()
        assertThat(shown).containsExactly("Продължаваме." to VoicePreset.RAYA)
    }
}
