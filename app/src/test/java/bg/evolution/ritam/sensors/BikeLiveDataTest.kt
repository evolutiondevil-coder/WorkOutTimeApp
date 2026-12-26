package bg.evolution.ritam.sensors

import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import org.junit.Test

/** Messages as a bike writes them, built here by hand from Bosch's specification. */
object BikeMessage {
    private fun varint(v: Long): ByteArray {
        val out = ArrayList<Byte>()
        var rest = v
        do {
            val low = (rest and 0x7F).toInt()
            rest = rest ushr 7
            out += (if (rest != 0L) low or 0x80 else low).toByte()
        } while (rest != 0L)
        return out.toByteArray()
    }

    fun number(field: Int, value: Long) = varint(field.toLong() shl 3) + varint(value)

    /** A field of another kind, which a later version might bring. */
    fun other(field: Int, wire: Int, content: ByteArray) = varint((field.toLong() shl 3) or wire.toLong()) + content

    fun of(speedKmh: Double? = null, cadence: Int? = null, power: Int? = null, battery: Int? = null, odometerM: Long? = null, standing: Boolean? = null): ByteArray {
        var m = ByteArray(0)
        speedKmh?.let { m += number(1, Math.round(it * 100)) }
        cadence?.let { m += number(2, it.toLong()) }
        power?.let { m += number(5, it.toLong()) }
        battery?.let { m += number(10, it.toLong()) }
        odometerM?.let { m += number(12, it) }
        standing?.let { m += number(25, if (it) 1 else 0) }
        return m
    }
}

class BikeLiveDataTest {
    private val whole = BikeMessage.of(speedKmh = 24.37, cadence = 78, power = 164, battery = 81, odometerM = 4_213_777, standing = false)

    private fun merge(old: BikeData, message: ByteArray) = BikeLiveData.merge(old, message)?.data

    @Test fun everythingAtOnce() {
        assertThat(merge(BikeData(), whole)).isEqualTo(BikeData(24.37, 78, 164, 81, 4_213_777, false))
    }

    /** Written out by the bytes, so that a mistake in the builder above wouldn't hide one in the reader. */
    @Test fun byteForByte() {
        // Field 1 = 2437 (24,37 km/h), field 10 = 81 %.
        val bytes = byteArrayOf(0x08, 0x85.toByte(), 0x13, 0x50, 0x51)
        assertThat(merge(BikeData(), bytes)).isEqualTo(BikeData(speedKmh = 24.37, battery = 81))
    }

    @Test fun whatIsMissingHasNotChanged() {
        val before = merge(BikeData(), whole)!!
        assertThat(merge(before, BikeMessage.of(speedKmh = 25.0))).isEqualTo(before.copy(speedKmh = 25.0))
        // Zero is something else than nothing.
        assertThat(merge(before, BikeMessage.of(speedKmh = 0.0, cadence = 0, power = 0, standing = true)))
            .isEqualTo(before.copy(speedKmh = 0.0, cadence = 0, riderPower = 0, standing = true))
        assertThat(merge(before, ByteArray(0))).isEqualTo(before)
    }

    @Test fun pedallingBackwardsIsNoCadence() {
        assertThat(merge(BikeData(), BikeMessage.of(cadence = -35))).isEqualTo(BikeData(cadence = 0))
    }

    @Test fun fieldsOfLaterVersionsArePassedOver() {
        val strange = BikeMessage.number(7, 500) + BikeMessage.other(40, 2, byteArrayOf(3, 1, 2, 3)) + BikeMessage.other(41, 5, ByteArray(4)) +
            BikeMessage.other(300, 1, ByteArray(8)) + BikeMessage.of(battery = 55)
        assertThat(merge(BikeData(), strange)).isEqualTo(BikeData(battery = 55))
    }

    @Test fun impossibleNumbersAreNotTaken() {
        val before = BikeData(20.0, 70, 100, 50, 1_000, false)
        val wild = BikeMessage.of(speedKmh = 900.0, cadence = 5_000, power = 90_000, battery = 255, odometerM = -1)
        assertThat(merge(before, wild)).isEqualTo(before)
    }

    /** Cut anywhere, a message is either whole up to there or thrown away; it never brings a wrong number. */
    @Test fun aMessageCutShort() {
        val full = merge(BikeData(), whole)!!
        for (n in 0 until whole.size) {
            val got = merge(BikeData(), whole.copyOf(n)) ?: continue
            for ((a, b) in listOf(got.speedKmh to full.speedKmh, got.cadence to full.cadence, got.riderPower to full.riderPower, got.battery to full.battery, got.odometerM to full.odometerM, got.standing to full.standing)) {
                if (a != null) assertWithMessage("cut at $n").that(a).isEqualTo(b)
            }
        }
        // What came before the cut counts, and it is known that there was more.
        val cut = BikeLiveData.merge(BikeData(), whole.copyOf(whole.size - 1))!!
        assertThat(cut.data).isEqualTo(full.copy(standing = null))
        assertThat(cut.whole).isFalse()
        assertThat(BikeLiveData.merge(BikeData(), whole)!!.whole).isTrue()
        assertThat(BikeLiveData.merge(BikeData(), byteArrayOf(0x12, 0x7F))!!.whole).isFalse()
        // No message at all, whatever it is.
        assertThat(merge(BikeData(), ByteArray(12) { 0xFF.toByte() })).isNull()
        assertThat(merge(BikeData(), byteArrayOf(0))).isNull()
        assertThat(merge(BikeData(), byteArrayOf(0x0B))).isNull()
    }

    /** A bike may answer without telling anything that could be shown. */
    @Test fun answersWithoutNumbers() {
        assertThat(BikeLiveData.merge(BikeData(), ByteArray(0))!!.numbers).isEqualTo(0)
        // The time, the light, the lock and whether it stands.
        val idle = BikeMessage.number(11, 1_798_000_000) + BikeMessage.number(17, 1) + BikeMessage.number(21, 0) + BikeMessage.of(standing = true)
        assertThat(BikeLiveData.merge(BikeData(), idle)!!.numbers).isEqualTo(0)
        assertThat(BikeLiveData.merge(BikeData(), BikeMessage.of(battery = 300))!!.numbers).isEqualTo(0)
        assertThat(BikeLiveData.merge(BikeData(), whole)!!.numbers).isEqualTo(5)
        assertThat(BikeLiveData.merge(BikeData(), BikeMessage.of(speedKmh = 0.0))!!.numbers).isEqualTo(1)
    }

    @Test fun describedForTheTechnicalDetails() {
        assertThat(BikeLiveData.describe(ByteArray(0))).isEmpty()
        assertThat(BikeLiveData.describe(BikeMessage.of(speedKmh = 24.37, battery = 81) + BikeMessage.other(3, 2, byteArrayOf(2, 87, 72)))).isEqualTo("1=2437 10=81 3=[2 B]")
        assertThat(BikeLiveData.describe(byteArrayOf(0x50, 0x51, 0x08))).isEqualTo("10=81 …")
        assertThat(BikeLiveData.describe(byteArrayOf(0x50, 0x51, 0))).isEqualTo("10=81 ?")
    }

    @Test fun namesOfBikes() {
        for (n in listOf("smart system eBike", "eBike 1234", "Bosch eBike", "Purion 200", "Kiox 300", "BRC3800")) assertWithMessage(n).that(BikeLink.isBike(n)).isTrue()
        for (n in listOf("JBL Flip 5", "Polar H10 8A2B4C21", "Galaxy Watch6", "AA:BB:CC:DD:EE:FF")) assertWithMessage(n).that(BikeLink.isBike(n)).isFalse()
    }
}
