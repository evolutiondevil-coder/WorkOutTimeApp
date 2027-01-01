package bg.evolution.ritam.workout

import bg.evolution.ritam.core.BioSeries
import bg.evolution.ritam.core.BioSession
import bg.evolution.ritam.core.BreathPattern
import bg.evolution.ritam.core.IntervalProgram
import bg.evolution.ritam.core.PhaseKind
import bg.evolution.ritam.core.Pose
import bg.evolution.ritam.core.PoseStep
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

    @Test fun theTimeCanBeToldMoreOrLessOftenOnTheWay() {
        val e = WorkoutEngine(timeEveryMs = 300_000, program = null, countdownSec = 0)
        fun marks(from: Long, to: Long) = run(e, from, to, 100).map { it.second }.filterIsInstance<EngineEvent.TimeMark>().map { it.activeMs }
        e.start(0)
        assertThat(marks(0, 278_000)).isEmpty()
        // 4:30 is already behind and isn't told late.
        e.tellTimeEvery(30_000, 278_000)
        assertThat(marks(278_000, 335_000)).containsExactly(300_000L, 330_000L).inOrder()
        e.tellTimeEvery(0, 335_000)
        assertThat(marks(335_000, 700_000)).isEmpty()
        // In a pause too.
        e.pause(700_000)
        e.tellTimeEvery(120_000, 710_000)
        e.resume(720_000)
        assertThat(marks(720_000, 860_000)).containsExactly(720_000L, 840_000L).inOrder()
    }

    @Test fun theTimeInAPoseCanBeToldMoreOftenOnTheWay() {
        val e = engine(bow)
        e.start(0)
        e.skipPhase(1_000)
        run(e, 1_050, 40_000)
        e.retell(bow.copy(everySec = 0)::cues)
        assertThat(run(e, 40_050, 60_000).map { it.second }.filterIsInstance<EngineEvent.CueDue>().map { it.cue.text }.filter { "Измин" in it }).isEmpty()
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
        assertThat(e.tick(92_000)).containsExactly(EngineEvent.TimeMark(90_000))
    }

    @Test fun aMarkToldMuchTooLateTellsTheTimeItIs() {
        val e = WorkoutEngine(timeEveryMs = 30_000, program = null, countdownSec = 0)
        e.start(0)
        // The phone slept for more than three minutes.
        assertThat(e.tick(215_400)).containsExactly(EngineEvent.TimeMark(215_000))
        assertThat(e.tick(216_000)).isEmpty()
        assertThat(e.tick(240_010)).containsExactly(EngineEvent.TimeMark(240_000))
        // So late that the next mark is about to come: that one is enough.
        assertThat(e.tick(325_000)).isEmpty()
        assertThat(e.tick(330_000)).containsExactly(EngineEvent.TimeMark(330_000))
    }

    @Test fun tellsHowFarTheNextEventIs() {
        val e = WorkoutEngine(timeEveryMs = 30_000, program = null, countdownSec = 0)
        assertThat(e.nextEventIn(0)).isEqualTo(Long.MAX_VALUE)
        e.start(0)
        assertThat(e.nextEventIn(4_000)).isEqualTo(26_000)
        assertThat(e.nextWakeIn(4_000)).isEqualTo(1_000)
        e.pause(5_000)
        assertThat(e.nextEventIn(5_000)).isEqualTo(Long.MAX_VALUE)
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

    @Test fun breathingPhasesWithoutCountdownTicks() {
        val b = BreathPattern.relax(cycles = 2, cleanseSec = 4)
        val e = WorkoutEngine(timeEveryMs = 0, phases = b.phases(), rounds = b.cycles, countdownSec = 0)
        val start = e.start(0)
        assertThat((start[1] as EngineEvent.PhaseStarted).phase.kind).isEqualTo(PhaseKind.CLEANSE)
        val events = run(e, 50, b.totalSec * 1000L + 500, 50)
        val phases = events.mapNotNull { (t, ev) -> (ev as? EngineEvent.PhaseStarted)?.let { t to it.phase.kind } }
        assertThat(phases).containsExactly(
            4_000L to PhaseKind.INHALE, 8_000L to PhaseKind.HOLD_IN, 15_000L to PhaseKind.EXHALE,
            23_000L to PhaseKind.INHALE, 27_000L to PhaseKind.HOLD_IN, 34_000L to PhaseKind.EXHALE,
        ).inOrder()
        // The cue for each breath is enough: no "3, 2, 1" and no halfway call inside a breath.
        assertThat(events.map { it.second }.filter { it is EngineEvent.PhaseEnding || it == EngineEvent.Halfway }).isEmpty()
        assertThat(events.map { it.second }).contains(EngineEvent.ProgramComplete)
        assertThat(events.first { it.second == EngineEvent.ProgramComplete }.first).isEqualTo(42_000L)
    }

    @Test fun breathingWakesAtTheNextBreath() {
        val b = BreathPattern.box(sideSec = 4, cycles = 3)
        val e = WorkoutEngine(timeEveryMs = 0, phases = b.phases(), rounds = b.cycles, countdownSec = 0)
        e.start(0)
        // On time for the breath itself, not 3 s early as before an interval ends.
        assertThat(e.nextWakeIn(3_700)).isEqualTo(300)
        e.tick(4_000)
        assertThat(e.nextWakeIn(7_950)).isEqualTo(50)
    }

    @Test fun nextWakeHitsTheMarks() {
        val e = WorkoutEngine(timeEveryMs = 60_000, program = null, countdownSec = 0)
        e.start(0)
        assertThat(e.nextWakeIn(59_700)).isEqualTo(300)
        assertThat(e.nextWakeIn(10_000)).isEqualTo(1_000)
    }

    // ---- the bioenergetic exercises -----------------------------------------------------------

    private val bow = BioSession(BioSeries.BOW, listOf(PoseStep(Pose.BOW, 60), PoseStep(Pose.BEND, 60)))

    private fun engine(s: BioSession) = WorkoutEngine(0, s.phases(), s.steps.size, 0, s::cues)

    @Test fun cuesComeOnTimeWithEveryPhase() {
        val e = engine(bow)
        val events = e.start(0).map { 0L to it } + run(e, 50, bow.totalSec * 1000L, 50)
        val said = events.mapNotNull { (t, ev) -> (ev as? EngineEvent.CueDue)?.let { Triple(t, it.cue, it.phase) } }
        val expected = bow.phases().flatMap { p -> bow.cues(p).map { p.startMs + it.atMs to it.text } }
        assertThat(said.map { it.second.text }).isEqualTo(expected.map { it.second })
        said.zip(expected).forEach { (s, x) -> assertThat(s.first - x.first).isIn(0L..50L) }
        // No ticks and no "halfway" of the interval programs.
        assertThat(events.none { it.second is EngineEvent.PhaseEnding || it.second is EngineEvent.Halfway }).isTrue()
        assertThat(events.last().second).isEqualTo(EngineEvent.ProgramComplete)
    }

    @Test fun theEngineWakesForTheNextCue() {
        val e = engine(bow)
        e.start(0)
        val phase = bow.phases().first()
        val first = bow.cues(phase)[1]
        e.tick(first.atMs - 300)
        assertThat(e.nextWakeIn(first.atMs - 300)).isEqualTo(300)
        assertThat(e.tick(first.atMs)).containsExactly(EngineEvent.CueDue(first, phase))
    }

    @Test fun aPoseCanBeBegunAtOnceAndEndedEarly() {
        val e = engine(bow)
        e.start(0)
        val total = e.phases.last().endMs
        val ready = e.phases[0].durationMs
        // Into the pose after 5 s: everything after it moves up.
        val begun = e.skipPhase(5_000)
        assertThat((begun.first() as EngineEvent.PhaseStarted).phase.kind).isEqualTo(PhaseKind.POSE_HOLD)
        assertThat(begun.filterIsInstance<EngineEvent.CueDue>().single().cue.text).isEqualTo("Остани така. Една минута.")
        assertThat(e.phases[1].startMs).isEqualTo(5_000)
        assertThat(e.phases.last().endMs).isEqualTo(total - (ready - 5_000))
        // Out of it after 20 s of 60: it doesn't count as done.
        e.skipPhase(25_000)
        assertThat(e.phases[1].cut).isTrue()
        assertThat(e.phases[1].durationMs).isEqualTo(20_000)
        assertThat(e.currentPhase?.pose).isEqualTo(Pose.BEND)
        // Ended a few seconds before its time, it does.
        e.skipPhase(30_000)
        e.skipPhase(85_000)
        assertThat(e.phases[3].cut).isFalse()
        assertThat(e.currentPhase?.kind).isEqualTo(PhaseKind.POSE_REST)
    }

    @Test fun aPoseCanBeHeldLonger() {
        val e = engine(bow)
        e.start(0)
        e.skipPhase(1_000)
        val said = run(e, 1_050, 52_000).map { it.second }.filterIsInstance<EngineEvent.CueDue>().map { it.cue.text }
        assertThat(said).contains("Още десет секунди.")
        e.extendPhase(30_000)
        assertThat(e.phases[1].durationMs).isEqualTo(90_000)
        assertThat(e.phases[2].startMs).isEqualTo(91_000)
        val more = run(e, 52_050, 91_000).map { it.second }
        assertThat(more.filterIsInstance<EngineEvent.CueDue>().map { it.cue.text }).containsAtLeast("Измина една минута.", "Още десет секунди.").inOrder()
        assertThat(more.filterIsInstance<EngineEvent.PhaseStarted>().single().phase.pose).isEqualTo(Pose.BEND)
    }

    @Test fun nothingCanBeSkippedWhilePausedOrOver() {
        val e = engine(bow)
        e.start(0)
        e.pause(3_000)
        assertThat(e.skipPhase(4_000)).isEmpty()
        assertThat(e.phases).isEqualTo(bow.phases())
        e.resume(5_000)
        e.finish(6_000)
        assertThat(e.skipPhase(7_000)).isEmpty()
    }
}
