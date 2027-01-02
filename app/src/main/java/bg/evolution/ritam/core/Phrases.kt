package bg.evolution.ritam.core

import kotlin.math.roundToInt
import kotlin.math.roundToLong

/** What the coach may add to an announcement, from Settings → "What the voice says". */
data class SpeechContent(
    val total: Boolean = true,
    val split: Boolean = true,
    val pace: Boolean = true,
    val distance: Boolean = true,
    val heartRate: Boolean = true,
    val steps: Boolean = false,
    val jumps: Boolean = true,
)

/** Live numbers that announcements can mention. */
data class SpeechStats(
    val activeMs: Long,
    val distanceM: Double = 0.0,
    val avgPaceSecPerKm: Double? = null,
    val heartRate: Int? = null,
    val steps: Int = 0,
    val cadence: Int? = null,
    val jumps: Int = 0,
    /** The rider's average power on a bike that measures it, in watts. */
    val avgPower: Int? = null,
) {
    /** The average speed as it is told: whole kilometres per hour, null when too slow or fast to be true. */
    val avgSpeedKmh: Int? get() = avgPaceSecPerKm?.takeIf { it > 0 }?.let { (3600 / it).roundToInt() }?.takeIf { it in 1..60 }

    /** The average power as it is told, to the nearest ten watts. */
    val avgPowerTens: Int? get() = avgPower?.let { (it / 10.0).roundToInt() * 10 }?.takeIf { it in 10..400 }
}

/** Everything the voice coach says, in one language. */
interface SpeechPhrases {
    fun duration(ms: Long): String
    fun elapsed(ms: Long): String
    fun distance(meters: Double): String
    /** To ten metres, and after 60 km to a whole kilometre. */
    fun distanceRounded(meters: Double): String {
        val step = if (meters < 60_000) 10 else 1_000
        return distance(((meters / step).roundToInt() * step).toDouble())
    }
    fun pace(secPerKm: Double): String
    fun distanceMark(markM: Int, stepM: Int, totalMs: Long, splitMs: Long, stats: SpeechStats, content: SpeechContent, type: ActivityType = ActivityType.RUN): String
    fun timeMark(stats: SpeechStats, type: ActivityType, content: SpeechContent): String
    fun jumpMark(jumps: Int, stats: SpeechStats, content: SpeechContent): String
    fun workStart(round: Int, rounds: Int, type: ActivityType): String
    fun restStart(durationMs: Long, type: ActivityType): String
    fun warmupStart(durationMs: Long): String
    fun cooldownStart(durationMs: Long): String
    fun lap(index: Int, lapMs: Long, lapM: Double, withDistance: Boolean): String
    fun finished(stats: SpeechStats, type: ActivityType, programDone: Boolean): String
    fun paceShort(secPerKm: Double): String
    fun paceAdvice(zone: PaceZone, paceSecPerKm: Double): String
    fun countdown(n: Int): String
    /**
     * The cue as a breathing phase begins, word for word what the screen shows: "Вдишай.", "Задръж.",
     * "Издишай.", and with 4-7-8 and autogenic drainage also how, in every cycle ([breathHow]).
     */
    fun breath(kind: PhaseKind, technique: BreathTechnique, part: DrainPart? = null): String
    /** At the end of a breathing exercise: how many cycles, in how long. Without [cycles] only how long. */
    fun breathFinished(activeMs: Long, cycles: Int?, complete: Boolean): String
    /** The bike has just been connected, with its battery in percent when it has told it. */
    fun bikeConnected(battery: Int?): String
    fun battery(percent: Int): String
    /** The workout goes on from what the bike had ridden before: how long and how far that is by now. */
    fun tookOver(ms: Long, meters: Double): String
    val BIKE_LOST: String
    val HALFWAY: String
    val START: String
    val PAUSE: String
    val AUTO_PAUSE: String
    val RESUME: String
    val GPS_LOST: String
    val HR_LOST: String
    val TEST: String
}

/** The coach's sentences in the app's current language. */
val Phrases: SpeechPhrases get() = if (isEnglish) EnPhrases else BgPhrases

/**
 * Builds the sentences the voice coach says, in natural Bulgarian with every number written out
 * in words of the right gender.
 */
