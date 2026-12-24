package bg.evolution.ritam.core

/** The leg that carries the weight. */
enum class Side { LEFT, RIGHT }

/**
 * The bioenergetic exercises of Alexander Lowen, in the order they are done: first on the feet,
 * from the lightest to the bow with its forward bend, then lying down.
 *
 * Positions and times follow "The Way to Vibrant Health" (A. and L. Lowen, 1977) and therapists
 * who teach from it: the bow and the forward bend are held for about a minute, and longer with
 * practice.
 */
enum class Pose(
    val key: String,
    /** How long it is held at first, in seconds; for [sides], each side. */
    val defaultSec: Int,
    val lying: Boolean = false,
    /** Something is done all the time, rather than holding still. */
    val moving: Boolean = false,
    /** Done on one leg, then on the other. */
    val sides: Boolean = false,
    /** Time to do what each of [PosePhrases.steps] says, after it is said, in ms. */
    internal val doMs: List<Int>,
) {
    STANCE("stance", 60, doMs = listOf(2_500, 1_200, 2_000, 1_500)),
    SHAKE("shake", 60, moving = true, doMs = listOf(1_000, 800, 1_200)),
    HIPS("hips", 60, moving = true, doMs = listOf(2_000, 2_000, 600)),
    ONE_LEG("leg", 45, sides = true, doMs = listOf(2_500, 1_500, 1_500)),
    /** "The bow", or arch: fists in the small of the back, hips forward, shoulders over the heels. */
    BOW("bow", 60, doMs = listOf(2_000, 1_500, 2_000, 2_000, 2_500)),
    /** The grounding bend that always follows the bow, to let the back go. */
    BEND("bend", 60, doMs = listOf(2_000, 3_000, 2_500, 1_200)),
    KICK("kick", 60, lying = true, moving = true, doMs = listOf(7_000, 1_000)),
    LEGS_UP("up", 120, lying = true, doMs = listOf(6_000, 3_000, 1_500)),
    ;

    val title: String get() = when (this) {
        STANCE -> tr("Основна стойка", "Basic stance")
        SHAKE -> tr("Разтърсване", "Shaking loose")
        HIPS -> tr("Кръгове с таза", "Hip circles")
        ONE_LEG -> tr("На един крак", "On one leg")
        BOW -> tr("Лък", "The bow")
        BEND -> tr("Наклон напред", "Forward bend")
        KICK -> tr("Ритане", "Kicking")
        LEGS_UP -> tr("Крака нагоре", "Legs up")
    }

    /** What it is for and what to expect. */
    val about: String get() = when (this) {
        STANCE -> tr("Краката те носят, а коленете са меки. Оттук тръгват всички останали.", "Your legs carry you and your knees stay soft. All the others start from here.")
        SHAKE -> tr("Разхлабва ставите и раменете, преди да натовариш краката.", "Loosens the joints and shoulders before the legs have to work.")
        HIPS -> tr("Отпуска кръста и таза. По средата сменяш посоката.", "Frees the lower back and the pelvis. You change direction halfway.")
        ONE_LEG -> tr("Кракът се уморява и може да затрепери. После усещаш пода по-ясно.", "The leg gets tired and may start to tremble. Afterwards you feel the floor more clearly.")
        BOW -> tr(
            "Тялото е опънато като лък от петите до раменете, а дъхът слиза към корема. След лъка винаги идва наклонът напред.",
            "The body is drawn like a bow from the heels to the shoulders, and the breath goes down into the belly. The forward bend always follows.",
        )
        BEND -> tr(
            "Отпуска гърба след лъка и „заземява“: тежестта слиза в краката. Често точно тук идва трептенето.",
            "Lets the back go after the bow and “grounds” you: the weight sinks into the legs. This is often where the trembling comes.",
        )
        KICK -> tr("Раздвижва краката и дишането. Прави го на легло или на дебел дюшек.", "Gets the legs and the breath going. Do it on a bed or a thick mattress.")
        LEGS_UP -> tr("Докато държиш петите нагоре, краката често започват да треперят сами.", "While you hold your heels up, the legs often start to tremble by themselves.")
    }

    companion object {
        const val MIN_SEC = 15
        const val MAX_SEC = 15 * 60

        fun of(key: String): Pose? = entries.firstOrNull { it.key == key }

        /** Steps of 15 s in the first two minutes, then of half a minute, then of a minute. */
        fun longer(sec: Int) = (sec + if (sec < 120) 15 else if (sec < 300) 30 else 60).coerceAtMost(MAX_SEC)
        fun shorter(sec: Int) = (sec - if (sec <= 120) 15 else if (sec <= 300) 30 else 60).coerceAtLeast(MIN_SEC)
    }
}

