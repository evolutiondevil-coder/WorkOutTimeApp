package bg.evolution.ritam.ui

import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.PixelCopy
import androidx.activity.ComponentActivity
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.unit.Density
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.material3.MaterialTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.ui.Modifier
import bg.evolution.ritam.settle
import bg.evolution.ritam.data.RideMode
import bg.evolution.ritam.data.RideSample
import bg.evolution.ritam.sensors.BikeData
import bg.evolution.ritam.sensors.BikeState
import bg.evolution.ritam.sensors.BikeTrip
import bg.evolution.ritam.sensors.PairedDevice
import bg.evolution.ritam.ui.settings.BikeContent
import bg.evolution.ritam.ui.settings.Details
import bg.evolution.ritam.ui.workout.TellsList
import androidx.compose.ui.Alignment
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.ui.draw.clip
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.test.core.app.ApplicationProvider
import bg.evolution.ritam.AppGraph
import bg.evolution.ritam.core.BioGuide
import bg.evolution.ritam.core.BioSeries
import bg.evolution.ritam.core.BioSession
import bg.evolution.ritam.core.Pose
import bg.evolution.ritam.core.PoseStep
import bg.evolution.ritam.core.SpeechStats
import bg.evolution.ritam.core.SpeechContent
import bg.evolution.ritam.core.Phrases
import bg.evolution.ritam.core.ActivityType
import bg.evolution.ritam.core.AppLanguage
import bg.evolution.ritam.core.I18n
import bg.evolution.ritam.core.Lang
import bg.evolution.ritam.core.AnnounceSettings
import bg.evolution.ritam.core.BreathPattern
import bg.evolution.ritam.core.BreathTechnique
import bg.evolution.ritam.core.PhaseKind
import bg.evolution.ritam.core.PaceZone
import bg.evolution.ritam.core.IntervalProgram
import bg.evolution.ritam.core.Split
import bg.evolution.ritam.core.SplitKind
import bg.evolution.ritam.core.ThemeMode
import bg.evolution.ritam.core.VoicePreset
import bg.evolution.ritam.ui.components.VoicePicker
import bg.evolution.ritam.data.WorkoutDetail
import bg.evolution.ritam.data.WorkoutEntity
import bg.evolution.ritam.sensors.GpsState
import bg.evolution.ritam.sensors.GpsStatus
import bg.evolution.ritam.sensors.HeartRateState
import bg.evolution.ritam.sensors.RoutePoint
import bg.evolution.ritam.ui.history.HistoryScreen
import bg.evolution.ritam.ui.history.WorkoutDetailContent
import bg.evolution.ritam.ui.components.SheetBody
import bg.evolution.ritam.ui.components.SheetShape
import bg.evolution.ritam.ui.components.sheetColor
import bg.evolution.ritam.ui.home.BioSafety
import bg.evolution.ritam.ui.home.BioSheet
import bg.evolution.ritam.ui.home.HomeScreen
import bg.evolution.ritam.ui.home.HomeSheet
import bg.evolution.ritam.ui.home.HomeSheetContent
import bg.evolution.ritam.ui.theme.accentOf
import bg.evolution.ritam.ui.onboarding.LocalTour
import bg.evolution.ritam.ui.onboarding.TourOverlay
import bg.evolution.ritam.ui.onboarding.TourState
import bg.evolution.ritam.ui.onboarding.WelcomeScreen
import bg.evolution.ritam.ui.settings.BatterySection
import bg.evolution.ritam.ui.settings.SettingsScreen
import bg.evolution.ritam.ui.theme.FreeAccent
import bg.evolution.ritam.ui.theme.RitamTheme
import bg.evolution.ritam.ui.update.UpdateSheet
import bg.evolution.ritam.update.ReleaseInfo
import bg.evolution.ritam.update.UpdateState
import bg.evolution.ritam.ui.workout.WorkoutActions
import bg.evolution.ritam.ui.workout.WorkoutContent
import bg.evolution.ritam.workout.LiveWorkout
import bg.evolution.ritam.workout.WorkoutStatus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import bg.evolution.ritam.core.Body
import bg.evolution.ritam.core.BreathCue
import bg.evolution.ritam.core.Sex
import bg.evolution.ritam.ui.history.CaloriesContent
import kotlinx.coroutines.flow.MutableStateFlow
import org.robolectric.util.ReflectionHelpers
import org.robolectric.shadows.ShadowSystemClock
import java.io.File
import java.time.Duration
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
        I18n.lang = Lang.BG
    }

    @After
    fun bulgarianAgain() {
        runBlocking { graph.settings.setLanguage(AppLanguage.AUTO) }
        I18n.lang = Lang.BG
        graph.settle()
    }

    private fun english() {
        runBlocking { graph.settings.setLanguage(AppLanguage.EN) }
        I18n.lang = Lang.EN
    }

    private fun <T> withContext(block: suspend () -> T): T = runBlocking(Dispatchers.IO) { block() }

    private fun shot(name: String, theme: ThemeMode = ThemeMode.DARK, advanceMs: Long = 1_500, scrollToEnd: Boolean = false, clockMs: Long = 0, content: @Composable BoxScope.() -> Unit) {
        compose.mainClock.autoAdvance = false
        compose.setContent { RitamTheme(theme) { Box(Modifier.fillMaxSize()) { content() } } }
        // The journal is read on another thread, on the real clock.
        for (i in 1..30) {
            if (graph.repository.journal.value != null) break
            Thread.sleep(10)
            shadowOf(Looper.getMainLooper()).idle()
        }
        compose.mainClock.advanceTimeBy(advanceMs)
        // What moves by the phone's own clock, which stands still here.
        for (i in 0 until clockMs / 100) {
            ShadowSystemClock.advanceBy(Duration.ofMillis(100))
            compose.mainClock.advanceTimeBy(16)
        }
        if (scrollToEnd) repeat(4) {
            compose.onRoot().performTouchInput { swipeUp(startY = bottom * 0.6f, endY = top + 10f, durationMillis = 120) }
            compose.mainClock.advanceTimeBy(1_500)
        }
        val root = compose.activity.window.decorView
        val bmp = Bitmap.createBitmap(root.width, root.height, Bitmap.Config.ARGB_8888)
        // Through the hardware renderer, as on a phone, so that shaders are drawn too.
        var copied = -1
        PixelCopy.request(compose.activity.window, bmp, { copied = it }, Handler(Looper.getMainLooper()))
        shadowOf(Looper.getMainLooper()).idle()
        check(copied == PixelCopy.SUCCESS) { "no picture of $name: $copied" }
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
        shot("01-home-run") { HomeScreen(graph, {}) }
    }

    @Test @Config(qualifiers = NARROW)
    fun homeRunNarrow() { shot("01-home-run-narrow") { HomeScreen(graph, {}) } }

    @Test fun homeRopeIntervals() {
        runBlocking { graph.settings.setLastActivity(ActivityType.ROPE) }
        shot("02-home-rope-intervals") { HomeScreen(graph, {}) }
    }

    @Test fun homeCustomLight() {
        runBlocking {
            graph.settings.setLastActivity(ActivityType.FREE)
            graph.settings.setIntervalsOn(ActivityType.FREE, true)
            graph.settings.setProgram(ActivityType.FREE, IntervalProgram.CUSTOM_ID)
        }
        shot("03-home-custom-light", ThemeMode.LIGHT) { HomeScreen(graph, {}) }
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

    private fun workoutShot(name: String, live: LiveWorkout, letters: Float = 1f, theme: ThemeMode = ThemeMode.DARK) {
        val ticker = mutableLongStateOf(SystemClock.elapsedRealtime() + 1_500)
        shot(name, theme) {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, letters)) { WorkoutContent(live, null, GpsStatus(), noActions, ticker) }
        }
    }

    private fun reset(type: ActivityType) = LiveWorkout(workoutId = 1, activity = type, status = WorkoutStatus.PAUSED, ready = true, timeEveryMs = 60_000, distanceEveryM = 1000, usesGps = type.usesGps)

    @Test fun stopwatchPausedDark() = workoutShot("90-paused", reset(ActivityType.FREE).copy(ready = false, accumulatedMs = 278_500, kcal = 39))
    @Test fun tellsList() = shot("96-tells-list") {
        Column(Modifier.align(Alignment.Center).width(IntrinsicSize.Max).clip(RoundedCornerShape(22.dp)).background(sheetColor()).padding(vertical = 8.dp)) { TellsList(60, accentOf(ActivityType.FREE)) {} }
    }
    @Test fun stopwatchReset() = workoutShot("91-reset", reset(ActivityType.FREE).copy(kcal = 0))
    private val kept = listOf(278_500L, 95_000L)
    private val twoLaps = listOf(Split(SplitKind.LAP, 1, 100_000, 100_000, 0.0, 0.0), Split(SplitKind.LAP, 2, 210_000, 110_000, 0.0, 0.0))
    @Test fun stopwatchResetKept() = workoutShot("kept-reset", reset(ActivityType.FREE).copy(earlier = kept, laps = twoLaps, kcal = 52))
    @Test fun stopwatchPausedKept() = workoutShot("kept-paused", reset(ActivityType.FREE).copy(ready = false, accumulatedMs = 41_300, earlier = kept, laps = twoLaps, kcal = 57), theme = ThemeMode.LIGHT)
    @Test @Config(qualifiers = NARROW) fun stopwatchResetKeptNarrowLarge() = workoutShot("kept-reset-narrow-large", reset(ActivityType.FREE).copy(earlier = kept, laps = twoLaps, kcal = 52), letters = 1.3f)
    @Test fun stopwatchSummaryKept() = shot("kept-summary", advanceMs = 4_000) {
        val now = System.currentTimeMillis()
        val w = WorkoutEntity(id = 1, activity = ActivityType.FREE, startedAt = now - 520_000, endedAt = now, activeMs = 414_800, kcal = 57, finished = true)
        val counts = (kept + 41_300L).mapIndexed { i, ms -> Split(SplitKind.COUNT, i + 1, 0, ms, 0.0, 0.0) }
        WorkoutDetailContent(WorkoutDetail(w, emptyList(), twoLaps, emptyList(), emptyList(), counts = counts), fresh = true, onClose = {}, onDelete = {})
    }
    @Test fun runReset() = workoutShot("92-reset-run-light", reset(ActivityType.RUN).copy(timeEveryMs = 0), theme = ThemeMode.LIGHT)
    @Test fun breathReset() = workoutShot("93-reset-breath", BreathPattern.relax().let { reset(ActivityType.BREATH).copy(breath = it, phases = it.phases()) })
    @Test fun bioReset() = workoutShot("94-reset-bio", BioSession(BioSeries.SHORT, BioSeries.SHORT.poses.map { PoseStep(it, it.defaultSec) }).let { reset(ActivityType.BIO).copy(bio = it, phases = it.phases()) })
    @Test @Config(qualifiers = NARROW) fun stopwatchResetNarrowLarge() = workoutShot("95-reset-narrow-large", reset(ActivityType.FREE).copy(kcal = 0), letters = 1.3f)

    // ---- the bike ------------------------------------------------------------------------------

    private val ebike = "smart system eBike"
    private val riding = BikeData(speedKmh = 25.4, cadence = 78, riderPower = 164, battery = 81, odometerM = 4_213_777, standing = false,
        mode = 2, modeNames = listOf("OFF", "ECO", "TOUR+", "eMTB", "TURBO"), motorPower = 246)
    private val inModes = listOf(RideMode("", 420.0, 95_000), RideMode("ECO", 7_410.0, 1_390_000), RideMode("TOUR+", 18_950.0, 2_900_000), RideMode("TURBO", 4_450.0, 1_080_000))

    private fun rideDetail(): WorkoutDetail {
        val now = System.currentTimeMillis()
        val w = WorkoutEntity(
            id = 1, activity = ActivityType.BIKE, startedAt = now - 5_465_000, endedAt = now, activeMs = 5_465_000, distanceM = 31_230.0, kcal = 742, finished = true,
            maxSpeed = 41.6, avgPower = 124, maxPower = 402, avgCadence = 74, batteryStart = 92, batteryEnd = 58, avgHr = 131, maxHr = 158,
            ascent = 612, avgMotor = 171, riderShare = 42, rideModes = RideMode.write(inModes), odometerM = 4_213_777,
        )
        val kms = List(31) { i -> Split(SplitKind.KILOMETER, i + 1, 0, 175_000L + (22_000 * sin(i / 2.5)).toLong(), (i + 1) * 1000.0, 1000.0) }
        val ride = List(400) { i ->
            val hill = sin(i / 31.0)
            val stop = i % 97 in 90..94
            RideSample(i * 13, if (stop) 0.0 else 22 - 9 * hill + 3 * sin(i / 3.0), if (stop) 0 else (130 + 110 * hill + 40 * sin(i / 2.0)).toInt().coerceAtLeast(0), if (stop) 0 else 74)
        }
        return WorkoutDetail(w, kms, emptyList(), route().mapIndexed { i, p -> p.copy(altitude = 610 + 90 * sin(i / 19.0)) }, hr(), ride, modes = inModes)
    }

    private fun rideLive(now: Long, link: BikeState.Link = BikeState.Link.LIVE) = LiveWorkout(
        workoutId = 1, activity = ActivityType.BIKE, status = WorkoutStatus.RUNNING, accumulatedMs = 0, runningSince = now - 2_467_400, distanceEveryM = 5000,
        usesGps = true, distanceM = 14_182.0, paceAvg = 174.0, speedNow = 25.4, speedMax = 41.6, bikeLink = link, battery = 81.takeIf { link == BikeState.Link.LIVE },
        power = 164.takeIf { link == BikeState.Link.LIVE }, cadence = 78.takeIf { link == BikeState.Link.LIVE }, heartRate = 131.takeIf { link == BikeState.Link.LIVE },
        hrConnection = if (link == BikeState.Link.LIVE) HeartRateState.Connection.CONNECTED else HeartRateState.Connection.IDLE, kcal = 312,
        ascentM = 238, altitudeM = 1_024, gradient = 6,
    ).let {
        if (link != BikeState.Link.LIVE) it
        else it.copy(motorPower = 246, riderShare = 42, mode = "TOUR+", modes = inModes.map { m -> m.copy(metres = m.metres * 0.45) }, odometerM = 4_213_777, rangeKm = 47)
    }

    private fun rideShot(name: String, link: BikeState.Link = BikeState.Link.LIVE, theme: ThemeMode = ThemeMode.DARK, said: String? = null, page: Int = 0, change: LiveWorkout.() -> LiveWorkout = { this }) {
        val now = SystemClock.elapsedRealtime() + 1_500
        val ticker = mutableLongStateOf(now)
        shot(name, theme) { WorkoutContent(rideLive(now, link).change(), said, GpsStatus(GpsState.GOOD, 4f), noActions, ticker, page) }
    }

    private fun homeBike(name: String, theme: ThemeMode = ThemeMode.DARK, bike: BikeState? = null) {
        runBlocking {
            graph.settings.setLastActivity(ActivityType.BIKE)
            if (bike != null) graph.settings.setBike("AA:BB", ebike)
        }
        withContext { graph.repository.insert(rideDetail().workout.copy(id = 0)) }
        val state = ReflectionHelpers.getField<MutableStateFlow<BikeState>>(graph.bike, "_state")
        shot(name, theme) {
            // The screen looks for the bike itself, and there is none here.
            LaunchedEffect(Unit) { if (bike != null) repeat(20) { state.value = bike; delay(50) } }
            HomeScreen(graph, {})
        }
        state.value = BikeState()
    }

    @Test fun homeBikeNew() = homeBike("100-home-bike")
    @Test fun homeBikeLive() = homeBike("101-home-bike-live", bike = BikeState(BikeState.Link.LIVE, riding, ebike))
    private val ridden = riding.copy(trip = BikeTrip(754, riding.odometerM!! - 3_012, System.currentTimeMillis() - 1_800_000, 14.4, 31.2))
    @Test fun homeBikeRidden() = homeBike("136-home-bike-ridden", bike = BikeState(BikeState.Link.LIVE, ridden, ebike))
    @Test @Config(qualifiers = NARROW) fun homeBikeRiddenNarrow() = homeBike("137-home-bike-ridden-narrow", ThemeMode.LIGHT, BikeState(BikeState.Link.LIVE, ridden, ebike))
    @Test @Config(qualifiers = "bg-w411dp-h1400dp-xhdpi") fun bikeLiveRidden() = bikeShot("138-bike-live-ridden", BikeState(BikeState.Link.LIVE, ridden, ebike), "AA:BB")
    @Test @Config(qualifiers = "bg-w411dp-h1100dp-xhdpi") fun bikePageAhead() = rideShot("139-bike-page-ahead", page = 1) { copy(bikeM = 13_420, bikeMs = 3_221_000, bikeAvg = 15.0, bikeAheadM = 3_012.0) }
    private val rider = Body(82, 44, 180, Sex.MAN)
    private fun caloriesShot(name: String, theme: ThemeMode = ThemeMode.DARK, body: Body = rider, week: Boolean = false, others: Boolean = false) = shot(name, theme) {
        val w = rideDetail().workout
        val now = System.currentTimeMillis()
        val worked = inModes.zip(listOf(6_000.0 to 0.0, 190_000.0 to 95_000.0, 390_000.0 to 560_000.0, 92_000.0 to 405_000.0)) { m, (r, e) -> m.copy(riderJ = r, motorJ = e) }
        val all = buildList {
            add(w.copy(startedAt = now - 60_000, rideModes = RideMode.write(worked)))
            for (d in 1..6) if (d != 3) add(w.copy(startedAt = now - d * 86_400_000L, activeMs = 1_200_000L * d, avgPower = 130 - d * 8))
            if (others) add(WorkoutEntity(activity = ActivityType.RUN, startedAt = now - 50_000, endedAt = now, activeMs = 1_815_000, distanceM = 5_230.0, finished = true))
        }
        CaloriesContent(all, body, {}, {}, wholeWeek = week)
    }
    @Test @Config(qualifiers = "bg-w411dp-h1900dp-xhdpi") fun calories() = caloriesShot("141-calories")
    @Test @Config(qualifiers = "bg-w411dp-h1900dp-xhdpi") fun caloriesWeekLight() = caloriesShot("142-calories-week-light", ThemeMode.LIGHT, week = true, others = true)
    @Test @Config(qualifiers = "bg-w320dp-h1900dp-xhdpi") fun caloriesNobody() = caloriesShot("143-calories-nobody", body = Body(), others = true)
    @Test fun rideTakenSummary() = shot("140-ride-taken", advanceMs = 4_000) { rideDetail().let { WorkoutDetailContent(it.copy(workout = it.workout.copy(takenM = 3_012.0, takenMs = 754_000)), fresh = false, onClose = {}, onDelete = {}) } }
    @Test @Config(qualifiers = NARROW) fun homeBikeNarrowLight() = homeBike("102-home-bike-narrow-light", ThemeMode.LIGHT, BikeState(BikeState.Link.SEARCHING, name = ebike))
    @Test fun ride() = rideShot("103-ride", said = "Десет километра. Време от старта: двадесет и девет минути. Средна скорост: двадесет и един километра в час.")
    @Test @Config(qualifiers = NARROW) fun rideNarrow() = rideShot("104-ride-narrow")
    private fun bikePage(name: String, link: BikeState.Link = BikeState.Link.LIVE, theme: ThemeMode = ThemeMode.DARK) = rideShot(name, link, theme, page = 1)
    @Test fun bikePage() = bikePage("130-bike-page")
    @Test @Config(qualifiers = NARROW) fun bikePageNarrow() = bikePage("131-bike-page-narrow")
    @Test @Config(qualifiers = "bg-w360dp-h640dp-xxhdpi") fun bikePageSmall() = bikePage("132-bike-page-small")
    @Test fun bikePageLight() = bikePage("133-bike-page-light", theme = ThemeMode.LIGHT)
    @Test fun bikePageByGps() = bikePage("134-bike-page-gps", BikeState.Link.IDLE)
    @Test @Config(qualifiers = "bg-w800dp-h360dp-land-xhdpi") fun bikePageOnItsSide() = bikePage("135-bike-page-side")
    @Test fun rideByGpsLight() = rideShot("105-ride-gps-light", BikeState.Link.IDLE, ThemeMode.LIGHT)
    @Test @Config(qualifiers = "bg-w360dp-h640dp-xxhdpi") fun rideSmall() = rideShot("106-ride-small") { copy(battery = 14) }
    @Test fun rideAtALight() = rideShot("107-ride-auto-pause") { copy(status = WorkoutStatus.PAUSED, autoPaused = true, accumulatedMs = 2_467_400, runningSince = null, speedNow = 0.0, power = 0, cadence = 0) }
    @Test fun rideIntervals() = rideShot("108-ride-intervals") {
        val p = IntervalProgram.PRESETS.first { it.id == "bike-3-2" }
        copy(program = p, phases = p.phases(), phaseIndex = 1, runningSince = SystemClock.elapsedRealtime() + 1_500 - p.phases()[1].startMs - 71_300)
    }
    @Test fun rideSummary() = shot("110-ride-summary", advanceMs = 4_000) { WorkoutDetailContent(rideDetail(), fresh = true, onClose = {}, onDelete = {}) }
    @Test @Config(qualifiers = "bg-w411dp-h3300dp-xhdpi") fun rideWhole() = shot("111-ride-whole", advanceMs = 4_000) { WorkoutDetailContent(rideDetail(), fresh = false, onClose = {}, onDelete = {}) }
    @Test @Config(qualifiers = "bg-w411dp-h3300dp-xhdpi") fun rideWholeLight() = shot("112-ride-whole-light", ThemeMode.LIGHT, advanceMs = 4_000) { WorkoutDetailContent(rideDetail(), fresh = false, onClose = {}, onDelete = {}) }

    private fun bikeShot(name: String, state: BikeState, chosen: String? = null, paired: List<PairedDevice> = emptyList(), theme: ThemeMode = ThemeMode.DARK) =
        shot(name, theme) { BikeContent(state, chosen, paired, onClose = {}) }

    @Test @Config(qualifiers = "bg-w411dp-h1100dp-xxhdpi") fun bikeNotPaired() = bikeShot("115-bike-not-paired", BikeState(BikeState.Link.NOT_PAIRED), paired = listOf(PairedDevice("AA:CC", "JBL Flip 5", false)))
    @Test @Config(qualifiers = "bg-w411dp-h1100dp-xxhdpi") fun bikeSearching() = bikeShot("116-bike-searching", BikeState(BikeState.Link.SEARCHING, name = ebike), "AA:BB", listOf(PairedDevice("AA:BB", ebike, true)))
    private val bikeNotes = listOf("0.0  connect", "1.1  connected (0)", "3.7  mtu 517 (0)", "4.4  services (0) 1800 1801 180a eb20 fe02", "4.5  subscribed (0)", "4.6  read 0 B", "4.7  software 21.11.0", "4.8  firmware 21.11.0", "4.9  model BRC3800", "16.7  read 0 B  ×7", "16.8  unsubscribed (0)", "16.9  subscribed (0)", "29.1  read 0 B  ×6")

    @Test @Config(qualifiers = "bg-w411dp-h1500dp-xxhdpi") fun bikeQuiet() =
        shot("120-bike-quiet", ThemeMode.DARK) { BikeContent(BikeState(BikeState.Link.QUIET, name = ebike, software = "21.11.0", offersMore = true), "AA:BB", listOf(PairedDevice("AA:BB", ebike, true)), onClose = {}, notes = bikeNotes) }
    @Test fun batteryFree() = shot("125-battery-free", ThemeMode.DARK) { Column(Modifier.padding(20.dp)) { BatterySection(true, listOf("…"), FreeAccent) } }
    @Test fun batteryLimited() = shot("126-battery-limited", ThemeMode.LIGHT) { Column(Modifier.padding(20.dp)) { BatterySection(false, emptyList(), FreeAccent) } }
    @Test fun bikeDetails() = shot("121-bike-details", ThemeMode.LIGHT) { Column(Modifier.padding(20.dp)) { Details(bikeNotes, opened = true) } }
    @Test @Config(qualifiers = NARROW) fun homeBikeQuiet() = homeBike("122-home-bike-quiet", bike = BikeState(BikeState.Link.QUIET, name = ebike))

    @Test fun bikeLive() = bikeShot("117-bike-live", BikeState(BikeState.Link.LIVE, riding, ebike), "AA:BB")
    @Test fun bikeLiveLight() = bikeShot("118-bike-live-light", BikeState(BikeState.Link.LIVE, riding, ebike), "AA:BB", theme = ThemeMode.LIGHT)
    @Test @Config(qualifiers = NARROW) fun bikeOldSoftware() = bikeShot("119-bike-old-software", BikeState(BikeState.Link.NO_LIVE_DATA, name = ebike, software = "18.4.0"), theme = ThemeMode.LIGHT)

    // ---- narrow phones and larger letters ----------------------------------------------------

    /** The same screen with the letters the phone comes with and with the larger ones of its settings. */
    private fun lettersShot(name: String, letters: Float, advanceMs: Long = 1_500, content: @Composable () -> Unit) =
        shot("$name-x$letters", advanceMs = advanceMs) {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, letters), content = content)
        }

    private fun stopwatchPaused(letters: Float) {
        val now = SystemClock.elapsedRealtime() + 1_500
        val ticker = mutableLongStateOf(now)
        val live = LiveWorkout(activity = ActivityType.FREE, status = WorkoutStatus.PAUSED, accumulatedMs = 4_022_300, timeEveryMs = 60_000, laps = listOf(Split(SplitKind.LAP, 1, 300_000, 300_000, 0.0, 0.0)), kcal = 98)
        lettersShot("70-paused", letters) { WorkoutContent(live, null, GpsStatus(), noActions, ticker) }
    }

    @Test @Config(qualifiers = NARROW) fun pausedNarrow() = stopwatchPaused(1f)

    @Test @Config(qualifiers = NARROW) fun pausedNarrowLarge() = stopwatchPaused(1.3f)

    private fun runSpeaking(letters: Float) {
        val now = SystemClock.elapsedRealtime() + 1_500
        val ticker = mutableLongStateOf(now)
        val words = Phrases.distanceMark(
            21_500, 500, 8_127_000L, 187_000L,
            SpeechStats(8_127_000L, distanceM = 21_500.0, avgPaceSecPerKm = 388.0, heartRate = 148, steps = 24_321, cadence = 172), SpeechContent(steps = true),
        )
        lettersShot("71-run-speaking", letters, advanceMs = 6_000) { WorkoutContent(runLive(now).copy(distanceM = 21_500.0, steps = 24_321), words, GpsStatus(GpsState.GOOD, 4f), noActions, ticker) }
    }

    @Test @Config(qualifiers = NARROW) fun runSpeakingNarrow() = runSpeaking(1f)

    @Test @Config(qualifiers = NARROW) fun runSpeakingNarrowLarge() = runSpeaking(1.3f)

    @Test @Config(qualifiers = NARROW)
    fun homeLargeLetters() {
        seed()
        runBlocking {
            graph.settings.setAnnounce(ActivityType.RUN, AnnounceSettings.defaultFor(ActivityType.RUN).copy(timeEverySec = 90, distanceEveryM = 500, targetPaceSec = 330))
            graph.settings.setHrDevice("AA:BB", "Polar H10 8A2B4C21")
        }
        lettersShot("72-home", 1.3f) { Tabs(Tab.HOME, {}, { HomeScreen(graph, {}) }, {}, {}) }
    }

    @Test @Config(qualifiers = "bg-w360dp-h1300dp-xhdpi") fun historyLargeLetters() { seed(); lettersShot("73-history", 1.3f) { HistoryScreen(graph) {} } }

    @Test @Config(qualifiers = "bg-w360dp-h1700dp-xhdpi")
    fun summaryLargeLetters() = lettersShot("74-summary", 1.3f, advanceMs = 4_000) {
        WorkoutDetailContent(detail().let { it.copy(workout = it.workout.copy(activeMs = 8_127_000, distanceM = 21_097.0)) }, fresh = true, onClose = {}, onDelete = {})
    }

    @Test @Config(qualifiers = "bg-w360dp-h2600dp-xhdpi") fun settingsLargeLetters() = lettersShot("75-settings", 1.3f) { SettingsScreen(graph, onPair = {}) }

    @Test @Config(qualifiers = "bg-w800dp-h360dp-land-xhdpi")
    fun workoutOnItsSide() {
        val now = SystemClock.elapsedRealtime() + 1_500
        val ticker = mutableLongStateOf(now)
        shot("76-run-on-its-side") { WorkoutContent(runLive(now), "Четири километра.", GpsStatus(GpsState.GOOD, 4f), noActions, ticker) }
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

    @Test fun settings() { shot("13-settings") { SettingsScreen(graph, onPair = {}) } }

    // Whole pages, to review everything below the fold too.
    @Test @Config(qualifiers = "bg-w411dp-h4200dp-xxhdpi")
    fun settingsFull() { shot("15-settings-full") { SettingsScreen(graph, onPair = {}) } }

    /** A panel of the home screen, as it slides up over it. */
    private fun sheetShot(name: String, sheet: HomeSheet, type: ActivityType, theme: ThemeMode = ThemeMode.DARK) = shot(name, theme) {
        Box(Modifier.fillMaxSize().background(androidx.compose.ui.graphics.Color.Black.copy(alpha = 0.6f)), contentAlignment = androidx.compose.ui.Alignment.BottomCenter) {
            SheetBody(sheet.title(type), Modifier.clip(SheetShape).background(sheetColor())) { HomeSheetContent(sheet, type, accentOf(type), graph) }
        }
    }

    @Test fun sheetModeCustom() {
        runBlocking {
            graph.settings.setIntervalsOn(ActivityType.ROPE, true)
            graph.settings.setProgram(ActivityType.ROPE, IntervalProgram.CUSTOM_ID)
        }
        sheetShot("16-sheet-mode-custom", HomeSheet.MODE, ActivityType.ROPE)
    }

    @Test fun sheetTells() {
        runBlocking { graph.settings.setAnnounce(ActivityType.RUN, AnnounceSettings.defaultFor(ActivityType.RUN).copy(targetPaceSec = 330)) }
        sheetShot("16-sheet-tells", HomeSheet.TELLS, ActivityType.RUN)
    }

    @Test @Config(qualifiers = NARROW)
    fun sheetVoiceNarrowLight() { sheetShot("16-sheet-voice-narrow-light", HomeSheet.VOICE, ActivityType.RUN, ThemeMode.LIGHT) }

    @Test @Config(qualifiers = "bg-w360dp-h640dp-xhdpi")
    fun homeSmallPhone() {
        seed()
        shot("17-home-small") { Tabs(Tab.HOME, {}, { HomeScreen(graph, {}) }, {}, {}) }
    }

    @Test @Config(qualifiers = NARROW)
    fun homeRopeNarrow() {
        seed()
        runBlocking { graph.settings.setLastActivity(ActivityType.ROPE); graph.settings.setIntervalsOn(ActivityType.ROPE, true) }
        shot("17-home-rope-narrow") { Tabs(Tab.HOME, {}, { HomeScreen(graph, {}) }, {}, {}) }
    }

    /** Swiping changes the activity, and Start starts the one that is shown. */
    @Test fun homeSwipeAndStart() {
        var started: ActivityType? = null
        runBlocking { graph.settings.setLastActivity(ActivityType.RUN) }
        compose.setContent { RitamTheme { HomeScreen(graph, { started = it }) } }
        compose.onNodeWithContentDescription("Въже").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Старт").performClick()
        com.google.common.truth.Truth.assertThat(started).isEqualTo(ActivityType.ROPE)
        compose.onNodeWithText("Казва").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Скокове — на всеки").assertExists()
    }

    @Test fun tabsBar() { seed(); shot("14-tabs") { Tabs(Tab.HOME, {}, { HomeScreen(graph, {}) }, {}, {}) } }

    // ---- the first-run guide ------------------------------------------------------------------

    @Test fun welcome1() { shot("20-welcome-1", advanceMs = 2_500) { WelcomeScreen(graph, {}, startPage = 0) } }
    @Test fun welcome2() { shot("20-welcome-2", advanceMs = 2_500) { WelcomeScreen(graph, {}, startPage = 1) } }
    @Test fun welcome3() { shot("20-welcome-3", advanceMs = 2_500) { WelcomeScreen(graph, {}, startPage = 2) } }
    @Test fun welcome4() { shot("20-welcome-4", advanceMs = 2_500) { WelcomeScreen(graph, {}, startPage = 3) } }

    @Test @Config(qualifiers = NARROW)
    fun welcome3Narrow() { shot("20-welcome-3-narrow", advanceMs = 2_500) { WelcomeScreen(graph, {}, startPage = 2) } }

    private fun tourShot(name: String, step: Int) {
        seed()
        val tour = TourState()
        shot(name, advanceMs = 3_000) {
            CompositionLocalProvider(LocalTour provides tour) {
                Tabs(Tab.HOME, {}, { HomeScreen(graph, {}) }, {}, {})
                TourOverlay(tour, onFinish = {}, startIndex = step)
            }
        }
    }

    @Test fun tour1() { tourShot("21-tour-1-activities", 0) }
    @Test fun tour2() { tourShot("21-tour-2-mode", 1) }
    @Test fun tour3() { tourShot("21-tour-3-voice", 2) }
    @Test fun tour4() { tourShot("21-tour-4-start", 3) }
    @Test fun tour5() { tourShot("21-tour-5-journal", 4) }
    @Test fun tour6() { tourShot("21-tour-6-settings", 5) }

    // ---- breathing ---------------------------------------------------------------------------

    private fun breathHome(t: BreathTechnique) = runBlocking {
        graph.settings.setLastActivity(ActivityType.BREATH)
        graph.settings.setBreathTechnique(t)
    }

    @Test fun homeBreath478() { breathHome(BreathTechnique.RELAX); shot("50-home-breath-478") { Tabs(Tab.HOME, {}, { HomeScreen(graph, {}) }, {}, {}) } }

    @Test fun sheetBreathExercise() { breathHome(BreathTechnique.RELAX); sheetShot("51-sheet-breath-478", HomeSheet.EXERCISE, ActivityType.BREATH) }

    @Test @Config(qualifiers = NARROW)
    fun sheetBreathOwnNarrowLight() {
        breathHome(BreathTechnique.OWN)
        runBlocking { graph.settings.setBreath(BreathPattern.own(4, 7, 8, 0, cycles = 6)) }
        sheetShot("52-sheet-breath-own-narrow-light", HomeSheet.EXERCISE, ActivityType.BREATH, ThemeMode.LIGHT)
    }

    @Test fun sheetBreathCues() { breathHome(BreathTechnique.BOX); sheetShot("52-sheet-breath-voice", HomeSheet.VOICE, ActivityType.BREATH) }

    /** Without a voice the voices are still there to choose from. */
    @Test @Config(qualifiers = NARROW)
    fun sheetBreathSilentNarrow() {
        breathHome(BreathTechnique.RELAX)
        runBlocking { graph.settings.setBreathCue(BreathCue.SILENT) }
        sheetShot("52-sheet-breath-silent-narrow", HomeSheet.VOICE, ActivityType.BREATH)
    }

    /** With a notice on top there is less room for the shape. */
    @Test @Config(qualifiers = "bg-w360dp-h700dp-xxhdpi")
    fun homeBreathNotice() {
        seed()
        breathHome(BreathTechnique.RELAX)
        runBlocking { graph.settings.setBreathCue(BreathCue.SILENT) }
        ReflectionHelpers.getField<MutableStateFlow<UpdateState>>(graph.updates, "_state").value = UpdateState.ReadyToInstall(release(), File("update.apk"))
        try {
            shot("50-home-breath-notice") { Tabs(Tab.HOME, {}, { HomeScreen(graph, {}) }, {}, {}) }
        } finally {
            ReflectionHelpers.getField<MutableStateFlow<UpdateState>>(graph.updates, "_state").value = UpdateState.Idle
        }
    }

    @Test fun sheetVoiceOfItsOwn() {
        runBlocking { graph.settings.setVoice(ActivityType.ROPE, VoicePreset.BORIS) }
        sheetShot("16-sheet-voice-own", HomeSheet.VOICE, ActivityType.ROPE)
    }

    @Test fun settingsVoices() {
        runBlocking { graph.settings.setVoice(ActivityType.RUN, VoicePreset.BORIS); graph.settings.setVoice(ActivityType.ROPE, VoicePreset.RAYA) }
        shot("13-settings-voices") { SettingsScreen(graph, onPair = {}) }
    }

    /** A breathing exercise [intoMs] into the phase of [kind] in cycle [cycle]. */
    private fun breathLive(now: Long, b: BreathPattern, kind: PhaseKind, cycle: Int, intoMs: Long): LiveWorkout {
        val phases = b.phases()
        val i = phases.indexOfFirst { it.kind == kind && it.round == cycle }
        return LiveWorkout(
            workoutId = 1, activity = ActivityType.BREATH, status = WorkoutStatus.RUNNING, breath = b, phases = phases,
            phaseIndex = i, accumulatedMs = 0, runningSince = now - (phases[i].startMs + intoMs), heartRate = 64,
            hrConnection = HeartRateState.Connection.CONNECTED,
        )
    }

    @Test fun workoutBreathInhale() {
        val now = SystemClock.elapsedRealtime() + 1_500
        val ticker = mutableLongStateOf(now)
        shot("53-workout-breath-inhale") { WorkoutContent(breathLive(now, BreathPattern.relax(), PhaseKind.INHALE, 2, 2_600), "Вдишай тихо, през носа.", GpsStatus(), noActions, ticker) }
    }

    @Test fun workoutBreathHoldBox() {
        val now = SystemClock.elapsedRealtime() + 1_500
        val ticker = mutableLongStateOf(now)
        shot("54-workout-breath-box-hold") { WorkoutContent(breathLive(now, BreathPattern.box(4, 10), PhaseKind.HOLD_IN, 3, 1_300), "Задръж.", GpsStatus(), noActions, ticker) }
    }

    @Test @Config(qualifiers = NARROW)
    fun workoutBreathExhaleNarrowLight() {
        val now = SystemClock.elapsedRealtime() + 1_500
        val ticker = mutableLongStateOf(now)
        shot("55-workout-breath-exhale-narrow-light", ThemeMode.LIGHT) {
            WorkoutContent(breathLive(now, BreathPattern.relax(), PhaseKind.EXHALE, 1, 3_100), "Издишай през устата, с леко свити устни.", GpsStatus(), noActions, ticker)
        }
    }

    @Test fun workoutBreathCleanse() {
        val now = SystemClock.elapsedRealtime() + 1_500
        val ticker = mutableLongStateOf(now)
        shot("56-workout-breath-cleanse") { WorkoutContent(breathLive(now, BreathPattern.relax(), PhaseKind.CLEANSE, 0, 1_200), "Издишай докрай през устата.", GpsStatus(), noActions, ticker) }
    }

    @Test fun workoutBreathCountdown() {
        val now = SystemClock.elapsedRealtime() + 1_500
        val ticker = mutableLongStateOf(now)
        val b = BreathPattern.relax()
        val live = LiveWorkout(activity = ActivityType.BREATH, status = WorkoutStatus.COUNTDOWN, countdownEndsAt = now + 2_400, breath = b, phases = b.phases())
        shot("57-workout-breath-countdown") { WorkoutContent(live, "Три", GpsStatus(), noActions, ticker) }
    }

    @Test fun summaryBreath() {
        val now = System.currentTimeMillis()
        val w = WorkoutEntity(
            id = 1, activity = ActivityType.BREATH, startedAt = now - 120_000, endedAt = now, activeMs = 80_000,
            program = BreathPattern.relax().saved, rounds = 4, roundsDone = 4, finished = true,
        )
        shot("58-summary-breath", advanceMs = 4_000) { WorkoutDetailContent(WorkoutDetail(w, emptyList(), emptyList(), emptyList(), emptyList()), fresh = true, onClose = {}, onDelete = {}) }
    }

    @Test fun drainHome() { breathHome(BreathTechnique.DRAIN); shot("140-home-drain") { Tabs(Tab.HOME, {}, { HomeScreen(graph, {}) }, {}, {}) } }

    @Test @Config(qualifiers = "bg-w411dp-h1300dp-xhdpi")
    fun drainSheet() { breathHome(BreathTechnique.DRAIN); sheetShot("141-sheet-drain", HomeSheet.EXERCISE, ActivityType.BREATH) }

    @Test fun drainSheetPhone() { breathHome(BreathTechnique.DRAIN); sheetShot("142-sheet-drain-phone", HomeSheet.EXERCISE, ActivityType.BREATH) }

    private fun drainShot(name: String, kind: PhaseKind, round: Int, intoMs: Long, theme: ThemeMode = ThemeMode.DARK) {
        val now = SystemClock.elapsedRealtime() + 1_500
        val ticker = mutableLongStateOf(now)
        val live = breathLive(now, BreathPattern.drain(), kind, round, intoMs)
        val said = Phrases.breath(kind, BreathTechnique.DRAIN, live.phases[live.phaseIndex].part)
        shot(name, theme) { WorkoutContent(live, said, GpsStatus(), noActions, ticker) }
    }

    @Test fun drainCandle() = drainShot("143-drain-candle", PhaseKind.EXHALE, 2, 1_400)
    @Test fun drainLight() = drainShot("144-drain-light", PhaseKind.HOLD_IN, 5, 1_200)
    @Test fun drainHuff() = drainShot("145-drain-huff", PhaseKind.EXHALE, 10, 1_600)

    @Test @Config(qualifiers = NARROW)
    fun drainHuffNarrowLight() = drainShot("146-drain-huff-narrow-light", PhaseKind.EXHALE, 10, 1_600, ThemeMode.LIGHT)

    @Test fun drainSummary() {
        val now = System.currentTimeMillis()
        val w = WorkoutEntity(
            id = 1, activity = ActivityType.BREATH, startedAt = now - 130_000, endedAt = now, activeMs = 125_000,
            program = BreathPattern.drain().saved, rounds = 10, roundsDone = 10, finished = true,
        )
        shot("147-summary-drain", advanceMs = 4_000) { WorkoutDetailContent(WorkoutDetail(w, emptyList(), emptyList(), emptyList(), emptyList()), fresh = true, onClose = {}, onDelete = {}) }
    }

    private fun breathTourShot(name: String, step: Int) {
        breathHome(BreathTechnique.RELAX)
        val tour = TourState()
        shot(name, advanceMs = 3_000) {
            CompositionLocalProvider(LocalTour provides tour) {
                Tabs(Tab.HOME, {}, { HomeScreen(graph, {}) }, {}, {})
                TourOverlay(tour, onFinish = {}, startIndex = step, type = ActivityType.BREATH)
            }
        }
    }

    @Test fun tourBreathExercise() { breathTourShot("59-tour-breath-exercise", 1) }
    @Test fun tourBreathCues() { breathTourShot("59-tour-breath-cues", 2) }

    @Test fun homeBreathEnglish() { english(); breathHome(BreathTechnique.RELAX); shot("60-en-home-breath") { HomeScreen(graph, {}) } }

    @Test fun workoutBreathEnglish() {
        english()
        val now = SystemClock.elapsedRealtime() + 1_500
        val ticker = mutableLongStateOf(now)
        shot("61-en-workout-breath") { WorkoutContent(breathLive(now, BreathPattern.relax(), PhaseKind.HOLD_IN, 1, 2_000), "Hold.", GpsStatus(), noActions, ticker) }
    }

    // ---- bioenergetics -----------------------------------------------------------------------

    private fun bioHome(series: BioSeries = BioSeries.SHORT, guide: BioGuide = BioGuide.FULL) = runBlocking {
        graph.settings.setLastActivity(ActivityType.BIO)
        graph.settings.setBioSeries(series)
        graph.settings.setBioGuide(guide)
    }

    @Test fun homeBio() { bioHome(); shot("80-home-bio") { Tabs(Tab.HOME, {}, { HomeScreen(graph, {}) }, {}, {}) } }

    @Test @Config(qualifiers = NARROW)
    fun homeBioNarrowLight() { bioHome(BioSeries.FULL, BioGuide.TONES); shot("80-home-bio-narrow-light", ThemeMode.LIGHT) { Tabs(Tab.HOME, {}, { HomeScreen(graph, {}) }, {}, {}) } }

    @Test @Config(qualifiers = "bg-w411dp-h1500dp-xhdpi")
    fun sheetBio() { bioHome(); sheetShot("81-sheet-bio", HomeSheet.EXERCISE, ActivityType.BIO) }

    @Test @Config(qualifiers = "bg-w360dp-h1900dp-xhdpi")
    fun sheetBioOwnNarrowLight() {
        bioHome(BioSeries.OWN)
        runBlocking { graph.settings.setBioRounds(BioSeries.OWN, 2) }
        sheetShot("81-sheet-bio-own-narrow-light", HomeSheet.EXERCISE, ActivityType.BIO, ThemeMode.LIGHT)
    }

    /** How the bow is done, opened in the list. */
    @Test @Config(qualifiers = "bg-w411dp-h1900dp-xhdpi")
    fun sheetBioHowTo() {
        bioHome(BioSeries.BOW)
        shot("82-sheet-bio-how-to", advanceMs = 2_000, clockMs = 17_500) {
            Box(Modifier.fillMaxSize().background(androidx.compose.ui.graphics.Color.Black.copy(alpha = 0.6f)), contentAlignment = androidx.compose.ui.Alignment.BottomCenter) {
                SheetBody("Упражнения", Modifier.clip(SheetShape).background(sheetColor())) { BioSheet(graph.settings.flow.collectAsState().value, accentOf(ActivityType.BIO), graph, startOpen = Pose.BOW) }
            }
        }
    }

    @Test fun sheetBioTells() { bioHome(); sheetShot("83-sheet-bio-tells", HomeSheet.TELLS, ActivityType.BIO) }

    @Test @Config(qualifiers = NARROW)
    fun sheetBioVoiceTones() { bioHome(guide = BioGuide.TONES); sheetShot("83-sheet-bio-voice-tones", HomeSheet.VOICE, ActivityType.BIO) }

    @Test fun bioSafety() { bioHome(); shot("84-bio-safety") {
        Box(Modifier.fillMaxSize().background(androidx.compose.ui.graphics.Color.Black.copy(alpha = 0.6f)), contentAlignment = androidx.compose.ui.Alignment.BottomCenter) {
            SheetBody("Преди първия път", Modifier.clip(SheetShape).background(sheetColor())) { BioSafety({}, {}) }
        }
    } }

    /** The series of [series] [part] of the way into the phase of [kind] of [pose]. */
    private fun bioLive(now: Long, series: BioSeries, pose: Pose, kind: PhaseKind, part: Float): LiveWorkout {
        val b = BioSession(series, series.poses.map { PoseStep(it, it.defaultSec) })
        val phases = b.phases()
        val i = phases.indexOfFirst { it.kind == kind && it.pose == pose }
        return LiveWorkout(
            workoutId = 1, activity = ActivityType.BIO, status = WorkoutStatus.RUNNING, bio = b, phases = phases, phaseIndex = i,
            accumulatedMs = 0, runningSince = now - (phases[i].startMs + (phases[i].durationMs * part).toLong()), heartRate = 84,
            hrConnection = HeartRateState.Connection.CONNECTED,
        )
    }

    private fun bioShot(name: String, series: BioSeries, pose: Pose, kind: PhaseKind, part: Float, theme: ThemeMode = ThemeMode.DARK, change: (LiveWorkout) -> LiveWorkout = { it }) {
        val now = SystemClock.elapsedRealtime() + 1_500
        val ticker = mutableLongStateOf(now)
        val live = change(bioLive(now, series, pose, kind, part))
        shot(name, theme) { WorkoutContent(live, null, GpsStatus(), noActions, ticker) }
    }

    @Test fun workoutBioReady() { bioShot("85-workout-bio-ready", BioSeries.SHORT, Pose.BOW, PhaseKind.POSE_READY, 0.62f) }
    @Test fun workoutBioBow() { bioShot("86-workout-bio-bow", BioSeries.SHORT, Pose.BOW, PhaseKind.POSE_HOLD, 0.4f) }
    @Test fun workoutBioRest() { bioShot("87-workout-bio-rest", BioSeries.FULL, Pose.LEGS_UP, PhaseKind.POSE_REST, 0.8f) }
    @Test fun workoutBioPaused() { bioShot("88-workout-bio-paused", BioSeries.FULL, Pose.ONE_LEG, PhaseKind.POSE_HOLD, 0.5f) { it.copy(status = WorkoutStatus.PAUSED, accumulatedMs = SystemClock.elapsedRealtime() + 1_500 - it.runningSince!!, runningSince = null) } }

    @Test @Config(qualifiers = NARROW)
    fun workoutBioBendNarrowLight() { bioShot("86-workout-bio-bend-narrow-light", BioSeries.SHORT, Pose.BEND, PhaseKind.POSE_HOLD, 0.7f, ThemeMode.LIGHT) }

    @Test @Config(qualifiers = "bg-w800dp-h360dp-land-xhdpi")
    fun workoutBioSideways() { bioShot("88-workout-bio-on-its-side", BioSeries.FULL, Pose.KICK, PhaseKind.POSE_HOLD, 0.3f) }

    @Test fun workoutBioCountdown() {
        val now = SystemClock.elapsedRealtime() + 1_500
        val live = bioLive(now, BioSeries.SHORT, Pose.STANCE, PhaseKind.POSE_READY, 0f).copy(status = WorkoutStatus.COUNTDOWN, countdownEndsAt = now + 2_400)
        val ticker = mutableLongStateOf(now)
        shot("85-workout-bio-countdown") { WorkoutContent(live, "Три", GpsStatus(), noActions, ticker) }
    }

    private fun bioDetail(): WorkoutDetail {
        val now = System.currentTimeMillis()
        val b = BioSession(BioSeries.FULL, BioSeries.FULL.poses.map { PoseStep(it, it.defaultSec) })
        val w = WorkoutEntity(
            id = 1, activity = ActivityType.BIO, startedAt = now - 1_200_000, endedAt = now, activeMs = b.totalSec * 1000L,
            program = b.saved, rounds = 8, roundsDone = 8, kcal = 48, finished = true,
        )
        return WorkoutDetail(w, emptyList(), emptyList(), emptyList(), emptyList())
    }

    @Test @Config(qualifiers = "bg-w411dp-h1300dp-xhdpi")
    fun summaryBio() { shot("89-summary-bio", advanceMs = 4_000) { WorkoutDetailContent(bioDetail(), fresh = true, onClose = {}, onDelete = {}) } }

    @Test fun historyBio() {
        withContext { graph.repository.insert(bioDetail().workout.copy(id = 0)) }
        shot("89-history-bio") { HistoryScreen(graph) {} }
    }

    @Test fun homeBioEnglish() { english(); bioHome(); shot("90-en-home-bio") { HomeScreen(graph, {}) } }

    @Test fun workoutBioEnglish() { english(); bioShot("91-en-workout-bio", BioSeries.BOW, Pose.BOW, PhaseKind.POSE_READY, 0.75f) }

    // The welcome pages resting (nothing of the pages beside) and halfway through a swipe.
    @Test fun welcomeSwipe() { shot("20-welcome-swipe", advanceMs = 2_500) { WelcomeScreen(graph, {}, startPage = 1, startOffset = 0.35f) } }

    // ---- a new version ------------------------------------------------------------------------

    /** The update screen with the notes this version is released with. */
    private fun release() = ReleaseInfo(
        version = "1.4.0",
        notes = File("../release/RELEASE_NOTES.md").readText(),
        apkUrl = "https://github.com/o/r/releases/download/v1.4.0/Ritam-1.4.0.apk",
        apkSize = 1,
        pageUrl = "https://github.com/o/r/releases/tag/v1.4.0",
    )

    private fun updateShot(name: String, state: UpdateState) {
        seed()
        shot(name, advanceMs = 2_000) {
            Tabs(Tab.HOME, {}, { HomeScreen(graph, {}) }, {}, {})
            UpdateSheet(state, "1.3.0", onUpdate = {}, onLater = {}, onAllowInstalls = {})
        }
    }

    @Test fun updateReady() { updateShot("40-update", UpdateState.ReadyToInstall(release(), File("update.apk"))) }

    @Test fun updatePermission() { updateShot("41-update-permission", UpdateState.Failed(UpdateState.Reason.PERMISSION, release())) }

    @Test fun updateInstalling() { updateShot("42-update-installing", UpdateState.Installing(release())) }

    @Test @Config(qualifiers = NARROW)
    fun updateNarrow() { updateShot("43-update-narrow", UpdateState.ReadyToInstall(release(), File("update.apk"))) }

    @Test fun updateEnglish() { english(); updateShot("44-en-update", UpdateState.ReadyToInstall(release(), File("update.apk"))) }

    // ---- Voices ------------------------------------------------------------------------------

    /** The voice cards: a woman chosen, and a man chosen and speaking. */
    private fun voicesShot(name: String) = shot(name, advanceMs = 1_000) {
        Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).padding(16.dp), verticalArrangement = Arrangement.spacedBy(18.dp)) {
            VoicePicker(VoicePreset.IVA, null, {})
            VoicePicker(VoicePreset.BORIS, VoicePreset.BORIS, {})
        }
    }

    @Test fun voices() { voicesShot("45-voices") }

    @Test @Config(qualifiers = NARROW)
    fun voicesNarrow() { voicesShot("45-voices-narrow") }

    // ---- English -----------------------------------------------------------------------------

    @Test fun englishHome() {
        english()
        seed()
        runBlocking { graph.settings.setAnnounce(ActivityType.RUN, AnnounceSettings.defaultFor(ActivityType.RUN).copy(targetPaceSec = 330)) }
        shot("30-en-home") { Tabs(Tab.HOME, {}, { HomeScreen(graph, {}) }, {}, {}) }
    }

    @Test fun englishRope() {
        english()
        runBlocking { graph.settings.setLastActivity(ActivityType.ROPE) }
        shot("31-en-home-rope", ThemeMode.LIGHT) { HomeScreen(graph, {}) }
    }

    @Test fun englishWorkout() {
        english()
        val now = SystemClock.elapsedRealtime() + 1_500
        val ticker = mutableLongStateOf(now)
        val p = IntervalProgram.PRESETS[1]
        val phases = p.phases()
        val live = LiveWorkout(
            workoutId = 1, activity = ActivityType.ROPE, status = WorkoutStatus.RUNNING, program = p, phases = phases,
            phaseIndex = 4, accumulatedMs = 0, runningSince = now - (phases[4].startMs + 18_300), jumps = 342, jumpRate = 118,
            jumpCounter = true, kcal = 52,
        )
        shot("32-en-workout-rope") { WorkoutContent(live, "Round 3 of 10. Go!", GpsStatus(), noActions, ticker) }
    }

    @Test fun englishSummary() { english(); shot("33-en-summary", advanceMs = 4_000) { WorkoutDetailContent(detail(), fresh = true, onClose = {}, onDelete = {}) } }

    @Test fun englishHistory() { english(); seed(); shot("34-en-history") { HistoryScreen(graph) {} } }

    @Test @Config(qualifiers = "bg-w411dp-h4200dp-xxhdpi")
    fun englishSettingsFull() { english(); shot("35-en-settings-full") { SettingsScreen(graph, onPair = {}) } }

    @Test fun englishWelcome() { english(); shot("36-en-welcome-1", advanceMs = 2_500) { WelcomeScreen(graph, {}, startPage = 0) } }
    @Test fun englishWelcome3() { english(); shot("36-en-welcome-3", advanceMs = 2_500) { WelcomeScreen(graph, {}, startPage = 2) } }

    @Test fun englishTour() { english(); tourShot("37-en-tour-3-voice", 2) }
}
