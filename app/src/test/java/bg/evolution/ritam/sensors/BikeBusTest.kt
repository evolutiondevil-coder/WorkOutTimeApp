package bg.evolution.ritam.sensors

import com.google.common.truth.Truth.assertThat
import org.junit.Test

/** Messages as a bike sends them to eBike Flow. */
object BusMessage {
    fun frame(content: ByteArray, channel: Int = 1, ends: Boolean = true) =
        byteArrayOf(((channel shl 5) or (if (ends) 0x10 else 0) or (content.size shr 8)).toByte(), content.size.toByte()) + content

    private fun address(id: Int) = byteArrayOf((id shr 8).toByte(), id.toByte())

    /** Told by itself; zero is left out. */
    fun of(id: Int, value: Long) = frame(address(id) + if (value == 0L) ByteArray(0) else BikeMessage.number(1, value))
    fun speed(kmh: Double) = Math.round(kmh * 100).let { frame(address(BikeBus.SPEED) + (if (it == 0L) ByteArray(0) else BikeMessage.number(1, it)) + BikeMessage.number(2, 1)) }
    fun answer(id: Int, value: Long) = frame(address(id and 0x7FFF) + bytes(0xC0, 0x80, 0x10) + BikeMessage.number(1, value))
    fun speedAnswer(kmh: Double) = frame(address(BikeBus.SPEED and 0x7FFF) + bytes(0xC0, 0x80, 0x1A) + speed(kmh).drop(4).toByteArray())
    fun namesAnswer(id: Int, vararg names: String) = frame(address(id and 0x7FFF) + bytes(0xC0, 0x80, 0x12) + names.fold(ByteArray(0)) { all, n -> all + byteArrayOf(0x0A, n.toByteArray().size.toByte()) + n.toByteArray() })
    fun bytes(vararg b: Int) = ByteArray(b.size) { b[it].toByte() }
}

class BikeBusTest {
    private fun read(vararg packets: ByteArray, from: BikeData = BikeData()): BikeData = BikeBus().let { b -> packets.fold(from) { d, p -> b.merge(d, p).data } }

    @Test fun severalMessagesInOnePacket() {
        val packet = BusMessage.of(0x9809, 3) + BusMessage.speed(9.23) + BusMessage.of(BikeBus.CADENCE, 90) + BusMessage.of(BikeBus.RIDER_POWER, 236) +
            BusMessage.of(BikeBus.BATTERY, 93) + BusMessage.of(BikeBus.ODOMETER, 3_156_363)
        val t = BikeBus().merge(BikeData(), packet)
        assertThat(t.data).isEqualTo(BikeData(9.23, 45, 236, 93, 3_156_363, false, mode = 3))
        assertThat(t.messages).isEqualTo(6)
        assertThat(t.numbers).containsExactly(BikeBus.MODE, 3L, BikeBus.SPEED, 923L, BikeBus.CADENCE, 90L, BikeBus.RIDER_POWER, 236L, BikeBus.BATTERY, 93L, BikeBus.ODOMETER, 3_156_363L).inOrder()
    }

    @Test fun zeroIsLeftOut() {
        val riding = BikeData(20.0, 80, 150, 93, 1_000, false)
        assertThat(read(BusMessage.speed(0.0), BusMessage.of(BikeBus.CADENCE, 0), BusMessage.of(BikeBus.RIDER_POWER, 0), from = riding)).isEqualTo(BikeData(0.0, 0, 0, 93, 1_000, true))
        // An empty battery or a bike that has never been ridden is rather something unknown.
        assertThat(read(BusMessage.of(BikeBus.BATTERY, 0), BusMessage.of(BikeBus.ODOMETER, 0), BusMessage.of(BikeBus.SPEED, 0), from = riding)).isEqualTo(riding)
    }