/** Which exercises are done one after another. */
enum class BioSeries(val key: String, val poses: List<Pose>) {
    BOW("bow", listOf(Pose.BOW, Pose.BEND)),
    SHORT("short", listOf(Pose.STANCE, Pose.SHAKE, Pose.BOW, Pose.BEND)),
    FULL("full", Pose.entries),
    /** Whatever the user has picked. */
    OWN("own", listOf(Pose.STANCE, Pose.BOW, Pose.BEND)),
    ;

    /** In the row of choices. */
    val label: String get() = when (this) {
        BOW -> tr("Лък", "Bow")
        SHORT -> tr("Кратка", "Short")
        FULL -> tr("Пълна", "Full")
        OWN -> tr("Своя", "Own")
    }

    val title: String get() = when (this) {
        BOW -> tr("Лък и наклон", "Bow and bend")
        SHORT -> tr("Кратка серия", "Short series")
        FULL -> tr("Пълна серия", "Full series")
        OWN -> tr("Своя серия", "Your own series")
    }

    val about: String get() = when (this) {
        BOW -> tr("Двете най-известни упражнения на Лоуен: лъкът и наклонът напред, който го освобождава.", "Lowen’s two best-known exercises: the bow, and the forward bend that releases it.")
        SHORT -> tr("Стъпваш, разтърсваш се, после лък и наклон. За всеки ден.", "Find your feet, shake loose, then the bow and the bend. For every day.")
        FULL -> tr("Всички упражнения подред: пет прави, наклонът напред и две легнали.", "All the exercises in order: five standing, the forward bend and two lying down.")
        OWN -> tr("Избери кои упражнения да правиш. Редът се подрежда сам.", "Pick the exercises you want. They put themselves in order.")
    }

    companion object {
        /** [picked] in the right order; the forward bend always follows the bow. */
        fun ordered(picked: Set<Pose>): List<Pose> {
            val all = picked.ifEmpty { setOf(Pose.BOW) }
            return Pose.entries.filter { it in all || (it == Pose.BEND && Pose.BOW in all) }
        }
    }
}

/** How much the voice says: every step and reminder, only what comes and how long, or no words at all. */
enum class BioGuide { FULL, BRIEF, TONES }

data class PoseStep(val pose: Pose, val holdSec: Int)

/** Something said or sounded at a moment of a phase. */
data class Cue(
    /** From the beginning of the phase. */
    val atMs: Long,
    val text: String,
    /** How long it takes to say, about. */
    val lengthMs: Long = 0,
    /** Which of [PosePhrases.steps] it is, so the figure on the screen moves along with the voice. */
    val step: Int? = null,
    /** A reminder that stays on the screen until the next one. */
    val reminder: Boolean = false,
    /** Said at once, over anything still being said. */
    val now: Boolean = false,
    /** Also worth a tone when there are no words. */
    val tone: Boolean = false,
)

/**
 * A session of bioenergetic exercises: [poses] one after another, [rounds] times. Before each one
 * there is time to get into it, as long as the voice needs to explain it, and at the end a moment
 * to stand and feel.
 */
