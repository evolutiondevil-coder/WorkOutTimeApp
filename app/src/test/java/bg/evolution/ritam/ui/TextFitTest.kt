package bg.evolution.ritam.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import bg.evolution.ritam.core.ActivityType
import bg.evolution.ritam.ui.theme.BikeAccent
import bg.evolution.ritam.ui.history.CaloriesCard
import bg.evolution.ritam.ui.history.CaloriesContent
import bg.evolution.ritam.data.RideMode
import bg.evolution.ritam.core.Sex
import bg.evolution.ritam.core.Body
import bg.evolution.ritam.core.AnnounceSettings
import bg.evolution.ritam.core.BioGuide
import bg.evolution.ritam.core.BioSeries
import bg.evolution.ritam.core.BreathCue
import bg.evolution.ritam.core.BreathPattern
import bg.evolution.ritam.core.BreathTechnique
import bg.evolution.ritam.core.IntervalProgram
import bg.evolution.ritam.core.Pose
import bg.evolution.ritam.core.Split
import bg.evolution.ritam.core.VoicePreset
import bg.evolution.ritam.core.tr
import bg.evolution.ritam.data.WorkoutDetail
import bg.evolution.ritam.data.WorkoutEntity
import bg.evolution.ritam.sensors.BikeData
import bg.evolution.ritam.sensors.BikeState
import bg.evolution.ritam.sensors.BikeTrip
import bg.evolution.ritam.sensors.FoundDevice
import bg.evolution.ritam.sensors.PairedDevice
import bg.evolution.ritam.ui.components.SheetBody
import bg.evolution.ritam.ui.history.ExportActions
import bg.evolution.ritam.ui.history.HistoryScreen
import bg.evolution.ritam.ui.history.WorkoutDetailContent
import bg.evolution.ritam.ui.home.BikePill
import bg.evolution.ritam.ui.home.BioSafety
import bg.evolution.ritam.ui.home.BioSheet
import bg.evolution.ritam.ui.home.HomeScreen
import bg.evolution.ritam.ui.home.HomeSheet
import bg.evolution.ritam.ui.home.HomeSheetContent
import bg.evolution.ritam.ui.onboarding.LocalTour
import bg.evolution.ritam.ui.onboarding.TourOverlay
import bg.evolution.ritam.ui.onboarding.TourState
import bg.evolution.ritam.ui.onboarding.WelcomeScreen
import bg.evolution.ritam.ui.settings.BikeContent
import bg.evolution.ritam.ui.settings.Details
import bg.evolution.ritam.ui.settings.HeartRatePairingScreen
import bg.evolution.ritam.ui.settings.BatterySection
import bg.evolution.ritam.ui.settings.SettingsScreen
import bg.evolution.ritam.ui.theme.FreeAccent
import bg.evolution.ritam.ui.theme.accentOf
import bg.evolution.ritam.ui.update.UpdateSheet
import bg.evolution.ritam.update.ReleaseInfo
import bg.evolution.ritam.update.UpdateState
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import org.junit.Test
import org.robolectric.util.ReflectionHelpers
import java.io.File

/** Every screen but the workout, see [TextFit]. */
class TextFitTest : TextFit() {
    // ---- home ---------------------------------------------------------------------------------

    private fun homeTabs(): @Composable () -> Unit = { Tabs(Tab.HOME, {}, { HomeScreen(graph, {}) }, {}, {}) }

    @Test fun home() {
        for (t in ActivityType.entries) {
            last(t)
            check("home first ${t.name}", screen = homeTabs())
        }
        seed()
        runBlocking {
            for (t in ActivityType.entries) {
                graph.settings.setAnnounce(t, AnnounceSettings.defaultFor(t).copy(timeEverySec = 90, distanceEveryM = 500, jumpsEvery = 100, targetPaceSec = 330))
            }
            graph.settings.setHrDevice("AA:BB", "Polar H10 8A2B4C21")
        }
        for (t in ActivityType.entries) {
            last(t)
            check("home ${t.name}", screen = homeTabs())
        }
        last(ActivityType.RUN)
        check("home on its side", on = sideways, screen = homeTabs())
        report("home")
    }

