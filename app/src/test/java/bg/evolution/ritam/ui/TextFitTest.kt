package bg.evolution.ritam.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import bg.evolution.ritam.core.ActivityType
import bg.evolution.ritam.core.AnnounceSettings
import bg.evolution.ritam.core.BreathCue
import bg.evolution.ritam.core.BreathPattern
import bg.evolution.ritam.core.BreathTechnique
import bg.evolution.ritam.core.IntervalProgram
import bg.evolution.ritam.core.Split
import bg.evolution.ritam.core.VoicePreset
import bg.evolution.ritam.data.WorkoutDetail
import bg.evolution.ritam.data.WorkoutEntity
import bg.evolution.ritam.sensors.FoundDevice
import bg.evolution.ritam.ui.components.SheetBody
import bg.evolution.ritam.ui.history.ExportActions
import bg.evolution.ritam.ui.history.HistoryScreen
import bg.evolution.ritam.ui.history.WorkoutDetailContent
import bg.evolution.ritam.ui.home.HomeScreen
import bg.evolution.ritam.ui.home.HomeSheet
import bg.evolution.ritam.ui.home.HomeSheetContent
import bg.evolution.ritam.ui.onboarding.LocalTour
import bg.evolution.ritam.ui.onboarding.TourOverlay
import bg.evolution.ritam.ui.onboarding.TourState
import bg.evolution.ritam.ui.onboarding.WelcomeScreen
import bg.evolution.ritam.ui.settings.HeartRatePairingScreen
import bg.evolution.ritam.ui.settings.SettingsScreen
import bg.evolution.ritam.ui.theme.accentOf
import bg.evolution.ritam.ui.update.UpdateSheet
import bg.evolution.ritam.update.ReleaseInfo
import bg.evolution.ritam.update.UpdateState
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
        report("homeSetUp")
    }

    @Test fun homeNotices() {
        val state = ReflectionHelpers.getField<MutableStateFlow<UpdateState>>(graph.updates, "_state")
        try {
            for ((name, s) in listOf("ready" to UpdateState.ReadyToInstall(release(), File("u.apk")), "downloading" to UpdateState.Downloading(release(), 0.42f))) {
                state.value = s
                for (t in listOf(ActivityType.RUN, ActivityType.BREATH)) {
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
            "rope" to detail(WorkoutEntity(id = 1, activity = ActivityType.ROPE, startedAt = now, endedAt = now, activeMs = 4_515_000, jumps = 12_345, kcal = 410, finished = true)),
            "free" to detail(WorkoutEntity(id = 1, activity = ActivityType.FREE, startedAt = now, endedAt = now, activeMs = 14_515_000, kcal = 410, finished = true), laps = laps(12)),
            "breath" to detail(WorkoutEntity(id = 1, activity = ActivityType.BREATH, startedAt = now, endedAt = now, activeMs = 1_480_000, program = BreathPattern.own(12, 12, 12, 12, cycles = 20).saved, rounds = 20, roundsDone = 20, finished = true)),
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
            graph.settings.setProfile(150, 100)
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
        for (breath in listOf(false, true)) {
            last(if (breath) ActivityType.BREATH else ActivityType.RUN)
            for (i in 0..5) {
                val tour = TourState()
                check("tour $i breath=$breath", covered = true, advanceMs = 3_000) {
                    CompositionLocalProvider(LocalTour provides tour) {
                        Tabs(Tab.HOME, {}, { HomeScreen(graph, {}) }, {}, {})
                        TourOverlay(tour, onFinish = {}, startIndex = i, breath = breath)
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
