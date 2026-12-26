package bg.evolution.ritam.sensors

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
)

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

    /** [old] with what [message] changes, or null when the message is broken (cut short on the way). */
    fun merge(old: BikeData, message: ByteArray): BikeData? {
        var d = old
        var at = 0

        // The low 64 bits are all that is ever meant; a negative number comes as ten bytes.
        fun varint(): Long? {
            var value = 0L
            for (shift in 0..63 step 7) {
                val b = message.getOrNull(at++)?.toInt() ?: return null
                value = value or ((b and 0x7F).toLong() shl shift)
                if (b and 0x80 == 0) return value
            }
            return null
        }

        while (at < message.size) {
            val key = varint() ?: return null
            val field = (key ushr 3).toInt()
            if (field == 0) return null
            when ((key and 7).toInt()) {
                0 -> {
                    val v = varint() ?: return null
                    d = when (field) {
                        SPEED -> if (v in 0..20_000) d.copy(speedKmh = v / 100.0) else d
                        CADENCE -> if (v in -300..300) d.copy(cadence = v.toInt().coerceAtLeast(0)) else d
                        RIDER_POWER -> if (v in 0..5_000) d.copy(riderPower = v.toInt()) else d
                        BATTERY -> if (v in 0..100) d.copy(battery = v.toInt()) else d
                        ODOMETER -> if (v in 0..0xFFFFFFFFL) d.copy(odometerM = v) else d
                        NOT_DRIVING -> d.copy(standing = v != 0L)
                        // Later versions of the bike's software may add fields.
                        else -> d
                    }
                }
                1 -> at += 8
                2 -> {
                    val n = varint() ?: return null
                    if (n < 0 || n > message.size - at) return null
                    at += n.toInt()
                }
                5 -> at += 4
                else -> return null
            }
            if (at > message.size) return null
        }
        return d
    }
}
