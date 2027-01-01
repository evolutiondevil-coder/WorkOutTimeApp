package bg.evolution.ritam.voice

import android.app.Application
import android.content.Context
import android.media.AudioTrack
import android.os.Bundle
import android.os.Looper
import android.speech.tts.TextToSpeech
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
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.shadows.ShadowAudioTrack
import org.robolectric.shadows.ShadowTextToSpeech
import java.util.Collections
import java.util.Locale
import java.util.concurrent.TimeUnit

/** A phone that takes no more sound, as some do while they sleep. */
@Implements(AudioTrack::class)
class StuckAudioTrack : ShadowAudioTrack() {
    private val number = ++opened

    @Implementation
    override fun native_write_byte(data: ByteArray, offset: Int, size: Int, format: Int, isBlocking: Boolean): Int {
        while (stuck || number == stuckTrack) if (isBlocking) Thread.sleep(5) else return 0
        return super.native_write_byte(data, offset, size, format, isBlocking)
    }

    companion object {
        @Volatile var stuck = false
        /** Only this one is stuck, counted from 1. */
        @Volatile var stuckTrack = 0
        @Volatile var opened = 0
    }
}

/** A speech engine that takes what there is to say and never says it. */
@Implements(TextToSpeech::class)
class StuckEngine : ShadowTextToSpeech() {
    @Implementation
    override fun speak(text: CharSequence?, queueMode: Int, params: Bundle?, utteranceId: String?): Int {
        given += queueMode to text.toString()
        return if (gone) TextToSpeech.ERROR else TextToSpeech.SUCCESS
    }

    companion object {
        val given: MutableList<Pair<Int, String>> = Collections.synchronizedList(ArrayList<Pair<Int, String>>())
        @Volatile var gone = false
    }
}

/** What the coach does when the phone doesn't play. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], shadows = [StuckAudioTrack::class, StuckEngine::class], application = Application::class)
class StuckSoundTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val notes = Collections.synchronizedList(ArrayList<String>())
    private val coach by lazy { VoiceCoach(context, MutableStateFlow(AppSettings()), scope, note = { notes += it }) }

    private val heard = Collections.synchronizedList(ArrayList<String>())
    private val speaker = ShadowAudioTrack.OnAudioDataWrittenListener { _, bytes, _ ->
        val now = coach.state.value.speaking
        if (now != null && bytes.any { it != 0.toByte() } && heard.lastOrNull() != now) heard += now
    }

    @Before fun start() {
        I18n.lang = Lang.BG
        StuckAudioTrack.stuck = false; StuckAudioTrack.stuckTrack = 0; StuckAudioTrack.opened = 0
        ShadowAudioTrack.addAudioDataListener(speaker)
    }

    @After fun end() {
        StuckAudioTrack.stuck = false; StuckAudioTrack.stuckTrack = 0
        coach.shutdown()
        scope.cancel()
        ShadowAudioTrack.removeAudioDataListener(speaker)
    }

    private fun pass(seconds: Int) = repeat(seconds * 10) {
        shadowOf(Looper.getMainLooper()).idleFor(100, TimeUnit.MILLISECONDS)
        Thread.sleep(1)
    }

    private fun until(check: () -> Boolean): Boolean {
        repeat(3_000) {
            if (check()) return true
            shadowOf(Looper.getMainLooper()).idleFor(4, TimeUnit.MILLISECONDS)
            Thread.sleep(4)
        }
        return check()
    }

    /** Three minutes without sound, then the phone plays again: only what is true now is said. */
    @Test fun whatWasMissedIsNotReadOut() {
        StuckAudioTrack.stuck = true
        val told = listOf("Една минута.", "Две минути.", "Три минути.", "Четири минути.", "Пет минути.")
        for (t in told) { coach.speak(t, VoicePreset.BORIS); pass(30) }
        StuckAudioTrack.stuck = false
        coach.speak("Шест минути.", VoicePreset.BORIS)
        assertThat(until { "Шест минути." in heard && !coach.busy }).isTrue()
        assertThat(heard).containsExactly("Шест минути.")
        assertThat(notes).isNotEmpty()
    }

    /** A sound that got stuck is opened again, and the sentence is heard whole. */
    @Test fun aStuckSoundIsStartedAgain() {
        StuckAudioTrack.stuckTrack = 1
        coach.speak("Пет минути.", VoicePreset.BORIS)
        assertThat(until { "Пет минути." in heard && !coach.busy }).isTrue()
        assertThat(StuckAudioTrack.opened).isEqualTo(2)
        assertThat(notes).hasSize(1)
    }

    private fun engineOpens() {
        ShadowTextToSpeech.getLastTextToSpeechInstance().let { shadowOf(it).onInitListener.onInit(TextToSpeech.SUCCESS) }
        pass(1)
    }

    /** English is spoken by the phone's engine: one that hangs, or is gone, is opened again with only the newest to say. */
    @Test fun aStuckEngineIsOpenedAgain() {
        I18n.lang = Lang.EN
        ShadowTextToSpeech.addLanguageAvailability(Locale.US)
        StuckEngine.given.clear(); StuckEngine.gone = false
        coach.speak("One minute.", VoicePreset.MARIA)
        engineOpens()
        coach.speak("Two minutes.", VoicePreset.MARIA)
        assertThat(StuckEngine.given.map { it.second }).containsExactly("One minute.", "Two minutes.").inOrder()
        pass(40)
        val first = ShadowTextToSpeech.getLastTextToSpeechInstance()
        coach.speak("Three minutes.", VoicePreset.MARIA)
        assertThat(ShadowTextToSpeech.getLastTextToSpeechInstance()).isNotSameInstanceAs(first)
        assertThat(shadowOf(first).isShutdown).isTrue()
        engineOpens()
        assertThat(StuckEngine.given.map { it.second }.drop(2)).containsExactly("Three minutes.")
        // It doesn't even take the sentence: opened again once, and not over and over.
        StuckEngine.gone = true
        pass(40)
        coach.stop()
        val second = ShadowTextToSpeech.getLastTextToSpeechInstance()
        coach.speak("Four minutes.", VoicePreset.MARIA)
        val third = ShadowTextToSpeech.getLastTextToSpeechInstance()
        assertThat(third).isNotSameInstanceAs(second)
        engineOpens()
        assertThat(ShadowTextToSpeech.getLastTextToSpeechInstance()).isSameInstanceAs(third)
        assertThat(StuckEngine.given.map { it.second }.drop(3)).containsExactly("Four minutes.", "Four minutes.")
    }

    /** Several things to say at the same moment are all said, one after another. */
    @Test fun whatBelongsTogetherIsSaidTogether() {
        for (t in listOf("Един километър.", "Три минути.", "Две минути.")) coach.speak(t, VoicePreset.BORIS)
        assertThat(until { heard.size == 3 && !coach.busy }).isTrue()
        assertThat(notes).isEmpty()
    }
}
