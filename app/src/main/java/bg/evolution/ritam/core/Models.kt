package bg.evolution.ritam.core

/** What kind of workout is being done; decides which sensors run and what is announced. */
enum class ActivityType(
    val usesGps: Boolean,
    val countsSteps: Boolean,
    val countsJumps: Boolean,
) {
    RUN(usesGps = true, countsSteps = true, countsJumps = false),
    WALK(usesGps = true, countsSteps = true, countsJumps = false),
    /** Riding a bicycle, with the numbers of a Bosch e-bike when one is connected ([bg.evolution.ritam.sensors.BikeLink]). */
    BIKE(usesGps = true, countsSteps = false, countsJumps = false),
    ROPE(usesGps = false, countsSteps = false, countsJumps = true),
    FREE(usesGps = false, countsSteps = false, countsJumps = false),
    /** Breathing exercises ([BreathPattern]): breathing in, holding and breathing out, timed. */
    BREATH(usesGps = false, countsSteps = false, countsJumps = false),
    /** Alexander Lowen's bioenergetic exercises ([BioSession]): poses held for a time, with the voice telling how. */
    BIO(usesGps = false, countsSteps = false, countsJumps = false),
    ;

    val title: String get() = when (this) {
        RUN -> tr("Бягане", "Run")
        WALK -> tr("Ходене", "Walk")
        BIKE -> tr("Велосипед", "Bike")
        ROPE -> tr("Въже", "Jump rope")
        FREE -> tr("Хронометър", "Stopwatch")
        BREATH -> tr("Дишане", "Breathing")
        BIO -> tr("Биоенергетика", "Bioenergetics")
    }

    val subtitle: String get() = when (this) {
        RUN -> tr("GPS, темпо, крачки", "GPS, pace, steps")
        WALK -> tr("GPS, крачки", "GPS, steps")
        BIKE -> tr("Скорост, мощност, батерия", "Speed, power, battery")
        ROPE -> tr("Интервали, скокове", "Intervals, jumps")
        FREE -> tr("Всякакъв спорт", "Any workout")
        BREATH -> tr("4-7-8, кутия, дренаж", "4-7-8, box, drainage")
        BIO -> tr("Лъкът и още, по Лоуен", "Lowen’s bow and more")
    }

    /** Whether how fast it goes is told as minutes per kilometre. */
    val byPace: Boolean get() = this == RUN || this == WALK

    /** Whether how fast it goes is told as kilometres per hour. */
    val bySpeed: Boolean get() = this == BIKE

    /** The distances to be told at, 0 for never. */
    val distanceSteps: List<Int> get() = if (bySpeed) RIDE_STEPS else DISTANCE_STEPS

    /** What the two interval phases are called for this activity. */
    val workLabel: String get() = if (usesGps) tr("Бързо", "Fast") else tr("Работа", "Work")
    val restLabel: String get() = if (usesGps) tr("Бавно", "Easy") else tr("Почивка", "Rest")
}

enum class ThemeMode { SYSTEM, LIGHT, DARK, BLACK }

/**
 * The coach's voices. The Bulgarian ones are recordings kept in the app (see
 * bg.evolution.ritam.voice.VoiceBank), so they speak at once and offline; the English ones are
 * voices of the phone's speech engine.
 */