    @Test fun homeSetUp() {
        seed()
        runBlocking {
            graph.settings.setVoice(VoicePreset.VIKTORIA)
            for (t in listOf(ActivityType.RUN, ActivityType.ROPE, ActivityType.FREE)) graph.settings.setIntervalsOn(t, true)
        }
        for (p in IntervalProgram.PRESETS.map { it.id } + IntervalProgram.CUSTOM_ID) {
            runBlocking { graph.settings.setProgram(ActivityType.ROPE, p) }
            last(ActivityType.ROPE)
            check("home program $p", screen = homeTabs())
        }
        last(ActivityType.BREATH)
        for (cue in BreathCue.entries) for (t in BreathTechnique.entries) {
            runBlocking { graph.settings.setBreathCue(cue); graph.settings.setBreathTechnique(t) }
            check("home breath $cue $t", screen = homeTabs())
        }
        last(ActivityType.BIO)
        for (series in BioSeries.entries) for (guide in BioGuide.entries) {
            runBlocking {
                graph.settings.setBioSeries(series)
                graph.settings.setBioGuide(guide)
                graph.settings.setBioRounds(series, 10)
            }
            check("home bio $series $guide", screen = homeTabs())
        }
        report("homeSetUp")
    }

    @Test fun homeNotices() {
        val state = ReflectionHelpers.getField<MutableStateFlow<UpdateState>>(graph.updates, "_state")
        try {
            for ((name, s) in listOf("ready" to UpdateState.ReadyToInstall(release(), File("u.apk")), "downloading" to UpdateState.Downloading(release(), 0.42f))) {
                state.value = s
                for (t in listOf(ActivityType.RUN, ActivityType.BREATH, ActivityType.BIO)) {
                    last(t)
                    check("notice $name ${t.name}", screen = homeTabs())
                }
            }
        } finally {
            state.value = UpdateState.Idle
        }
        report("homeNotices")
    }

    @Test fun sheets() {
        fun sheet(name: String, sheet: HomeSheet, type: ActivityType) = check("sheet $name", whole = true) {
            SheetBody(sheet.title(type)) { HomeSheetContent(sheet, type, accentOf(type), graph) }
        }
        runBlocking { graph.settings.setAnnounce(ActivityType.RUN, AnnounceSettings.defaultFor(ActivityType.RUN).copy(targetPaceSec = 330)) }
        sheet("tells run", HomeSheet.TELLS, ActivityType.RUN)
        sheet("tells bike", HomeSheet.TELLS, ActivityType.BIKE)
        sheet("mode bike", HomeSheet.MODE, ActivityType.BIKE)
        sheet("tells rope", HomeSheet.TELLS, ActivityType.ROPE)
        sheet("mode free", HomeSheet.MODE, ActivityType.FREE)
        runBlocking {
            graph.settings.setIntervalsOn(ActivityType.ROPE, true)
            graph.settings.setProgram(ActivityType.ROPE, IntervalProgram.CUSTOM_ID)
            graph.settings.setCustom(graph.settings.current.custom.copy(workSec = 3600, restSec = 3600, rounds = 99, warmupSec = 1800, cooldownSec = 1800))
        }
        sheet("mode own", HomeSheet.MODE, ActivityType.ROPE)
        sheet("voice", HomeSheet.VOICE, ActivityType.ROPE)
        runBlocking { graph.settings.setVoice(ActivityType.ROPE, VoicePreset.BORIS) }
        sheet("voice own", HomeSheet.VOICE, ActivityType.ROPE)
        for (cue in BreathCue.entries) {
            runBlocking { graph.settings.setBreathCue(cue) }
            sheet("breath voice $cue", HomeSheet.VOICE, ActivityType.BREATH)
        }
        for (t in BreathTechnique.entries) {
            runBlocking {
                graph.settings.setBreathTechnique(t)
                if (t == BreathTechnique.OWN) graph.settings.setBreath(BreathPattern.own(4, 2, 12, 2, cycles = 20))
            }
            sheet("exercise $t", HomeSheet.EXERCISE, ActivityType.BREATH)
        }
        for (guide in BioGuide.entries) {
            runBlocking { graph.settings.setBioGuide(guide) }
            sheet("bio tells $guide", HomeSheet.TELLS, ActivityType.BIO)
            sheet("bio voice $guide", HomeSheet.VOICE, ActivityType.BIO)
        }
        runBlocking { graph.settings.setBioGuide(BioGuide.FULL) }
        for (series in BioSeries.entries) {
            runBlocking {
                graph.settings.setBioSeries(series)
                graph.settings.setBioRounds(series, 10)
                for (p in Pose.entries) graph.settings.setBioHold(p, 14 * 60 + 30)
            }
            sheet("bio $series", HomeSheet.EXERCISE, ActivityType.BIO)
        }
        for (p in Pose.entries) check("bio how to $p", whole = true, on = listOf(phones[0], phones[4], phones[7])) {
            SheetBody(HomeSheet.EXERCISE.title(ActivityType.BIO)) { BioSheet(graph.settings.flow.collectAsState().value, accentOf(ActivityType.BIO), graph, startOpen = p) }
        }
        check("bio safety", whole = true) { SheetBody(tr("Преди първия път", "Before the first time")) { BioSafety({}, {}) } }
        runBlocking { graph.settings.setVoiceEnabled(false) }
        sheet("voice off", HomeSheet.VOICE, ActivityType.RUN)
        report("sheets")
    }

