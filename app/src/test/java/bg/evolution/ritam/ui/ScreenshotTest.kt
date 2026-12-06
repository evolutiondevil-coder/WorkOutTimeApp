package bg.evolution.ritam.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.SystemClock
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.core.app.ApplicationProvider
import bg.evolution.ritam.AppGraph
import bg.evolution.ritam.core.ActivityType
import bg.evolution.ritam.core.AnnounceSettings
import bg.evolution.ritam.core.PaceZone
import bg.evolution.ritam.core.IntervalProgram
import bg.evolution.ritam.core.Split
import bg.evolution.ritam.core.SplitKind
import bg.evolution.ritam.core.ThemeMode
import bg.evolution.ritam.data.WorkoutDetail
import bg.evolution.ritam.data.WorkoutEntity
import bg.evolution.ritam.sensors.GpsState
import bg.evolution.ritam.sensors.GpsStatus
import bg.evolution.ritam.sensors.HeartRateState
import bg.evolution.ritam.sensors.RoutePoint
import bg.evolution.ritam.ui.history.HistoryScreen
import bg.evolution.ritam.ui.history.WorkoutDetailContent
import bg.evolution.ritam.ui.home.HomeScreen
import bg.evolution.ritam.ui.settings.SettingsScreen
import bg.evolution.ritam.ui.theme.RitamTheme
import bg.evolution.ritam.ui.workout.WorkoutActions
import bg.evolution.ritam.ui.workout.WorkoutContent
import bg.evolution.ritam.workout.LiveWorkout
import bg.evolution.ritam.workout.WorkoutStatus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import kotlin.math.cos
import kotlin.math.sin

private const val NARROW = "bg-w360dp-h800dp-xxhdpi"
private const val WIDE = "bg-w411dp-h891dp-xxhdpi"

