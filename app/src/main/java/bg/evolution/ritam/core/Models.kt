package bg.evolution.ritam.core

/** What kind of workout is being done; decides which sensors run and what is announced. */
enum class ActivityType(
    val usesGps: Boolean,
    val countsSteps: Boolean,
    val countsJumps: Boolean,
) {
    RUN(usesGps = true, countsSteps = true, countsJumps = false),
    WALK(usesGps = true, countsSteps = true, countsJumps = false),
    ROPE(usesGps = false, countsSteps = false, countsJumps = true),
    FREE(usesGps = false, countsSteps = false, countsJumps = false),
    ;

    val title: String get() = when (this) {
        RUN -> tr("Бягане", "Run")
        WALK -> tr("Ходене", "Walk")
        ROPE -> tr("Въже", "Jump rope")
        FREE -> tr("Хронометър", "Stopwatch")
    }

    val subtitle: String get() = when (this) {
        RUN -> tr("GPS, темпо, крачки", "GPS, pace, steps")
        WALK -> tr("GPS, крачки", "GPS, steps")
        ROPE -> tr("Интервали, скокове", "Intervals, jumps")
        FREE -> tr("Всякакъв спорт", "Any workout")
    }

    /** What the two interval phases are called for this activity. */
    val workLabel: String get() = if (usesGps) tr("Бързо", "Fast") else tr("Работа", "Work")
    val restLabel: String get() = if (usesGps) tr("Бавно", "Easy") else tr("Почивка", "Rest")
}

enum class ThemeMode { SYSTEM, LIGHT, DARK, BLACK }

/**
 * The coach's four voices. Bulgarian has one female voice in Google's speech engine, so the
 * second woman and both men are made from it by moving its pitch and the formants of the vocal
 * tract (see bg.evolution.ritam.voice.VoiceShaper); English has real voices of both kinds.
 */
enum class VoicePreset(
    val male: Boolean,
    /** Pitch of the voice against the original, 1 = unchanged. */
    val pitch: Float,
    /** Formant (vocal tract) scale; below 1 sounds like a larger, male speaker. */
    val formant: Float,
    /** Speaking rate on top of the user's rate. */
    val rate: Float,
) {
    MARIA(male = false, pitch = 1.0f, formant = 1.0f, rate = 1.0f),
    ELENA(male = false, pitch = 1.2f, formant = 1.08f, rate = 1.06f),
    /** English only: a real man's voice of the engine. */
    PETAR(male = true, pitch = 0.6f, formant = 0.84f, rate = 1.0f),
    /** English only: a real man's voice of the engine. */
    GEORGI(male = true, pitch = 0.5f, formant = 0.79f, rate = 0.94f),
    /** Bulgarian only: Piper's voice "dimitar", a real man's voice that runs on the phone. */
    DIMITAR(male = true, pitch = 1.0f, formant = 1.0f, rate = 1.0f),
    ;

    val title: String get() = when (this) {
        MARIA -> tr("Мария", "Maria")
        ELENA -> tr("Елена", "Elena")
        PETAR -> tr("Петър", "Peter")
        GEORGI -> tr("Георги", "George")
        DIMITAR -> tr("Димитър", "Dimitar")
    }

    val description: String get() = when (this) {
        MARIA -> tr("Спокоен", "Calm")
        ELENA -> tr("Енергичен", "Bright")
        PETAR -> tr("Ясен", "Clear")
        GEORGI -> tr("Дълбок", "Deep")
        DIMITAR -> tr("Истински мъжки", "Real male")
    }

    /** This voice in [lang]: a man's voice of the other language becomes that language's man. */
    fun inLang(lang: Lang): VoicePreset = when {
        lang == Lang.BG && (this == PETAR || this == GEORGI) -> DIMITAR
        lang == Lang.EN && this == DIMITAR -> PETAR
        else -> this
    }

    companion object {
        /**
         * The voices offered in [lang]. Bulgarian has two women made from the phone's voice and
         * Dimitar; the men made from a woman's voice didn't sound like men, so they are gone.
         */
        fun choices(lang: Lang): List<VoicePreset> =
            if (lang == Lang.BG) listOf(MARIA, ELENA, DIMITAR) else listOf(MARIA, ELENA, PETAR, GEORGI)
    }
}

/** The animation shown while the app opens; times in milliseconds. */
enum class IntroStyle(val durationMs: Long, val exitAtMs: Long) {
    /** The glass line draws the stopwatch, the heartbeat lights up, then the tile appears. */
    LINE(2_600, 2_150),
    /** The logo pops in and beats twice with red ripples; the app opens from its centre. */
    HEARTBEAT(2_500, 1_950),
    /** A second hand sweeps round, the button clicks and the heartbeat flashes. */
    STOPWATCH(2_900, 2_400),
    /** The glass tile flips up out of a coloured haze and flies towards you. */
    GLASS(2_700, 2_200),
    /** No animation. */
    NONE(0, 0),
    ;

    val title: String get() = when (this) {
        LINE -> tr("Линия", "Line")
        HEARTBEAT -> tr("Сърцебиене", "Heartbeat")
        STOPWATCH -> tr("Хронометър", "Stopwatch")
        GLASS -> tr("Стъкло", "Glass")
        NONE -> tr("Без анимация", "None")
    }
}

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

        val PRESETS: List<IntervalProgram> get() = listOf(
            IntervalProgram("tabata", trPlain("Табата", "Tabata"), workSec = 20, restSec = 10, rounds = 8),
            IntervalProgram("rope-1-30", trPlain("Въже 1 мин / 30 с", "Rope 1 min / 30 s"), workSec = 60, restSec = 30, rounds = 10),
            IntervalProgram("box", trPlain("Боксови рундове", "Boxing rounds"), workSec = 180, restSec = 60, rounds = 5),
            IntervalProgram("run-2-1", trPlain("Интервално бягане", "Interval run"), workSec = 120, restSec = 60, rounds = 6, warmupSec = 300, cooldownSec = 300),
        )

        fun custom(workSec: Int, restSec: Int, rounds: Int, warmupSec: Int = 0, cooldownSec: Int = 0) =
            IntervalProgram(CUSTOM_ID, trPlain("Моя програма", "My program"), workSec, restSec, rounds, warmupSec, cooldownSec)

        /** Every name a program has had in either language, to show saved workouts in the current one. */
        private val NAMES = mapOf(
            "tabata" to ("Табата" to "Tabata"),
            "rope-1-30" to ("Въже 1 мин / 30 с" to "Rope 1 min / 30 s"),
            "box" to ("Боксови рундове" to "Boxing rounds"),
            "run-2-1" to ("Интервално бягане" to "Interval run"),
            CUSTOM_ID to ("Моя програма" to "My program"),
        )

        /** A program name saved with a workout, in the current language. */
        fun displayName(saved: String): String {
            val plain = saved.replace('\u00A0', ' ')
            val pair = NAMES.values.firstOrNull { it.first == plain || it.second == plain } ?: return saved
            return tr(pair.first, pair.second)
        }
    }
}

enum class PhaseKind { WARMUP, WORK, REST, COOLDOWN }

data class Phase(val kind: PhaseKind, val round: Int, val startMs: Long, val durationMs: Long) {
    val endMs: Long get() = startMs + durationMs
}

/** A recorded split: every kilometre automatically, or a lap when the user taps "Lap". */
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