object BgPhrases : SpeechPhrases {
    /**
     * Rounds, laps and cycles up to this are recorded as "двадесет и трети кръг"; larger ones are
     * said as "Кръг: петдесет и три.", with the numbers of the heart rate (tools/voice/units.py).
     */
    private const val ORDINALS = 40

    /** "един час, пет минути и десет секунди"; "нула секунди" for zero. */
    override fun duration(ms: Long): String {
        val total = (ms.coerceAtLeast(0) / 1000.0).roundToLong()
        val h = (total / 3600).toInt()
        val m = ((total % 3600) / 60).toInt()
        val s = (total % 60).toInt()
        val parts = buildList {
            if (h > 0) add(BgNumbers.count(h, Noun.HOUR))
            if (m > 0) add(BgNumbers.count(m, Noun.MINUTE))
            if (s > 0) add(BgNumbers.count(s, Noun.SECOND))
        }
        return when (parts.size) {
            0 -> BgNumbers.count(0, Noun.SECOND)
            1 -> parts[0]
            2 -> parts[0] + " и " + parts[1]
            else -> parts[0] + ", " + parts[1] + " и " + parts[2]
        }
    }

    /** "Измина една минута." / "Изминаха две минути и тридесет секунди." */
    override fun elapsed(ms: Long): String {
        val d = duration(ms)
        val single = d == "една минута" || d == "един час" || d == "една секунда"
        return (if (single) "Измина " else "Изминаха ") + d + "."
    }

    /** "петстотин метра", "един километър", "два километра и петстотин метра". */
    override fun distance(meters: Double): String {
        val m = meters.roundToInt().coerceAtLeast(0)
        val km = m / 1000
        val rest = m % 1000
        return when {
            km == 0 -> BgNumbers.count(rest, Noun.METER)
            rest == 0 -> BgNumbers.count(km, Noun.KILOMETER)
            else -> BgNumbers.count(km, Noun.KILOMETER) + " и " + BgNumbers.count(rest, Noun.METER)
        }
    }

    /** "пет минути и дванадесет секунди на километър". */
    override fun pace(secPerKm: Double): String = duration((secPerKm * 1000).roundToLong()) + " на километър"

    /** "Последният километър" / "Последните петстотин метра". */
    private fun lastSegment(stepM: Int): String =
        if (stepM == 1000) "Последният километър" else "Последните " + distance(stepM.toDouble())

    /**
     * The announcement at every [stepM] metres: the distance, the time since the start and how long
     * the last segment took, e.g. "Един километър. Време от старта: пет минути и дванадесет
     * секунди. Последните петстотин метра: две минути и тридесет и пет секунди."
     */
    override fun distanceMark(markM: Int, stepM: Int, totalMs: Long, splitMs: Long, stats: SpeechStats, content: SpeechContent, type: ActivityType): String =
        buildString {
            append(distance(markM.toDouble()).capitalizeFirst()).append('.')
            if (content.total) append(" Време от старта: ").append(duration(totalMs)).append('.')
            if (content.split && markM > stepM) append(' ').append(lastSegment(stepM)).append(": ").append(duration(splitMs)).append('.')
            if (content.pace) appendAverage(stats, type)
            appendExtras(stats, content)
        }

    /** How fast on average: "Средно темпо: …", on a bike "Средна скорост: двадесет и два километра в час." */
    private fun StringBuilder.appendAverage(stats: SpeechStats, type: ActivityType) {
        if (type.bySpeed) stats.avgSpeedKmh?.let { append(" Средна скорост: ").append(BgNumbers.count(it, Noun.KILOMETER)).append(" в час.") }
        else stats.avgPaceSecPerKm?.takeIf { it in 60.0..3600.0 }?.let { append(" Средно темпо: ").append(pace(it)).append('.') }
    }

    /** The announcement every N seconds: "Изминаха пет минути. Разстояние: ..." */
    override fun timeMark(stats: SpeechStats, type: ActivityType, content: SpeechContent): String = buildString {
        append(elapsed(stats.activeMs))
        if (type.usesGps && content.distance && stats.distanceM >= 10) {
            append(" Разстояние: ").append(distanceRounded(stats.distanceM)).append('.')
        }
        if (type.usesGps && content.pace) appendAverage(stats, type)
        if (type.countsJumps && content.jumps && stats.jumps > 0) {
            append(' ').append(BgNumbers.count(stats.jumps, Noun.JUMP).capitalizeFirst()).append('.')
        }
        appendExtras(stats, content)
    }

