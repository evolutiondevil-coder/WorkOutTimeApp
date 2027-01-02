package bg.evolution.ritam.ui

import android.os.SystemClock
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import bg.evolution.ritam.core.ActivityType
import bg.evolution.ritam.core.BioSeries
import bg.evolution.ritam.core.BreathPattern
import bg.evolution.ritam.core.I18n
import bg.evolution.ritam.core.IntervalProgram
import bg.evolution.ritam.core.Lang
import bg.evolution.ritam.core.PaceZone
import bg.evolution.ritam.core.PhaseKind
import bg.evolution.ritam.core.Phrases
import bg.evolution.ritam.core.SpeechContent
import bg.evolution.ritam.core.SpeechStats
import bg.evolution.ritam.sensors.BikeState
import bg.evolution.ritam.sensors.GpsState
import bg.evolution.ritam.sensors.GpsStatus
import bg.evolution.ritam.data.RideMode
import bg.evolution.ritam.sensors.HeartRateState
import bg.evolution.ritam.ui.workout.WorkoutContent
import bg.evolution.ritam.ui.workout.WorkoutTip
import bg.evolution.ritam.workout.LiveWorkout
import bg.evolution.ritam.workout.WorkoutStatus
import org.junit.Test

/** The workout screen, see [TextFit]. */
class TextFitWorkoutTest : TextFit() {
    // ---- workout ------------------------------------------------------------------------------

    private fun workout(name: String, live: (now: Long) -> LiveWorkout, speaking: () -> String? = { null }, gps: GpsStatus = GpsStatus(GpsState.GOOD, 4f), covered: Boolean = false, page: Int = 0, then: () -> Unit = {}) {
        val now = SystemClock.elapsedRealtime() + 1_500
        val w = live(now)
        val ticker = mutableLongStateOf(now)
        check("workout $name", then = then, covered = covered, on = phones + sideways, journal = false) { WorkoutContent(w, speaking(), gps, noActions, ticker, page) }
    }

    private fun running(now: Long, type: ActivityType, ms: Long) = LiveWorkout(
        workoutId = 1, activity = type, status = WorkoutStatus.RUNNING, accumulatedMs = 0, runningSince = now - ms, timeEveryMs = 90_000,
        usesGps = type.usesGps, distanceM = 42_195.0, paceNow = 1_434.0, paceAvg = 1_203.0, steps = 44_710, cadence = 172, kcal = 1_234,
        heartRate = 188, hrConnection = HeartRateState.Connection.CONNECTED, jumps = 12_345, jumpRate = 148, jumpCounter = type == ActivityType.ROPE,
        laps = laps(12),
    )

    private fun LiveWorkout.paused() = copy(status = WorkoutStatus.PAUSED, accumulatedMs = 4_022_300)

    private val longWords = {
        Phrases.distanceMark(
            21_500, 500, 8_127_000L, 187_000L,
            SpeechStats(8_127_000L, distanceM = 21_500.0, avgPaceSecPerKm = 388.0, heartRate = 148, steps = 24_321, cadence = 172),
            SpeechContent(steps = true),
        )
    }

    private fun riding(now: Long, ms: Long, link: BikeState.Link) = running(now, ActivityType.BIKE, ms).copy(
        steps = 0, distanceM = 112_195.0, speedNow = 28.4, speedMax = 61.4, paceAvg = 130.0, bikeLink = link, battery = 9.takeIf { link != BikeState.Link.IDLE },
        power = 1_012.takeIf { link == BikeState.Link.LIVE }, cadence = 104.takeIf { link == BikeState.Link.LIVE },
        ascentM = 2_812, altitudeM = 2_925, gradient = -28,
    ).let {
        if (link == BikeState.Link.IDLE) it
        else it.copy(
            rangeKm = 128, odometerM = 104_213_777, bikeM = 112_000, bikeMs = 40_754_000, bikeAvg = 28.4, bikeAheadM = 102_012.0, motorPower = 1_250.takeIf { link == BikeState.Link.LIVE }, riderShare = 38, mode = "".takeIf { link == BikeState.Link.LIVE },
            modes = listOf("", "ECO", "TOUR+", "eMTB", "TURBO").map { m -> RideMode(m, 22_439.0, 3_000_000) },
        )
    }

    private val rideWords = {
        Phrases.distanceMark(110_000, 10_000, 16_127_000L, 1_567_000L, SpeechStats(16_127_000L, distanceM = 110_000.0, avgPaceSecPerKm = 130.0, heartRate = 148), SpeechContent(), ActivityType.BIKE)
    }

    @Test fun workoutPaused() {
        for (t in ActivityType.entries) if (t != ActivityType.BREATH && t != ActivityType.BIO) {
            workout("paused ${t.name}", { running(it, t, 4_022_300).paused() })
        }
        workout("auto paused", { running(it, ActivityType.RUN, 0).paused().copy(autoPaused = true, targetPace = 300, paceZone = PaceZone.SLOW) })
        for (t in ActivityType.entries) {
            val b = BreathPattern.relax().takeIf { t == ActivityType.BREATH }
            val series = bio(BioSeries.FULL).takeIf { t == ActivityType.BIO }
            workout("reset ${t.name}", { LiveWorkout(workoutId = 1, activity = t, status = WorkoutStatus.PAUSED, ready = true, breath = b, bio = series, phases = (b?.phases() ?: series?.phases()).orEmpty(), timeEveryMs = 90_000) })
        }
        report("workoutPaused")
    }

