package bg.evolution.ritam.core

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt

val BG: Locale = Locale.forLanguageTag("bg-BG")

/** Numbers and times as shown on screen, in the app's language (Bulgarian has a decimal comma). */
object Fmt {
    private val loc: Locale get() = I18n.locale

    /** "4:05", "12:34", "1:02:03". */
    fun clock(ms: Long): String {
        val total = (ms.coerceAtLeast(0) / 1000)
        val h = total / 3600
        val m = (total % 3600) / 60
        val s = total % 60
        return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
    }

    /** "1:05" for a countdown that should never show "0:00" while time is left. */
    fun countdown(ms: Long): String = clock(((ms + 999) / 1000) * 1000)

    /** Tenths digit of the stopwatch. */
    fun tenths(ms: Long): Int = ((ms.coerceAtLeast(0) % 1000) / 100).toInt()

    /** "5,5" with the decimal mark of the language. */
    fun decimal(v: Double, decimals: Int = 1): String = String.format(loc, "%.${decimals}f", v)

    /** "2,35" kilometres. */
    fun km(meters: Double, decimals: Int = 2): String =
        String.format(loc, "%.${decimals}f", meters / 1000.0)

    /** "850 м" below a kilometre, otherwise "2,35 км". */
    fun distance(meters: Double): String =
        if (meters < 1000) "${meters.roundToInt()} $unitM" else "${km(meters)} $unitKm"

    val unitM: String get() = tr("м", "m")
    val unitKm: String get() = tr("км", "km")
    val unitKmh: String get() = tr("км/ч", "km/h")
    val unitPace: String get() = tr("мин/км", "min/km")
    val unitMin: String get() = tr("мин", "min")

    /** Pace in min:sec per kilometre, "5:12"; "–:––" when unknown. */
    fun pace(secPerKm: Double?): String {
        if (secPerKm == null || secPerKm.isNaN() || secPerKm <= 0 || secPerKm > 60 * 60) return "–:––"
        val s = secPerKm.roundToInt()
        return "%d:%02d".format(s / 60, s % 60)
    }

    /** Speed in km/h, "11,4". */
    fun speedKmh(secPerKm: Double?): String =
        if (secPerKm == null || secPerKm <= 0) "–" else String.format(loc, "%.1f", 3600.0 / secPerKm)

    /** A compact duration for lists: "45 мин", "1 ч 05 мин", "38 с". */
    fun durationShort(ms: Long): String {
        val total = ms / 1000
        val h = total / 3600
        val m = (total % 3600) / 60
        return when {
            h > 0 -> tr("%d ч %02d мин", "%d h %02d min").format(h, m)
            m > 0 -> "$m " + tr("мин", "min")
            else -> "$total " + tr("с", "s")
        }
    }

    /** "1 234" with a narrow space as the thousands separator ("1,234" in English). */
    fun int(n: Int): String =
        if (isEnglish) String.format(Locale.UK, "%,d", n) else String.format(BG, "%,d", n).replace('\u00A0', '\u202F').replace(' ', '\u202F')

    private class Formats(locale: Locale) {
        val day: DateTimeFormatter = DateTimeFormatter.ofPattern("EEEE, d MMMM", locale)
        val dayYear: DateTimeFormatter = DateTimeFormatter.ofPattern("d MMMM yyyy", locale)
        val shortDay: DateTimeFormatter = DateTimeFormatter.ofPattern("EEE, d MMM", locale)
        val shortDayYear: DateTimeFormatter = DateTimeFormatter.ofPattern("d MMM yyyy", locale)
        val dayMonth: DateTimeFormatter = DateTimeFormatter.ofPattern("d MMM", locale)
        val time: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm", locale)
        val month: DateTimeFormatter = DateTimeFormatter.ofPattern("LLLL yyyy", locale)
        val monthShort: DateTimeFormatter = DateTimeFormatter.ofPattern("LLL", locale)
    }

    private val formats = Lang.entries.associateWith { Formats(it.locale) }
    private val f: Formats get() = formats.getValue(I18n.lang)
    private val todayText: String get() = tr("Днес", "Today")
    private val yesterdayText: String get() = tr("Вчера", "Yesterday")

    fun day(epochMs: Long, zone: ZoneId = ZoneId.systemDefault()): String = day(Instant.ofEpochMilli(epochMs).atZone(zone).toLocalDate(), LocalDate.now(zone))

    fun day(date: LocalDate, today: LocalDate): String {
        return when (date) {
            today -> todayText
            today.minusDays(1) -> yesterdayText
            else -> if (date.year == today.year) f.day.format(date).capitalizeFirst() else f.dayYear.format(date)
        }
    }

    /** The week that begins on [monday]: "Тази седмица", "Миналата седмица", "14 дек. – 20 дек.". */
    fun week(monday: LocalDate, today: LocalDate): String = when {
        !today.isBefore(monday) && today.isBefore(monday.plusDays(7)) -> tr("Тази седмица", "This week")
        !today.isBefore(monday.plusDays(7)) && today.isBefore(monday.plusDays(14)) -> tr("Миналата седмица", "Last week")
        else -> f.dayMonth.format(monday) + " – " + f.dayMonth.format(monday.plusDays(6))
    }

    /** "Днес", "Вчера", "чт, 3 дек." – for list rows. */
    fun dayShort(epochMs: Long, zone: ZoneId = ZoneId.systemDefault()): String {
        val date = Instant.ofEpochMilli(epochMs).atZone(zone).toLocalDate()
        val today = LocalDate.now(zone)
        return when (date) {
            today -> todayText
            today.minusDays(1) -> yesterdayText
            else -> if (date.year == today.year) f.shortDay.format(date).capitalizeFirst() else f.shortDayYear.format(date)
        }
    }

    fun time(epochMs: Long, zone: ZoneId = ZoneId.systemDefault()): String =
        f.time.format(Instant.ofEpochMilli(epochMs).atZone(zone))

    fun month(epochMs: Long, zone: ZoneId = ZoneId.systemDefault()): String =
        f.month.format(Instant.ofEpochMilli(epochMs).atZone(zone)).capitalizeFirst()

    /** "дек", "Dec" over the calendar. */
    fun monthShort(date: LocalDate): String = f.monthShort.format(date).trimEnd('.')

    /** Label of a "tell me every …" time choice. */
    fun timeStep(sec: Int): String = when {
        sec == 0 -> off
        sec < 60 -> "$sec " + tr("с", "s")
        sec % 60 == 0 -> "${sec / 60} " + tr("мин", "min")
        else -> "%d:%02d".format(sec / 60, sec % 60)
    }

    fun distanceStep(m: Int): String = when {
        m == 0 -> off
        m < 1000 -> "$m $unitM"
        else -> "${m / 1000} $unitKm"
    }

    fun jumpStep(n: Int): String = if (n == 0) off else "$n"

    private val off: String get() = tr("Изкл.", "Off")
}
