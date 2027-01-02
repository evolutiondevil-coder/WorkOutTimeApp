package bg.evolution.ritam.ui

import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.style.Hyphens
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.toSize
import androidx.test.core.app.ApplicationProvider
import bg.evolution.ritam.settle
import bg.evolution.ritam.AppGraph
import bg.evolution.ritam.core.ActivityType
import bg.evolution.ritam.core.AppLanguage
import bg.evolution.ritam.core.BioGuide
import bg.evolution.ritam.core.BioSeries
import bg.evolution.ritam.core.BioSession
import bg.evolution.ritam.core.BreathPattern
import bg.evolution.ritam.core.I18n
import bg.evolution.ritam.core.IntervalProgram
import bg.evolution.ritam.core.Lang
import bg.evolution.ritam.core.PoseStep
import bg.evolution.ritam.core.Split
import bg.evolution.ritam.core.SplitKind
import bg.evolution.ritam.data.RideSample
import bg.evolution.ritam.data.WorkoutDetail
import bg.evolution.ritam.data.WorkoutEntity
import bg.evolution.ritam.sensors.RoutePoint
import bg.evolution.ritam.ui.theme.RitamTheme
import bg.evolution.ritam.ui.workout.WorkoutActions
import com.google.common.truth.Truth.assertWithMessage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * No text may be cut off, end in an ellipsis, break in the middle of a word or run into another
 * one: every screen in every state, in both languages, on narrow phones and with the larger
 * letters people choose in the phone's settings.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "bg-w800dp-h6000dp-xhdpi")
abstract class TextFit {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    protected val graph by lazy { AppGraph.get(ApplicationProvider.getApplicationContext()) }

    /** A phone: its room in dp, and how much larger than normal its letters are. */
    protected data class Phone(val w: Int, val h: Int, val letters: Float) {
        override fun toString() = "${w}×$h ×$letters"
    }

    protected val phones = listOf(
        Phone(411, 840, 1f), Phone(360, 740, 1f), Phone(360, 740, 1.15f), Phone(360, 740, 1.3f), Phone(360, 740, 1.5f),
        Phone(360, 600, 1f), Phone(320, 660, 1f), Phone(320, 660, 1.3f),
    )

    protected val sideways = listOf(Phone(780, 336, 1f), Phone(780, 336, 1.3f), Phone(640, 296, 1f))

    private class Seen(val text: String, val box: Rect, val scrolls: Boolean)

    private var step by mutableStateOf(0)
    private var phone by mutableStateOf(phones[0])
    private var content by mutableStateOf<@Composable () -> Unit>({})
    private var started = false
    private val found = LinkedHashMap<String, MutableList<String>>()

    @Before
    fun reset() = runBlocking {
        graph.settings.resetAll()
        graph.settings.dismissBatteryTip()
        withContext { graph.database.clearAllTables() }
        I18n.lang = Lang.BG
    }

    @After
    fun bulgarianAgain() {
        runBlocking { graph.settings.setLanguage(AppLanguage.AUTO) }
        I18n.lang = Lang.BG
        graph.settle()
    }

    protected fun <T> withContext(block: suspend () -> T): T = runBlocking(Dispatchers.IO) { block() }

    // ---- the check ----------------------------------------------------------------------------

