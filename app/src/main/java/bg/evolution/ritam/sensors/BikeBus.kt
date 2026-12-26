package bg.evolution.ritam.sensors

/**
 * Reads what a Bosch bike of the smart system sends to the phone for eBike Flow, for bikes that
 * leave the Live Data Interface ([BikeLiveData]) empty. Bosch hasn't published this; the format was
 * worked out by redundo.app (github.com/radiohound/bosch-smart-system-ble, CC BY 4.0) and others.
 *
 * What arrives is a row of frames: two bytes with the channel, whether the message ends here and
 * the length, then the content. A message on channel 1 begins with the two bytes of a number's
 * address, followed by its value as field 1 of a protobuf message. Zero is left out.
 *
 * Keeps the beginning of a message that goes on in the next frame, so there is one per connection.
 */
class BikeBus {
    /** [numbers]: the addresses of the numbers for the rider that were told; [messages]: all that came, whatever about. */
    class Told(val data: BikeData, val numbers: List<Int>, val messages: Int)

    private var begun = ByteArray(0)

    fun merge(old: BikeData, packet: ByteArray): Told {
        var d = old
        val numbers = ArrayList<Int>()
        var messages = 0
        var at = 0
        while (at + 2 <= packet.size) {
            val head = packet[at].toInt() and 0xFF
            val end = at + 2 + ((head and 0x0F shl 8) or (packet[at + 1].toInt() and 0xFF))
            // Cut on the way: what follows can't be told apart any more.
            if (end > packet.size) { begun = ByteArray(0); break }
            if (head shr 5 == MESSAGES) {
                val message = begun + packet.copyOfRange(at + 2, end)
                if (head and ENDS_HERE == 0) {
                    begun = if (message.size <= LONGEST) message else ByteArray(0)
                } else {
                    begun = ByteArray(0)
                    messages++
                    read(d, message)?.let { (address, new) -> d = new; numbers += address }
                }
            }
            at = end
        }
        return Told(d, numbers, messages)
    }

    /** One message; null when it isn't about a number for the rider. */
    private fun read(d: BikeData, m: ByteArray): Pair<Int, BikeData>? {
        if (m.size < 2) return null
        val address = (m[0].toInt() and 0xFF shl 8) or (m[1].toInt() and 0xFF)
        // Without the top bit it is the answer to a question, with three more bytes before the value.
        val answer = address and TOLD_BY_ITSELF == 0
        if (answer && (m.size < 6 || m[2] != ANSWERED || m[3] != 0x80.toByte())) return null
        val fields = HashMap<Int, Long>()
        if (!BikeLiveData.numbers(m.copyOfRange(if (answer) 5 else 2, m.size), fields::put)) return null
        val value = fields[1]
        val v = value ?: 0
        val told = address or TOLD_BY_ITSELF
        // Two of the numbers are told in two ways; it's the same to whoever wants to know them.
        val id = when (told) { SPEED_TRUE -> SPEED; BATTERIES -> BATTERY; else -> told }
        val new = when (told) {
            // Field 2 says that the speed is to be trusted.
            SPEED, SPEED_TRUE -> if ((value != null || fields[2] == 1L) && v in 0..20_000) d.copy(speedKmh = v / 100.0, standing = v == 0L) else null
            CADENCE -> if (v in 0..600) d.copy(cadence = (v / 2).toInt()) else null
            RIDER_POWER -> if (v in 0..5_000) d.copy(riderPower = v.toInt()) else null
            BATTERY -> if (value in 0L..100L) d.copy(battery = v.toInt()) else null
            // With two batteries this one is for both, but it comes only at the beginning.
            BATTERIES -> if (value in 0L..100L && d.battery == null) d.copy(battery = v.toInt()) else null
            ODOMETER -> if (value in 0L..0xFFFFFFFFL) d.copy(odometerM = v) else null
            else -> null
        }
        return new?.let { id to it }
    }

    companion object {
        const val SPEED = 0x982D
        private const val SPEED_TRUE = 0x9808
        const val CADENCE = 0x985A
        const val RIDER_POWER = 0x985B
        const val BATTERY = 0x8088
        private const val BATTERIES = 0x80BC
        const val ODOMETER = 0x9818

        private const val MESSAGES = 1
        private const val ENDS_HERE = 0x10
        private const val TOLD_BY_ITSELF = 0x8000
        private const val ANSWERED = 0xC0.toByte()
        private const val LONGEST = 4_096

        /** The question for one number; [turn] tells the answers to several questions apart. */
        fun question(address: Int, turn: Int): ByteArray =
            byteArrayOf(0x30, 5, 0x40, 0x80.toByte(), (address shr 8).toByte(), address.toByte(), (turn and 0x0F).toByte())
    }
}
