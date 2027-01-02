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
 * The bike asks the phone, too ([Ask]). When it is turned on it wants to know whether the phone can
 * follow its start and then tells how far it is. A phone that listens without answering ([reply]) is
 * given up: the channel stays silent until the bike is turned off and on. Found by Truuplei
 * (github.com/rweijnen/bosch-bes3-reader/pull/3), confirmed on a bike by redundo.app.
 *
 * Keeps the beginning of a message that goes on in the next frame, so there is one per connection.
 */
class BikeBus {
    /**
     * [numbers]: what was told for the rider, by address, as it came; [messages]: all that came,
     * whatever about; [refused]: which addresses weren't answered, and why, by the bike's own number;
     * [taken]: the addresses whose [order] was accepted; [asks]: what the bike wants from the phone.
     */
    class Told(val data: BikeData, val numbers: Map<Int, Long>, val messages: Int, val refused: Map<Int, Int>, val taken: Set<Int>, val asks: List<Ask>) {
        val speed get() = SPEED in numbers || SPEED_TRUE in numbers
    }

    /** The bike asks the phone for what it keeps at address [id], or writes [value] there. [from], [what] and [turn] belong in the [reply]. */
    class Ask(val id: Int, val value: Long?, internal val from: Int, internal val what: Int, internal val turn: Int) {
        /** The bike has started and tells everything from now on. */
        val started get() = id == STAGE && what == A_CHANGE && value == LAST_STAGE
    }

    private var begun = ByteArray(0)

    /** The charge the bike shows, and the charge of the whole battery when that was told; see [charge]. */
    private var shown: Int? = null
    private var wholeThen: Int? = null
    private var whole: Int? = null
    /** What is left in the battery, in tenths of a watt-hour, and how much of that is one percent. */
    private var energy: Long? = null
    private var perPercent: Double? = null
    /** The percents the battery keeps for itself. */
    private var kept = 0

