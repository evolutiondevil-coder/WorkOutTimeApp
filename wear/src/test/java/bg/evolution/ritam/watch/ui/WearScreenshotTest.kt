package bg.evolution.ritam.watch.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.SystemClock
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.wear.compose.material3.AppScaffold
import androidx.wear.compose.material3.TimeText
import bg.evolution.ritam.watch.Received
import bg.evolution.ritam.wearlink.LinkPaceZone
import bg.evolution.ritam.wearlink.LinkPhase
import bg.evolution.ritam.wearlink.LinkStatus
import bg.evolution.ritam.wearlink.Snapshot
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** Renders the watch screens on a round 1.4" watch into wear/build/screenshots. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "bg-w227dp-h227dp-round-watch-xhdpi")
class WearScreenshotTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    private val outDir = File("build/screenshots").apply { mkdirs() }

    private fun shot(name: String, content: @Composable () -> Unit) {
        compose.mainClock.autoAdvance = false
        compose.setContent {
            WearTheme {
                AppScaffold(timeText = { TimeText() }) { Box(Modifier.fillMaxSize()) { content() } }
            }
        }
        compose.mainClock.advanceTimeBy(1_000)
        val root = compose.activity.window.decorView
        val bmp = Bitmap.createBitmap(root.width, root.height, Bitmap.Config.ARGB_8888)
        root.draw(Canvas(bmp))
        File(outDir, "$name.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun received(s: Snapshot) = Received(s, SystemClock.elapsedRealtime())

    @Test fun start() = shot("w1-start") { StartList("") {} }

    @Test fun startProblem() = shot("w2-start-problem") { StartList("Отворете Ритъм на телефона") {} }

    @Test fun run() = shot("w3-run") {
        LiveScreen(
            received(
                Snapshot(
                    activity = "RUN", status = LinkStatus.RUNNING, activeMs = 1_267_000, timeEveryMs = 300_000,
                    distanceM = 4182.0, paceNow = 296, paceAvg = 303, targetPace = 300, paceZone = LinkPaceZone.ON_TARGET, heartRate = 154,
                ),
            ),
            ownHr = 156, ambient = false, ambientTick = 0,
        )
    }

    private val ride = Snapshot(activity = "BIKE", status = LinkStatus.RUNNING, activeMs = 2_467_000, distanceM = 14_182.0, speed10 = 254, battery = 81, heartRate = 131)

    @Test fun ride() = shot("w11-ride") { LiveScreen(received(ride), ownHr = 131, ambient = false, ambientTick = 0) }
    @Test fun rideDone() = shot("w12-ride-done") { DoneScreen(ride.copy(status = LinkStatus.FINISHED, paceAvg = 174)) }

    @Test fun rope() = shot("w4-rope-rest") {
        LiveScreen(
            received(
                Snapshot(
                    activity = "ROPE", status = LinkStatus.RUNNING, activeMs = 258_000, phase = LinkPhase.REST,
                    phaseLeftMs = 18_200, phaseDurationMs = 30_000, round = 3, rounds = 10, jumps = 342,
                ),
            ),
            ownHr = 148, ambient = false, ambientTick = 0,
        )
    }

    /** The most there can be on the screen, on the smallest watch. */
    @Test @Config(qualifiers = "bg-w192dp-h192dp-round-watch-xhdpi")
    fun fullSmall() = shot("w10-full-small") {
        LiveScreen(
            received(
                Snapshot(
                    activity = "ROPE", status = LinkStatus.PAUSED, activeMs = 4_258_000, phase = LinkPhase.COOLDOWN,
                    phaseLeftMs = 1_798_200, phaseDurationMs = 1_800_000, round = 28, rounds = 40, jumps = 12_342,
                ),
            ),
            ownHr = 148, ambient = false, ambientTick = 0,
        )
    }

    @Test fun breath() = shot("w9-breath") {
        LiveScreen(
            received(
                Snapshot(
                    activity = "BREATH", status = LinkStatus.RUNNING, activeMs = 31_000, phase = LinkPhase.HOLD,
                    phaseLeftMs = 4_300, phaseDurationMs = 7_000, round = 2, rounds = 4,
                ),
            ),
            ownHr = 62, ambient = false, ambientTick = 0,
        )
    }

    private fun pose(phase: LinkPhase, status: LinkStatus = LinkStatus.RUNNING) = received(
        Snapshot(
            activity = "BIO", status = status, activeMs = 131_000, phase = phase, phaseLeftMs = if (phase == LinkPhase.READY) 18_300 else 41_300,
            phaseDurationMs = if (phase == LinkPhase.READY) 32_000 else 60_000, round = 3, rounds = 4, label = "Лък",
        ),
    )

    @Test fun poseReady() = shot("w10-pose-ready") { LiveScreen(pose(LinkPhase.READY), null, false, 0) }
    @Test fun poseHold() = shot("w10-pose-hold") { LiveScreen(pose(LinkPhase.POSE), 84, false, 0) }

    @Test fun paused() = shot("w5-paused") {
        LiveScreen(received(Snapshot(activity = "FREE", status = LinkStatus.PAUSED, activeMs = 754_000, laps = 2, lastLapMs = 290_000)), null, false, 0)
    }

    @Test fun reset() = shot("w5-reset") {
        LiveScreen(received(Snapshot(activity = "FREE", status = LinkStatus.PAUSED, activeMs = 0)), 84, false, 0)
    }

    @Test fun resetKept() = shot("w5-reset-kept") {
        LiveScreen(received(Snapshot(activity = "FREE", status = LinkStatus.PAUSED, activeMs = 0, laps = 2, lastLapMs = 110_000, earlierMs = 373_500)), 84, false, 0)
    }

    @Test fun ambient() = shot("w6-ambient") {
        LiveScreen(received(Snapshot(activity = "RUN", status = LinkStatus.RUNNING, activeMs = 1_267_000, distanceM = 4182.0, paceNow = 296)), 156, true, 0)
    }

    @Test fun done() = shot("w7-done") {
        DoneScreen(Snapshot(activity = "RUN", status = LinkStatus.FINISHED, activeMs = 1_515_000, distanceM = 5030.0, paceAvg = 301))
    }

    @Test fun waiting() = shot("w8-waiting") { Waiting(kind("ROPE")) }
}
