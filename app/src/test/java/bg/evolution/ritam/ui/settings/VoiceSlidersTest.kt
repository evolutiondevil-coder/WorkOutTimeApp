package bg.evolution.ritam.ui.settings

import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.test.core.app.ApplicationProvider
import bg.evolution.ritam.settle
import bg.evolution.ritam.AppGraph
import bg.evolution.ritam.core.ActivityType
import bg.evolution.ritam.core.I18n
import bg.evolution.ritam.core.Lang
import bg.evolution.ritam.core.VoicePreset
import bg.evolution.ritam.ui.theme.RitamTheme
import bg.evolution.ritam.voice.Chime
import bg.evolution.ritam.voice.Melody
import bg.evolution.ritam.voice.Sound
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.util.ReflectionHelpers
import kotlin.math.roundToInt

/** The voice and signal sliders in Settings: what you set is what is kept. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "bg-w411dp-h891dp-xxhdpi")
class VoiceSlidersTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private val graph by lazy { AppGraph.get(ApplicationProvider.getApplicationContext()) }

    @org.junit.After fun settle() = graph.settle()

    @Before
    fun reset() = runBlocking {
        graph.settings.resetAll()
        I18n.lang = Lang.BG
    }

    /** Settings animate forever (the launch preview), so the clock is moved by hand. */
    private fun show() {
        compose.mainClock.autoAdvance = false
        compose.setContent { RitamTheme { SettingsScreen(graph, onPair = {}) } }
        compose.mainClock.advanceTimeBy(1_000)
    }

    private fun sliders() = compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.ProgressBarRangeInfo))

    /** Drags the pitch slider most of the way to the right. */
    private fun raisePitch() = drag(1, 0.85f)

    private fun drag(slider: Int, to: Float) {
        sliders()[slider].performTouchInput {
            down(center)
            moveTo(centerRight.copy(x = width * to))
            up()
        }
        compose.mainClock.advanceTimeBy(500)
    }

    private fun settled(check: () -> Boolean) {
        val until = System.currentTimeMillis() + 5_000
        while (!check() && System.currentTimeMillis() < until) {
            compose.mainClock.advanceTimeBy(100)
            shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(20)
        }
    }

    @Test
    fun draggingThePitchKeepsIt() {
        show()
        raisePitch()
        settled { graph.settings.current.pitchAdjust > 1.1f }
        assertTrue("pitch ${graph.settings.current.pitchAdjust}", graph.settings.current.pitchAdjust > 1.1f)
        compose.onAllNodesWithText("висока", substring = true).onFirst().assertExists()
    }

    @Test
    fun choosingAVoiceKeepsThePitch() {
        show()
        raisePitch()
        settled { graph.settings.current.pitchAdjust > 1.1f }
        val pitch = graph.settings.current.pitchAdjust
        compose.onAllNodesWithText("Рая").onFirst().performClick()
        compose.mainClock.advanceTimeBy(500)
        settled { graph.settings.current.voices.values.all { it == VoicePreset.RAYA } }
        assertEquals(setOf(VoicePreset.RAYA), graph.settings.current.voices.values.toSet())
        assertEquals(pitch, graph.settings.current.pitchAdjust, 0.001f)
    }

    @Test @Config(qualifiers = "bg-w411dp-h2600dp-xhdpi")
    fun aMelodyIsKeptAndHeard() {
        assertEquals(Melody.SOFT, graph.settings.current.melody)
        show()
        // All of them are seen, without scrolling sideways.
        for (m in Melody.entries) compose.onNodeWithText(m.title).assertIsDisplayed()
        compose.onNodeWithText("Арфа").performClick()
        settled { graph.settings.current.melody == Melody.HARP }
        assertEquals(Melody.HARP, graph.settings.current.melody)
        assertEquals(Melody.HARP, ReflectionHelpers.getField<Melody>(graph.chime, "melody"))
        assertEquals(0.5f, graph.settings.current.chimeVolume, 0.001f)
    }

    /** Even with the signals switched off, and the signal is played as it will sound. */
    @Test @Config(qualifiers = "bg-w411dp-h2600dp-xhdpi")
    fun theSignalsCanBeMadeQuieter() {
        runBlocking { graph.settings.setChimes(false) }
        show()
        assertEquals(0.5f, graph.settings.current.chimeVolume, 0.001f)
        drag(2, 0.2f)
        settled { graph.settings.current.chimeVolume < 0.4f }
        val volume = graph.settings.current.chimeVolume
        assertTrue("volume $volume", volume in 0.1f..0.4f)
        compose.onAllNodesWithText("${(volume * 100).roundToInt()}%").onFirst().assertExists()
        assertEquals(Chime.gain(volume), ReflectionHelpers.getField<Float>(graph.chime.track(Sound.TICK, graph.settings.current.melody), "mLeftVolume"), 0.001f)
        assertEquals(false, graph.settings.current.chimes)
    }

    @Test
    fun anActivityCanHaveItsOwnVoice() {
        show()
        compose.onAllNodesWithText("Ходене").onFirst().performClick()
        compose.mainClock.advanceTimeBy(500)
        compose.onAllNodesWithText("Мартин").onFirst().performClick()
        settled { graph.settings.current.voiceFor(ActivityType.WALK) == VoicePreset.MARTIN }
        assertEquals(VoicePreset.MARTIN, graph.settings.current.voiceFor(ActivityType.WALK))
        assertEquals(VoicePreset.IVA, graph.settings.current.voiceFor(ActivityType.RUN))
        // Everywhere again: the note says who speaks where.
        compose.onAllNodesWithText("Навсякъде").onFirst().performClick()
        compose.mainClock.advanceTimeBy(500)
        compose.onAllNodesWithText("Ходене:\u00A0Мартин", substring = true).onFirst().assertExists()
    }
}
