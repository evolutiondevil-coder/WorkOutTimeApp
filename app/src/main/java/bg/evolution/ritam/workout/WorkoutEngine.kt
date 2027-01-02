package bg.evolution.ritam.workout

import bg.evolution.ritam.core.Cue
import bg.evolution.ritam.core.IntervalProgram
import bg.evolution.ritam.core.Phase
import bg.evolution.ritam.core.PhaseKind

enum class WorkoutStatus { IDLE, COUNTDOWN, RUNNING, PAUSED, FINISHED }

/** Something that happened on the workout clock and may need a sound or a sentence. */
sealed interface EngineEvent {
    /** Seconds left before the start (3, 2, 1). */
    data class CountdownTick(val secondsLeft: Int) : EngineEvent
    data object Started : EngineEvent
    /** The "every N seconds" announcement; [activeMs] is the exact mark (e.g. 120 000), or the time now if it is told late. */
    data class TimeMark(val activeMs: Long) : EngineEvent
    data class PhaseStarted(val phase: Phase, val index: Int, val rounds: Int) : EngineEvent
    /** 3, 2, 1 seconds before the current interval phase ends. */
    data class PhaseEnding(val secondsLeft: Int) : EngineEvent
    data object Halfway : EngineEvent
    /** Something to say or sound at this moment of [phase]. */
    data class CueDue(val cue: Cue, val phase: Phase) : EngineEvent
    data object ProgramComplete : EngineEvent
}

/**
 * The workout clock: countdown, start, pause/resume, interval phases and the "every N seconds"
 * marks. It has no Android dependencies: every call gets the current monotonic time in
 * milliseconds (SystemClock.elapsedRealtime on the phone), so it is exact and testable.
 *
 * Events are produced by [tick]. If ticks come late (the phone was busy), only the latest of each
 * kind is reported, so the coach never reads out a backlog of stale numbers. A mark that is told
 * seconds too late is told as the time it is by then.
 */
