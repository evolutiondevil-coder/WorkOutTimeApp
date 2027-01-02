package bg.evolution.ritam.sensors

import kotlin.math.roundToLong

/**
 * The ride as the bike counts it itself, with the phone or without: since it was last set back to
 * zero, by the rider or by itself after hours of rest or at midnight. Null where nothing was told.
 */
data class BikeTrip(
    /** How long it was moving; stops aren't counted. */
    val movingSec: Long? = null,
    /** The odometer at its beginning, and when that was. */
    val fromM: Long? = null,
    val startedAt: Long? = null,
    val avgKmh: Double? = null,
    val maxKmh: Double? = null,
    val avgPower: Int? = null,
    val maxPower: Int? = null,
    val avgCadence: Int? = null,
    /** How many percent of the work was the rider's. */
    val riderShare: Int? = null,
)

/** What the bike has told so far; null where it has told nothing yet. */
data class BikeData(
    val speedKmh: Double? = null,
    /** Turns of the pedals per minute; 0 also while pedalling backwards. */
    val cadence: Int? = null,
    /** How hard the rider pedals, in watts, without what the motor adds. */
    val riderPower: Int? = null,
    /** Charge of the battery, 0 to 100. */
    val battery: Int? = null,
    /** Everything the bike has ever ridden, in metres. */
    val odometerM: Long? = null,
    val standing: Boolean? = null,
    // The rest is only told over the channel of eBike Flow ([BikeBus]).
    /** The place of the chosen mode among those set up on the bike; 0 is no help from the motor. */
    val mode: Int? = null,
    /** The modes as the bike calls them, e.g. "ECO", "TOUR+". The first one is mostly "OFF". */
    val modeNames: List<String> = emptyList(),
    /** What the motor adds, in watts. */
    val motorPower: Int? = null,
    /** [battery] with what is behind the decimal point. */
    val charge: Double? = null,
    val trip: BikeTrip = BikeTrip(),
) {
    /** Where the odometer stood when the bike began to count its [trip]. */
    val tripFrom: Long? get() {
        val now = odometerM ?: return null
        trip.fromM?.let { if (it <= now) return it }
        // Not told: then it follows from how long and how fast, which the bike itself works out from the same way.
        val sec = trip.movingSec ?: return null
        if (sec == 0L) return now
        return (now - ((trip.avgKmh ?: return null) / 3.6 * sec).roundToLong()).coerceAtLeast(0)
    }

    /** How far the bike has gone on its [trip], in metres. */
    val tripM: Long? get() = tripFrom?.let { (odometerM ?: it) - it }

    /**
     * What [mode] is called: "" when the motor is off, "#3" when the bike hasn't told a name for
     * the third one. Bikes differ in whether "off" is one of the names.
     */
    val modeName: String? get() = mode?.let(::nameOf)

    fun nameOf(mode: Int): String {
        if (mode == 0) return ""
        val offIsFirst = modeNames.firstOrNull().equals("OFF", ignoreCase = true) || modeNames.size > 4
        return modeNames.getOrNull(if (offIsFirst) mode else mode - 1)?.ifEmpty { null } ?: "#$mode"
    }
}

/**
 * Reads the messages of the Bosch Live Data Interface (bikes of the smart system, from control
 * unit software 19): a protobuf message "LiveData" in which a missing field means "not changed".
 * Written from Bosch's published specification, version 1.0 of 1 May 2026.
 */
object BikeLiveData {
    private const val SPEED = 1
    private const val CADENCE = 2
    private const val RIDER_POWER = 5
    private const val BATTERY = 10
    private const val ODOMETER = 12
    private const val NOT_DRIVING = 25
    /** Field 1, of a kind that begins with its length. */
    private const val TEXT_1 = 0x0A

    /**
     * [data] with what a message changed; [numbers] is how many of the numbers shown to the rider
     * were in it. The bike may well answer with none at all. A message that is not [whole] was cut
     * short on the way, and more can be had by asking.
     */
    class Told(val data: BikeData, val numbers: Int, val whole: Boolean)

