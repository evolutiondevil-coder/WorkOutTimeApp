package bg.evolution.ritam.data

import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import bg.evolution.ritam.AppGraph
import bg.evolution.ritam.core.BreathCue
import bg.evolution.ritam.core.BreathPattern
import bg.evolution.ritam.core.BreathTechnique
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.runBlocking
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** The breathing settings: each exercise keeps its own seconds and cycles. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class BreathSettingsTest {
    private val settings by lazy { AppGraph.get(ApplicationProvider.getApplicationContext()).settings }

    /** The settings once they read as [done]: they reach the screen through the main thread. */
    private fun await(done: (AppSettings) -> Boolean): AppSettings {
        repeat(500) {
            settings.flow.value.let { if (done(it)) return it }
            shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(10)
        }
        error("settings never read as expected: ${settings.flow.value}")
    }

    @Before fun reset() = runBlocking { settings.resetAll() }

    @Test fun eachExerciseKeepsItsOwnSettings() = runBlocking {
        settings.setBreath(BreathPattern.box(sideSec = 6, cycles = 12))
        settings.setBreath(BreathPattern.own(5, 0, 7, 3, cycles = 20))
        settings.setBreath(BreathPattern.relax(cycles = 6, cleanseSec = 5))
        settings.setBreathTechnique(BreathTechnique.BOX)
        settings.setBreathCue(BreathCue.TONES)
        val s = await { it.breathTechnique == BreathTechnique.BOX && it.breathCue == BreathCue.TONES && it.relax.cycles == 6 }
        assertThat(s.breath).isEqualTo(BreathPattern.box(6, 12))
        assertThat(s.breathOf(BreathTechnique.OWN)).isEqualTo(BreathPattern.own(5, 0, 7, 3, 20))
        assertThat(s.breathOf(BreathTechnique.RELAX)).isEqualTo(BreathPattern.relax(6, 5))
    }
}
