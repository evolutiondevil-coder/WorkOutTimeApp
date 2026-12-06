package bg.evolution.ritam.core

import kotlin.math.roundToInt
import kotlin.math.roundToLong

/** What the coach may add to an announcement, from Settings → "Какво да казва". */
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
)

/**
 * Builds the sentences the voice coach says, in natural Bulgarian with every number written out
 * in words of the right gender.
 */
object Phrases {
    /** "един час, пет минути и десет секунди"; "нула секунди" for zero. */
    fun duration(ms: Long): String {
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
    fun elapsed(ms: Long): String {
        val d = duration(ms)
        val single = d == "една минута" || d == "един час" || d == "една секунда"
        return (if (single) "Измина " else "Изминаха ") + d + "."
    }

    /** "петстотин метра", "един километър", "два километра и петстотин метра". */
    fun distance(meters: Double): String {
        val m = meters.roundToInt().coerceAtLeast(0)
        val km = m / 1000
        val rest = m % 1000
        return when {
            km == 0 -> BgNumbers.count(rest, Noun.METER)
            rest == 0 -> BgNumbers.count(km, Noun.KILOMETER)
            else -> BgNumbers.count(km, Noun.KILOMETER) + " и " + BgNumbers.count(rest, Noun.METER)
        }
    }

    /** Distance rounded to 10 m, for "how far so far" mentions. */
    fun distanceRounded(meters: Double): String = distance(((meters / 10).roundToInt() * 10).toDouble())

    /** "пет минути и дванадесет секунди на километър". */
    fun pace(secPerKm: Double): String = duration((secPerKm * 1000).roundToLong()) + " на километър"

    /** "Последният километър" / "Последните петстотин метра". */
    private fun lastSegment(stepM: Int): String =
        if (stepM == 1000) "Последният километър" else "Последните " + distance(stepM.toDouble())

    /**
     * The announcement at every [stepM] metres: the distance, the time since the start and how long
     * the last segment took, e.g. "Един километър. Време от старта: пет минути и дванадесет
     * секунди. Последните петстотин метра за две минути и тридесет и пет секунди."
     */
    fun distanceMark(markM: Int, stepM: Int, totalMs: Long, splitMs: Long, stats: SpeechStats, content: SpeechContent): String =
        buildString {
            append(distance(markM.toDouble()).capitalizeFirst()).append('.')
            if (content.total) append(" Време от старта: ").append(duration(totalMs)).append('.')
            if (content.split && markM > stepM) append(' ').append(lastSegment(stepM)).append(" за ").append(duration(splitMs)).append('.')
            if (content.pace) stats.avgPaceSecPerKm?.takeIf { it in 60.0..3600.0 }?.let {
                append(" Средно темпо: ").append(pace(it)).append('.')
            }
            appendExtras(stats, content)
        }

    /** The announcement every N seconds: "Изминаха пет минути. Разстояние: ..." */
    fun timeMark(stats: SpeechStats, type: ActivityType, content: SpeechContent): String = buildString {
        append(elapsed(stats.activeMs))
        if (type.usesGps && content.distance && stats.distanceM >= 10) {
            append(" Разстояние: ").append(distanceRounded(stats.distanceM)).append('.')
        }
        if (type.usesGps && content.pace) stats.avgPaceSecPerKm?.takeIf { it in 60.0..3600.0 }?.let {
            append(" Средно темпо: ").append(pace(it)).append('.')
        }
        if (type.countsJumps && content.jumps && stats.jumps > 0) {
            append(' ').append(BgNumbers.count(stats.jumps, Noun.JUMP).capitalizeFirst()).append('.')
        }
        appendExtras(stats, content)
    }

    /** "Сто скока за една минута и десет секунди." */
    fun jumpMark(jumps: Int, stats: SpeechStats, content: SpeechContent): String = buildString {
        append(BgNumbers.count(jumps, Noun.JUMP).capitalizeFirst())
        if (content.total) append(" за ").append(duration(stats.activeMs))
        append('.')
        if (content.heartRate) stats.heartRate?.let { append(" Пулс ").append(BgNumbers.words(it, Gender.MASCULINE)).append('.') }
    }

    private fun StringBuilder.appendExtras(stats: SpeechStats, content: SpeechContent) {
        if (content.heartRate) stats.heartRate?.let { append(" Пулс ").append(BgNumbers.words(it, Gender.MASCULINE)).append('.') }
        if (content.steps && stats.steps > 0) {
            append(' ').append(BgNumbers.count(stats.steps, Noun.STEP).capitalizeFirst()).append('.')
            stats.cadence?.takeIf { it > 0 }?.let { append(" Каденс ").append(BgNumbers.words(it, Gender.MASCULINE)).append('.') }
        }
    }

    /** Start of a work phase: "Трети кръг от десет. Старт!" / "Последен кръг! Старт!" */
    fun workStart(round: Int, rounds: Int, type: ActivityType): String {
        val go = if (type.usesGps) "Бързо!" else "Старт!"
        return when {
            rounds <= 1 -> go
            round == rounds -> "Последен кръг! $go"
            else -> BgNumbers.ordinal(round).capitalizeFirst() + " кръг от " + BgNumbers.words(rounds, Gender.MASCULINE) + ". " + go
        }
    }

    /** "Почивка. Тридесет секунди." / "Бавно. Една минута." */
    fun restStart(durationMs: Long, type: ActivityType): String =
        type.restLabel + ". " + duration(durationMs).capitalizeFirst() + "."

    fun warmupStart(durationMs: Long): String = "Загрявка. " + duration(durationMs).capitalizeFirst() + "."

    fun cooldownStart(durationMs: Long): String = "Разпускане. " + duration(durationMs).capitalizeFirst() + "."

    const val HALFWAY = "Половината!"

    /** Manual lap: "Трета обиколка: една минута и пет секунди." */
    fun lap(index: Int, lapMs: Long, lapM: Double, withDistance: Boolean): String = buildString {
        append(BgNumbers.ordinal(index, Gender.FEMININE).capitalizeFirst()).append(" обиколка: ").append(duration(lapMs))
        if (withDistance && lapM >= 10) append(", ").append(distanceRounded(lapM))
        append('.')
    }

    /** Spoken at the end, with the main numbers of the workout. */
    fun finished(stats: SpeechStats, type: ActivityType, programDone: Boolean): String = buildString {
        append(if (programDone) "Браво! Тренировката приключи." else "Тренировката приключи.")
        append(" Общо време: ").append(duration(stats.activeMs)).append('.')
        if (type.usesGps && stats.distanceM >= 10) {
            append(" Разстояние: ").append(distanceRounded(stats.distanceM)).append('.')
            stats.avgPaceSecPerKm?.takeIf { it in 60.0..3600.0 }?.let { append(" Средно темпо: ").append(pace(it)).append('.') }
        }
        if (type.countsJumps && stats.jumps > 0) append(' ').append(BgNumbers.count(stats.jumps, Noun.JUMP).capitalizeFirst()).append('.')
    }

    /**
     * A pace the way runners say it, rounded to 5 s: "пет и тридесет" (5:30), "шест минути" (6:00).
     */
    fun paceShort(secPerKm: Double): String {
        val total = PaceCoach.round5(secPerKm)
        val m = total / 60
        val s = total % 60
        return if (s == 0) BgNumbers.count(m, Noun.MINUTE) else BgNumbers.words(m, Gender.FEMININE) + " и " + BgNumbers.words(s, Gender.FEMININE)
    }

    /** "По-бързо. Темпо шест и пет." / "По-бавно. Темпо четири и петдесет." / "Добро темпо." */
    fun paceAdvice(zone: PaceZone, paceSecPerKm: Double): String = when (zone) {
        PaceZone.SLOW -> "По-бързо. Темпо " + paceShort(paceSecPerKm) + "."
        PaceZone.FAST -> "По-бавно. Темпо " + paceShort(paceSecPerKm) + "."
        PaceZone.ON_TARGET -> "Добро темпо."
    }

    fun countdown(n: Int): String = BgNumbers.words(n, Gender.NEUTER).capitalizeFirst()

    const val START = "Старт!"
    const val PAUSE = "Пауза."
    const val AUTO_PAUSE = "Автоматична пауза."
    const val RESUME = "Продължаваме."
    const val GPS_LOST = "Няма GPS сигнал."
    const val HR_LOST = "Връзката с пулсомера е прекъсната."
    const val TEST = "Здравей! Аз съм твоят треньор. Ще ти казвам времето, разстоянието и темпото."
}