data class BioSession(
    val series: BioSeries,
    val poses: List<PoseStep>,
    val rounds: Int = 1,
    val guide: BioGuide = BioGuide.FULL,
    /** At least this long to get into a pose, in seconds. */
    val readySec: Int = 10,
    /** The time held so far is said every so many seconds (0 = never). */
    val everySec: Int = 30,
    /** The pace of the voice chosen in Settings: a slow one needs more time. */
    val rate: Float = 1f,
) {
    /** Every pose of every round, in order. */
    val steps: List<PoseStep> = List(rounds) { poses }.flatten()

    val title: String get() = series.title + if (rounds > 1) " × $rounds" else ""

    val totalSec: Int get() = (phases().last().endMs / 1000).toInt()

    /** The phases in order; their round is the number of the pose, from 1. */
    fun phases(): List<Phase> {
        val out = ArrayList<Phase>(steps.size * 3 + 1)
        var t = 0L
        fun add(kind: PhaseKind, number: Int, ms: Long, pose: Pose, side: Side?) {
            out += Phase(kind, number, t, ms, pose, side)
            t += ms
        }
        steps.forEachIndexed { i, s ->
            for (side in if (s.pose.sides) Side.entries else listOf(null)) {
                add(PhaseKind.POSE_READY, i + 1, readyMs(i, side), s.pose, side)
                add(PhaseKind.POSE_HOLD, i + 1, s.holdSec * 1000L, s.pose, side)
            }
        }
        add(PhaseKind.POSE_REST, 0, restMs(), steps.last().pose, null)
        return out
    }

    /** Everything said and sounded in [phase], which may have been made longer or shorter since. */
    fun cues(phase: Phase): List<Cue> = when (phase.kind) {
        PhaseKind.POSE_READY -> ready(phase.round - 1, phase.side)
        PhaseKind.POSE_HOLD -> hold(phase)
        PhaseKind.POSE_REST -> rest()
        else -> emptyList()
    }

    private class Line(val text: String, val pauseMs: Int, val step: Int? = null)

    /** Lines one after another, each with time to do what it says. */
    private fun script(lines: List<Line>): List<Cue> {
        var t = 0L
        return lines.mapIndexed { i, l ->
            val length = speechMs(l.text, rate)
            Cue(t, l.text, length, l.step, now = i == 0).also { t += length + l.pauseMs }
        }
    }

    private fun lengthMs(lines: List<Line>): Long = lines.sumOf { speechMs(it.text, rate) + it.pauseMs }

    private fun leaving(before: Pose, lyingNext: Boolean) = buildList {
        add(Line(PoseTalk.leave(before), if (before == Pose.BEND) 3_500 else 1_800))
        if (before.lying && !lyingNext) add(Line(PoseTalk.turnOver, 6_000))
    }

    private fun readyLines(i: Int, side: Side?): List<Line> {
        val pose = steps[i].pose
        if (side == Side.RIGHT) return buildList {
            add(Line(PoseTalk.otherLeg, 1_500))
            if (guide == BioGuide.FULL) PoseTalk.steps(pose, side).forEachIndexed { k, s -> add(Line(s, 1_200, k)) }
        }
        val before = steps.getOrNull(i - 1)?.pose
        return buildList {
            if (before != null) addAll(leaving(before, pose.lying))
            add(Line(PoseTalk.name(pose), 500))
            // How to do it is told once in a session.
            if (guide == BioGuide.FULL && steps.take(i).none { it.pose == pose }) {
                PoseTalk.steps(pose, side).forEachIndexed { k, s ->
                    if (!(k == 0 && pose.lying && before?.lying == true)) add(Line(s, pose.doMs[k], k))
                }
            }
        }
    }

    private fun ready(i: Int, side: Side?): List<Cue> = if (guide == BioGuide.TONES) emptyList() else script(readyLines(i, side))

    private fun readyMs(i: Int, side: Side?): Long {
        val pose = steps[i].pose
        val before = steps.getOrNull(i - 1)?.pose
        // Getting down on the floor or up from it takes longer.
        val least = if (side == Side.RIGHT) minOf(readySec, 6) else readySec + if ((before?.lying ?: false) != pose.lying) 5 else 0
        val said = if (guide == BioGuide.TONES) 0 else lengthMs(readyLines(i, side))
        return wholeSeconds(maxOf(least * 1000L, said + 700))
    }

    private fun hold(phase: Phase): List<Cue> {
        val pose = phase.pose ?: return emptyList()
        val d = phase.durationMs
        val out = ArrayList<Cue>()
        /** Adds it if nothing else is being said then. */
        fun add(at: Long, text: String, reminder: Boolean = false, now: Boolean = false, tone: Boolean = false): Boolean {
            val length = speechMs(text, rate)
            if (at + length > d - 1_500 && !now) return false
            if (out.any { at < it.atMs + it.lengthMs + GAP_MS && it.atMs < at + length + GAP_MS }) return false
            out += Cue(at, text, length, reminder = reminder, now = now, tone = tone)
            return true
        }
        add(0, PoseTalk.hold(pose, d), now = true)
        if (pose == Pose.HIPS && d >= 20_000) add(d / 2, PoseTalk.half(pose), tone = true)
        val last = d - 10_000
        if (d >= 25_000) add(last, PoseTalk.tenLeft, tone = true)
        if (everySec > 0) for (t in everySec * 1000L until d step everySec * 1000L) add(t, Phrases.elapsed(t), tone = true)
        if (pose != Pose.HIPS && d >= 40_000 && out.none { it.atMs in d / 2 - 8_000..d / 2 + 8_000 }) add(d / 2, PoseTalk.half(pose))
        if (guide == BioGuide.FULL) {
            val said = PoseTalk.reminders(pose)
            val end = if (d >= 25_000) last else d
            var n = 0
            var t = 11_000L
            while (t < end) {
                if (add(t, said[n % said.size], reminder = true)) {
                    n++
                    // Often in the first minute, then less and less in the way.
                    t += if (t < 60_000) 20_000 else 45_000
                } else {
                    t += 500
                }
            }
            out.removeAll { it.reminder && it.atMs + it.lengthMs > end }
        }
        return out.sortedBy { it.atMs }
    }

    private fun restLines(): List<Line> {
        val pose = steps.last().pose
        val full = guide == BioGuide.FULL
        return buildList {
            add(Line(PoseTalk.leave(pose), if (pose == Pose.BEND) 4_000 else 2_000))
            if (pose.lying) {
                if (full) add(Line(PoseTalk.rest, 12_000))
                add(Line(PoseTalk.turnOver, 7_000))
            }
            if (full) add(Line(PoseTalk.feel, 7_000))
        }
    }

    private fun rest(): List<Cue> = if (guide == BioGuide.TONES) emptyList() else script(restLines())

    private fun restMs(): Long {
        val least = if (steps.last().pose.lying) 20_000L else 10_000L
        return wholeSeconds(maxOf(least, if (guide == BioGuide.TONES) 0 else lengthMs(restLines())))
    }

    /** The pose before the one of [phase]; null at the beginning and for the second leg. */
    fun before(phase: Phase): Pose? = if (phase.side == Side.RIGHT) null else steps.getOrNull(phase.round - 2)?.pose

    /** When to get up from the floor before the next pose, from the start of [phase]; null when there is no need. */
    fun turnOverAt(phase: Phase): Long? {
        val before = before(phase)?.takeIf { it.lying && phase.pose?.lying == false } ?: return null
        return if (guide == BioGuide.TONES) 1_800 else speechMs(PoseTalk.leave(before), rate) + 1_800
    }

    /**
     * When each step of getting into the pose begins, from the start of [phase]: as the voice says
     * it, or, without words for them, one after another in the time there is.
     */
    fun stepTimes(phase: Phase): List<Long> {
        val pose = phase.pose ?: return emptyList()
        val count = PoseTalk.steps(pose, phase.side).size
        val cues = ready(phase.round - 1, phase.side)
        val told = cues.filter { it.step != null }
        // The one that isn't said (lying down when already lying) goes with the next.
        if (told.isNotEmpty()) return List(count) { i -> told.first { it.step!! >= i }.atMs }
        val from = when {
            cues.isNotEmpty() -> cues.last().atMs
            before(phase) == null -> 0
            else -> if (turnOverAt(phase) != null) 6_000 else 2_500
        }.coerceAtMost(phase.durationMs / 2)
        return List(count) { i -> from + (phase.durationMs - from) * i / count }
    }

    /** Which step of getting into the pose is on, [ms] into [phase]; -1 while the last pose is being left. */
    fun stepAt(phase: Phase, ms: Long): Int = stepTimes(phase).indexOfLast { it <= ms }

    /** What the screen says under the figure, [ms] into [phase]. */
    fun caption(phase: Phase, ms: Long): String {
        val pose = phase.pose ?: return ""
        return when (phase.kind) {
            PhaseKind.POSE_READY -> {
                val step = stepAt(phase, ms)
                val before = before(phase)
                when {
                    step >= 0 -> PoseTalk.steps(pose, phase.side)[step]
                    phase.side == Side.RIGHT -> PoseTalk.otherLeg
                    before == null -> PoseTalk.steps(pose, phase.side).first()
                    ms >= (turnOverAt(phase) ?: Long.MAX_VALUE) -> PoseTalk.turnOver
                    else -> PoseTalk.leave(before)
                }
            }
            PhaseKind.POSE_HOLD -> {
                val all = PoseTalk.reminders(pose)
                if (guide == BioGuide.FULL) cues(phase).lastOrNull { it.reminder && it.atMs <= ms }?.text ?: all.first()
                else all[(ms / 15_000).toInt() % all.size]
            }
            PhaseKind.POSE_REST -> rest().lastOrNull { it.atMs <= ms }?.text ?: if (ms < 5_000) PoseTalk.leave(pose) else PoseTalk.feel
            else -> ""
        }
    }

    /** What a finished session is saved as, in any language: "full*2:bow=60,bend=60". */
    val saved: String get() = "${series.key}*$rounds:" + poses.joinToString(",") { "${it.pose.key}=${it.holdSec}" }

    companion object {
        const val MAX_ROUNDS = 10
        /** Silence between two things said during a hold. */
        private const val GAP_MS = 1_000L

        private fun wholeSeconds(ms: Long) = (ms + 999) / 1000 * 1000

        /** About how long [text] takes to say; never less than any of the recorded voices needs. */
        fun speechMs(text: String, rate: Float = 1f): Long {
            val pauses = text.dropLast(1).count { it in ".!:" }
            return ((350 + text.length * 72 + pauses * 420) / rate.coerceIn(0.5f, 2f)).toLong()
        }

        /** A saved session as a title in the current language. */
        fun displayName(saved: String): String {
            val s = parse(saved) ?: return saved
            return s.title
        }

        /** A saved session again, for its poses and times. */
        fun parse(saved: String): BioSession? {
            val (head, list) = saved.split(':', limit = 2).takeIf { it.size == 2 } ?: return null
            val series = BioSeries.entries.firstOrNull { it.key == head.substringBefore('*') } ?: return null
            val poses = list.split(',').mapNotNull { p ->
                val pose = Pose.of(p.substringBefore('=')) ?: return@mapNotNull null
                PoseStep(pose, p.substringAfter('=', "").toIntOrNull() ?: return@mapNotNull null)
            }
            if (poses.isEmpty()) return null
            return BioSession(series, poses, head.substringAfter('*', "1").toIntOrNull()?.coerceIn(1, MAX_ROUNDS) ?: 1)
        }
    }
}
