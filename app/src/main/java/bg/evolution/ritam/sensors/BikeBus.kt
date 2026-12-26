package bg.evolution.ritam.sensors

/**
 * Reads what a Bosch bike of the smart system sends to the phone for eBike Flow, for bikes that
 * leave the Live Data Interface ([BikeLiveData]) empty. Bosch hasn't published this; the format was
 * worked out by redundo.app (github.com/radiohound/bosch-smart-system-ble, CC BY 4.0), by Remko Weijnen
 * (github.com/rweijnen/bosch-bes3-reader) and others.
 *
 * What arrives is a row of frames: two bytes with the channel, whether the message ends here and
 * the length, then the content. A message on channel 1 begins with the two bytes of a number's
 * address, followed by its value as field 1 of a protobuf message. Zero is left out.
 *
 * Most numbers are sent only while somebody has ordered them ([order]); a [question] is answered once.
 *
 * Keeps the beginning of a message that goes on in the next frame, so there is one per connection.
 */
class BikeBus {
    /**
     * [numbers]: what was told for the rider, by address, as it came; [messages]: all that came,
     * whatever about; [refused]: which addresses weren't answered, and why, by the bike's own number;
     * [taken]: the addresses whose [order] was accepted.
     */
    class Told(val data: BikeData, val numbers: Map<Int, Long>, val messages: Int, val refused: Map<Int, Int>, val taken: Set<Int>) {
        val speed get() = SPEED in numbers || SPEED_TRUE in numbers
    }

    private var begun = ByteArray(0)

    /** The charge the bike shows, and the charge of the whole battery when that was told; see [charge]. */
    private var shown: Int? = null
    private var wholeThen: Int? = null
    private var whole: Int? = null

    fun merge(old: BikeData, packet: ByteArray): Told {
        var d = old
        val numbers = LinkedHashMap<Int, Long>()
        val refused = LinkedHashMap<Int, Int>()
        val taken = LinkedHashSet<Int>()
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
                    val no = refusal(message)
                    if (no != null) {
                        refused[no.first] = no.second
                    } else {
                        messages++
                        if (isTaken(message)) taken += address(message) or TOLD_BY_ITSELF
                        read(d, message, numbers)?.let { d = it }
                    }
                }
            }
            at = end
        }
        return Told(d, numbers, messages, refused, taken)
    }

    private fun address(m: ByteArray) = (m[0].toInt() and 0xFF shl 8) or (m[1].toInt() and 0xFF)

    /** The address and the reason, when [m] says that Ritam doesn't get what it asked for. */
    private fun refusal(m: ByteArray): Pair<Int, Int>? =
        if (m.size == 6 && address(m) and TOLD_BY_ITSELF == 0 && m[2] == REFUSED && m[3] == ME) (address(m) or TOLD_BY_ITSELF) to m[5].toInt() else null

    private fun isTaken(m: ByteArray) =
        m.size >= 5 && address(m) and TOLD_BY_ITSELF == 0 && m[2] == ANSWERED && m[3] == ME && m[4].toInt() shr 4 == AN_ORDER + 1

    /** One message; null when it isn't about a number for the rider. */
    private fun read(d: BikeData, m: ByteArray, numbers: MutableMap<Int, Long>): BikeData? {
        if (m.size < 2) return null
        val address = address(m)
        // Without the top bit it is the answer to a question, with three more bytes before the value.
        val answer = address and TOLD_BY_ITSELF == 0
        if (answer && (m.size < 6 || m[2] != ANSWERED || m[3] != ME || m[4].toInt() shr 4 != AN_ANSWER)) return null
        val fields = HashMap<Int, Long>()
        if (!BikeLiveData.numbers(m.copyOfRange(if (answer) 5 else 2, m.size), fields::put)) return null
        val value = fields[1]
        val v = value ?: 0
        val told = address or TOLD_BY_ITSELF
        val new = when (told) {
            // Field 2 says that the speed is to be trusted.
            SPEED, SPEED_TRUE -> if ((value != null || fields[2] == 1L) && v in 0..20_000) d.copy(speedKmh = v / 100.0, standing = v == 0L) else null
            CADENCE -> if (v in 0..600) d.copy(cadence = (v / 2).toInt()) else null
            RIDER_POWER -> if (v in 0..5_000) d.copy(riderPower = v.toInt()) else null
            BATTERY -> if (value in 0L..100L) { whole = v.toInt(); d.copy(battery = charge()) } else null
            BATTERY_SHOWN -> if (value in 0L..100L) { shown = v.toInt(); wholeThen = whole; d.copy(battery = charge()) } else null
            ODOMETER -> if (value in 0L..0xFFFFFFFFL) d.copy(odometerM = v) else null
            else -> null
        }
        if (new != null) numbers[told] = v
        return new
    }

    /**
     * The charge as the bike shows it to the rider, which leaves out what the battery keeps for
     * itself: 29 % when the battery as a whole has 32 %. Where only that one is told, it has to do;
     * and when the shown one was told long ago, it goes down along with the other.
     */
    private fun charge(): Int? {
        val s = shown ?: return whole
        val w = whole ?: return s
        val then = wholeThen ?: w.also { wholeThen = it }
        return (s + w - then).coerceIn(0, 100)
    }

    companion object {
        const val SPEED = 0x982D
        private const val SPEED_TRUE = 0x9808
        const val CADENCE = 0x985A
        const val RIDER_POWER = 0x985B
        const val BATTERY = 0x8088
        /** For the rider and, where there are two batteries, for both of them. */
        const val BATTERY_SHOWN = 0x80BC
        const val ODOMETER = 0x9818

        private const val MESSAGES = 1
        private const val ENDS_HERE = 0x10
        private const val TOLD_BY_ITSELF = 0x8000
        private const val ANSWERED = 0xC0.toByte()
        private const val REFUSED = 0x40.toByte()
        /** Whom the answer is for: eBike Flow asks by another name most of the time. */
        private const val ME = 0x80.toByte()
        private const val AN_ANSWER = 1
        private const val AN_ORDER = 6
        private const val LONGEST = 4_096

        /** The question for one number; [turn] tells the answers to several questions apart. */
        fun question(address: Int, turn: Int): ByteArray = request(address, turn, 0)

        /** Orders a number: the bike tells it now and whenever it changes, until it is turned off. */
        fun order(address: Int, turn: Int): ByteArray = request(address, turn, AN_ORDER)

        private fun request(address: Int, turn: Int, what: Int) =
            byteArrayOf(0x30, 5, 0x40, ME, (address shr 8).toByte(), address.toByte(), (what shl 4 or (turn and 0x0F)).toByte())
    }
}
