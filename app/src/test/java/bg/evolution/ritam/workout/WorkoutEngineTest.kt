package bg.evolution.ritam.workout

import bg.evolution.ritam.core.IntervalProgram
import bg.evolution.ritam.core.PhaseKind
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class WorkoutEngineTest {
    /** Ticks the engine every [step] ms from [from] to [to] and collects the events with their time. */
    private fun run(e: WorkoutEngine, from: Long, to: Long, step: Long = 50): List<Pair<Long, EngineEvent>> {
        val out = ArrayList<Pair<Long, EngineEvent>>()
        var t = from
        while (t <= to) {
            e.tick(t).forEach { out += t to it }
            t += step
        }
        return out
    }

    @Test fun countdownThenStart() {
        val e = WorkoutEngine(timeEveryMs = 0, program = null, countdownSec = 3)
        val first = e.start(10_000)
        assertThat(first).containsExactly(EngineEvent.CountdownTick(3))
        val events = run(e, 10_050, 13_100)
        assertThat(events.map { it.second }).containsExactly(
            EngineEvent.CountdownTick(2), EngineEvent.CountdownTick(1), EngineEvent.Started,
        ).inOrder()
        assertThat(e.status).isEqualTo(WorkoutStatus.RUNNING)
        // The workout clock starts exactly when the countdown ends, not at the late tick.
        assertThat(e.activeMs(13_100)).isEqualTo(100)
    }

    @Test fun timeMarksEveryNinetySeconds() {
        val e = WorkoutEngine(timeEveryMs = 90_000, program = null, countdownSec = 0)
        e.start(0)
        val marks = run(e, 0, 400_000, 100).map { it.second }.filterIsInstance<EngineEvent.TimeMark>()
        assertThat(marks.map { it.activeMs }).containsExactly(90_000L, 180_000L, 270_000L, 360_000L).inOrder()
    }

    @Test fun pauseStopsTheClock() {
        val e = WorkoutEngine(timeEveryMs = 60_000, program = null, countdownSec = 0)
        e.start(0)
        e.pause(30_000)
        assertThat(e.activeMs(100_000)).isEqualTo(30_000)
        assertThat(e.tick(100_000)).isEmpty()
        e.resume(100_000)
        assertThat(e.activeMs(110_000)).isEqualTo(40_000)
        val marks = run(e, 100_000, 131_000).map { it.second }
        assertThat(marks).containsExactly(EngineEvent.TimeMark(60_000))
    }

    @Test fun lateTickReportsOnlyTheLatestMark() {
        val e = WorkoutEngine(timeEveryMs = 30_000, program = null, countdownSec = 0)
        e.start(0)
        assertThat(e.tick(95_000)).containsExactly(EngineEvent.TimeMark(90_000))
    }

    @Test fun intervalPhasesAndCountdowns() {
        val program = IntervalProgram.custom(workSec = 20, restSec = 10, rounds = 2)
        val e = WorkoutEngine(timeEveryMs = 0, program = program, countdownSec = 0)
        val start = e.start(0)
        assertThat(start[0]).isEqualTo(EngineEvent.Started)
        val firstPhase = (start[1] as EngineEvent.PhaseStarted).phase
        assertThat(firstPhase.kind).isEqualTo(PhaseKind.WORK)

        val events = run(e, 50, 51_000, 50)
        val phases = events.mapNotNull { (t, ev) -> (ev as? EngineEvent.PhaseStarted)?.let { t to it.phase.kind } }
        assertThat(phases).containsExactly(20_000L to PhaseKind.REST, 30_000L to PhaseKind.WORK).inOrder()
        val endings = events.filter { it.second is EngineEvent.PhaseEnding }.map { it.first to (it.second as EngineEvent.PhaseEnding).secondsLeft }
        // 3-2-1 before the end of work 1, rest (10 s) and work 2.
        assertThat(endings).containsAtLeast(17_000L to 3, 18_000L to 2, 19_000L to 1, 27_000L to 3, 49_000L to 1).inOrder()
        assertThat(events.map { it.second }).contains(EngineEvent.ProgramComplete)
        assertThat(e.programComplete).isTrue()
    }

    @Test fun halfwayOnLongWorkPhases() {
        val program = IntervalProgram.custom(workSec = 120, restSec = 30, rounds = 1)
        val e = WorkoutEngine(timeEveryMs = 0, program = program, countdownSec = 0)
        e.start(0)
        val halfway = run(e, 0, 125_000, 100).filter { it.second == EngineEvent.Halfway }.map { it.first }
        assertThat(halfway).containsExactly(60_000L)
    }

    @Test fun timeMarkOnAPhaseChangeIsMerged() {
        val program = IntervalProgram.custom(workSec = 60, restSec = 30, rounds = 2)
        val e = WorkoutEngine(timeEveryMs = 30_000, program = program, countdownSec = 0)
        e.start(0)
        val events = run(e, 0, 100_000, 100)
        val marks = events.filter { it.second is EngineEvent.TimeMark }.map { it.first }
        // 60 s and 90 s are phase changes, so only 30 s is a separate time announcement.
        assertThat(marks).containsExactly(30_000L)
    }

    @Test fun nextWakeHitsTheMarks() {
        val e = WorkoutEngine(timeEveryMs = 60_000, program = null, countdownSec = 0)
        e.start(0)
        assertThat(e.nextWakeIn(59_700)).isEqualTo(300)
        assertThat(e.nextWakeIn(10_000)).isEqualTo(1_000)
    }
}