class WorkoutEngine(
    timeEveryMs: Long,
    phases: List<Phase>,
    /** How many rounds (or breathing cycles, or poses) [phases] has. */
    val rounds: Int,
    private val countdownSec: Int,
    /** What is said during a phase, by the time since its beginning. */
    private var cuesOf: ((Phase) -> List<Cue>)? = null,
) {
    constructor(timeEveryMs: Long, program: IntervalProgram?, countdownSec: Int) :
        this(timeEveryMs, program?.phases().orEmpty(), program?.rounds ?: 0, countdownSec)

    private var timeEveryMs = timeEveryMs

    /** The interval phases, breaths or poses, in order; empty for a plain stopwatch. */
    var phases: List<Phase> = phases
        private set

    var status: WorkoutStatus = WorkoutStatus.IDLE
        private set

    /** Active time collected before the current running stretch. */
    var accumulatedMs: Long = 0
        private set

    /** Monotonic time at which the current running stretch began; null unless running. */
    var runningSince: Long? = null
        private set

    var countdownEndsAt: Long = 0
        private set

    /** Index of the current phase in [phases], -1 before the first one. */
    var phaseIndex: Int = -1
        private set

    private var lastCountdownTick = Int.MAX_VALUE
    private var lastMark = 0L
    private var phaseEndingSaid = Int.MAX_VALUE
    private var halfwaySaid = false
    private var cues: List<Cue> = emptyList()
    /** The cues up to this moment of the phase have been given. */
    private var cuesUpTo = -1L
    var programComplete = false
        private set

    fun activeMs(now: Long): Long = accumulatedMs + (runningSince?.let { (now - it).coerceAtLeast(0) } ?: 0)

    val currentPhase: Phase? get() = phases.getOrNull(phaseIndex)

    /** Starts the countdown, or the workout straight away when there is none. */
    fun start(now: Long): List<EngineEvent> {
        check(status == WorkoutStatus.IDLE) { "already started" }
        return if (countdownSec > 0) {
            status = WorkoutStatus.COUNTDOWN
            countdownEndsAt = now + countdownSec * 1000L
            tick(now)
        } else {
            begin(now)
        }
    }

    /** Skips the rest of the countdown. */
    fun skipCountdown(now: Long): List<EngineEvent> =
        if (status == WorkoutStatus.COUNTDOWN) begin(now) else emptyList()

    private fun begin(at: Long): List<EngineEvent> {
        status = WorkoutStatus.RUNNING
        runningSince = at
        val out = mutableListOf<EngineEvent>(EngineEvent.Started)
        if (phases.isNotEmpty()) {
            phaseIndex = 0
            newCues()
            out += EngineEvent.PhaseStarted(phases[0], 0, rounds)
        }
        return out
    }

    private fun newCues() {
        cues = cuesOf?.invoke(phases[phaseIndex]).orEmpty()
        cuesUpTo = -1
    }

    /** Ends the current phase now; the rest of them move up. The active time stays as it was. */
    fun skipPhase(now: Long): List<EngineEvent> {
        val p = currentPhase?.takeIf { status == WorkoutStatus.RUNNING && !programComplete } ?: return emptyList()
        val active = activeMs(now)
        if (active >= p.endMs) return tick(now)
        // Nearly all of it counts as all of it.
        reshape(active - p.endMs, cut = (p.endMs - active) * 3 > p.durationMs)
        return tick(now)
    }

    /** Makes the current phase [ms] longer. */
    fun extendPhase(ms: Long) {
        if (currentPhase == null || programComplete || status == WorkoutStatus.FINISHED) return
        reshape(ms, cut = false)
        cues = cuesOf?.invoke(phases[phaseIndex]).orEmpty()
    }

    /** From now on the time is told every [everyMs] (0 = never). The marks already behind stay untold. */
    fun tellTimeEvery(everyMs: Long, now: Long) {
        timeEveryMs = everyMs
        lastMark = if (everyMs > 0) activeMs(now) / everyMs * everyMs else 0
    }

    /** [ms] more that were ridden without this clock. The marks they pass stay untold. */
    fun takeOver(ms: Long, now: Long) {
        if (ms <= 0 || phases.isNotEmpty() || status != WorkoutStatus.RUNNING && status != WorkoutStatus.PAUSED) return
        accumulatedMs += ms
        if (timeEveryMs > 0) lastMark = activeMs(now) / timeEveryMs * timeEveryMs
    }

    /** From now on [cuesOf] says what there is to say. What is already behind in this phase stays unsaid. */
    fun retell(cuesOf: (Phase) -> List<Cue>) {
        this.cuesOf = cuesOf
        currentPhase?.let { cues = cuesOf(it) }
    }

    private fun reshape(ms: Long, cut: Boolean) {
        phases = phases.mapIndexed { i, p ->
            when {
                i < phaseIndex -> p
                i == phaseIndex -> p.copy(durationMs = p.durationMs + ms, cut = p.cut || cut)
                else -> p.copy(startMs = p.startMs + ms)
            }
        }
    }

    fun pause(now: Long): Boolean {
        if (status != WorkoutStatus.RUNNING) return false
        accumulatedMs = activeMs(now)
        runningSince = null
        status = WorkoutStatus.PAUSED
        return true
    }

    fun resume(now: Long): Boolean {
        if (status != WorkoutStatus.PAUSED) return false
        runningSince = now
        status = WorkoutStatus.RUNNING
        return true
    }

    fun finish(now: Long) {
        if (status == WorkoutStatus.FINISHED) return
        accumulatedMs = if (status == WorkoutStatus.COUNTDOWN || status == WorkoutStatus.IDLE) 0 else activeMs(now)
        runningSince = null
        status = WorkoutStatus.FINISHED
    }

    fun tick(now: Long): List<EngineEvent> {
        when (status) {
            WorkoutStatus.COUNTDOWN -> {
                if (now >= countdownEndsAt) return begin(countdownEndsAt) + tick(now)
                val left = ((countdownEndsAt - now + 999) / 1000).toInt()
                if (left < lastCountdownTick) {
                    lastCountdownTick = left
                    return listOf(EngineEvent.CountdownTick(left))
                }
                return emptyList()
            }
            WorkoutStatus.RUNNING -> Unit
            else -> return emptyList()
        }
        val active = activeMs(now)
        val out = ArrayList<EngineEvent>(2)

        if (phases.isNotEmpty() && !programComplete) {
            var idx = phaseIndex.coerceAtLeast(0)
            while (idx < phases.size && active >= phases[idx].endMs) idx++
            if (idx >= phases.size) {
                programComplete = true
                phaseIndex = phases.lastIndex
                out += EngineEvent.ProgramComplete
                return out
            }
            if (idx != phaseIndex) {
                phaseIndex = idx
                phaseEndingSaid = Int.MAX_VALUE
                halfwaySaid = false
                newCues()
                out += EngineEvent.PhaseStarted(phases[idx], idx, rounds)
            }
            val phase = phases[idx]
            val left = phase.endMs - active
            if (cues.isNotEmpty()) {
                val at = active - phase.startMs
                val due = cues.filter { it.atMs in cuesUpTo + 1..at }
                cuesUpTo = at
                due.forEachIndexed { i, c -> if (i == due.lastIndex || at - c.atMs < 2_000) out += EngineEvent.CueDue(c, phase) }
            }
            // 3-2-1 before the phase ends, if the phase is long enough for it to make sense. A
            // breath or a pose is timed by its own sound, not by ticks.
            if (!phase.kind.breath && !phase.kind.pose && phase.durationMs >= 6_000 && left <= 3_000) {
                val s = ((left + 999) / 1000).toInt()
                if (s in 1..3 && s < phaseEndingSaid) {
                    phaseEndingSaid = s
                    // A late tick must not say "3" when only half a second is left.
                    if (left > (s - 1) * 1000L + 300) out += EngineEvent.PhaseEnding(s)
                }
            }
            if (!halfwaySaid && phase.kind == PhaseKind.WORK && phase.durationMs >= 60_000) {
                val half = phase.startMs + phase.durationMs / 2
                if (active >= half) {
                    halfwaySaid = true
                    if (active - half < 2_000) out += EngineEvent.Halfway
                }
            }
        }

        if (timeEveryMs > 0) {
            val mark = (active / timeEveryMs) * timeEveryMs
            if (mark > lastMark) {
                lastMark = mark
                // A mark that falls on a phase change is covered by the phase announcement.
                val late = active - mark > LATE_MS
                // So late that the next one is about to come.
                val skip = late && mark + timeEveryMs - active < NEXT_SOON_MS
                if (!skip && out.none { it is EngineEvent.PhaseStarted }) out += EngineEvent.TimeMark(if (late) active / 1000 * 1000 else mark)
            }
        }
        return out
    }

    /** Milliseconds until something may happen, so the caller can sleep exactly that long; a second at most. */
    fun nextWakeIn(now: Long): Long = nextEventIn(now).coerceIn(5, 1_000)

    /** Milliseconds until something may happen; [Long.MAX_VALUE] when nothing will. */
    fun nextEventIn(now: Long): Long {
        return when (status) {
            WorkoutStatus.COUNTDOWN -> {
                val left = countdownEndsAt - now
                if (left <= 0) 0 else ((left - 1) % 1000) + 1
            }
            WorkoutStatus.RUNNING -> {
                val active = activeMs(now)
                var best = Long.MAX_VALUE
                if (timeEveryMs > 0) best = minOf(best, (active / timeEveryMs + 1) * timeEveryMs - active)
                currentPhase?.takeIf { !programComplete }?.let { p ->
                    val left = p.endMs - active
                    cues.firstOrNull { it.atMs > cuesUpTo }?.let { best = minOf(best, p.startMs + it.atMs - active) }
                    best = minOf(best, if (p.kind.breath || p.kind.pose) left else if (left > 3_000) left - 3_000 else ((left - 1).mod(1000L)) + 1)
                    if (p.kind == PhaseKind.WORK && !halfwaySaid) {
                        val toHalf = p.startMs + p.durationMs / 2 - active
                        if (toHalf > 0) best = minOf(best, toHalf)
                    }
                }
                best
            }
            else -> Long.MAX_VALUE
        }
    }

    /** For the progress ring: 0..1 of the current interval phase, or of the way to the next time mark. */
    fun ringProgress(now: Long): Float {
        val active = activeMs(now)
        currentPhase?.let { p -> return ((active - p.startMs).toFloat() / p.durationMs).coerceIn(0f, 1f) }
        if (timeEveryMs > 0) return (active % timeEveryMs).toFloat() / timeEveryMs
        return (active % 60_000).toFloat() / 60_000
    }
    private companion object {
        const val LATE_MS = 3_000L
        const val NEXT_SOON_MS = 8_000L
    }
}