    /**
     * Shows [screen] on every phone in both languages and writes down what doesn't fit.
     *
     * @param whole a page that scrolls: it gets all the height it wants, to check it to its end
     * @param covered something lies over the screen, so texts may be on top of each other
     * @param journal the screen shows something of the journal, which is worth waiting for
     */
    protected fun check(
        name: String, whole: Boolean = false, covered: Boolean = false, advanceMs: Long = 1_500,
        on: List<Phone> = phones, langs: List<Lang> = Lang.entries, journal: Boolean = true, then: () -> Unit = {}, screen: @Composable () -> Unit,
    ) {
        compose.mainClock.autoAdvance = false
        for (lang in langs) {
            runBlocking { graph.settings.setLanguage(if (lang == Lang.EN) AppLanguage.EN else AppLanguage.BG) }
            I18n.lang = lang
            for (p in on) {
                phone = if (whole) p.copy(h = 5_800) else p
                content = screen
                step++
                if (!started) {
                    started = true
                    compose.setContent {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
                            key(step) {
                                CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, phone.letters)) {
                                    RitamTheme { Box(Modifier.requiredSize(phone.w.dp, phone.h.dp).testTag("phone")) { content() } }
                                }
                            }
                        }
                    }
                }
                // The journal is read on another thread, on the real clock.
                for (i in 1..30) {
                    if (!journal || graph.repository.journal.value != null) break
                    Thread.sleep(10)
                    shadowOf(Looper.getMainLooper()).idle()
                }
                shadowOf(Looper.getMainLooper()).idle()
                compose.mainClock.advanceTimeBy(advanceMs)
                then()
                look(name, "$lang $p", covered)
            }
        }
    }

    private fun look(name: String, where: String, covered: Boolean) {
        val frame = compose.onNodeWithTag("phone").fetchSemanticsNode().boundsInRoot
        val nodes = compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsActions.GetTextLayoutResult), useUnmergedTree = true).fetchSemanticsNodes()
        val seen = mutableListOf<Seen>()
        for (n in nodes) {
            val text = n.config.getOrNull(SemanticsProperties.Text)?.joinToString("") { it.text }.orEmpty()
            if (text.isBlank()) continue
            val sideways = n.hasAbove(SemanticsProperties.HorizontalScrollAxisRange)
            val scrolls = n.hasAbove(SemanticsProperties.VerticalScrollAxisRange)
            val box = Rect(n.positionInRoot, n.size.toSize())
            // Pages beside the one that is shown.
            if (box.right <= frame.left + 1 || box.left >= frame.right - 1) continue
            val problem = layoutOf(n)?.let(::trouble)
                ?: outside(box, frame, sideways, scrolls)
                ?: clipped(box, n.boundsInRoot, sideways, scrolls)
            if (problem != null) note(name, where, text, problem)
            if (n.boundsInRoot.width > 0 && n.boundsInRoot.height > 0) seen += Seen(text, box, scrolls)
        }
        if (!covered) for (i in seen.indices) for (j in i + 1 until seen.size) {
            // What scrolls may pass under what stays, such as the bar with the tabs.
            if (seen[i].scrolls != seen[j].scrolls) continue
            val both = seen[i].box.intersect(seen[j].box)
            if (both.width > 4 && both.height > 4) note(name, where, seen[i].text, "lies over “${seen[j].text.short()}”")
        }
    }

    private fun note(name: String, where: String, text: String, problem: String) {
        found.getOrPut("$name | ${text.short()} | $problem") { mutableListOf() } += where
    }

    private fun String.short() = replace('\u00A0', ' ').replace('\n', ' ').let { if (it.length > 60) it.take(57) + "…" else it }

    private fun SemanticsNode.hasAbove(range: androidx.compose.ui.semantics.SemanticsPropertyKey<androidx.compose.ui.semantics.ScrollAxisRange>): Boolean =
        generateSequence(parent) { it.parent }.any { it.config.getOrNull(range) != null }

    private fun layoutOf(n: SemanticsNode): TextLayoutResult? {
        val results = mutableListOf<TextLayoutResult>()
        n.config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.invoke(results)
        return results.firstOrNull()
    }

    /** What is wrong with a text in the room it has got. */
    private fun trouble(l: TextLayoutResult): String? {
        val text = l.layoutInput.text.text
        // Not didOverflowWidth: it compares with the room there was, not with the room it needs.
        if (l.multiParagraph.didExceedMaxLines) return "cut off"
        if (l.multiParagraph.height > l.size.height + 1) return "too tall"
        // The space or hyphen a line of a paragraph ends with may stick out; a line on its own may not.
        val spare = if (l.lineCount == 1) 1f else l.size.width * 0.05f
        if ((0 until l.lineCount).any { l.getLineRight(it) - l.getLineLeft(it) > l.size.width + spare }) return "too wide"
        for (i in 0 until l.lineCount) {
            if (l.isLineEllipsized(i)) return "ends in …"
            val end = l.getLineEnd(i)
            val style = l.layoutInput.style
            if (i < l.lineCount - 1 && end in 1 until text.length && text[end - 1].isLetterOrDigit() && text[end].isLetterOrDigit()) {
                if (style.hyphens != Hyphens.Auto) return "breaks inside a word"
            }
        }
        // A short label squeezed into a column of single words.
        if (l.lineCount > 3 && text.length < 40) return "${l.lineCount} lines"
        if (l.layoutInput.style.textAlign == TextAlign.Justify) return "justified"
        return null
    }

    private fun outside(box: Rect, frame: Rect, sideways: Boolean, scrolls: Boolean): String? = when {
        !sideways && (box.left < frame.left - 1 || box.right > frame.right + 1) -> "off the side of the screen"
        !scrolls && (box.top < frame.top - 1 || box.bottom > frame.bottom + 1) -> "off the screen"
        else -> null
    }

    private fun clipped(box: Rect, visible: Rect, sideways: Boolean, scrolls: Boolean): String? {
        if (box.size == Size.Zero) return "no room at all"
        // Further down the page, out of sight until somebody scrolls to it.
        if (scrolls && visible.height <= 0f) return null
        return when {
            // Cards that are not chosen are drawn a little smaller, texts and all.
            !sideways && box.width * 0.96f - visible.width > 1 -> "cut at the side"
            !scrolls && !sideways && box.height * 0.96f - visible.height > 1 -> "cut above or below"
            else -> null
        }
    }

    /** All that was found, one line for each text, in build/text-fit too. */
    protected fun report(name: String) {
        val lines = found.map { (what, where) -> "$what | ${where.size}: ${where.joinToString("; ")}" }
        File("build/text-fit").apply { mkdirs() }.resolve("$name.txt").writeText(lines.joinToString("\n"))
        assertWithMessage("texts that don't fit:\n" + lines.joinToString("\n")).that(lines).isEmpty()
    }

    // ---- sample data --------------------------------------------------------------------------

    protected val day = 86_400_000L

    protected fun route() = List(60) { i -> RoutePoint(i * 5_000L, 42.68 + i * 0.0001, 23.33 + i * 0.0002, null, 0) }

    protected fun kms(n: Int) = List(n) { i -> Split(SplitKind.KILOMETER, i + 1, 0, 312_000L + i * 9_000, (i + 1) * 1000.0, 1000.0) }

    protected fun laps(n: Int) = List(n) { i -> Split(SplitKind.LAP, i + 1, 0, 3_912_000L + i * 9_000, 0.0, 0.0) }

    /** Big numbers, the kind that need the most room. */
    protected fun seed() = withContext {
        val now = System.currentTimeMillis()
        val r = graph.repository
        val run = r.insert(WorkoutEntity(activity = ActivityType.RUN, startedAt = now - 5 * 3600_000, endedAt = now, activeMs = 15_161_000, distanceM = 42_195.0, steps = 44_420, avgHr = 148, maxHr = 171, kcal = 3_410, finished = true))
        kms(3).forEach { r.addSplit(run, it) }
        r.insert(WorkoutEntity(activity = ActivityType.RUN, startedAt = now - 9 * day, endedAt = now, activeMs = 16_161_000, distanceM = 44_195.0, finished = true))
        r.insert(WorkoutEntity(activity = ActivityType.ROPE, startedAt = now - day, endedAt = now, activeMs = 4_500_000, jumps = 12_284, program = "Въже 1 мин / 30 с", roundsDone = 10, rounds = 10, kcal = 160, finished = true))
        r.insert(WorkoutEntity(activity = ActivityType.ROPE, startedAt = now - 12 * day, endedAt = now, activeMs = 4_500_000, jumps = 13_284, finished = true))
        r.insert(WorkoutEntity(activity = ActivityType.WALK, startedAt = now - 2 * day, endedAt = now, activeMs = 12_710_000, distanceM = 13_480.0, steps = 14_900, finished = true))
        r.insert(ride().workout.copy(id = 0, startedAt = now - 2 * day - 5 * 3600_000))
        r.insert(WorkoutEntity(activity = ActivityType.FREE, startedAt = now - 3 * day, endedAt = now, activeMs = 5_260_000, rounds = 12, roundsDone = 10, program = IntervalProgram.PRESETS[2].name, finished = true))
        r.insert(WorkoutEntity(activity = ActivityType.FREE, startedAt = now - 13 * day, endedAt = now, activeMs = 7_260_000, finished = true))
        r.insert(WorkoutEntity(activity = ActivityType.BREATH, startedAt = now - 4 * day, endedAt = now, activeMs = 80_000, program = BreathPattern.relax().saved, rounds = 4, roundsDone = 4, finished = true))
        r.insert(WorkoutEntity(activity = ActivityType.BREATH, startedAt = now - 5 * day, endedAt = now, activeMs = 625_000, program = BreathPattern.drain().saved, rounds = 50, roundsDone = 48, finished = true))
        r.insert(WorkoutEntity(activity = ActivityType.BIO, startedAt = now - 14 * day, endedAt = now, activeMs = 5_026_000, program = bio(BioSeries.FULL, 10).saved, rounds = 80, roundsDone = 78, finished = true))
    }

    protected fun bio(series: BioSeries, rounds: Int = 1, guide: BioGuide = BioGuide.FULL) =
        BioSession(series, series.poses.map { PoseStep(it, it.defaultSec) }, rounds, guide)

    /** A long ride with everything a bike tells. */
    protected fun ride(): WorkoutDetail {
        val now = System.currentTimeMillis()
        val w = WorkoutEntity(
            id = 1, activity = ActivityType.BIKE, startedAt = now, endedAt = now, activeMs = 15_161_000, distanceM = 112_195.0, avgHr = 148, maxHr = 171, kcal = 3_410, finished = true,
            maxSpeed = 61.4, avgPower = 138, maxPower = 1_012, avgCadence = 78, batteryStart = 100, batteryEnd = 9,
            ascent = 2_812, avgMotor = 1_143, riderShare = 38, odometerM = 104_213_777,
        )
        return WorkoutDetail(w, kms(112).map { it.copy(durationMs = 130_000L + it.index * 500) }, emptyList(), route(), List(20) { it * 25 to 128 + it }, List(60) { RideSample(it * 5, 18.0 + it % 14, 90 + it * 3 % 120, 60 + it % 30) },
            modes = listOf("", "ECO", "TOUR+", "#7", "TURBO").map { m -> bg.evolution.ritam.data.RideMode(m, 22_439.0, 15_000_000) })
    }

    protected val noActions = WorkoutActions({}, {}, {}, {}, {}, {})

    protected fun last(t: ActivityType) = runBlocking { graph.settings.setLastActivity(t) }
}
