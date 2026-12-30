package bg.evolution.ritam.watch.ui

import android.os.SystemClock
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.toSize
import bg.evolution.ritam.watch.Received
import bg.evolution.ritam.wearlink.LinkPaceZone
import bg.evolution.ritam.wearlink.LinkPhase
import bg.evolution.ritam.wearlink.LinkStatus
import bg.evolution.ritam.wearlink.Snapshot
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.util.Locale

/** Texts and buttons must fit whole on small and large round watches, with normal and larger letters. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class WearTextFitTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private var step by mutableStateOf(0)
    private var letters by mutableStateOf(1f)
    private var content by mutableStateOf<@Composable () -> Unit>({})
    private var started = false
    private val found = LinkedHashSet<String>()

    @After fun bulgarianAgain() = Locale.setDefault(Locale.forLanguageTag("bg"))

    private fun check(name: String, screen: @Composable () -> Unit) {
        compose.mainClock.autoAdvance = false
        for (lang in listOf("bg", "en")) for (size in listOf(1f, 1.3f)) {
            Locale.setDefault(Locale.forLanguageTag(lang))
            letters = size
            content = screen
            step++
            if (!started) {
                started = true
                compose.setContent {
                    key(step) {
                        CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, letters)) {
                            WearTheme { Box(Modifier.fillMaxSize()) { content() } }
                        }
                    }
                }
            }
            compose.mainClock.advanceTimeBy(800)
            look("$name $lang ×$size")
        }
    }

    private fun look(where: String) {
        val screen = compose.onRoot().fetchSemanticsNode().boundsInRoot
        val round = screen.width / 2
        /** All of it on the round screen. */
        fun onScreen(r: Rect, spare: Float) = listOf(r.topLeft, r.topRight, r.bottomLeft, r.bottomRight).all { (it - Offset(round, round)).getDistance() <= round + spare }
        for (n in compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsActions.GetTextLayoutResult), useUnmergedTree = true).fetchSemanticsNodes()) {
            val text = n.config.getOrNull(SemanticsProperties.Text)?.joinToString("") { it.text }.orEmpty()
            val results = mutableListOf<TextLayoutResult>()
            n.config[SemanticsActions.GetTextLayoutResult].action?.invoke(results)
            val l = results.first()
            val box = Rect(n.positionInRoot, n.size.toSize())
            if (l.multiParagraph.didExceedMaxLines || (0 until l.lineCount).any { l.isLineEllipsized(it) }) found += "$where: “$text” is cut off"
            if (l.multiParagraph.height > n.size.height + 1) found += "$where: “$text” is too tall"
            if ((0 until l.lineCount).any { l.getLineRight(it) - l.getLineLeft(it) > n.size.width + 1 }) found += "$where: “$text” is too wide"
            // The letters themselves are lower than their line.
            if (!onScreen(box.deflateBy(0.2f), 0f)) found += "$where: “$text” is over the edge $box"
        }
        for (n in compose.onAllNodes(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button)).fetchSemanticsNodes()) {
            val box = Rect(n.positionInRoot, n.size.toSize())
            // Round buttons: their corners are empty.
            if ((box.center - Offset(round, round)).getDistance() + minOf(box.width, box.height) / 2 > round) found += "$where: a button is over the edge $box"
        }
    }

    private fun Rect.deflateBy(part: Float) = Rect(left, top + height * part, right, bottom - height * part)

    private fun live(name: String, s: Snapshot, ownHr: Int? = 188, ambient: Boolean = false) =
        check(name) { LiveScreen(Received(s, SystemClock.elapsedRealtime()), ownHr, ambient, 0) }

    private fun everything() {
        val long = 15_161_000L
        for (a in listOf("RUN", "BIKE", "ROPE", "BREATH", "BIO")) live("reset $a", Snapshot(activity = a, status = LinkStatus.PAUSED, activeMs = 0, rounds = 4, heartRate = 188))
        live("reset, with a total", Snapshot(activity = "FREE", status = LinkStatus.PAUSED, activeMs = 0, heartRate = 188, laps = 24, lastLapMs = 3_912_000, earlierMs = long))
        for (st in listOf(LinkStatus.RUNNING, LinkStatus.PAUSED)) {
            live("stopwatch with a total $st", Snapshot(activity = "FREE", status = st, activeMs = long, laps = 24, lastLapMs = 3_912_000, heartRate = 188, earlierMs = long))
            live("run $st", Snapshot(activity = "RUN", status = st, activeMs = long, distanceM = 42_195.0, paceNow = 1434, targetPace = 300, paceZone = LinkPaceZone.SLOW, heartRate = 188))
            live("rope $st", Snapshot(activity = "ROPE", status = st, activeMs = long, jumps = 12_345))
            live("stopwatch $st", Snapshot(activity = "FREE", status = st, activeMs = long, laps = 24, lastLapMs = 3_912_000))
            for (phase in listOf(LinkPhase.WARMUP, LinkPhase.WORK, LinkPhase.REST, LinkPhase.COOLDOWN)) {
                live("intervals $phase $st", Snapshot(activity = "ROPE", status = st, activeMs = long, phase = phase, phaseLeftMs = 1_798_000, phaseDurationMs = 1_800_000, round = 28, rounds = 40, jumps = 12_345))
            }
            for (phase in listOf(LinkPhase.INHALE, LinkPhase.HOLD, LinkPhase.EXHALE)) {
                live("breath $phase $st", Snapshot(activity = "BREATH", status = st, activeMs = 1_480_000, phase = phase, phaseLeftMs = 11_800, phaseDurationMs = 12_000, round = 18, rounds = 20))
            }
        }
        for (st in listOf(LinkStatus.RUNNING, LinkStatus.PAUSED)) for (pose in listOf("Основна стойка", "Наклон напред", "Кръгове с таза", "Shaking loose")) {
            live("pose $pose $st", Snapshot(activity = "BIO", status = st, activeMs = 1_480_000, phase = LinkPhase.POSE, phaseLeftMs = 892_800, phaseDurationMs = 900_000, round = 78, rounds = 80, label = pose))
            live("ready $pose $st", Snapshot(activity = "BIO", status = st, activeMs = 1_480_000, phase = LinkPhase.READY, phaseLeftMs = 11_800, phaseDurationMs = 32_000, round = 78, rounds = 80, label = pose))
        }
        live("feel", Snapshot(activity = "BIO", status = LinkStatus.RUNNING, activeMs = 1_480_000, phase = LinkPhase.FEEL, phaseLeftMs = 11_800, phaseDurationMs = 32_000, rounds = 80, label = "Крака нагоре"))
        live("countdown", Snapshot(activity = "FREE", status = LinkStatus.COUNTDOWN, countdownLeftMs = 9_400))
        live("ambient", Snapshot(activity = "RUN", status = LinkStatus.RUNNING, activeMs = long, distanceM = 42_195.0, paceNow = 1434), ambient = true)
        for (st in listOf(LinkStatus.RUNNING, LinkStatus.PAUSED)) live("ride $st", Snapshot(activity = "BIKE", status = st, activeMs = long, distanceM = 112_195.0, speed10 = 614, battery = 100, heartRate = 188))
        for (a in listOf("RUN", "BIKE", "ROPE", "FREE")) check("done $a") {
            DoneScreen(Snapshot(activity = a, status = LinkStatus.FINISHED, activeMs = long, distanceM = if (a == "RUN" || a == "BIKE") 112_195.0 else 0.0, paceAvg = 1434, jumps = if (a == "ROPE") 12_345 else 0))
        }
        for (a in listOf("RUN", "BIKE", "FREE", "BREATH", "BIO")) check("waiting $a") { Waiting(kind(a)) }
        check("no phone") { NoPhone {} }
        assertEquals("", found.joinToString("\n"))
    }

    @Test @Config(sdk = [35], qualifiers = "bg-w192dp-h192dp-round-watch-xhdpi") fun smallWatch() = everything()

    @Test @Config(sdk = [35], qualifiers = "bg-w227dp-h227dp-round-watch-xhdpi") fun commonWatch() = everything()

    @Test @Config(sdk = [35], qualifiers = "bg-w240dp-h240dp-round-watch-xhdpi") fun largeWatch() = everything()
}