    /** "Сто скока. Време от старта: една минута и десет секунди." */
    override fun jumpMark(jumps: Int, stats: SpeechStats, content: SpeechContent): String = buildString {
        append(BgNumbers.count(jumps, Noun.JUMP).capitalizeFirst()).append('.')
        if (content.total) append(" Време от старта: ").append(duration(stats.activeMs)).append('.')
        if (content.heartRate) stats.heartRate?.let { append(" Пулс: ").append(BgNumbers.words(it, Gender.MASCULINE)).append('.') }
    }

    private fun StringBuilder.appendExtras(stats: SpeechStats, content: SpeechContent) {
        if (content.heartRate) stats.heartRate?.let { append(" Пулс: ").append(BgNumbers.words(it, Gender.MASCULINE)).append('.') }
        if (content.steps && stats.steps > 0) {
            append(' ').append(BgNumbers.count(stats.steps, Noun.STEP).capitalizeFirst()).append('.')
            stats.cadence?.takeIf { it > 0 }?.let { append(" Каденс: ").append(BgNumbers.words(it, Gender.MASCULINE)).append('.') }
        }
    }

    /** Start of a work phase: "Трети кръг от десет. Старт!" / "Последен кръг! Старт!" */
    override fun workStart(round: Int, rounds: Int, type: ActivityType): String {
        val go = if (type.usesGps) "Бързо!" else "Старт!"
        return when {
            rounds <= 1 -> go
            round == rounds -> "Последен кръг! $go"
            rounds <= ORDINALS -> BgNumbers.ordinal(round).capitalizeFirst() + " кръг от " + BgNumbers.words(rounds, Gender.MASCULINE) + ". " + go
            else -> "Кръг: " + BgNumbers.words(round, Gender.MASCULINE) + ". " + go
        }
    }

    /** "Почивка. Тридесет секунди." / "Бавно. Една минута." */
    override fun restStart(durationMs: Long, type: ActivityType): String =
        type.restLabel + ". " + duration(durationMs).capitalizeFirst() + "."

    override fun warmupStart(durationMs: Long): String = "Загрявка. " + duration(durationMs).capitalizeFirst() + "."

    override fun cooldownStart(durationMs: Long): String = "Разпускане. " + duration(durationMs).capitalizeFirst() + "."

    override val HALFWAY = "Половината!"

    /** Manual lap: "Трета обиколка: една минута и пет секунди." */
    override fun lap(index: Int, lapMs: Long, lapM: Double, withDistance: Boolean): String = buildString {
        if (index <= ORDINALS) append(BgNumbers.ordinal(index, Gender.FEMININE).capitalizeFirst()).append(" обиколка: ")
        else append("Обиколка: ").append(BgNumbers.words(index, Gender.MASCULINE)).append(". Време: ")
        append(duration(lapMs)).append('.')
        if (withDistance && lapM >= 10) append(" Разстояние: ").append(distanceRounded(lapM)).append('.')
    }

    /** Spoken at the end, with the main numbers of the workout. */
    override fun finished(stats: SpeechStats, type: ActivityType, programDone: Boolean): String = buildString {
        append(if (programDone) "Браво! Тренировката приключи." else "Тренировката приключи.")
        append(" Общо време: ").append(duration(stats.activeMs)).append('.')
        if (type.usesGps && stats.distanceM >= 10) {
            append(" Разстояние: ").append(distanceRounded(stats.distanceM)).append('.')
            appendAverage(stats, type)
            stats.avgPowerTens?.let { append(" Средна мощност: ").append(BgNumbers.count(it, Noun.WATT)).append('.') }
        }
        if (type.countsJumps && stats.jumps > 0) append(' ').append(BgNumbers.count(stats.jumps, Noun.JUMP).capitalizeFirst()).append('.')
    }