    @Test fun answersToQuestions() {
        assertThat(read(BusMessage.answer(BikeBus.BATTERY, 81))).isEqualTo(BikeData(battery = 81))
        // Nothing to tell, an order taken, and an order of eBike Flow's.
        for (b in listOf(BusMessage.bytes(0x00, 0x88, 0xC0, 0x80, 0x10), BusMessage.bytes(0x18, 0x5A, 0xC0, 0x80, 0x71), BusMessage.bytes(0x18, 0x5A, 0xC0, 0x80, 0x71, 0x08, 0x05), BusMessage.bytes(0x18, 0x5B, 0xC1, 0x80, 0x74, 0x08, 0x05)))
            BikeBus().merge(BikeData(), BusMessage.frame(b)).let { assertThat(it.numbers).isEmpty(); assertThat(it.refused).isEmpty(); assertThat(it.data).isEqualTo(BikeData()); assertThat(it.messages).isEqualTo(1) }
        // Refused: that says nothing about the bike. What eBike Flow is refused is not for Ritam.
        val no = BikeBus().merge(BikeData(), BusMessage.frame(BusMessage.bytes(0x00, 0xBC, 0x40, 0x80, 0x10, 0x06)) + BusMessage.frame(BusMessage.bytes(0x00, 0x90, 0x41, 0x80, 0x74, 0x06)))
        assertThat(no.refused).containsExactly(BikeBus.BATTERY_SHOWN, 6)
        assertThat(no.messages).isEqualTo(1)
        assertThat(BikeBus().merge(BikeData(), BusMessage.frame(BusMessage.bytes(0x18, 0x5A, 0xC0, 0x80, 0x71))).taken).containsExactly(BikeBus.CADENCE)
        assertThat(BikeBus().merge(BikeData(), BusMessage.answer(BikeBus.BATTERY, 81)).taken).isEmpty()
        assertThat(BikeBus.question(BikeBus.BATTERY, 0)).isEqualTo(BusMessage.bytes(0x30, 5, 0x40, 0x80, 0x80, 0x88, 0))
        assertThat(BikeBus.question(BikeBus.ODOMETER, 17).last()).isEqualTo(1)
        assertThat(BikeBus.order(BikeBus.SPEED, 18)).isEqualTo(BusMessage.bytes(0x30, 5, 0x40, 0x80, 0x98, 0x2D, 0x62))
    }

    @Test fun aMessageInSeveralFrames() {
        val whole = BusMessage.of(BikeBus.ODOMETER, 4_213_777).drop(2).toByteArray()
        val first = BusMessage.frame(whole.copyOf(3), ends = false)
        val rest = BusMessage.frame(whole.copyOfRange(3, whole.size))
        assertThat(read(first, rest)).isEqualTo(BikeData(odometerM = 4_213_777))
        // Another channel may come in between.
        assertThat(read(first + BusMessage.frame(BusMessage.bytes(2, 9), channel = 0), rest)).isEqualTo(BikeData(odometerM = 4_213_777))
        assertThat(read(rest)).isEqualTo(BikeData())
    }

    /** As on a real bike: its display said 29 % when the battery as a whole had 32 %. */
    @Test fun theChargeTheBikeShows() {
        val whole = BusMessage.of(BikeBus.BATTERY, 32)
        val shown = BusMessage.of(BikeBus.BATTERY_SHOWN, 29)
        assertThat(read(whole).battery).isEqualTo(32)
        assertThat(read(shown).battery).isEqualTo(29)
        assertThat(read(whole, shown).battery).isEqualTo(29)
        assertThat(read(shown, whole).battery).isEqualTo(29)
        assertThat(read(whole, shown, whole, BusMessage.answer(BikeBus.BATTERY_SHOWN, 28)).battery).isEqualTo(28)
        // Told only at the beginning, it goes down along with the other, and never below nothing.
        for (first in listOf(listOf(whole, shown), listOf(shown, whole))) {
            assertThat(read(*first.toTypedArray(), BusMessage.of(BikeBus.BATTERY, 25)).battery).isEqualTo(22)
            assertThat(read(*first.toTypedArray(), BusMessage.of(BikeBus.BATTERY, 2)).battery).isEqualTo(0)
        }
    }

