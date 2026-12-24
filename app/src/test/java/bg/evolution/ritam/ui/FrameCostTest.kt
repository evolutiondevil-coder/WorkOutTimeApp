package bg.evolution.ritam.ui

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableLongState
import androidx.compose.runtime.Recomposer
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.core.app.ApplicationProvider
import bg.evolution.ritam.AppGraph
import bg.evolution.ritam.core.ActivityType
import bg.evolution.ritam.core.BioSeries
import bg.evolution.ritam.core.BioSession
import bg.evolution.ritam.core.BreathPattern
import bg.evolution.ritam.core.I18n
import bg.evolution.ritam.core.IntervalProgram
import bg.evolution.ritam.core.Lang
import bg.evolution.ritam.core.PoseStep
import bg.evolution.ritam.sensors.GpsState
import bg.evolution.ritam.sensors.GpsStatus
import bg.evolution.ritam.sensors.HeartRateState
import bg.evolution.ritam.ui.home.HomeScreen
import bg.evolution.ritam.ui.theme.RitamTheme
import bg.evolution.ritam.ui.workout.WorkoutActions
import bg.evolution.ritam.ui.workout.WorkoutContent
import bg.evolution.ritam.workout.LiveWorkout
import bg.evolution.ritam.workout.WorkoutStatus
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.runBlocking
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * What a screen costs while nobody touches it. The workout screen is on for a whole run, so it
 * must not rebuild itself on every frame: that is what warms the phone up and drains the battery.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "bg-w411dp-h891dp-xxhdpi")
class FrameCostTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private val noActions = WorkoutActions({}, {}, {}, {}, {}, {})

    @Before fun bulgarian() { I18n.lang = Lang.BG }

    /** How many of [SECONDS]' frames recomposed something, per second. */
    private fun recompositionsPerSecond(name: String, clock: MutableLongState? = null, content: @Composable () -> Unit): Double {
        compose.mainClock.autoAdvance = false
        compose.setContent { RitamTheme { Box(Modifier.fillMaxSize()) { content() } } }
        fun frames(ms: Long) {
            repeat((ms / FRAME_MS).toInt()) {
                clock?.let { it.longValue += FRAME_MS }
                compose.mainClock.advanceTimeByFrame()
            }
        }
        frames(3_000)
        fun changes() = Recomposer.runningRecomposers.value.sumOf { it.changeCount }
        val before = changes()
        val t = System.nanoTime()
        frames(SECONDS * 1000L)
        val cpu = (System.nanoTime() - t) / 1e6 / (SECONDS * 1000 / FRAME_MS)
        val perSecond = (changes() - before).toDouble() / SECONDS
        println("frame cost: %-14s %5.1f recompositions/s, %.2f ms of work per frame".format(name, perSecond, cpu))
        return perSecond
    }

    @Test fun run() {
        val clock = mutableLongStateOf(5_000_000)
        val live = LiveWorkout(
            workoutId = 1, activity = ActivityType.RUN, status = WorkoutStatus.RUNNING, runningSince = 5_000_000 - 1_267_400,
            timeEveryMs = 300_000, distanceEveryM = 1000, usesGps = true, distanceM = 4_182.0, paceNow = 296.0, paceAvg = 303.0,
            steps = 3_710, cadence = 172, heartRate = 154, hrConnection = HeartRateState.Connection.CONNECTED,
        )
        val n = recompositionsPerSecond("run", clock) { WorkoutContent(live, null, GpsStatus(GpsState.GOOD, 4f), noActions, clock) }
        assertThat(n).isAtMost(MAX_PER_SECOND)
    }

    @Test fun rope() {
        val clock = mutableLongStateOf(5_000_000)
        val p = IntervalProgram.PRESETS[1]
        val phases = p.phases()
        val live = LiveWorkout(
            workoutId = 1, activity = ActivityType.ROPE, status = WorkoutStatus.RUNNING, program = p, phases = phases, phaseIndex = 4,
            runningSince = 5_000_000 - (phases[4].startMs + 10_000), jumps = 342, jumpRate = 118, jumpCounter = true, kcal = 52,
        )
        val n = recompositionsPerSecond("rope", clock) { WorkoutContent(live, null, GpsStatus(), noActions, clock) }
        assertThat(n).isAtMost(MAX_PER_SECOND)
    }

    @Test fun breath() {
        val clock = mutableLongStateOf(5_000_000)
        val b = BreathPattern.box(sideSec = 10)
        val phases = b.phases()
        val live = LiveWorkout(
            workoutId = 1, activity = ActivityType.BREATH, status = WorkoutStatus.RUNNING, breath = b, phases = phases, phaseIndex = 0,
            runningSince = 5_000_000L,
        )
        val n = recompositionsPerSecond("breath", clock) { WorkoutContent(live, null, GpsStatus(), noActions, clock) }
        assertThat(n).isAtMost(MAX_PER_SECOND)
    }

    @Test fun gettingIntoAPose() = bio("bio ready", 0)
    @Test fun holdingAPose() = bio("bio hold", 1)

    private fun bio(name: String, i: Int) {
        val clock = mutableLongStateOf(5_000_000)
        val b = BioSession(BioSeries.BOW, BioSeries.BOW.poses.map { PoseStep(it, 90) })
        val phases = b.phases()
        val live = LiveWorkout(
            workoutId = 1, activity = ActivityType.BIO, status = WorkoutStatus.RUNNING, bio = b, phases = phases, phaseIndex = i,
            runningSince = 5_000_000L - phases[i].startMs - 3_000,
        )
        assertThat(recompositionsPerSecond(name, clock) { WorkoutContent(live, null, GpsStatus(), noActions, clock) }).isAtMost(MAX_PER_SECOND)
    }

    @Test fun home() {
        val graph = AppGraph.get(ApplicationProvider.getApplicationContext())
        runBlocking { graph.settings.resetAll(); graph.settings.dismissBatteryTip() }
        val n = recompositionsPerSecond("home") { HomeScreen(graph, {}) }
        assertThat(n).isAtMost(1.0)
    }

    private companion object {
        const val FRAME_MS = 16L
        const val SECONDS = 5
        /** The clock's digits change once a second; a few more for what animates with them. */
        const val MAX_PER_SECOND = 6.0
    }
}