    /** [old] with what [message] changes, or null when the message makes no sense. */
    fun merge(old: BikeData, message: ByteArray): Told? {
        var d = old
        var numbers = 0
        val end = walk(message) { field, v ->
            var known = true
            when {
                field == SPEED && v in 0..20_000 -> d = d.copy(speedKmh = v / 100.0)
                field == CADENCE && v in -300..300 -> d = d.copy(cadence = v.toInt().coerceAtLeast(0))
                field == RIDER_POWER && v in 0..5_000 -> d = d.copy(riderPower = v.toInt())
                field == BATTERY && v in 0..100 -> d = d.copy(battery = v.toInt())
                field == ODOMETER && v in 0..0xFFFFFFFFL -> d = d.copy(odometerM = v)
                // Later versions of the bike's software may add fields.
                else -> {
                    known = false
                    if (field == NOT_DRIVING) d = d.copy(standing = v != 0L)
                }
            }
            if (known) numbers++
        }
        return if (end == End.NONSENSE) null else Told(d, numbers, end == End.WHOLE)
    }

    /** The fields of [message] by their numbers, known or not, for the technical details. */
    fun describe(message: ByteArray): String {
        val fields = ArrayList<String>()
        val end = walk(message, { field, bytes -> fields += "$field=[$bytes B]" }) { field, v -> fields += "$field=$v" }
        if (end == End.CUT) fields += "…"
        if (end == End.NONSENSE) fields += "?"
        return fields.joinToString(" ")
    }

    /** All whole numbers in a protobuf message; false when it isn't one or is cut short. */
    internal fun numbers(message: ByteArray, each: (field: Int, value: Long) -> Unit): Boolean = walk(message) { f, v -> each(f, v) } == End.WHOLE

    /** All texts in field 1 of a protobuf message that consists of nothing else; null when it is something else. */
    internal fun texts(message: ByteArray): List<String>? {
        val out = ArrayList<String>()
        var at = 0
        while (at < message.size) {
            if (message[at].toInt() != TEXT_1) return null
            val n = varint(message, at + 1)
            val from = at + 1 + n.bytes
            if (n.bytes == 0 || n.value !in 0..(message.size - from).toLong()) return null
            at = from + n.value.toInt()
            out += message.copyOfRange(from, at).toString(Charsets.UTF_8)
        }
        return out
    }

    private enum class End { WHOLE, CUT, NONSENSE }

    /** Goes through the fields one by one, up to the end or to where the message was cut. */
    private inline fun walk(message: ByteArray, other: (field: Int, bytes: Int) -> Unit = { _, _ -> }, number: (field: Int, value: Long) -> Unit): End {
        var at = 0
        while (at < message.size) {
            val key = varint(message, at)
            if (key.bytes == 0) return if (message.size - at < 10) End.CUT else End.NONSENSE
            at += key.bytes
            val field = (key.value ushr 3).toInt()
            if (field <= 0) return End.NONSENSE
            when ((key.value and 7).toInt()) {
                0 -> {
                    val v = varint(message, at)
                    if (v.bytes == 0) return if (message.size - at < 10) End.CUT else End.NONSENSE
                    number(field, v.value)
                    at += v.bytes
                }
                1 -> { at += 8; if (at > message.size) return End.CUT; other(field, 8) }
                2 -> {
                    val n = varint(message, at)
                    if (n.bytes == 0) return if (message.size - at < 10) End.CUT else End.NONSENSE
                    at += n.bytes
                    if (n.value < 0 || n.value > message.size - at) return End.CUT
                    at += n.value.toInt()
                    other(field, n.value.toInt())
                }
                5 -> { at += 4; if (at > message.size) return End.CUT; other(field, 4) }
                else -> return End.NONSENSE
            }
        }
        return End.WHOLE
    }

    /** [bytes] is 0 when the number doesn't end. */
    private class Varint(val value: Long, val bytes: Int)

    /** The low 64 bits are all that is ever meant; a negative number comes as ten bytes. */
    private fun varint(m: ByteArray, from: Int): Varint {
        var value = 0L
        for (i in 0 until 10) {
            val b = m.getOrNull(from + i)?.toInt() ?: break
            value = value or ((b and 0x7F).toLong() shl (7 * i))
            if (b and 0x80 == 0) return Varint(value, i + 1)
        }
        return Varint(0, 0)
    }
}