    /** The messages of the mode, the motor and the names as they were recorded from real bikes. */
    @Test fun theModeAndTheMotor() {
        assertThat(read(BusMessage.bytes(0x30, 4, 0x98, 0x09, 8, 4), BusMessage.bytes(0x30, 5, 0x98, 0x5D, 8, 0xF6, 1))).isEqualTo(BikeData(mode = 4, motorPower = 246))
        assertThat(read(BusMessage.bytes(0x30, 2, 0x98, 0x09), BusMessage.bytes(0x30, 2, 0x98, 0x5D), from = BikeData(mode = 4, motorPower = 246))).isEqualTo(BikeData(mode = 0, motorPower = 0))
        // Asked while it stands, a bike may have nothing to say about them: that is not the same as "off".
        val nothing = arrayOf(BusMessage.bytes(0x30, 5, 0x18, 0x09, 0xC0, 0x80, 0x10), BusMessage.bytes(0x30, 5, 0x18, 0x5D, 0xC0, 0x80, 0x11))
        assertThat(read(*nothing, from = BikeData(mode = 4, motorPower = 246))).isEqualTo(BikeData(mode = 4, motorPower = 246))
        assertThat(read(BusMessage.of(BikeBus.MODE, 40), BusMessage.of(BikeBus.MOTOR_POWER, 6_000))).isEqualTo(BikeData())
        assertThat(read(BusMessage.namesAnswer(BikeBus.MODE_NAMES, "OFF", "ECO", "TOUR+", "eMTB-shortcrank", "TURBO")).modeNames).containsExactly("OFF", "ECO", "TOUR+", "eMTB", "TURBO").inOrder()
        assertThat(read(BusMessage.namesAnswer(BikeBus.MODE_SHORT_NAMES, "E:C|O", "Спорт")).modeNames).containsExactly("ECO", "Спорт").inOrder()
        assertThat(read(BusMessage.namesAnswer(BikeBus.MODE_NAMES)).modeNames).isEmpty()
        assertThat(read(BusMessage.frame(BusMessage.bytes(0x18, 0x0D, 0xC0, 0x80, 0x10, 0x0A, 9, 65)))).isEqualTo(BikeData())
    }

    @Test fun theChargeBehindTheDecimalPoint() {
        val b = BikeBus()
        var d = BikeData()
        fun told(id: Int, value: Long): Double? { d = b.merge(d, BusMessage.of(id, value)).data; return d.charge }
        assertThat(told(BikeBus.ENERGY, 5_792)).isNull()
        // 80 % of the whole battery, of which the bike shows 78 %.
        d = d.copy(charge = null)
        assertThat(told(BikeBus.BATTERY, 80)).isWithin(1e-9).of(80.0)
        val c = BikeBus()
        d = BikeData()
        for ((id, v) in listOf(BikeBus.BATTERY to 80L, BikeBus.BATTERY_SHOWN to 78L)) d = c.merge(d, BusMessage.of(id, v)).data
        d = c.merge(d, BusMessage.of(BikeBus.ENERGY, 5_792)).data
        assertThat(d.charge).isWithin(1e-9).of(78.0)
        d = c.merge(d, BusMessage.of(BikeBus.ENERGY, 5_756)).data
        assertThat(d.charge!!).isWithin(0.01).of(77.5)
        // A percent less on the display doesn't make it jump.
        d = c.merge(d, BusMessage.of(BikeBus.BATTERY_SHOWN, 77)).data
        assertThat(d.charge!!).isWithin(0.01).of(77.5)
        assertThat(d.battery).isEqualTo(77)
    }

    @Test fun nonsenseChangesNothing() {
        val good = BusMessage.of(BikeBus.BATTERY, 81)
        for (n in 0 until good.size) assertThat(read(good.copyOf(n))).isEqualTo(BikeData())
        assertThat(read(BusMessage.of(BikeBus.BATTERY, 101), BusMessage.speed(400.0), BusMessage.of(BikeBus.RIDER_POWER, 60_000))).isEqualTo(BikeData())
        // Whatever comes, it neither falls over nor makes up impossible numbers.
        val random = java.util.Random(7)
        val b = BikeBus()
        var d = BikeData()
        repeat(20_000) { d = b.merge(d, ByteArray(random.nextInt(60)).also(random::nextBytes)).data }
        assertThat(d.battery ?: 0).isIn(com.google.common.collect.Range.closed(0, 100))
    }
}
