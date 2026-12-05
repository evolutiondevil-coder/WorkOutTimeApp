package bg.evolution.ritam.core

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt

val BG: Locale = Locale.forLanguageTag("bg-BG")

/** Numbers and times as shown on screen (Bulgarian decimal comma). */
object Fmt {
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

    /** "2,35" kilometres. */
    fun km(meters: Double, decimals: Int = 2): String =
        String.format(BG, "%.${decimals}f", meters / 1000.0)

    /** "850 м" below a kilometre, otherwise "2,35 км". */
    fun distance(meters: Double): String =
        if (meters < 1000) "${meters.roundToInt()} м" else "${km(meters)} км"

    /** Pace in min:sec per kilometre, "5:12"; "–:––" when unknown. */
    fun pace(secPerKm: Double?): String {
        if (secPerKm == null || secPerKm.isNaN() || secPerKm <= 0 || secPerKm > 60 * 60) return "–:––"
        val s = secPerKm.roundToInt()
        return "%d:%02d".format(s / 60, s % 60)
    }

    /** Speed in km/h, "11,4". */
    fun speedKmh(secPerKm: Double?): String =
        if (secPerKm == null || secPerKm <= 0) "–" else String.format(BG, "%.1f", 3600.0 / secPerKm)

    /** A compact duration for lists: "45 мин", "1 ч 05 мин", "38 с". */
    fun durationShort(ms: Long): String {
        val total = ms / 1000
        val h = total / 3600
        val m = (total % 3600) / 60
        return when {
            h > 0 -> "%d ч %02d мин".format(h, m)
            m > 0 -> "$m мин"
            else -> "$total с"
        }
    }

    /** "1 234" with a thin space as the thousands separator. */
    fun int(n: Int): String = String.format(BG, "%,d", n).replace(' ', ' ').replace(' ', ' ')

    private val dayFormat = DateTimeFormatter.ofPattern("EEEE, d MMMM", BG)
    private val dayYearFormat = DateTimeFormatter.ofPattern("d MMMM yyyy", BG)
    private val shortDayFormat = DateTimeFormatter.ofPattern("EEE, d MMM", BG)
    private val shortDayYearFormat = DateTimeFormatter.ofPattern("d MMM yyyy", BG)
    private val timeFormat = DateTimeFormatter.ofPattern("HH:mm", BG)
    private val monthFormat = DateTimeFormatter.ofPattern("LLLL yyyy", BG)

    fun day(epochMs: Long, zone: ZoneId = ZoneId.systemDefault()): String {
        val date = Instant.ofEpochMilli(epochMs).atZone(zone).toLocalDate()
        val today = LocalDate.now(zone)
        return when (date) {
            today -> "Днес"
            today.minusDays(1) -> "Вчера"
            else -> if (date.year == today.year) dayFormat.format(date).capitalizeFirst() else dayYearFormat.format(date)
        }
    }

    /** "Днес", "Вчера", "чт, 3 дек." – for list rows. */
    fun dayShort(epochMs: Long, zone: ZoneId = ZoneId.systemDefault()): String {
        val date = Instant.ofEpochMilli(epochMs).atZone(zone).toLocalDate()
        val today = LocalDate.now(zone)
        return when (date) {
            today -> "Днес"
            today.minusDays(1) -> "Вчера"
            else -> if (date.year == today.year) shortDayFormat.format(date).capitalizeFirst() else shortDayYearFormat.format(date)
        }
    }

    fun time(epochMs: Long, zone: ZoneId = ZoneId.systemDefault()): String =
        timeFormat.format(Instant.ofEpochMilli(epochMs).atZone(zone))

    fun month(epochMs: Long, zone: ZoneId = ZoneId.systemDefault()): String =
        monthFormat.format(Instant.ofEpochMilli(epochMs).atZone(zone)).capitalizeFirst()

    /** Label of a "tell me every …" time choice. */
    fun timeStep(sec: Int): String = when {
        sec == 0 -> "Изкл."
        sec < 60 -> "$sec с"
        sec % 60 == 0 -> "${sec / 60} мин"
        else -> "%d:%02d".format(sec / 60, sec % 60)
    }

    fun distanceStep(m: Int): String = when {
        m == 0 -> "Изкл."
        m < 1000 -> "$m м"
        else -> "${m / 1000} км"
    }

    fun jumpStep(n: Int): String = if (n == 0) "Изкл." else "$n"
}