    @Test fun workoutRunning() {
        workout("run", { running(it, ActivityType.RUN, 754_300) }, longWords)
        workout("run target", { running(it, ActivityType.RUN, 4_022_300).copy(targetPace = 300, paceZone = PaceZone.SLOW) }, gps = GpsStatus(GpsState.WEAK, 28f))
        workout("walk", { running(it, ActivityType.WALK, 36_022_300).copy(cadence = null, heartRate = null, hrConnection = HeartRateState.Connection.IDLE) })
        for ((name, link) in listOf("ride" to BikeState.Link.LIVE, "ride lost" to BikeState.Link.SEARCHING, "ride by gps" to BikeState.Link.IDLE)) {
            workout(name, { riding(it, 15_161_000, link) }, if (link == BikeState.Link.LIVE) rideWords else ({ null }))
        }
        for ((name, link) in listOf("bike page" to BikeState.Link.LIVE, "bike page lost" to BikeState.Link.SEARCHING, "bike page by gps" to BikeState.Link.IDLE))
            workout(name, { riding(it, 15_161_000, link) }, page = 1)
        workout("ride paused", { riding(it, 0, BikeState.Link.LIVE).paused() })
        workout("rope", { running(it, ActivityType.ROPE, 4_022_300) })
        workout("free", { running(it, ActivityType.FREE, 4_022_300) })
        for (kept in listOf(listOf(754_300L), listOf(14_022_300L, 22_754_300L))) {
            workout("free after a reset $kept", { running(it, ActivityType.FREE, 4_022_300).copy(earlier = kept) })
            workout("free after a reset, paused $kept", { running(it, ActivityType.FREE, 4_022_300).paused().copy(earlier = kept) })
            workout("free reset $kept", { LiveWorkout(workoutId = 1, activity = ActivityType.FREE, status = WorkoutStatus.PAUSED, ready = true, timeEveryMs = 90_000, earlier = kept, kcal = 410) })
        }
        workout("free short", { running(it, ActivityType.FREE, 12_300).copy(laps = emptyList(), kcal = null) })
        workout("locked", { running(it, ActivityType.RUN, 754_300) }, covered = true, then = {
            compose.onNodeWithContentDescription(if (I18n.lang == Lang.EN) "Lock the screen" else "Заключи екрана", useUnmergedTree = true).performClick()
            compose.mainClock.advanceTimeBy(600)
        })
        for (t in ActivityType.entries) workout("countdown ${t.name}", { now ->
            val b = BreathPattern.relax().takeIf { t == ActivityType.BREATH }
            val series = bio(BioSeries.FULL).takeIf { t == ActivityType.BIO }
            LiveWorkout(activity = t, status = WorkoutStatus.COUNTDOWN, countdownEndsAt = now + 2_400, breath = b, bio = series, phases = (b?.phases() ?: series?.phases()).orEmpty())
        })
        check("workout tip", covered = true, journal = false) { WorkoutTip {} }
        report("workoutRunning")
    }

    @Test fun workoutIntervals() {
        val p = IntervalProgram.PRESETS.first().copy(name = IntervalProgram.PRESETS.maxBy { it.name.length }.name, rounds = 40, workSec = 900, restSec = 900, warmupSec = 1800, cooldownSec = 1800)
        val phases = p.phases()
        workout("intervals ride", { now -> riding(now, phases[1].startMs + 18_300, BikeState.Link.LIVE).copy(program = p, phases = phases, phaseIndex = 1) })
        for (t in listOf(ActivityType.RUN, ActivityType.ROPE, ActivityType.FREE)) for (kind in listOf(PhaseKind.WARMUP, PhaseKind.WORK, PhaseKind.REST, PhaseKind.COOLDOWN)) {
            val i = phases.indexOfLast { it.kind == kind }
            workout("intervals ${t.name} $kind", { now -> running(now, t, phases[i].startMs + 18_300).copy(program = p, phases = phases, phaseIndex = i) })
        }
        val i = phases.indexOfFirst { it.kind == PhaseKind.WORK }
        workout("intervals paused", { now -> running(now, ActivityType.RUN, 0).paused().copy(program = p, phases = phases, phaseIndex = i, accumulatedMs = phases[i].startMs + 9_000) })
        report("workoutIntervals")
    }

    @Test fun workoutBreath() {
        for (b in listOf(BreathPattern.relax(), BreathPattern.box(4, 10), BreathPattern.own(12, 12, 12, 12, cycles = 20), BreathPattern.drain(10, 10, 15, 5))) {
            val phases = b.phases()
            for ((kind, part) in phases.map { it.kind to it.part }.distinct()) {
                val i = phases.indexOfFirst { it.kind == kind && it.part == part }
                fun live(now: Long) = LiveWorkout(
                    workoutId = 1, activity = ActivityType.BREATH, status = WorkoutStatus.RUNNING, breath = b, phases = phases, phaseIndex = i,
                    accumulatedMs = 0, runningSince = now - (phases[i].startMs + 1_200), heartRate = 164, hrConnection = HeartRateState.Connection.CONNECTED,
                )
                workout("breath ${b.technique} ${part ?: ""} $kind", ::live)
                if (kind == PhaseKind.INHALE && (part?.ordinal ?: 0) == 0) workout("breath ${b.technique} paused", { live(it).copy(status = WorkoutStatus.PAUSED, accumulatedMs = phases[i].startMs + 1_200) })
            }
        }
        report("workoutBreath")
    }
}
