package bg.evolution.ritam.core

/** What kind of workout is being done; decides which sensors run and what is announced. */
enum class ActivityType(
    val title: String,
    val subtitle: String,
    val usesGps: Boolean,
    val countsSteps: Boolean,
    val countsJumps: Boolean,
) {
    RUN("Бягане", "GPS, темпо, крачки", usesGps = true, countsSteps = true, countsJumps = false),
    WALK("Ходене", "GPS, крачки", usesGps = true, countsSteps = true, countsJumps = false),
    ROPE("Въже", "Интервали, скокове", usesGps = false, countsSteps = false, countsJumps = true),
    FREE("Хронометър", "Свободна тренировка", usesGps = false, countsSteps = false, countsJumps = false),
    ;

    /** What the two interval phases are called for this activity. */
    val workLabel: String get() = if (usesGps) "Бързо" else "Работа"
    val restLabel: String get() = if (usesGps) "Бавно" else "Почивка"
}

enum class ThemeMode { SYSTEM, LIGHT, DARK, BLACK }

enum class VoiceGender { FEMALE, MALE }

/** Choices offered for "tell me the time every …", in seconds (0 = off). */
val TIME_STEPS = listOf(0, 30, 60, 90, 120, 180, 300, 600)

/** Choices for "tell me every … metres" (0 = off). */
val DISTANCE_STEPS = listOf(0, 250, 500, 1000, 2000)

/** Choices for "tell me every … jumps" (0 = off). */
val JUMP_STEPS = listOf(0, 50, 100, 200, 500)

/** How often the voice speaks during one kind of workout. */
data class AnnounceSettings(
    val timeEverySec: Int = 60,
    val distanceEveryM: Int = 0,
    val jumpsEvery: Int = 0,
    /** Target pace in seconds per km for running and walking (0 = no target). */
    val targetPaceSec: Int = 0,
) {
    companion object {
        fun defaultFor(type: ActivityType) = when (type) {
            ActivityType.RUN -> AnnounceSettings(timeEverySec = 0, distanceEveryM = 1000)
            ActivityType.WALK -> AnnounceSettings(timeEverySec = 0, distanceEveryM = 1000)
            ActivityType.ROPE -> AnnounceSettings(timeEverySec = 60, jumpsEvery = 0)
            ActivityType.FREE -> AnnounceSettings(timeEverySec = 60)
        }
    }
}

/** A work/rest interval program, e.g. Tabata: 8 × (20 s work + 10 s rest). */
data class IntervalProgram(
    val id: String,
    val name: String,
    val workSec: Int,
    val restSec: Int,
    val rounds: Int,
    val warmupSec: Int = 0,
    val cooldownSec: Int = 0,
) {
    val totalSec: Int get() = warmupSec + rounds * workSec + (rounds - 1).coerceAtLeast(0) * restSec + cooldownSec

    /** The phases in order, with their start time on the workout clock. */
    fun phases(): List<Phase> {
        val out = ArrayList<Phase>()
        var t = 0L
        fun add(kind: PhaseKind, round: Int, sec: Int) {
            if (sec <= 0) return
            out += Phase(kind, round, t, sec * 1000L)
            t += sec * 1000L
        }
        add(PhaseKind.WARMUP, 0, warmupSec)
        for (r in 1..rounds) {
            add(PhaseKind.WORK, r, workSec)
            if (r < rounds) add(PhaseKind.REST, r, restSec)
        }
        add(PhaseKind.COOLDOWN, 0, cooldownSec)
        return out
    }

    companion object {
        const val CUSTOM_ID = "custom"

        val PRESETS = listOf(
            IntervalProgram("tabata", "Табата", workSec = 20, restSec = 10, rounds = 8),
            IntervalProgram("rope-1-30", "Въже 1 мин / 30 с", workSec = 60, restSec = 30, rounds = 10),
            IntervalProgram("box", "Боксови рундове", workSec = 180, restSec = 60, rounds = 5),
            IntervalProgram("run-2-1", "Интервално бягане", workSec = 120, restSec = 60, rounds = 6, warmupSec = 300, cooldownSec = 300),
        )

        fun custom(workSec: Int, restSec: Int, rounds: Int, warmupSec: Int = 0, cooldownSec: Int = 0) =
            IntervalProgram(CUSTOM_ID, "Моя програма", workSec, restSec, rounds, warmupSec, cooldownSec)
    }
}

enum class PhaseKind { WARMUP, WORK, REST, COOLDOWN }

data class Phase(val kind: PhaseKind, val round: Int, val startMs: Long, val durationMs: Long) {
    val endMs: Long get() = startMs + durationMs
}

/** A recorded split: every kilometre automatically, or a lap when the user taps "Обиколка". */
data class Split(
    val kind: SplitKind,
    val index: Int,
    /** Workout clock (active time) at the end of the split. */
    val atMs: Long,
    val durationMs: Long,
    /** Total distance at the end of the split. */
    val distanceM: Double,
    val segmentM: Double,
)

enum class SplitKind { KILOMETER, LAP }
