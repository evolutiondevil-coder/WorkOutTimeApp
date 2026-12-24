package bg.evolution.ritam.data

import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import bg.evolution.ritam.AppGraph
import bg.evolution.ritam.core.ActivityType
import bg.evolution.ritam.core.BioGuide
import bg.evolution.ritam.core.BioSeries
import bg.evolution.ritam.core.Pose
import bg.evolution.ritam.core.PoseStep
import bg.evolution.ritam.core.VoicePreset
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.runBlocking
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** The settings of the bioenergetic exercises. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class BioSettingsTest {
    private val settings by lazy { AppGraph.get(ApplicationProvider.getApplicationContext()).settings }

    private fun await(done: (AppSettings) -> Boolean): AppSettings {
        repeat(500) {
            settings.flow.value.let { if (done(it)) return it }
            shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(10)
        }
        error("settings never read as expected: ${settings.flow.value}")
    }

    @Before fun reset() = runBlocking { settings.resetAll() }

    /** Every change is awaited: one still on its way when a test ends would hold up the next. */
    @Test fun startsWithTheBowAndEverythingExplained() = runBlocking<Unit> {
        settings.setBioHold(Pose.BOW, 180)
        settings.setBioRounds(BioSeries.BOW, 4)
        await { it.bioOf(BioSeries.BOW).rounds == 4 }
        settings.resetAll()
        val s = await { it.bioOf(BioSeries.BOW).rounds == 1 }
        assertThat(s.bioSeries).isEqualTo(BioSeries.BOW)
        assertThat(s.bio.poses).containsExactly(PoseStep(Pose.BOW, 60), PoseStep(Pose.BEND, 60)).inOrder()
        assertThat(s.bio.guide).isEqualTo(BioGuide.FULL)
    }

    /** The time of a pose is the same in every series; the repeats belong to one. */
    @Test fun timesAndRepeatsAreKept() = runBlocking<Unit> {
        settings.setBioHold(Pose.BOW, 180)
        settings.setBioHold(Pose.BEND, 5)
        settings.setBioRounds(BioSeries.BOW, 3)
        settings.setBioReady(20)
        val s = await { it.bioReadySec == 20 }
        assertThat(s.bioOf(BioSeries.BOW).poses).containsExactly(PoseStep(Pose.BOW, 180), PoseStep(Pose.BEND, Pose.MIN_SEC)).inOrder()
        assertThat(s.bioOf(BioSeries.BOW).rounds).isEqualTo(3)
        assertThat(s.bioOf(BioSeries.FULL).rounds).isEqualTo(1)
        assertThat(s.bioOf(BioSeries.FULL).poses.first { it.pose == Pose.BOW }.holdSec).isEqualTo(180)
    }

    @Test fun theOwnSeriesHasThePickedPosesInOrder() = runBlocking<Unit> {
        settings.setBioSeries(BioSeries.OWN)
        settings.setBioOwn(setOf(Pose.LEGS_UP, Pose.SHAKE, Pose.BOW))
        val s = await { it.bioSeries == BioSeries.OWN && Pose.LEGS_UP in it.bioOwn }
        assertThat(s.bio.poses.map { it.pose }).containsExactly(Pose.SHAKE, Pose.BOW, Pose.BEND, Pose.LEGS_UP).inOrder()
    }

    /** Whoever picks a voice for the exercises hears it; without a voice they go with tones. */
    @Test fun aVoiceTurnsTheWordsOn() = runBlocking<Unit> {
        settings.setBioGuide(BioGuide.TONES)
        await { it.bioGuide == BioGuide.TONES }
        settings.setVoice(ActivityType.BIO, VoicePreset.MARTIN)
        assertThat(await { it.voiceFor(ActivityType.BIO) == VoicePreset.MARTIN }.bio.guide).isEqualTo(BioGuide.FULL)
        settings.setVoiceEnabled(false)
        assertThat(await { !it.voiceEnabled }.bio.guide).isEqualTo(BioGuide.TONES)
    }
}