    /**
     * A pace the way runners say it, rounded to 5 s: "пет и тридесет" (5:30), "шест минути" (6:00).
     */
    override fun paceShort(secPerKm: Double): String {
        val total = PaceCoach.round5(secPerKm)
        val m = total / 60
        val s = total % 60
        return if (s == 0) BgNumbers.count(m, Noun.MINUTE) else BgNumbers.words(m, Gender.FEMININE) + " и " + BgNumbers.words(s, Gender.FEMININE)
    }

    /** "По-бързо. Темпо шест и пет." / "По-бавно. Темпо четири и петдесет." / "Добро темпо." */
    override fun paceAdvice(zone: PaceZone, paceSecPerKm: Double): String = when (zone) {
        PaceZone.SLOW -> "По-бързо. Темпо " + paceShort(paceSecPerKm) + "."
        PaceZone.FAST -> "По-бавно. Темпо " + paceShort(paceSecPerKm) + "."
        PaceZone.ON_TARGET -> "Добро темпо."
    }

    override fun countdown(n: Int): String = BgNumbers.words(n, Gender.NEUTER).capitalizeFirst()

    override fun breath(kind: PhaseKind, technique: BreathTechnique, part: DrainPart?): String {
        if (part != null) return when (kind) {
            PhaseKind.INHALE -> when (part) {
                DrainPart.CANDLE -> "Вдишай през носа."
                DrainPart.DEEP -> "Вдишай дълбоко."
                DrainPart.LIGHT -> "Вдишай леко, през носа."
                DrainPart.MEDIUM -> "Вдишай нормално."
                DrainPart.HUFF -> "Вдишай, колкото можеш."
            }
            PhaseKind.EXHALE -> when (part) {
                DrainPart.CANDLE -> "Издишай през устата, все едно духаш свещ."
                DrainPart.DEEP -> "Издишай докрай, колкото можеш."
                DrainPart.LIGHT, DrainPart.MEDIUM -> "Издишай силно, но не с всичка сила."
                DrainPart.HUFF -> "Издишай целия въздух, все едно замъгляваш огледало."
            }
            else -> "Задръж."
        }
        val how = technique == BreathTechnique.RELAX
        return when (kind) {
            PhaseKind.CLEANSE -> "Издишай докрай през устата."
            PhaseKind.INHALE -> if (how) "Вдишай тихо, през носа." else "Вдишай."
            PhaseKind.HOLD_IN, PhaseKind.HOLD_OUT -> if (how) "Задръж, без да дишаш." else "Задръж."
            PhaseKind.EXHALE -> if (how) "Издишай през устата, с леко свити устни." else "Издишай."
            else -> ""
        }
    }

    override fun breathFinished(activeMs: Long, cycles: Int?, complete: Boolean): String = buildString {
        append(if (complete) "Браво! Дишането приключи." else "Дишането приключи.")
        if (cycles != null && cycles in 1..ORDINALS) append(' ').append(BgNumbers.count(cycles, Noun.CYCLE).capitalizeFirst()).append('.')
        else if (cycles != null && cycles > 0) append(" Цикли: ").append(BgNumbers.words(cycles, Gender.MASCULINE)).append('.')
        if (cycles == null || cycles > 0) append(" Общо време: ").append(duration(activeMs)).append('.')
    }

    override fun bikeConnected(battery: Int?): String = "Велосипедът е свързан." + battery?.let { " " + battery(it) }.orEmpty()

    override fun battery(percent: Int): String = "Батерия: " + BgNumbers.count(percent, Noun.PERCENT) + "."

    override fun tookOver(ms: Long, meters: Double): String =
        "Продължаваме от данните на велосипеда. Общо време: " + duration(ms) + ". Разстояние: " + distanceRounded(meters) + "."

    override val BIKE_LOST = "Връзката с велосипеда е прекъсната."
    override val START = "Старт!"
    override val PAUSE = "Пауза."
    override val AUTO_PAUSE = "Автоматична пауза."
    override val RESUME = "Продължаваме."
    override val GPS_LOST = "Няма GPS сигнал."
    override val HR_LOST = "Връзката с пулсомера е прекъсната."
    override val TEST = "Здравей! Аз съм твоят треньор. Ще ти казвам времето, разстоянието и темпото."
}