    // ---- journal ------------------------------------------------------------------------------

    @Test fun journal() {
        check("journal empty", whole = true) { HistoryScreen(graph) {} }
        seed()
        check("journal", whole = true) { HistoryScreen(graph) {} }
        report("journal")
    }

    @Test fun results() {
        val now = System.currentTimeMillis()
        fun detail(w: WorkoutEntity, splits: List<Split> = emptyList(), laps: List<Split> = emptyList(), route: Boolean = false) =
            WorkoutDetail(w, splits, laps, if (route) route() else emptyList(), if (w.avgHr != null) List(20) { it * 25 to 128 + it } else emptyList())
        val all = listOf(
            "run" to detail(WorkoutEntity(id = 1, activity = ActivityType.RUN, startedAt = now, endedAt = now, activeMs = 15_161_000, distanceM = 42_195.0, steps = 44_420, avgHr = 148, maxHr = 171, kcal = 3_410, finished = true), kms(12), route = true),
            "run short" to detail(WorkoutEntity(id = 1, activity = ActivityType.RUN, startedAt = now, endedAt = now, activeMs = 1_515_000, distanceM = 5_030.0, steps = 4_420, finished = true), kms(5)),
            "intervals" to detail(WorkoutEntity(id = 1, activity = ActivityType.RUN, startedAt = now, endedAt = now, activeMs = 4_515_000, distanceM = 15_030.0, program = IntervalProgram.PRESETS.maxBy { it.name.length }.name, rounds = 12, roundsDone = 10, finished = true)),
            "ride" to ride(),
            "ride by gps" to ride().let { d -> d.copy(workout = d.workout.copy(activeMs = 1_515_000, distanceM = 9_030.0, avgPower = null, maxPower = null, avgCadence = null, batteryStart = null, batteryEnd = null, avgMotor = null, riderShare = null, odometerM = null, avgHr = null, maxHr = null), modes = emptyList(), kilometres = d.kilometres.take(9), ride = d.ride.map { it.copy(power = null, cadence = null) }) },
            "rope" to detail(WorkoutEntity(id = 1, activity = ActivityType.ROPE, startedAt = now, endedAt = now, activeMs = 4_515_000, jumps = 12_345, kcal = 410, finished = true)),
            "free" to detail(WorkoutEntity(id = 1, activity = ActivityType.FREE, startedAt = now, endedAt = now, activeMs = 14_515_000, kcal = 410, finished = true), laps = laps(12)),
            "free with resets" to detail(WorkoutEntity(id = 1, activity = ActivityType.FREE, startedAt = now, endedAt = now, activeMs = 14_515_000, kcal = 410, finished = true))
                .copy(counts = listOf(2_200L, 4_022_300L, 10_490_500L).mapIndexed { i, ms -> Split(bg.evolution.ritam.core.SplitKind.COUNT, i + 1, 0, ms, 0.0, 0.0) }),
            "breath" to detail(WorkoutEntity(id = 1, activity = ActivityType.BREATH, startedAt = now, endedAt = now, activeMs = 1_480_000, program = BreathPattern.own(12, 12, 12, 12, cycles = 20).saved, rounds = 20, roundsDone = 20, finished = true)),
            "drainage" to detail(WorkoutEntity(id = 1, activity = ActivityType.BREATH, startedAt = now, endedAt = now, activeMs = 625_000, program = BreathPattern.drain().saved, rounds = 50, roundsDone = 48, finished = true)),
            "bio" to detail(WorkoutEntity(id = 1, activity = ActivityType.BIO, startedAt = now, endedAt = now, activeMs = 5_026_000, program = bio(BioSeries.FULL, 10).saved, rounds = 80, roundsDone = 78, kcal = 410, finished = true)),
        )
        for ((name, d) in all) for (fresh in listOf(true, false)) {
            check("results $name fresh=$fresh", whole = true, advanceMs = 4_000) {
                WorkoutDetailContent(d, fresh, onClose = {}, onDelete = {}, exports = ExportActions({}, {}, {}))
            }
        }
        report("results")
    }