enum class VoicePreset(
    val lang: Lang,
    val male: Boolean,
    /** The file with the voice's recordings, for the Bulgarian voices. */
    val recordings: String? = null,
) {
    IVA(Lang.BG, male = false, recordings = "iva"),
    VIKTORIA(Lang.BG, male = false, recordings = "viktoria"),
    RAYA(Lang.BG, male = false, recordings = "raya"),
    BORIS(Lang.BG, male = true, recordings = "boris"),
    KALOYAN(Lang.BG, male = true, recordings = "kaloyan"),
    MARTIN(Lang.BG, male = true, recordings = "martin"),
    MARIA(Lang.EN, male = false),
    ELENA(Lang.EN, male = false),
    PETAR(Lang.EN, male = true),
    GEORGI(Lang.EN, male = true),
    ;

    val title: String get() = when (this) {
        IVA -> tr("Ива", "Iva")
        VIKTORIA -> tr("Виктория", "Viktoria")
        RAYA -> tr("Рая", "Raya")
        BORIS -> tr("Борис", "Boris")
        KALOYAN -> tr("Калоян", "Kaloyan")
        MARTIN -> tr("Мартин", "Martin")
        MARIA -> tr("Мария", "Maria")
        ELENA -> tr("Елена", "Elena")
        PETAR -> tr("Петър", "Peter")
        GEORGI -> tr("Георги", "George")
    }

    val description: String get() = when (this) {
        IVA -> tr("Среден", "Medium")
        VIKTORIA -> tr("Спокоен", "Calm")
        RAYA -> tr("Енергичен", "Bright")
        BORIS -> tr("Дълбок", "Deep")
        KALOYAN -> tr("Мек", "Soft")
        MARTIN -> tr("Висок", "High")
        MARIA -> tr("Спокоен", "Calm")
        ELENA -> tr("Енергичен", "Bright")
        PETAR -> tr("Ясен", "Clear")
        GEORGI -> tr("Дълбок", "Deep")
    }

    /** This voice in [lang]: a voice of the other language becomes the one most like it. */
    fun inLang(lang: Lang): VoicePreset = if (this.lang == lang) this else when (this) {
        IVA, VIKTORIA -> MARIA
        RAYA -> ELENA
        BORIS -> GEORGI
        KALOYAN, MARTIN -> PETAR
        MARIA -> IVA
        ELENA -> RAYA
        PETAR -> KALOYAN
        GEORGI -> BORIS
    }

    companion object {
        /** The voices offered in [lang], women on the left and men on the right. */
        fun choices(lang: Lang): List<VoicePreset> =
            if (lang == Lang.BG) listOf(IVA, BORIS, VIKTORIA, KALOYAN, RAYA, MARTIN) else listOf(MARIA, PETAR, ELENA, GEORGI)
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

/** The same on a bike, where a kilometre is over in no time. */
val RIDE_STEPS = listOf(0, 1000, 2000, 5000, 10_000)

/** Choices for "tell me every … jumps" (0 = off). */
val JUMP_STEPS = listOf(0, 50, 100, 200, 500)

/** How often the voice speaks during one kind of workout. */
data class AnnounceSettings(
    val timeEverySec: Int = 60,
    val distanceEveryM: Int = 0,
    val jumpsEvery: Int = 0,
    /** Target pace in seconds per km for running and walking (0 = no target); a bike has none. */
    val targetPaceSec: Int = 0,
) {
    companion object {
        fun defaultFor(type: ActivityType) = when (type) {
            ActivityType.RUN -> AnnounceSettings(timeEverySec = 0, distanceEveryM = 1000)
            ActivityType.WALK -> AnnounceSettings(timeEverySec = 0, distanceEveryM = 1000)
            ActivityType.BIKE -> AnnounceSettings(timeEverySec = 0, distanceEveryM = 5000)
            ActivityType.ROPE -> AnnounceSettings(timeEverySec = 60, jumpsEvery = 0)
            ActivityType.FREE -> AnnounceSettings(timeEverySec = 60)
            ActivityType.BREATH -> AnnounceSettings(timeEverySec = 0)
            ActivityType.BIO -> AnnounceSettings(timeEverySec = 30)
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
            IntervalProgram("bike-3-2", trPlain("Интервално каране", "Interval ride"), workSec = 180, restSec = 120, rounds = 6, warmupSec = 600, cooldownSec = 300),
        )

        /** The programs that make sense for [type]: running intervals are for the legs, not for the bike, and the other way round. */
        fun presetsFor(type: ActivityType): List<IntervalProgram> = PRESETS.filter { it.id != if (type == ActivityType.BIKE) "run-2-1" else "bike-3-2" }

        /** The program an activity has until another one is chosen. */
        fun defaultFor(type: ActivityType): String = when {
            type == ActivityType.BIKE -> "bike-3-2"
            type.usesGps -> "run-2-1"
            else -> "rope-1-30"
        }

        fun custom(workSec: Int, restSec: Int, rounds: Int, warmupSec: Int = 0, cooldownSec: Int = 0) =
            IntervalProgram(CUSTOM_ID, trPlain("Моя програма", "My program"), workSec, restSec, rounds, warmupSec, cooldownSec)

        /** Every name a program has had in either language, to show saved workouts in the current one. */
        private val NAMES = mapOf(
            "tabata" to ("Табата" to "Tabata"),
            "rope-1-30" to ("Въже 1 мин / 30 с" to "Rope 1 min / 30 s"),
            "box" to ("Боксови рундове" to "Boxing rounds"),
            "run-2-1" to ("Интервално бягане" to "Interval run"),
            "bike-3-2" to ("Интервално каране" to "Interval ride"),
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

enum class PhaseKind(
    /** A phase of a breathing exercise rather than of an interval workout. */
    val breath: Boolean = false,
    /** A phase of the bioenergetic exercises. */
    val pose: Boolean = false,
) {
    WARMUP, WORK, REST, COOLDOWN,
    /** Breathing out fully once, before the cycles (4-7-8). */
    CLEANSE(breath = true),
    INHALE(breath = true),
    /** Holding the breath with the lungs full. */
    HOLD_IN(breath = true),
    EXHALE(breath = true),
    /** Holding with the lungs empty. */
    HOLD_OUT(breath = true),
    /** Getting into a pose. */
    POSE_READY(pose = true),
    /** Holding it, or moving in it. */
    POSE_HOLD(pose = true),
    /** Standing for a moment after the last one. */
    POSE_REST(pose = true),
}

/** What the screen says during a breathing phase. */
val PhaseKind.breathTitle: String get() = when (this) {
    PhaseKind.CLEANSE -> tr("Издишай докрай", "Breathe out fully")
    PhaseKind.INHALE -> tr("Вдишай", "Breathe in")
    PhaseKind.HOLD_IN, PhaseKind.HOLD_OUT -> tr("Задръж", "Hold")
    PhaseKind.EXHALE -> tr("Издишай", "Breathe out")
    else -> ""
}

/**
 * How to do it, under [breathTitle]: for 4-7-8 as Dr. Weil teaches it, for autogenic drainage by its [part].
 * The voice says both ([SpeechPhrases.breath]).
 */
fun PhaseKind.breathHow(technique: BreathTechnique, part: DrainPart? = null): String? = when {
    part != null -> when (this) {
        PhaseKind.INHALE -> part.howIn
        PhaseKind.EXHALE -> part.howOut
        else -> null
    }
    technique != BreathTechnique.RELAX -> null
    this == PhaseKind.CLEANSE -> tr("през устата", "through the mouth")
    this == PhaseKind.INHALE -> tr("тихо, през носа", "quietly, through the nose")
    this == PhaseKind.HOLD_IN -> tr("без да дишаш", "don’t breathe")
    this == PhaseKind.EXHALE -> tr("през устата, с леко свити устни", "through the mouth, lips slightly pursed")
    else -> null
}

/** The breathing exercises. */
enum class BreathTechnique(val key: String) {
    /**
     * Dr. Andrew Weil's 4-7-8: breathe out fully through the mouth, then cycles of breathing in
     * through the nose for 4 s, holding for 7 and breathing out through the mouth for 8.
     */
    RELAX("478"),
    /** Box breathing: in, hold, out, hold, all the same length, like the sides of a square. */
    BOX("box"),
    /** Autogenic drainage: five kinds of breaths one after another ([DrainPart]), to clear the airways. */
    DRAIN("ad"),
    /** In, hold, out, hold, each as long as the user wants. */
    OWN("own"),
    ;

    val title: String get() = when (this) {
        RELAX -> "4-7-8"
        BOX -> tr("Кутия", "Box")
        DRAIN -> tr("Дренаж", "Drainage")
        OWN -> tr("Свое", "Your own")
    }
}

/**
 * The parts of autogenic drainage in their order: how many [breaths] each has, whether the breath
 * is held, how full the lungs get (0..1), and whether it is one of the big breaths, which take a second longer.
 */
enum class DrainPart(val breaths: Int, val holds: Boolean, val fill: Float, val big: Boolean) {
    CANDLE(2, holds = false, fill = 0.6f, big = false),
    DEEP(1, holds = false, fill = 1f, big = true),
    LIGHT(3, holds = true, fill = 0.35f, big = false),
    MEDIUM(3, holds = true, fill = 0.65f, big = false),
    HUFF(1, holds = true, fill = 1f, big = true),
    ;

    val title: String get() = when (this) {
        CANDLE -> tr("Свещ", "Candle")
        DEEP -> tr("Дълбоко", "Deep")
        LIGHT -> tr("Малко въздух", "A little air")
        MEDIUM -> tr("Средно въздух", "Medium breath")
        HUFF -> "HUFF"
    }

    /** What follows "Вдишай" and "Издишай". */
    val howIn: String get() = when (this) {
        CANDLE -> tr("през носа", "through the nose")
        DEEP -> tr("дълбоко", "deeply")
        LIGHT -> tr("леко, през носа", "lightly, through the nose")
        MEDIUM -> tr("нормално", "normally")
        HUFF -> tr("колкото можеш", "as much as you can")
    }
    val howOut: String get() = when (this) {
        CANDLE -> tr("през устата, все едно духаш свещ", "through the mouth, as if blowing out a candle")
        DEEP -> tr("докрай, колкото можеш", "all the way, as far as you can")
        LIGHT, MEDIUM -> tr("силно, но не с всичка сила", "hard, but not with all your strength")
        HUFF -> tr("целия въздух, все едно замъгляваш огледало", "all the air, as if fogging a mirror")
    }

    companion object {
        /** The breaths of the whole exercise, done once. */
        val BREATHS = entries.sumOf { it.breaths }
    }
}

/** How the breathing exercise is guided: spoken words, soft tones, or neither (vibration only). */
enum class BreathCue { VOICE, TONES, SILENT }

/**
 * A breathing exercise: [cycles] times in, hold, out, hold (a hold of 0 is left out), after
 * breathing out fully once for [cleanseSec] (0 = not).
 *
 * Autogenic drainage goes through all of [DrainPart] [cycles] times. The seconds are those of its
 * smaller breaths; the big ones take [BIG_SEC] longer, in and out.
 */
data class BreathPattern(
    val technique: BreathTechnique,
    val inhaleSec: Int,
    val holdInSec: Int,
    val exhaleSec: Int,
    val holdOutSec: Int,
    val cycles: Int,
    val cleanseSec: Int = 0,
) {
    private val drain: Boolean get() = technique == BreathTechnique.DRAIN
    val cycleSec: Int get() = if (drain) DrainPart.entries.sumOf { p -> p.breaths * breathSec(p) } else inhaleSec + holdInSec + exhaleSec + holdOutSec
    val totalSec: Int get() = cleanseSec + cycles * cycleSec

    /** What is counted while it goes on: cycles, or with autogenic drainage every breath. */
    val rounds: Int get() = if (drain) cycles * DrainPart.BREATHS else cycles

    private fun more(p: DrainPart) = if (p.big) BIG_SEC else 0
    private fun breathSec(p: DrainPart) = inhaleSec + exhaleSec + 2 * more(p) + if (p.holds) holdInSec else 0

    /** What the screen calls it: "4-7-8", "Автогенен дренаж". */
    val label: String get() = if (drain) displayName(saved) else counts

    /** The counts as people write them: "4-7-8", "4-4-4-4", "4-2-6-0". */
    val counts: String get() = when (technique) {
        BreathTechnique.RELAX, BreathTechnique.DRAIN -> listOf(inhaleSec, holdInSec, exhaleSec)
        else -> listOf(inhaleSec, holdInSec, exhaleSec, holdOutSec)
    }.joinToString("-")

    /** What a finished exercise is saved as, in any language: "478:4-7-8". */
    val saved: String get() = "${technique.key}:$counts"

    /** The phases in order, with their start time on the exercise clock. */
    fun phases(): List<Phase> {
        val out = ArrayList<Phase>(rounds * 4 + 1)
        var t = 0L
        fun add(kind: PhaseKind, round: Int, sec: Int, part: DrainPart? = null) {
            if (sec <= 0) return
            out += Phase(kind, round, t, sec * 1000L, part = part)
            t += sec * 1000L
        }
        if (drain) {
            var breath = 0
            repeat(cycles) {
                for (p in DrainPart.entries) repeat(p.breaths) {
                    breath++
                    add(PhaseKind.INHALE, breath, inhaleSec + more(p), p)
                    if (p.holds) add(PhaseKind.HOLD_IN, breath, holdInSec, p)
                    add(PhaseKind.EXHALE, breath, exhaleSec + more(p), p)
                }
            }
            return out
        }
        add(PhaseKind.CLEANSE, 0, cleanseSec)
        for (c in 1..cycles) {
            add(PhaseKind.INHALE, c, inhaleSec)
            add(PhaseKind.HOLD_IN, c, holdInSec)
            add(PhaseKind.EXHALE, c, exhaleSec)
            add(PhaseKind.HOLD_OUT, c, holdOutSec)
        }
        return out
    }

    /** Every cue the voice says in this exercise, so it can have them ready. */
    fun cues(): List<String> = phases().map { Phrases.breath(it.kind, technique, it.part) }.distinct()

    companion object {
        /** Dr. Weil advises 4 cycles at first and no more than 8 even after a month. */
        const val RELAX_MAX_CYCLES = 8
        const val MAX_CYCLES = 99
        const val MAX_PHASE_SEC = 30
        /** Autogenic drainage is tiring: a few times over is plenty. */
        const val DRAIN_MAX_CYCLES = 5
        private const val BIG_SEC = 1

        fun relax(cycles: Int = 4, cleanseSec: Int = 4) =
            BreathPattern(BreathTechnique.RELAX, 4, 7, 8, 0, cycles.coerceIn(1, RELAX_MAX_CYCLES), cleanseSec.coerceIn(0, 10))

        fun box(sideSec: Int = 4, cycles: Int = 10): BreathPattern {
            val side = sideSec.coerceIn(2, MAX_PHASE_SEC)
            return BreathPattern(BreathTechnique.BOX, side, side, side, side, cycles.coerceIn(1, MAX_CYCLES))
        }

        fun drain(inhaleSec: Int = 4, holdSec: Int = 3, exhaleSec: Int = 6, cycles: Int = 1) = BreathPattern(
            BreathTechnique.DRAIN, inhaleSec.coerceIn(2, 10), holdSec.coerceIn(1, 10), exhaleSec.coerceIn(3, 15), 0, cycles.coerceIn(1, DRAIN_MAX_CYCLES),
        )

        /** Whether what is saved as [saved] counts single breaths, not cycles. */
        fun countsBreaths(saved: String?): Boolean = saved?.substringBefore(':') == BreathTechnique.DRAIN.key

        fun own(inhaleSec: Int = 4, holdInSec: Int = 2, exhaleSec: Int = 6, holdOutSec: Int = 2, cycles: Int = 10) = BreathPattern(
            BreathTechnique.OWN,
            inhaleSec.coerceIn(1, MAX_PHASE_SEC), holdInSec.coerceIn(0, MAX_PHASE_SEC),
            exhaleSec.coerceIn(1, MAX_PHASE_SEC), holdOutSec.coerceIn(0, MAX_PHASE_SEC),
            cycles.coerceIn(1, MAX_CYCLES),
        )

        /** A saved exercise ("box:4-4-4-4") as a title in the current language. */
        fun displayName(saved: String): String {
            val key = saved.substringBefore(':')
            val counts = saved.substringAfter(':', "")
            return when (BreathTechnique.entries.firstOrNull { it.key == key }) {
                BreathTechnique.RELAX -> tr("Дишане 4-7-8", "4-7-8 breathing")
                BreathTechnique.BOX -> tr("Кутия $counts", "Box $counts")
                BreathTechnique.DRAIN -> tr("Автогенен дренаж", "Autogenic drainage")
                BreathTechnique.OWN -> tr("Дишане $counts", "Breathing $counts")
                null -> saved
            }
        }
    }
}

/** The title of what a saved workout followed: an interval program, a breathing exercise or a series of poses. */
fun programTitle(activity: ActivityType, saved: String): String = when (activity) {
    ActivityType.BREATH -> BreathPattern.displayName(saved)
    ActivityType.BIO -> BioSession.displayName(saved)
    else -> IntervalProgram.displayName(saved)
}

data class Phase(
    val kind: PhaseKind, val round: Int, val startMs: Long, val durationMs: Long,
    /** For the bioenergetic exercises: which one, and on which leg. */
    val pose: Pose? = null, val side: Side? = null,
    /** Ended by hand well before its time. */
    val cut: Boolean = false,
    /** For autogenic drainage: which part of it. */
    val part: DrainPart? = null,
) {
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

enum class SplitKind {
    KILOMETER, LAP,
    /** What the stopwatch had counted when it was set back to zero. */
    COUNT,
}