    fun merge(old: BikeData, packet: ByteArray): Told {
        var d = old
        val numbers = LinkedHashMap<Int, Long>()
        val refused = LinkedHashMap<Int, Int>()
        val taken = LinkedHashSet<Int>()
        val asks = ArrayList<Ask>()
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
                    val ask = asked(message)
                    if (no != null) {
                        refused[no.first] = no.second
                    } else if (ask != null) {
                        messages++
                        asks += ask
                    } else {
                        messages++
                        if (isTaken(message)) taken += address(message) or TOLD_BY_ITSELF
                        read(d, message, numbers)?.let { d = it }
                    }
                }
            }
            at = end
        }
        return Told(d, numbers, messages, refused, taken, asks)
    }

    private fun address(m: ByteArray) = (m[0].toInt() and 0xFF shl 8) or (m[1].toInt() and 0xFF)

    /** The address and the reason, when [m] says that Ritam doesn't get what it asked for. */
    private fun refusal(m: ByteArray): Pair<Int, Int>? =
        if (m.size == 6 && address(m) and TOLD_BY_ITSELF == 0 && m[2] == REFUSED && m[3] == ME) (address(m) or TOLD_BY_ITSELF) to m[5].toInt() else null

    /** Set apart from an answer by what it is about: answers are for [ME], and their kinds are odd numbers. */
    private fun asked(m: ByteArray): Ask? {
        if (m.size < 5 || address(m) and TOLD_BY_ITSELF != 0 || m[2].toInt() and 0x7F != PHONE || m[3] == ME) return null
        val what = m[4].toInt() and 0xFF shr 4
        if (what and 1 != 0) return null
        val fields = HashMap<Int, Long>()
        val value = if (BikeLiveData.numbers(m.copyOfRange(5, m.size), fields::put)) fields[1] else null
        return Ask((PHONE shl 8) or (m[3].toInt() and 0xFF), value, address(m), what, m[4].toInt() and 0x0F)
    }

    private fun isTaken(m: ByteArray) =
        m.size >= 5 && address(m) and TOLD_BY_ITSELF == 0 && m[2] == ANSWERED && m[3] == ME && m[4].toInt() shr 4 == AN_ORDER + 1

    /** One message; null when it isn't about a number for the rider. */
    private fun read(d: BikeData, m: ByteArray, numbers: MutableMap<Int, Long>): BikeData? {
        if (m.size < 2) return null
        val address = address(m)
        // Without the top bit it is the answer to a question, with three more bytes before the value.
        val answer = address and TOLD_BY_ITSELF == 0
        if (answer && (m.size < 6 || m[2] != ANSWERED || m[3] != ME || m[4].toInt() shr 4 != AN_ANSWER)) return null
        val told = address or TOLD_BY_ITSELF
        val content = m.copyOfRange(if (answer) 5 else 2, m.size)
        if (told == MODE_NAMES || told == MODE_SHORT_NAMES) {
            val names = BikeLiveData.texts(content)?.map(::tidy)?.takeIf { it.isNotEmpty() && it.size <= MOST_MODES } ?: return null
            numbers[told] = names.size.toLong()
            return d.copy(modeNames = names)
        }
        val fields = HashMap<Int, Long>()
        if (!BikeLiveData.numbers(content, fields::put)) return null
        val value = fields[1]
        val v = value ?: 0
        val new = when (told) {
            // Field 2 says that the speed is to be trusted.
            SPEED, SPEED_TRUE -> if ((value != null || fields[2] == 1L) && v in 0..20_000) d.copy(speedKmh = v / 100.0, standing = v == 0L) else null
            CADENCE -> if (v in 0..600) d.copy(cadence = (v / 2).toInt()) else null
            RIDER_POWER -> if (v in 0..5_000) d.copy(riderPower = v.toInt()) else null
            BATTERY -> if (value in 0L..100L) { whole = v.toInt(); d.copy(battery = charge(), charge = exact()) } else null
            BATTERY_SHOWN -> if (value in 0L..100L) { shown = v.toInt(); wholeThen = whole; d.copy(battery = charge(), charge = exact()) } else null
            ENERGY -> if (value in 1L..50_000L) { energy = v; d.copy(charge = exact()) } else null
            // An answer without a number only says that there is nothing to tell just now; told by itself, it is a zero.
            MODE -> if ((value != null || !answer) && v in 0 until MOST_MODES) d.copy(mode = v.toInt()) else null
            MOTOR_POWER -> if ((value != null || !answer) && v in 0..5_000) d.copy(motorPower = v.toInt()) else null
            ODOMETER -> if (value in 0L..0xFFFFFFFFL) d.copy(odometerM = v) else null
            // An answer without a number doesn't mean zero here either; told by itself, it does.
            TRIP_TIME -> if ((value != null || !answer) && v in 0..LONGEST_TRIP) d.copy(trip = d.trip.at(v)) else null
            TRIP_FROM -> if (value in 1L..0xFFFFFFFFL) d.copy(trip = d.trip.copy(fromM = v)) else null
            TRIP_START -> started(v)?.let { d.copy(trip = d.trip.copy(startedAt = it)) }
            TRIP_AVG_SPEED -> if ((value != null || !answer) && v in 0..20_000) d.copy(trip = d.trip.copy(avgKmh = v / 100.0)) else null
            TRIP_MAX_SPEED -> if ((value != null || !answer) && v in 0..20_000) d.copy(trip = d.trip.copy(maxKmh = v / 100.0)) else null
            TRIP_AVG_POWER -> if (value in 1L..5_000L) d.copy(trip = d.trip.copy(avgPower = v.toInt())) else null
            TRIP_MAX_POWER -> if (value in 1L..5_000L) d.copy(trip = d.trip.copy(maxPower = v.toInt())) else null
            TRIP_AVG_CADENCE -> if (value in 1L..600L) d.copy(trip = d.trip.copy(avgCadence = (v / 2).toInt())) else null
            TRIP_SHARE -> if (value in 1L..100L) d.copy(trip = d.trip.copy(riderShare = v.toInt())) else null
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

    /**
     * The same with what is behind the decimal point, from the energy left in the battery. How much
     * a percent is and what is kept is worked out once: otherwise it would jump with each percent.
     */
    private fun exact(): Double? {
        val e = energy ?: return null
        val s = shown ?: whole ?: return null
        val w = whole ?: s
        val one = perPercent ?: if (w < 5) return null else (e / w.toDouble()).also { perPercent = it; kept = (wholeThen ?: w) - s }
        return (e / one - kept).coerceIn(0.0, 100.0)
    }

    /** The ride at [sec] seconds; fewer than before means that the bike has begun a new one. */
    private fun BikeTrip.at(sec: Long): BikeTrip = if (sec + 5 < (movingSec ?: 0)) BikeTrip(movingSec = sec) else copy(movingSec = sec)

    /** Seconds since 1970, sent in the way for numbers that may be negative, which is twice as much. */
    private fun started(v: Long): Long? = (if (v > 3_000_000_000) v / 2 else v).takeIf { it in 1_600_000_000..3_000_000_000 }?.times(1000)

    /** The bike tells two kinds of its mode eMTB apart that mean the same to the rider. */
    private fun tidy(name: String) = name.filter { it >= ' ' && it !in SEPARATORS }.removeSuffix("-shortcrank").trim().take(12)

    companion object {
        const val SPEED = 0x982D
        const val SPEED_TRUE = 0x9808
        const val CADENCE = 0x985A
        const val RIDER_POWER = 0x985B
        const val BATTERY = 0x8088
        /** For the rider and, where there are two batteries, for both of them. */
        const val BATTERY_SHOWN = 0x80BC
        const val ODOMETER = 0x9818
        /** What is left for the rider, in tenths of a watt-hour. */
        const val ENERGY = 0x8091
        const val MODE = 0x9809
        const val MOTOR_POWER = 0x985D
        /** What the modes are called, in the order in which [MODE] counts them; bikes have one, the other or both. */
        const val MODE_NAMES = 0x980D
        const val MODE_SHORT_NAMES = 0x980C

        /**
         * The bike's own count of the ride ([BikeTrip]): seconds in motion, the odometer and the time
         * at its beginning, hundredths of km/h, watts, half turns, percent. In the recordings of
         * RobbyPee (github.com/RobbyPee/Bosch-Smart-System-Ebike-Garmin-Android) average speed times
         * seconds is, to the metre, the odometer less where it began.
         */
        const val TRIP_TIME = 0xA243
        const val TRIP_FROM = 0xA245
        const val TRIP_START = 0xA242
        const val TRIP_AVG_SPEED = 0xA246
        const val TRIP_MAX_SPEED = 0xA247
        const val TRIP_AVG_CADENCE = 0xA248
        const val TRIP_AVG_POWER = 0xA24A
        const val TRIP_MAX_POWER = 0xA24B
        const val TRIP_SHARE = 0xA254

        private const val LONGEST_TRIP = 10_000_000L
        private const val MOST_MODES = 9
        /** The journal puts these between the names. */
        private const val SEPARATORS = "|:,"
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
        /** The reason with which a bike that is still starting refuses; the others are for good. */
        const val NOT_READY = 3

        /** The phone's own addresses begin with this. At one it says what it can do, at the other the bike writes how far its start is. */
        private const val PHONE = 0x40
        const val ABLE = 0x40AA
        const val STAGE = 0x40A9
        private const val LAST_STAGE = 9L
        private const val A_QUESTION = 0
        private const val A_CHANGE = 2

        /**
         * What a phone with eBike Flow says to [ask], as far as Ritam can say it: that it follows the
         * bike's start, and that it has heard how far that is. Null for everything else, which is Flow's to answer.
         */
        fun reply(ask: Ask): ByteArray? {
            val content = when {
                ask.id == ABLE && ask.what == A_QUESTION -> byteArrayOf(0x18, 1)
                ask.id == STAGE && ask.what == A_CHANGE -> ByteArray(0)
                else -> return null
            }
            val to = ask.from or TOLD_BY_ITSELF
            return byteArrayOf(0x30, (5 + content.size).toByte(), PHONE.toByte(), ask.id.toByte(), (to shr 8).toByte(), to.toByte(), (ask.what + 1 shl 4 or ask.turn).toByte()) + content
        }

        /** How eBike Flow opens the channel: the version it speaks, and that the bike needn't wait for leave to go on telling. */
        val OPENING = listOf(byteArrayOf(0x10, 2, 1, 3), byteArrayOf(0x10, 2, 3, MESSAGES.toByte()))

        /** The question for one number; [turn] tells the answers to several questions apart. */
        fun question(address: Int, turn: Int): ByteArray = request(address, turn, 0)

        /** Orders a number: the bike tells it now and whenever it changes, until it is turned off. */
        fun order(address: Int, turn: Int): ByteArray = request(address, turn, AN_ORDER)

        private fun request(address: Int, turn: Int, what: Int) =
            byteArrayOf(0x30, 5, 0x40, ME, (address shr 8).toByte(), address.toByte(), (what shl 4 or (turn and 0x0F)).toByte())
    }
}