    // ---- settings -----------------------------------------------------------------------------

    @Test fun settings() {
        check("settings", whole = true) { SettingsScreen(graph, onPair = {}) }
        runBlocking {
            graph.settings.setVoice(ActivityType.RUN, VoicePreset.BORIS)
            graph.settings.setVoice(ActivityType.ROPE, VoicePreset.RAYA)
            graph.settings.setPitchAdjust(0.8f)
            graph.settings.setSpeechRate(1.3f)
            graph.settings.setHrDevice("AA:BB", "Polar H10 8A2B4C21")
            graph.settings.setBike("AA:CC", "smart system eBike")
            graph.settings.setBody(Body(150, 100, 200, Sex.WOMAN))
            graph.settings.setBioGuide(BioGuide.TONES)
        }
        check("settings changed", whole = true) { SettingsScreen(graph, onPair = {}) }
        report("settings")
    }

    @Test fun pairing() {
        check("pairing", whole = true) { HeartRatePairingScreen(graph, onClose = {}) }
        val devices = ReflectionHelpers.getField<MutableStateFlow<List<FoundDevice>>>(graph.heartRate, "_found")
        runBlocking { graph.settings.setHrDevice("AA:BB", "Polar H10 8A2B4C21") }
        devices.value = listOf(FoundDevice("AA:BB", "Polar H10 8A2B4C21", -50), FoundDevice("AA:CC", "Garmin Forerunner 255 Music", -90))
        try {
            check("pairing found", whole = true) { HeartRatePairingScreen(graph, onClose = {}) }
        } finally {
            devices.value = emptyList()
        }
        report("pairing")
    }

    @Test fun calories() {
        val modes = listOf("", "ECO", "TOUR+", "eMTB", "TURBO").map { RideMode(it, 42_439.0, 9_000_000, 990_000.0, 2_990_000.0) }
        val now = System.currentTimeMillis()
        val ride = WorkoutEntity(
            activity = ActivityType.BIKE, startedAt = now - 1_000, endedAt = now, activeMs = 42_000_000, distanceM = 142_000.0, finished = true,
            avgPower = 190, avgMotor = 230, riderShare = 45, rideModes = RideMode.write(modes),
        )
        val all = ActivityType.entries.map { ride.copy(activity = it) } + List(6) { ride.copy(startedAt = now - (it + 1) * 86_400_000L) }
        for (week in listOf(false, true)) for (body in listOf(Body(), Body(150, 100, 200, Sex.WOMAN))) {
            check("calories $week ${body.weightKg}", whole = true, journal = false) { CaloriesContent(all, body, {}, {}, wholeWeek = week) }
        }
        check("calories none", whole = true, journal = false) { CaloriesContent(emptyList(), Body(), {}, {}) }
        check("calories card", whole = true, journal = false) { Column { CaloriesCard(all, Body(150), BikeAccent) {} } }
        report("calories")
    }