/**
 * Renders every screen with sample data into app/build/screenshots, on a narrow (360 dp) and a
 * common (411 dp) phone, so the design can be reviewed without a device.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = WIDE)
class ScreenshotTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private val graph by lazy { AppGraph.get(ApplicationProvider.getApplicationContext()) }
    private val outDir = File("build/screenshots").apply { mkdirs() }

    @Before
    fun reset() = runBlocking {
        graph.settings.resetAll()
        graph.settings.dismissBatteryTip()
        withContext { graph.database.clearAllTables() }
    }

    private fun <T> withContext(block: suspend () -> T): T = runBlocking(Dispatchers.IO) { block() }

    private fun shot(name: String, theme: ThemeMode = ThemeMode.DARK, advanceMs: Long = 1_500, content: @Composable () -> Unit) {
        compose.mainClock.autoAdvance = false
        compose.setContent { RitamTheme(theme) { Box(Modifier.fillMaxSize()) { content() } } }
        compose.mainClock.advanceTimeBy(advanceMs)
        val root = compose.activity.window.decorView
        val bmp = Bitmap.createBitmap(root.width, root.height, Bitmap.Config.ARGB_8888)
        root.draw(Canvas(bmp))
        File(outDir, "$name.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    // ---- sample data ------------------------------------------------------------------------

    private fun route(): List<RoutePoint> {
        // A loop around a park, about 5 km.
        val lat0 = 42.6840
        val lon0 = 23.3350
        return List(320) { i ->
            val a = i / 320.0 * 2 * Math.PI
            val wobble = 1 + 0.18 * sin(a * 3) + 0.07 * cos(a * 7)
            RoutePoint(i * 5_000L, lat0 + 0.0072 * sin(a) * wobble, lon0 + 0.0105 * cos(a) * wobble, null, 0)
        }
    }

    private val kms = listOf(312_000L, 305_000L, 298_000L, 309_000L, 291_000L).mapIndexed { i, d ->
        Split(SplitKind.KILOMETER, i + 1, 0, d, (i + 1) * 1000.0, 1000.0)
    }

    private fun hr() = List(60) { i -> i * 25 to (128 + (i * 1.1).toInt().coerceAtMost(30) + (6 * sin(i / 3.0)).toInt()) }

    private fun seed() = withContext {
        val now = System.currentTimeMillis()
        val day = 86_400_000L
        val r = graph.repository
        val run = r.insert(WorkoutEntity(activity = ActivityType.RUN, startedAt = now - 2 * 3600_000, endedAt = now, activeMs = 1_515_000, distanceM = 5_030.0, steps = 4_420, avgHr = 148, maxHr = 171, kcal = 410, finished = true))
        kms.forEach { r.addSplit(run, it) }
        r.addPoints(run, route())
        r.insert(WorkoutEntity(activity = ActivityType.ROPE, startedAt = now - day - 3600_000, endedAt = now, activeMs = 900_000, jumps = 1_284, program = "Въже 1 мин / 30 с", roundsDone = 10, rounds = 10, kcal = 160, finished = true))
        r.insert(WorkoutEntity(activity = ActivityType.WALK, startedAt = now - 2 * day, endedAt = now, activeMs = 2_710_000, distanceM = 3_480.0, steps = 4_900, finished = true))
        r.insert(WorkoutEntity(activity = ActivityType.FREE, startedAt = now - 3 * day, endedAt = now, activeMs = 1_260_000, finished = true))
        r.insert(WorkoutEntity(activity = ActivityType.RUN, startedAt = now - 9 * day, endedAt = now, activeMs = 2_100_000, distanceM = 6_520.0, finished = true))
        run
    }

    private val noActions = WorkoutActions({}, {}, {}, {}, {}, {})

    // ---- home --------------------------------------------------------------------------------

    @Test fun homeRun() {
        seed()
        runBlocking { graph.settings.setAnnounce(ActivityType.RUN, AnnounceSettings.defaultFor(ActivityType.RUN).copy(targetPaceSec = 330)) }
        shot("01-home-run") { HomeScreen(graph, {}, {}) }
    }

    @Test @Config(qualifiers = NARROW)
    fun homeRunNarrow() { shot("01-home-run-narrow") { HomeScreen(graph, {}, {}) } }

    @Test fun homeRopeIntervals() {
        runBlocking { graph.settings.setLastActivity(ActivityType.ROPE) }
        shot("02-home-rope-intervals") { HomeScreen(graph, {}, {}) }
    }

    @Test fun homeCustomLight() {
        runBlocking {
            graph.settings.setLastActivity(ActivityType.FREE)
            graph.settings.setIntervalsOn(ActivityType.FREE, true)
            graph.settings.setProgram(ActivityType.FREE, IntervalProgram.CUSTOM_ID)
        }
        shot("03-home-custom-light", ThemeMode.LIGHT) { HomeScreen(graph, {}, {}) }
    }

    // ---- workout -----------------------------------------------------------------------------

    private fun runLive(now: Long) = LiveWorkout(
        workoutId = 1, activity = ActivityType.RUN, status = WorkoutStatus.RUNNING,
        accumulatedMs = 0, runningSince = now - 1_267_400, timeEveryMs = 300_000, distanceEveryM = 1000,
        usesGps = true, distanceM = 4_182.0, paceNow = 296.0, paceAvg = 303.0, steps = 3_710, cadence = 172,
        targetPace = 300, paceZone = PaceZone.ON_TARGET,
        heartRate = 154, hrConnection = HeartRateState.Connection.CONNECTED,
    )

    @Test fun workoutRun() {
        val now = SystemClock.elapsedRealtime() + 1_500
        val ticker = mutableLongStateOf(now)
        shot("04-workout-run") {
            WorkoutContent(runLive(now), "Четири километра. Време от старта: двадесет минути и десет секунди.", GpsStatus(GpsState.GOOD, 4f), noActions, ticker)
        }
    }

    @Test @Config(qualifiers = NARROW)
    fun workoutRunNarrow() {
        val now = SystemClock.elapsedRealtime() + 1_500
        val ticker = mutableLongStateOf(now)
        shot("04-workout-run-narrow") { WorkoutContent(runLive(now), null, GpsStatus(GpsState.WEAK, 18f), noActions, ticker) }
    }

    @Test fun workoutRopeWork() {
        val now = SystemClock.elapsedRealtime() + 1_500
        val ticker = mutableLongStateOf(now)
        val p = IntervalProgram.PRESETS[1]
        val phases = p.phases()
        val live = LiveWorkout(
            workoutId = 1, activity = ActivityType.ROPE, status = WorkoutStatus.RUNNING, program = p, phases = phases,
            phaseIndex = 4, accumulatedMs = 0, runningSince = now - (phases[4].startMs + 18_300), jumps = 342, jumpRate = 118,
            jumpCounter = true, kcal = 52,
        )
        shot("05-workout-rope-work") { WorkoutContent(live, "Трети кръг от десет. Старт!", GpsStatus(), noActions, ticker) }
    }

    @Test fun workoutRopeRest() {
        val now = SystemClock.elapsedRealtime() + 1_500
        val ticker = mutableLongStateOf(now)
        val p = IntervalProgram.PRESETS[1]
        val phases = p.phases()
        val live = LiveWorkout(
            workoutId = 1, activity = ActivityType.ROPE, status = WorkoutStatus.RUNNING, program = p, phases = phases,
            phaseIndex = 5, accumulatedMs = 0, runningSince = now - (phases[5].startMs + 12_000), jumps = 401, jumpCounter = true,
        )
        shot("06-workout-rope-rest") { WorkoutContent(live, "Почивка. Тридесет секунди.", GpsStatus(), noActions, ticker) }
    }

    @Test fun workoutCountdown() {
        val now = SystemClock.elapsedRealtime() + 1_500
        val ticker = mutableLongStateOf(now)
        val live = LiveWorkout(activity = ActivityType.FREE, status = WorkoutStatus.COUNTDOWN, countdownEndsAt = now + 2_400)
        shot("07-workout-countdown") { WorkoutContent(live, "Три", GpsStatus(), noActions, ticker) }
    }

    @Test fun workoutPausedLight() {
        val now = SystemClock.elapsedRealtime() + 1_500
        val ticker = mutableLongStateOf(now)
        val live = LiveWorkout(
            activity = ActivityType.FREE, status = WorkoutStatus.PAUSED, accumulatedMs = 754_300, timeEveryMs = 60_000,
            laps = listOf(Split(SplitKind.LAP, 1, 300_000, 300_000, 0.0, 0.0), Split(SplitKind.LAP, 2, 590_000, 290_000, 0.0, 0.0)),
            kcal = 98,
        )
        shot("08-workout-paused-light", ThemeMode.LIGHT) { WorkoutContent(live, null, GpsStatus(), noActions, ticker) }
    }

    // ---- results and history -----------------------------------------------------------------

    private fun detail(): WorkoutDetail {
        val now = System.currentTimeMillis()
        return WorkoutDetail(
            WorkoutEntity(id = 1, activity = ActivityType.RUN, startedAt = now - 3600_000, endedAt = now, activeMs = 1_515_000, distanceM = 5_030.0, steps = 4_420, avgHr = 148, maxHr = 171, kcal = 410, finished = true),
            kms, emptyList(), route(), hr(),
        )
    }

    @Test fun summary() { shot("09-summary", advanceMs = 4_000) { WorkoutDetailContent(detail(), fresh = true, onClose = {}, onDelete = {}) } }

    @Test fun detailLight() { shot("10-detail-light", ThemeMode.LIGHT, advanceMs = 4_000) { WorkoutDetailContent(detail(), fresh = false, onClose = {}, onDelete = {}) } }

    @Test fun history() { seed(); shot("11-history") { HistoryScreen(graph) {} } }

    @Test fun historyEmpty() { shot("12-history-empty", ThemeMode.LIGHT) { HistoryScreen(graph) {} } }

    @Test fun settings() { shot("13-settings") { SettingsScreen(graph) {} } }

    // Whole pages, to review everything below the fold too.
    @Test @Config(qualifiers = "bg-w411dp-h3000dp-xxhdpi")
    fun settingsFull() { shot("15-settings-full") { SettingsScreen(graph) {} } }

    @Test @Config(qualifiers = "bg-w411dp-h1900dp-xxhdpi")
    fun homeRunFull() {
        runBlocking { graph.settings.setAnnounce(ActivityType.RUN, AnnounceSettings.defaultFor(ActivityType.RUN).copy(targetPaceSec = 330)) }
        shot("16-home-run-full") { HomeScreen(graph, {}, {}) }
    }

    @Test fun tabsBar() { seed(); shot("14-tabs") { Tabs(Tab.HOME, {}, { HomeScreen(graph, {}, {}) }, {}, {}) } }
}
