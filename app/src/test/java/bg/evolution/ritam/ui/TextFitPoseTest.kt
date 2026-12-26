package bg.evolution.ritam.ui

import android.os.SystemClock
import androidx.compose.runtime.mutableLongStateOf
import bg.evolution.ritam.core.ActivityType
import bg.evolution.ritam.core.BioGuide
import bg.evolution.ritam.core.BioSeries
import bg.evolution.ritam.core.BioSession
import bg.evolution.ritam.core.PhaseKind
import bg.evolution.ritam.core.Pose
import bg.evolution.ritam.sensors.GpsStatus
import bg.evolution.ritam.sensors.HeartRateState
import bg.evolution.ritam.ui.workout.WorkoutContent
import bg.evolution.ritam.workout.LiveWorkout
import bg.evolution.ritam.workout.WorkoutStatus
import org.junit.Test

/** The workout screen with the bioenergetic exercises, see [TextFit]. */
class TextFitPoseTest : TextFit() {
    /** Where there is the least room: enough for the texts that differ only in their words. */
    private val tight = phones.filter { it.letters == phones.maxOf { p -> p.letters } || it.h == 600 || (it.w == 320 && it.letters > 1) } + sideways.filter { it.letters > 1 }

    private fun pose(name: String, on: List<Phone> = phones + sideways, live: (now: Long) -> LiveWorkout) {
        val now = SystemClock.elapsedRealtime() + 1_500
        val w = live(now)
        val ticker = mutableLongStateOf(now)
        check("pose $name", on = on, journal = false) { WorkoutContent(w, null, GpsStatus(), noActions, ticker) }
    }

    /** Each pose while getting into it, step by step, while holding it with each of the reminders, and the rest after it. */
    @Test fun poseReady() {
        val b = bio(BioSeries.FULL, 10)
        val phases = b.phases()
        for (p in Pose.entries) {
            val i = phases.indexOfFirst { it.pose == p && it.kind == PhaseKind.POSE_READY }
            val times = b.stepTimes(phases[i])
            for (k in times.indices) pose("$p step ${k + 1}", if (k == 0) phones + sideways else tight) { live(it, b, i, times[k] + 300) }
        }
        report("poseReady")
    }

    @Test fun poseHold() {
        val b = bio(BioSeries.FULL, 10)
        val phases = b.phases()
        for (p in Pose.entries) {
            val i = phases.indexOfLast { it.pose == p && it.kind == PhaseKind.POSE_HOLD }
            // Once each: they come round again and again.
            b.cues(phases[i]).filter { it.reminder }.distinctBy { it.text }.forEachIndexed { n, r ->
                pose("$p at ${r.atMs / 1000}", if (n == 0) phones + sideways else tight) { live(it, b, i, r.atMs + 300) }
            }
        }
        report("poseHold")
    }

    @Test fun poseRest() {
        for (b in listOf(bio(BioSeries.FULL, 10), bio(BioSeries.BOW, guide = BioGuide.TONES))) {
            val phases = b.phases()
            val last = phases.lastIndex
            for (cue in b.cues(phases[last]).map { it.atMs }.ifEmpty { listOf(0L, 6_000L) }) pose("rest ${b.series} at ${cue / 1000}") { live(it, b, last, cue + 300) }
            val hold = phases.indexOfFirst { it.kind == PhaseKind.POSE_HOLD }
            pose("${b.series} paused") { live(it, b, hold, 12_000).copy(status = WorkoutStatus.PAUSED, accumulatedMs = phases[hold].startMs + 12_000, runningSince = null) }
        }
        report("poseRest")
    }

    private fun live(now: Long, b: BioSession, i: Int, into: Long) = LiveWorkout(
        workoutId = 1, activity = ActivityType.BIO, status = WorkoutStatus.RUNNING, bio = b, phases = b.phases(), phaseIndex = i,
        accumulatedMs = 0, runningSince = now - (b.phases()[i].startMs + into), heartRate = 164, hrConnection = HeartRateState.Connection.CONNECTED,
    )
}