    @Test fun bike() {
        val name = "smart system eBike"
        val paired = listOf(PairedDevice("AA:BB", name, true), PairedDevice("AA:CC", "Garmin Forerunner 255 Music", false))
        val full = BikeData(speedKmh = 28.4, cadence = 104, riderPower = 1_012, battery = 100, odometerM = 104_213_777, mode = 0, motorPower = 1_250, trip = BikeTrip(40_754, 104_101_777, System.currentTimeMillis(), 28.4, 61.2))
        for (l in BikeState.Link.entries) check("bike $l", whole = true, journal = false) {
            BikeContent(BikeState(l, if (l == BikeState.Link.LIVE) full else BikeData(), name), "AA:BB", paired, onClose = {})
        }
        for (l in listOf(BikeState.Link.QUIET, BikeState.Link.NO_LIVE_DATA)) check("bike $l with a version", whole = true, journal = false) {
            BikeContent(BikeState(l, name = name, software = "18.14.12", offersMore = true), "AA:BB", paired, onClose = {})
        }
        val notes = listOf("0.0  connect, link already up, waiting", "4.4  services (0) 1800 1801 180a eb20 fe02 0010 0020 0030 1812 180f", "4.6  read 0 B  ×128", "61.2  told 38 B  1=2437 2=78 3=[4 B] 5=164 9=48000 10=81 11=1798000000 12=4213777 25=0")
        check("bike details", whole = true, journal = false) { Column { Details(notes, opened = true) } }
        for (free in listOf(true, false)) check("battery $free", whole = true, journal = false) {
            Column { BatterySection(free, listOf("01.01 19:11:24 Телефонът заспа за 189 с по време на тренировка."), FreeAccent) }
        }
        check("bike details closed", whole = true, journal = false) { Column { Details(notes) } }
        check("bike never found", whole = true, journal = false) { BikeContent(BikeState(BikeState.Link.NOT_PAIRED), null, emptyList(), onClose = {}) }
        check("bike says little", whole = true, journal = false) { BikeContent(BikeState(BikeState.Link.LIVE, BikeData(), name), "AA:BB", paired, onClose = {}) }
        val state = ReflectionHelpers.getField<MutableStateFlow<BikeState>>(graph.bike, "_state")
        last(ActivityType.BIKE)
        runBlocking { graph.settings.setHrDevice("AA:BB", "Polar H10 8A2B4C21") }
        try {
            check("home without a bike", screen = homeTabs())
            runBlocking { graph.settings.setBike("AA:BB", name) }
            for (yes in listOf(true, false)) {
                graph.workout.goOnFromBike(yes)
                check("home after a ride without the app $yes") {
                    LaunchedEffect(Unit) { repeat(20) { state.value = BikeState(BikeState.Link.LIVE, full, name); delay(50) } }
                    homeTabs()()
                }
            }
            runBlocking { graph.settings.setBike(null, null) }
            for (l in BikeState.Link.entries) check("pill $l", journal = false) { Row { BikePill(BikeState(l, if (l == BikeState.Link.LIVE) full else BikeData(), name), known = true) {} } }
        } finally {
            state.value = BikeState()
        }
        report("bike")
    }

    // ---- first run and updates ----------------------------------------------------------------

    @Test fun welcome() {
        for (page in 0..3) {
            check("welcome $page", covered = true, advanceMs = 2_500) { WelcomeScreen(graph, {}, startPage = page) }
            // To the end of the page, whatever height it takes.
            check("welcome $page whole", whole = true, covered = true, advanceMs = 2_500) { WelcomeScreen(graph, {}, startPage = page) }
        }
        report("welcome")
    }

    @Test fun tour() {
        seed()
        for (type in listOf(ActivityType.RUN, ActivityType.BREATH, ActivityType.BIO)) {
            last(type)
            for (i in 0..5) {
                val tour = TourState()
                check("tour $i $type", covered = true, advanceMs = 3_000) {
                    CompositionLocalProvider(LocalTour provides tour) {
                        Tabs(Tab.HOME, {}, { HomeScreen(graph, {}) }, {}, {})
                        TourOverlay(tour, onFinish = {}, startIndex = i, type = type)
                    }
                }
            }
        }
        report("tour")
    }

    private fun release() = ReleaseInfo(
        version = "10.14.12", notes = File("../release/RELEASE_NOTES.md").readText(),
        apkUrl = "https://github.com/o/r/releases/download/v1.4.0/Ritam-1.4.0.apk", apkSize = 1, pageUrl = "https://github.com/o/r/releases/tag/v1.4.0",
    )

    @Test fun update() {
        val states = listOf(
            "ready" to UpdateState.ReadyToInstall(release(), File("u.apk")), "downloading" to UpdateState.Downloading(release(), 0.42f),
            "installing" to UpdateState.Installing(release()),
        ) + UpdateState.Reason.entries.map { "failed $it" to UpdateState.Failed(it, release()) }
        for ((name, s) in states) check("update $name") { UpdateSheet(s, "10.13.11", onUpdate = {}, onLater = {}, onAllowInstalls = {}) }
        report("update")
    }
}
