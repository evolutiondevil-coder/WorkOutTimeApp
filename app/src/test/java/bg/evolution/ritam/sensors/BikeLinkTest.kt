package bg.evolution.ritam.sensors

import android.Manifest
import android.app.Application
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothGattService
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.bluetooth.BluetoothStatusCodes
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import bg.evolution.ritam.sensors.BikeState.Link
import com.google.common.truth.Truth.assertThat
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.shadow.api.Shadow
import org.robolectric.shadows.ShadowBluetoothDevice
import org.robolectric.shadows.ShadowBluetoothGatt
import java.util.UUID
import java.util.concurrent.TimeUnit

/** A bike's end of the connection: it notes what the phone asks for, and the test answers. */
@Implements(BluetoothGatt::class)
class ShadowBikeGatt : ShadowBluetoothGatt() {
    val asked = ArrayList<String>()
    var service: BluetoothGattService? = null
    var about: BluetoothGattService? = null
    var bus: BluetoothGattService? = null
    val questions = ArrayList<String>()
    /** The phone does one thing at a time; and what the bike does with a message for it. */
    var busy = false
    var reached: (ByteArray) -> Unit = {}

    @Implementation override fun requestMtu(mtu: Int): Boolean { asked += "mtu $mtu"; return true }
    @Implementation override fun discoverServices(): Boolean { asked += "services"; return true }
    @Implementation override fun getService(uuid: UUID): BluetoothGattService? = listOfNotNull(service, about, bus).firstOrNull { it.uuid == uuid }
    @Implementation override fun setCharacteristicNotification(c: BluetoothGattCharacteristic, on: Boolean): Boolean { asked += (if (c.uuid == BikeLink.BUS_OUT) "bus " else "") + "notify $on"; return true }
    @Implementation(minSdk = 33) override fun writeDescriptor(d: BluetoothGattDescriptor, value: ByteArray): Int { asked += (if (d.characteristic.uuid == BikeLink.BUS_OUT) "bus " else "") + if (value.contentEquals(BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE)) "subscribe" else "unsubscribe"; return BluetoothStatusCodes.SUCCESS }
    @Implementation(minSdk = 33) override fun writeCharacteristic(c: BluetoothGattCharacteristic, value: ByteArray, type: Int): Int {
        check(c.uuid == BikeLink.BUS_IN && type == BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE)
        if (busy) return BluetoothStatusCodes.ERROR_GATT_WRITE_REQUEST_BUSY
        questions += value.joinToString(" ") { "%02x".format(it) }
        android.os.Handler(Looper.getMainLooper()).post { reached(value) }
        return BluetoothStatusCodes.SUCCESS
    }
    @Implementation fun readCharacteristic(c: BluetoothGattCharacteristic): Boolean { asked += if (c.uuid == BikeLink.LIVE_DATA) "read" else "about " + c.uuid.toString().substring(4, 8); return true }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], shadows = [ShadowBikeGatt::class])
class BikeLinkTest {
    private val app = ApplicationProvider.getApplicationContext<Application>()
    private val adapter = app.getSystemService(BluetoothManager::class.java).adapter
    private var chosen: String? = null
    private val found = ArrayList<Pair<String, String>>()
    private var mayAsk = false
    private val link by lazy { BikeLink(app, { chosen }, { mayAsk }) { a, n -> chosen = a; found += a to n } }

    private val liveData = BluetoothGattCharacteristic(BikeLink.LIVE_DATA, BluetoothGattCharacteristic.PROPERTY_NOTIFY or BluetoothGattCharacteristic.PROPERTY_READ, BluetoothGattCharacteristic.PERMISSION_READ)
        .apply { addDescriptor(BluetoothGattDescriptor(HeartRateMonitor.CCC, BluetoothGattDescriptor.PERMISSION_WRITE)) }
    private val service = BluetoothGattService(BikeLink.SERVICE, BluetoothGattService.SERVICE_TYPE_PRIMARY).apply { addCharacteristic(liveData) }

    /** What a bike tells about itself, its serial number included. */
    private fun about(vararg ids: String = arrayOf("2a24", "2a25", "2a26", "2a28")) = BluetoothGattService(BikeLink.ABOUT, BluetoothGattService.SERVICE_TYPE_PRIMARY).apply {
        ids.forEach { addCharacteristic(BluetoothGattCharacteristic(UUID.fromString("0000$it-0000-1000-8000-00805f9b34fb"), BluetoothGattCharacteristic.PROPERTY_READ, BluetoothGattCharacteristic.PERMISSION_READ)) }
    }
    private fun aboutIs(id: String, text: String, status: Int = 0) {
        assertThat(asked.last()).isEqualTo("about $id")
        answers.onCharacteristicRead(gatt, gatt.end().about!!.characteristics.first { it.uuid.toString().startsWith("0000$id") }, text.toByteArray(), status)
    }

    private fun device(address: String, name: String, bond: Int = BluetoothDevice.BOND_BONDED, type: Int = BluetoothDevice.DEVICE_TYPE_LE): BluetoothDevice =
        ShadowBluetoothDevice.newInstance(address).also { shadowOf(it).apply { setName(name); setBondState(bond); setType(type) } }

    private val bike = device("AA:BB:CC:00:00:01", "smart system eBike")
    private val speaker = device("AA:BB:CC:00:00:02", "JBL Flip 5")

    @Before fun phone() {
        shadowOf(app.packageManager).setSystemFeature(PackageManager.FEATURE_BLUETOOTH_LE, true)
        shadowOf(app).grantPermissions(Manifest.permission.BLUETOOTH_CONNECT)
        shadowOf(adapter).setEnabled(true)
        shadowOf(adapter).setBondedDevices(setOf(speaker, bike))
    }

    @After fun away() {
        for (owner in listOf("home", "workout", this)) link.release(owner)
        pass(BikeLink.LINGER_MS + 100)
        assertThat(link.state.value).isEqualTo(BikeState())
    }

    private fun pass(ms: Long) = shadowOf(Looper.getMainLooper()).idleFor(ms, TimeUnit.MILLISECONDS)
    private fun gatts(d: BluetoothDevice = bike): List<BluetoothGatt> = shadowOf(d).bluetoothGatts
    private val gatt get() = gatts().last()
    private fun BluetoothGatt.end() = Shadow.extract<ShadowBikeGatt>(this)
    private val asked get() = gatt.end().asked
    private val answers: BluetoothGattCallback get() = gatt.end().gattCallback

    private fun connect(g: BluetoothGatt = gatt) = g.end().gattCallback.onConnectionStateChange(g, 0, BluetoothProfile.STATE_CONNECTED)
    private fun drop(status: Int = 8) = answers.onConnectionStateChange(gatt, status, BluetoothProfile.STATE_DISCONNECTED)

    /** From the connection to the first numbers, step by step as the bike answers. */
    private fun upTo(message: ByteArray = BikeMessage.of(speedKmh = 0.0, cadence = 0, power = 0, battery = 81, odometerM = 4_213_777, standing = true), mtu: Int = 247, about: BluetoothGattService? = null, bus: BluetoothGattService? = null) {
        connect()
        pass(BikeLink.SETTLE_MS)
        answers.onMtuChanged(gatt, mtu, 0)
        gatt.end().service = service
        gatt.end().about = about
        gatt.end().bus = bus
        val g = gatt
        gatt.end().reached = { m -> g.end().gattCallback.onCharacteristicWrite(g, bus!!.getCharacteristic(BikeLink.BUS_IN), 0); reached(m) }
        answers.onServicesDiscovered(gatt, 0)
        // With the rider's consent the other channel is turned on first.
        if (mayAsk && bus != null) { assertThat(asked.last()).isEqualTo("bus subscribe"); answers.onDescriptorWrite(gatt, busOut.descriptors[0], 0) }
        answers.onDescriptorWrite(gatt, liveData.descriptors[0], 0)
        answers.onCharacteristicRead(gatt, liveData, message, 0)
    }
    /** How often the channel was turned on or off to make it talk, apart from the first time. */
    private val turns get() = asked.filter { it == "bus subscribe" || it == "bus unsubscribe" }.drop(if (mayAsk) 1 else 0)

    private val busOut = BluetoothGattCharacteristic(BikeLink.BUS_OUT, BluetoothGattCharacteristic.PROPERTY_NOTIFY, BluetoothGattCharacteristic.PERMISSION_READ)
        .apply { addDescriptor(BluetoothGattDescriptor(HeartRateMonitor.CCC, BluetoothGattDescriptor.PERMISSION_WRITE)) }
    private val bus = BluetoothGattService(BikeLink.BUS, BluetoothGattService.SERVICE_TYPE_PRIMARY).apply {
        addCharacteristic(busOut)
        addCharacteristic(BluetoothGattCharacteristic(BikeLink.BUS_IN, BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE, BluetoothGattCharacteristic.PERMISSION_WRITE))
    }
    private fun forFlow(vararg messages: ByteArray) = answers.onCharacteristicChanged(gatt, busOut, messages.reduce(ByteArray::plus))
    private val assistMode = BusMessage.of(0x9809, 3)
    private var reached: (ByteArray) -> Unit = {}

    /** What a bike does on that channel: it answers questions, and tells a number that was ordered as soon as it changes. */
    private inner class Bus(var on: Boolean = true) {
        val numbers = sortedMapOf(BikeBus.BATTERY to 32L, BikeBus.BATTERY_SHOWN to 29L, BikeBus.ODOMETER to 2_570_056L, BikeBus.CADENCE to 0L, BikeBus.RIDER_POWER to 0L)
        /** What only some bikes tell; whatever isn't here is refused. */
        var names: List<String>? = null
        /** The reason it gives for that. */
        var no = 4
        var speed = 0.0
        val ordered = HashSet<Int>()
        /** While it is starting it refuses orders. */
        var ready = true
        init {
            reached = { m -> if (m[0].toInt() == 0x30 && m[3] == 0x80.toByte()) asked(m) }
        }
        private fun asked(m: ByteArray) {
                val id = (m[4].toInt() and 0xFF shl 8) or (m[5].toInt() and 0xFF)
                fun refuse(why: Int) = forFlow(BusMessage.frame(byteArrayOf((id shr 8 and 0x7F).toByte(), id.toByte()) + BusMessage.bytes(0x40, 0x80, m[6].toInt() + 0x10, why)))
                if (!on) Unit
                else if (id == BikeBus.MODE_NAMES && names != null) forFlow(BusMessage.namesAnswer(id, *names!!.toTypedArray()))
                else if (id != BikeBus.SPEED && id !in numbers) refuse(no)
                else when (m[6].toInt() shr 4) {
                    0 -> if (id == BikeBus.SPEED) forFlow(BusMessage.speedAnswer(speed)) else forFlow(BusMessage.answer(id, numbers.getValue(id)))
                    6 -> if (!ready) forFlow(BusMessage.frame(byteArrayOf((id shr 8 and 0x7F).toByte(), id.toByte()) + BusMessage.bytes(0x40, 0x80, 0x70, 0x03))) else { ordered += id; forFlow(BusMessage.frame(byteArrayOf((id shr 8 and 0x7F).toByte(), id.toByte()) + BusMessage.bytes(0xC0, 0x80, 0x70))); tell(id) }
                    else -> error("only questions and orders")
                }
        }
        fun tell(id: Int) { if (id in ordered) forFlow(if (id == BikeBus.SPEED) BusMessage.speed(speed) else BusMessage.of(id, numbers.getValue(id))) }
        fun change(id: Int, value: Long) { numbers[id] = value; tell(id) }
    }
    private val questions get() = gatt.end().questions
    private fun question(id: Int) = "30 05 40 80 %02x %02x 0".format(id shr 8, id and 0xFF)
    private fun order(id: Int) = "30 05 40 80 %02x %02x 6".format(id shr 8, id and 0xFF)

    /** Time passes for a bike that answers every question for its numbers at once, with [answer]. */
    private fun answering(ms: Long, renews: Boolean = false, answer: () -> ByteArray?) {
        val end = gatt.end()
        var before = end.asked.count { it == "read" }
        repeat((ms / 500).toInt()) {
            pass(500)
            if (gatt.end() !== end) return
            if (renews && end.asked.last() == "unsubscribe") repeat(2) { answers.onDescriptorWrite(gatt, liveData.descriptors[0], 0) }
            val reads = end.asked.count { it == "read" }
            if (reads > before) answer()?.let { answers.onCharacteristicRead(gatt, liveData, it, 0) }
            before = reads
        }
    }

    /** What a real Purion 200 did: it answered, and there was nothing in the answer. */
    @Test fun aFirstAnswerWithNothingInIt() {
        link.hold(this)
        upTo(ByteArray(0))
        // That is no reason to say that the numbers are here, nor to give up.
        assertThat(link.state.value.link).isEqualTo(Link.CONNECTING)
        assertThat(found).isEmpty()
        answering(5_000) { ByteArray(0) }
        assertThat(link.state.value).isEqualTo(BikeState(Link.QUIET, name = "smart system eBike"))
        assertThat(asked.count { it == "read" }).isAtLeast(3)
        // The time and the light are not what the rider wants to see.
        answering(2_000) { BikeMessage.number(11, 1_798_000_000) + BikeMessage.number(17, 1) }
        assertThat(link.state.value.link).isEqualTo(Link.QUIET)
        answering(2_000) { BikeMessage.of(speedKmh = 0.0, battery = 81) }
        assertThat(link.state.value).isEqualTo(BikeState(Link.LIVE, BikeData(speedKmh = 0.0, battery = 81), "smart system eBike"))
        assertThat(found).containsExactly(bike.address to "smart system eBike")
        assertThat(gatts()).hasSize(1)
        assertThat(link.notes.value.joinToString("\n")).containsMatch("read 0 B  ×[34]")
        assertThat(link.notes.value.last()).endsWith("read 4 B  1=0 10=81")
    }

    /** The service for the numbers was there a year before the software that fills it. */
    @Test fun silentBecauseOfOlderSoftware() {
        link.hold(this)
        upTo(ByteArray(0), about = about())
        aboutIs("2a28", "18.4.0\u0000")
        aboutIs("2a26", "", status = 2)
        aboutIs("2a24", "BRC3800")
        // Its serial number is nobody's business.
        assertThat(asked).doesNotContain("about 2a25")
        assertThat(link.notes.value.joinToString("\n")).containsMatch("software 18\\.4\\.0\n.*firmware \\(2\\)\n.*model BRC3800")
        answering(5_000) { ByteArray(0) }
        assertThat(link.state.value).isEqualTo(BikeState(Link.NO_LIVE_DATA, name = "smart system eBike", software = "18.4.0"))
        // Each question about the bike is asked once, the one for its numbers again and again.
        assertThat(asked.count { it.startsWith("about") }).isEqualTo(3)
        assertThat(asked.count { it == "read" }).isAtLeast(3)
        // Updated meanwhile: after a new connection it has its numbers.
        drop()
        assertThat(link.state.value.link).isEqualTo(Link.NO_LIVE_DATA)
        pass(1_100)
        upTo(ByteArray(0), about = about())
        aboutIs("2a28", "21.11.0")
        answering(5_000) { ByteArray(0) }
        assertThat(link.state.value).isEqualTo(BikeState(Link.QUIET, name = "smart system eBike", software = "21.11.0"))
        answering(2_000) { BikeMessage.of(battery = 81) }
        assertThat(link.state.value).isEqualTo(BikeState(Link.LIVE, BikeData(battery = 81), "smart system eBike"))
    }

    /** Whatever its version says, a bike that tells its numbers is believed, and isn't asked anything else. */
    @Test fun numbersComeFirst() {
        link.hold(this)
        upTo(about = about())
        assertThat(link.state.value.live).isTrue()
        assertThat(asked.none { it.startsWith("about") }).isTrue()
        answering(10_000) { BikeMessage.of(battery = 80) }
        assertThat(asked.none { it.startsWith("about") }).isTrue()
    }

    /** The newest software, and still nothing where the numbers should be; but eBike Flow gets them. */
    @Test fun whatTheBikeTellsFlow() {
        link.hold(this)
        upTo(ByteArray(0), bus = bus)
        // This is only said to the phone: nothing goes out to the bike on that channel.
        assertThat(asked.last()).isEqualTo("bus notify true")
        answering(3_000) { ByteArray(0) }
        forFlow(assistMode)
        assertThat(link.state.value.live).isFalse()
        forFlow(assistMode, BusMessage.of(BikeBus.BATTERY, 81), BusMessage.of(0x808B, 420))
        assertThat(link.state.value).isEqualTo(BikeState(Link.LIVE, BikeData(battery = 81, mode = 3), "smart system eBike"))
        assertThat(found).containsExactly(bike.address to "smart system eBike")
        forFlow(BusMessage.speed(21.4), BusMessage.of(BikeBus.CADENCE, 148), BusMessage.of(BikeBus.RIDER_POWER, 118), BusMessage.of(BikeBus.ODOMETER, 4_213_777))
        assertThat(link.state.value.data).isEqualTo(BikeData(21.4, 74, 118, 81, 4_213_777, false, mode = 3))
        // As long as it talks, it isn't asked and the numbers stay.
        val reads = asked.count { it == "read" }
        repeat(20) { pass(1_000); forFlow(BusMessage.of(BikeBus.ODOMETER, 4_213_778L + it), assistMode) }
        assertThat(link.state.value.data).isEqualTo(BikeData(21.4, 74, 118, 81, 4_213_797, false, mode = 3))
        assertThat(asked.count { it == "read" }).isEqualTo(reads)
        assertThat(asked.none { it == "bus subscribe" }).isTrue()
        assertThat(gatt.end().questions).isEmpty()
        // The speed stays on although not a metre is added, even when it is repeated: the bike stands.
        repeat(12) { pass(1_000); forFlow(BusMessage.speed(21.4), assistMode) }
        assertThat(link.state.value.data).isEqualTo(BikeData(0.0, 0, 0, 81, 4_213_797, true, mode = 3))
        forFlow(BusMessage.speed(6.2))
        assertThat(link.state.value.data.speedKmh).isEqualTo(6.2)
        // Turned off: old numbers aren't kept.
        pass(BikeLink.STALE_MS + 2_500)
        assertThat(link.state.value).isEqualTo(BikeState(Link.QUIET, name = "smart system eBike", offersMore = true))
        assertThat(gatts()).hasSize(1)
        assertThat(link.notes.value.joinToString("\n")).containsMatch("bus 4 B|bus 6 B")
        assertThat(link.notes.value.joinToString("\n")).contains("bus 8088 81")
    }

    @Test fun askedOnlyWithConsent() {
        link.hold(this)
        upTo(ByteArray(0), bus = bus)
        answering(BikeLink.BUS_MS + 500) { ByteArray(0) }
        assertThat(link.state.value).isEqualTo(BikeState(Link.QUIET, name = "smart system eBike", offersMore = true))
        assertThat(asked.none { it == "bus subscribe" }).isTrue()
        mayAsk = true
        answering(2_000) { ByteArray(0) }
        assertThat(asked.count { it == "bus subscribe" }).isEqualTo(1)
        answers.onDescriptorWrite(gatt, busOut.descriptors[0], 0)
        assertThat(link.state.value.offersMore).isFalse()
        pass(1_000)
        assertThat(questions).containsExactly("10 02 01 03", "10 02 03 01", "30 05 40 80 80 bc 00").inOrder()
        forFlow(BusMessage.answer(BikeBus.BATTERY_SHOWN, 81))
        assertThat(link.state.value).isEqualTo(BikeState(Link.LIVE, BikeData(battery = 81), "smart system eBike"))
    }

    /** Nothing where the numbers should be, and eBike Flow isn't there either: the bike tells them to whoever asks. */
    @Test fun withoutFlow() {
        mayAsk = true
        val bike = Bus()
        link.hold(this)
        upTo(ByteArray(0), about = about(), bus = bus)
        aboutIs("2a28", "21.11.0"); aboutIs("2a26", "6.1"); aboutIs("2a24", "BRC3800")
        pass(1_500)
        // The bike shows 29 %, although 32 % are left in the battery as a whole.
        val standing = BikeData(0.0, 0, 0, 29, 2_570_056, true)
        assertThat(link.state.value).isEqualTo(BikeState(Link.LIVE, standing, "smart system eBike"))
        assertThat(turns).isEmpty()
        assertThat(bike.ordered).containsExactly(BikeBus.BATTERY_SHOWN, BikeBus.SPEED, BikeBus.ODOMETER, BikeBus.CADENCE, BikeBus.RIDER_POWER)
        assertThat(questions.map { it.dropLast(1) }).containsExactly(question(BikeBus.BATTERY_SHOWN), order(BikeBus.BATTERY_SHOWN), order(BikeBus.SPEED), order(BikeBus.ODOMETER), order(BikeBus.CADENCE), order(BikeBus.RIDER_POWER)).inOrder()
        // It stands for a long time and has nothing new to tell, and is still there.
        repeat(120) { pass(1_000); assertThat(link.state.value.data).isEqualTo(standing) }
        assertThat(questions.size).isLessThan(105)
        // Off it goes; what changes is told at once, without a question.
        bike.speed = 21.4; bike.tell(BikeBus.SPEED); bike.change(BikeBus.CADENCE, 148); bike.change(BikeBus.RIDER_POWER, 118); bike.change(BikeBus.ODOMETER, 2_570_061)
        assertThat(link.state.value.data).isEqualTo(BikeData(21.4, 74, 118, 29, 2_570_061, false))
        bike.change(BikeBus.BATTERY_SHOWN, 28)
        assertThat(link.state.value.data.battery).isEqualTo(28)
        // Turned off: old numbers aren't kept…
        bike.on = false; bike.ordered.clear()
        pass(BikeLink.STALE_MS + 2_500)
        assertThat(link.state.value.link).isEqualTo(Link.QUIET)
        // …and turned on again: they are back, all of them ordered anew.
        answering(20_000, renews = true) { ByteArray(0) }
        bike.on = true; bike.speed = 0.0
        numbersWithin(BikeLink.SLOW_MS + 2_000)
        pass(1_500)
        assertThat(link.state.value.data).isEqualTo(BikeData(0.0, 74, 118, 28, 2_570_061, true))
        assertThat(bike.ordered).hasSize(5)
        pass(4_000)
        // It was asked once for what it doesn't have, and once more after it was turned on.
        for (id in listOf(BikeBus.MODE, BikeBus.MOTOR_POWER, BikeBus.ENERGY)) assertThat(questions.count { it.startsWith(order(id)) }).isEqualTo(2)
        pass(60_000)
        assertThat(questions.count { it.startsWith(order(BikeBus.MODE)) }).isEqualTo(2)
        assertThat(link.state.value.data).isEqualTo(BikeData(0.0, 74, 118, 28, 2_570_061, true))
    }

    /** The mode, the motor and the rest of what only this channel has. */
    @Test fun theMotorToo() {
        mayAsk = true
        val bike = Bus().apply {
            numbers += mapOf(BikeBus.MODE to 2L, BikeBus.MOTOR_POWER to 0L, BikeBus.ENERGY to 2_317L)
            names = listOf("OFF", "ECO", "TOUR+", "AUTO", "TURBO")
        }
        link.hold(this)
        upTo(ByteArray(0), bus = bus)
        pass(12_000)
        val d = { link.state.value.data }
        assertThat(d().mode).isEqualTo(2)
        assertThat(d().modeNames).containsExactly("OFF", "ECO", "TOUR+", "AUTO", "TURBO").inOrder()
        assertThat(d().charge).isWithin(0.01).of(29.0)
        bike.speed = 21.4; bike.tell(BikeBus.SPEED); bike.change(BikeBus.CADENCE, 148); bike.change(BikeBus.RIDER_POWER, 118); bike.change(BikeBus.MOTOR_POWER, 180); bike.change(BikeBus.MODE, 4)
        assertThat(d().motorPower to d().mode).isEqualTo(180 to 4)
        // The rider stops pedalling. That the motor has stopped, too, isn't told.
        bike.change(BikeBus.CADENCE, 0)
        assertThat(d().motorPower).isEqualTo(0)
        bike.change(BikeBus.CADENCE, 150); bike.change(BikeBus.MOTOR_POWER, 90)
        assertThat(d().motorPower).isEqualTo(90)
        // Faster than the motor may help: the last word about it isn't kept.
        repeat(5) { pass(2_000); bike.speed += 1; bike.tell(BikeBus.SPEED); bike.change(BikeBus.ODOMETER, 2_570_100L + it) }
        assertThat(d().motorPower).isEqualTo(0)
        assertThat(d().riderPower).isEqualTo(118)
        // Nothing is asked for over and over.
        val before = questions.size
        repeat(120) { pass(500); bike.change(BikeBus.ODOMETER, 2_570_200L + 3 * it); bike.tell(BikeBus.SPEED) }
        assertThat(questions.size - before).isLessThan(12)
        assertThat(questions.filter { it.startsWith(order(BikeBus.MODE)) || it.startsWith(question(BikeBus.MODE_NAMES)) }).hasSize(2)
    }

    /** The ride that began before the phone came: known within seconds, and again after it was set back on the bike. */
    @Test fun whatWasRiddenBefore() {
        mayAsk = true
        val bike = Bus().apply {
            numbers += mapOf(BikeBus.TRIP_TIME to 754L, BikeBus.TRIP_FROM to 2_567_056L, BikeBus.TRIP_START to 1_798_900_000L * 2, BikeBus.TRIP_AVG_SPEED to 1_432L, BikeBus.TRIP_MAX_SPEED to 3_120L)
        }
        link.hold(this)
        upTo(ByteArray(0), bus = bus)
        pass(6_000)
        val d = { link.state.value.data }
        assertThat(d().trip).isEqualTo(BikeTrip(754, 2_567_056, 1_798_900_000_000, 14.32, 31.2))
        assertThat(d().tripM).isEqualTo(3_000)
        bike.change(BikeBus.TRIP_TIME, 755)
        assertThat(d().trip.movingSec).isEqualTo(755)
        // Standing for a while, it is asked for its speed to see that it is there, hardly for the rest, and nothing is lost.
        val before = questions.size
        pass(60_000)
        assertThat(questions.size - before).isLessThan(42)
        assertThat(questions.count { it.startsWith(question(BikeBus.TRIP_FROM)) || it.startsWith(question(BikeBus.TRIP_TIME)) }).isLessThan(5)
        assertThat(d().trip.movingSec).isEqualTo(755)
        bike.numbers[BikeBus.TRIP_FROM] = 2_570_056
        bike.change(BikeBus.TRIP_TIME, 0)
        // At its very beginning nothing is ridden yet, wherever that was.
        assertThat(d().tripM).isEqualTo(0)
        pass(5_000)
        assertThat(d().tripM).isEqualTo(0)
        // Only questions and orders ever go out, and none of them is about setting anything back.
        assertThat(questions.none { " a2 4f " in it || " 22 4f " in it }).isTrue()
    }

    /** What isn't one of the numbers for the rider doesn't make a silent bike a talking one. */
    @Test fun onlyTheMode() {
        link.hold(this)
        upTo(ByteArray(0), bus = bus)
        forFlow(BusMessage.of(BikeBus.MODE, 3))
        assertThat(link.state.value.live).isFalse()
        forFlow(BusMessage.of(BikeBus.BATTERY, 60))
        assertThat(link.state.value.data).isEqualTo(BikeData(battery = 60, mode = 3))
    }

    /** Answers the channel being turned on and off, too, until there are numbers. */
    private fun numbersWithin(ms: Long, turned: (String) -> Unit = {}) {
        var done = asked.size
        val from = gatt
        repeat((ms / 500).toInt()) {
            if (link.state.value.live) return
            answering(500, renews = true) { ByteArray(0) }
            assertThat(gatt).isSameInstanceAs(from)
            while (done < asked.size) asked[done++].takeIf { it == "bus subscribe" || it == "bus unsubscribe" }?.let { turned(it); answers.onDescriptorWrite(gatt, busOut.descriptors[0], 0) }
        }
        assertThat(link.state.value.live).isTrue()
    }

    /** As it was recorded: who asks, what for (40AA: what can the phone do, 40A9: how far the start is), and which answer it waits for. */
    private fun ask(id: Int, what: Int, vararg content: Int) = BusMessage.frame(BusMessage.bytes(0x21, 0x50, 0xC0, id and 0xFF, what, *content))

    /**
     * Turned on with the phone next to it, the bike asks who is there. What a real Purion 200 did when Ritam
     * only listened: it never said a word on that channel again until it was turned off.
     */
    @Test fun theBikeIsTurnedOn() {
        mayAsk = true
        val bike = Bus(on = false)
        val talk = reached
        reached = { m ->
            talk(m)
            when {
                m[3] == 0xAA.toByte() -> forFlow(ask(0x40A9, 0x23, 8, 5))
                m[3] == 0xA9.toByte() && m[6].toInt() == 0x33 -> forFlow(ask(0x40A9, 0x24, 8, 9))
                m[3] == 0xA9.toByte() && m[6].toInt() == 0x34 -> bike.on = true
            }
        }
        link.hold(this)
        connect()
        // There is no time to lose: nobody else is connected.
        pass(BikeLink.SOON_MS)
        answers.onMtuChanged(gatt, 247, 0)
        gatt.end().service = service
        gatt.end().bus = bus
        gatt.end().reached = { m -> answers.onCharacteristicWrite(gatt, bus.getCharacteristic(BikeLink.BUS_IN), 0); reached(m) }
        answers.onServicesDiscovered(gatt, 0)
        assertThat(asked.takeLast(2)).containsExactly("bus notify true", "bus subscribe").inOrder()
        // The question comes while the phone is still waiting for something else, and isn't forgotten over that.
        gatt.end().busy = true
        forFlow(ask(0x40AA, 0x02))
        pass(300)
        assertThat(questions).isEmpty()
        gatt.end().busy = false
        pass(300)
        assertThat(questions).containsExactly("30 07 40 aa a1 50 12 18 01", "30 05 40 a9 a1 50 33", "30 05 40 a9 a1 50 34").inOrder()
        answers.onDescriptorWrite(gatt, busOut.descriptors[0], 0)
        answers.onDescriptorWrite(gatt, liveData.descriptors[0], 0)
        answers.onCharacteristicRead(gatt, liveData, ByteArray(0), 0)
        pass(1_500)
        assertThat(link.state.value).isEqualTo(BikeState(Link.LIVE, BikeData(0.0, 0, 0, 29, 2_570_056, true), "smart system eBike"))
        assertThat(turns).isEmpty()
        assertThat(link.notes.value.joinToString("\n")).containsMatch("bus asks 40aa\n.*bus asks 40a9 5\n.*bus asks 40a9 9")
        // What only Flow can tell is left to Flow.
        val before = questions.size
        forFlow(ask(0x409F, 0x02), ask(0x409C, 0x41))
        pass(400)
        assertThat(questions.drop(before).none { " 9f a1" in it || " 9c a1" in it }).isTrue()
    }

    @Test fun nothingIsAnsweredWithoutConsent() {
        link.hold(this)
        upTo(ByteArray(0), bus = bus)
        forFlow(ask(0x40AA, 0x02), ask(0x40A9, 0x23, 8, 5))
        pass(1_000)
        assertThat(questions).isEmpty()
    }

    @Test fun theBikeIsJustStarting() {
        mayAsk = true
        val bike = Bus().apply { ready = false }
        link.hold(this)
        upTo(ByteArray(0), bus = bus)
        pass(5_000)
        // What is only told to order is still missing.
        assertThat(link.state.value.data).isEqualTo(BikeData(speedKmh = 0.0, battery = 29, odometerM = 2_570_056, standing = true))
        assertThat(link.notes.value.joinToString("\n")).contains("bus 985a refused (3)")
        bike.ready = true
        pass(BikeLink.SLOW_MS)
        assertThat(link.state.value.data).isEqualTo(BikeData(0.0, 0, 0, 29, 2_570_056, true))
        val main = listOf(BikeBus.BATTERY_SHOWN, BikeBus.SPEED, BikeBus.ODOMETER, BikeBus.CADENCE, BikeBus.RIDER_POWER)
        val orders = questions.count { q -> main.any { q.startsWith(order(it)) } }
        assertThat(orders).isEqualTo(10)
        pass(60_000)
        assertThat(questions.count { q -> main.any { q.startsWith(order(it)) } }).isEqualTo(orders)
    }

    @Test fun theChannelIsOff() {
        mayAsk = true
        val bike = Bus(on = false)
        link.hold(this)
        upTo(ByteArray(0), bus = bus)
        // Turned on already, and still silent: it helps to turn it off and on, and to open it the way Flow does.
        numbersWithin(BikeLink.BUS_MS + 2_000) { bike.on = it == "bus subscribe" }
        assertThat(link.state.value.data.battery).isEqualTo(29)
        assertThat(turns).containsExactly("bus unsubscribe", "bus subscribe").inOrder()
        assertThat(questions).containsAtLeast("10 02 01 03", "10 02 03 01").inOrder()
    }

    /** One time isn't always enough. */
    @Test fun theChannelIsStuck() {
        mayAsk = true
        val bike = Bus(on = false)
        link.hold(this)
        upTo(ByteArray(0), bus = bus)
        var off = 0
        numbersWithin(3 * BikeLink.BUS_MS + 2_000) { if (it == "bus unsubscribe") off++ else bike.on = off == 2 }
        assertThat(link.state.value.data.battery).isEqualTo(29)
        assertThat(turns).containsExactly("bus unsubscribe", "bus subscribe", "bus unsubscribe", "bus subscribe").inOrder()
    }

    /** What can't be sent right away is sent later, and nothing gets lost. */
    @Test fun thePhoneIsBusy() {
        mayAsk = true
        val bike = Bus()
        link.hold(this)
        upTo(BikeMessage.of(), bus = bus)
        pass(400)
        gatt.end().busy = true
        pass(5_000)
        assertThat(bike.ordered.size).isLessThan(5)
        gatt.end().busy = false
        pass(4_000)
        assertThat(bike.ordered).hasSize(5)
        assertThat(link.state.value.data).isEqualTo(BikeData(0.0, 0, 0, 29, 2_570_056, true))
    }

    /** A bike that doesn't know the answers isn't asked all the time. */
    @Test fun questionsWithoutAnswers() {
        mayAsk = true
        link.hold(this)
        upTo(ByteArray(0), bus = bus)
        forFlow(assistMode)
        // Heard already, thanks to eBike Flow: no need to touch the channel.
        repeat(60) { answering(1_000, renews = true) { ByteArray(0) }; forFlow(assistMode) }
        assertThat(turns).isEmpty()
        assertThat(questions.size).isLessThan(6 * 5 + 4 * (6 + 6))
        // The other charge is better than none.
        assertThat(questions.map { it.dropLast(1) }).contains(question(BikeBus.BATTERY))
        assertThat(link.state.value).isEqualTo(BikeState(Link.QUIET, name = "smart system eBike"))
        assertThat(gatts()).hasSize(1)
    }

    /** The published way is the better one, whenever it works. */
    @Test fun theOtherChannelIsLeftAloneWhenNotNeeded() {
        mayAsk = true
        link.hold(this)
        upTo(bus = bus)
        answering(20_000) { BikeMessage.of(speedKmh = 12.0, battery = 81) }
        assertThat(turns).isEmpty()
        forFlow(BusMessage.of(BikeBus.BATTERY, 3))
        assertThat(link.state.value.data.battery).isEqualTo(81)
        assertThat(gatt.end().questions).isEmpty()
    }

    @Test fun whichVersionsAreTooOld() {
        for (v in listOf("18.4.0", "18.99", "9.1.2", "1.23.2")) assertThat(BikeLink.tooOld(v)).isTrue()
        for (v in listOf(null, "", "19.0.0", "19.14.4", "21.11.0", "0.0.0", "18", "BRC3800", "v18.4", "118.4.0", "18.4.0-b")) assertThat(BikeLink.tooOld(v)).isFalse()
    }

    @Test fun aBikeThatStaysSilent() {
        link.hold(this)
        upTo(ByteArray(0))
        answering(BikeLink.RENEW_MS + 500) { ByteArray(0) }
        // First it is asked anew to tell what changes…
        assertThat(asked.takeLast(1)).containsExactly("unsubscribe")
        answers.onDescriptorWrite(gatt, liveData.descriptors[0], 0)
        assertThat(asked.takeLast(2)).containsExactly("notify true", "subscribe").inOrder()
        answers.onDescriptorWrite(gatt, liveData.descriptors[0], 0)
        assertThat(asked.last()).isEqualTo("read")
        assertThat(link.state.value.link).isEqualTo(Link.QUIET)
        answering(BikeLink.RECONNECT_MS) { ByteArray(0) }
        pass(2_000)
        // …then everything starts over, without the message on the screen coming and going.
        assertThat(gatts()).hasSize(2)
        assertThat(gatts().first().end().isClosed).isTrue()
        assertThat(asked.count { it == "unsubscribe" }).isEqualTo(0)
        assertThat(link.state.value.link).isEqualTo(Link.QUIET)
        upTo(ByteArray(0))
        assertThat(link.state.value.link).isEqualTo(Link.QUIET)
        // The next time it waits longer.
        answering(BikeLink.RENEW_MS + 500) { ByteArray(0) }
        repeat(2) { answers.onDescriptorWrite(gatt, liveData.descriptors[0], 0) }
        answering(BikeLink.RECONNECT_MS) { ByteArray(0) }
        assertThat(gatts()).hasSize(2)
        answers.onCharacteristicChanged(gatt, liveData, BikeMessage.of(battery = 80))
        assertThat(link.state.value.live).isTrue()
        // However long it lasts, the notes stay short.
        assertThat(link.notes.value.size).isAtMost(40)
    }

    @Test fun aBikeThatTellsByItselfIsNotAsked() {
        link.hold(this)
        upTo()
        val before = asked.count { it == "read" }
        repeat(20) { pass(1_000); answers.onCharacteristicChanged(gatt, liveData, BikeMessage.of(speedKmh = 20.0 + it)) }
        assertThat(asked.count { it == "read" }).isEqualTo(before)
        assertThat(link.state.value.data.speedKmh).isEqualTo(39.0)
        // It tells nothing any more, but answers.
        answering(6_000) { BikeMessage.of(speedKmh = 0.0, battery = 80) }
        assertThat(asked.count { it == "read" }).isGreaterThan(before)
        assertThat(link.state.value.data).isEqualTo(BikeData(0.0, 0, 0, 80, 4_213_777, true))
        // Not even that: old numbers are not kept on the screen.
        pass(BikeLink.STALE_MS + 2_500)
        assertThat(link.state.value).isEqualTo(BikeState(Link.QUIET, name = "smart system eBike"))
    }

    /** Where the phone doesn't get the larger message size, what the bike tells arrives cut at 20 bytes. */
    @Test fun messagesCutShort() {
        link.hold(this)
        upTo(ByteArray(0), mtu = 23)
        val long = BikeMessage.of(speedKmh = 21.4, cadence = 74, power = 164) + BikeMessage.number(9, 48_000) + BikeMessage.number(11, 1_798_000_000) + BikeMessage.of(battery = 81, odometerM = 4_213_777)
        assertThat(long.size).isGreaterThan(20)
        // Cut right between two numbers: nothing about the message itself shows it.
        assertThat(BikeLiveData.merge(BikeData(), long.copyOf(20))!!.whole).isTrue()
        answers.onCharacteristicChanged(gatt, liveData, long.copyOf(20))
        assertThat(link.state.value.data).isEqualTo(BikeData(21.4, 74, 164, 81))
        // So the rest is asked for: a read brings all of it.
        val before = asked.count { it == "read" }
        repeat(6) { pass(500); answers.onCharacteristicChanged(gatt, liveData, long.copyOf(20)) }
        assertThat(asked.count { it == "read" }).isGreaterThan(before)
        answers.onCharacteristicRead(gatt, liveData, long, 0)
        assertThat(link.state.value.data.odometerM).isEqualTo(4_213_777)
    }

    @Test fun readsThatFail() {
        link.hold(this)
        upTo()
        repeat(4) { answers.onCharacteristicRead(gatt, liveData, ByteArray(0), 133) }
        assertThat(link.state.value.link).isEqualTo(Link.SEARCHING)
        pass(1_100)
        assertThat(gatts()).hasSize(2)
    }

    @Test fun fromThePairingToTheNumbers() {
        link.hold(this)
        assertThat(link.state.value).isEqualTo(BikeState(Link.SEARCHING, name = "smart system eBike"))
        // Only the bike is spoken to, not everything else the phone is paired with.
        assertThat(gatts(speaker)).isEmpty()
        connect()
        assertThat(link.state.value.link).isEqualTo(Link.CONNECTING)
        // eBike Flow goes first.
        assertThat(asked).isEmpty()
        pass(BikeLink.SETTLE_MS)
        assertThat(asked).containsExactly("mtu 247")
        answers.onMtuChanged(gatt, 247, 0)
        gatt.end().service = service
        answers.onServicesDiscovered(gatt, 0)
        assertThat(asked).containsExactly("mtu 247", "services", "notify true", "subscribe").inOrder()
        answers.onDescriptorWrite(gatt, liveData.descriptors[0], 0)
        assertThat(asked.last()).isEqualTo("read")
        // A single change may come before the whole picture.
        answers.onCharacteristicChanged(gatt, liveData, BikeMessage.of(battery = 82))
        assertThat(found).containsExactly(bike.address to "smart system eBike")
        answers.onCharacteristicRead(gatt, liveData, BikeMessage.of(speedKmh = 0.0, battery = 81, odometerM = 100), 0)
        assertThat(link.state.value).isEqualTo(BikeState(Link.LIVE, BikeData(speedKmh = 0.0, battery = 81, odometerM = 100), "smart system eBike"))
        answers.onCharacteristicChanged(gatt, liveData, BikeMessage.of(speedKmh = 21.4, cadence = 74, power = 118))
        assertThat(link.state.value.data).isEqualTo(BikeData(21.4, 74, 118, 81, 100))
        // A broken message changes nothing.
        answers.onCharacteristicChanged(gatt, liveData, byteArrayOf(0x08))
        assertThat(link.state.value.data.speedKmh).isEqualTo(21.4)
        // Nothing was ever paired by us.
        assertThat(found).hasSize(1)
        assertThat(bike.bondState).isEqualTo(BluetoothDevice.BOND_BONDED)
        answering(60_000) { BikeMessage.of(speedKmh = 21.4) }
        assertThat(gatts()).hasSize(1)
    }

    @Test fun afterADropItWaitsForTheBike() {
        link.hold(this)
        upTo()
        assertThat(link.state.value.live).isTrue()
        drop()
        assertThat(link.state.value).isEqualTo(BikeState(Link.SEARCHING, name = "smart system eBike"))
        assertThat(gatt.end().isClosed).isTrue()
        pass(1_100)
        assertThat(gatts()).hasSize(2)
        // The old connection has nothing more to say.
        val old = gatts().first()
        old.end().gattCallback.onCharacteristicChanged(old, liveData, BikeMessage.of(battery = 3))
        assertThat(link.state.value.live).isFalse()
        upTo(BikeMessage.of(battery = 79))
        assertThat(link.state.value).isEqualTo(BikeState(Link.LIVE, BikeData(battery = 79), "smart system eBike"))
    }

    @Test fun anAnswerThatNeverComes() {
        link.hold(this)
        connect()
        pass(BikeLink.SETTLE_MS)
        assertThat(asked).containsExactly("mtu 247")
        pass(BikeLink.ANSWER_MS + 2_000)
        assertThat(gatts()).hasSize(2)
        assertThat(link.state.value.link).isEqualTo(Link.SEARCHING)
    }

    @Test fun aBikeWithOlderSoftware() {
        link.hold(this)
        connect()
        pass(BikeLink.SETTLE_MS)
        answers.onMtuChanged(gatt, 247, 0)
        answers.onServicesDiscovered(gatt, 0)
        assertThat(link.state.value.link).isEqualTo(Link.NO_LIVE_DATA)
        assertThat(gatt.end().isClosed).isTrue()
        // It is asked again now and then, without the message coming and going.
        pass(61_000)
        assertThat(gatts()).hasSize(2)
        assertThat(link.state.value.link).isEqualTo(Link.NO_LIVE_DATA)
        upTo()
        assertThat(link.state.value.live).isTrue()
    }

    @Test fun refusedUntilTheLinkIsEncrypted() {
        link.hold(this)
        connect()
        pass(BikeLink.SETTLE_MS)
        answers.onMtuChanged(gatt, 247, 0)
        gatt.end().service = service
        answers.onServicesDiscovered(gatt, 0)
        answers.onDescriptorWrite(gatt, liveData.descriptors[0], BluetoothGatt.GATT_INSUFFICIENT_AUTHENTICATION)
        pass(1_100)
        assertThat(asked.count { it == "subscribe" }).isEqualTo(2)
        answers.onDescriptorWrite(gatt, liveData.descriptors[0], 0)
        answers.onCharacteristicRead(gatt, liveData, BikeMessage.of(battery = 50), 0)
        assertThat(link.state.value.live).isTrue()
    }

    @Test fun whatIsMissing() {
        shadowOf(app).denyPermissions(Manifest.permission.BLUETOOTH_CONNECT)
        link.hold(this)
        assertThat(link.state.value.link).isEqualTo(Link.NO_PERMISSION)
        assertThat(link.paired()).isEmpty()
        shadowOf(app).grantPermissions(Manifest.permission.BLUETOOTH_CONNECT)
        shadowOf(adapter).setEnabled(false)
        link.restart()
        assertThat(link.state.value.link).isEqualTo(Link.BLUETOOTH_OFF)
        assertThat(gatts()).isEmpty()
        // Turned on: it notices by itself.
        shadowOf(adapter).setBondedDevices(setOf(speaker))
        shadowOf(adapter).setEnabled(true)
        app.sendBroadcast(Intent(BluetoothAdapter.ACTION_STATE_CHANGED).putExtra(BluetoothAdapter.EXTRA_STATE, BluetoothAdapter.STATE_ON))
        pass(100)
        assertThat(link.state.value.link).isEqualTo(Link.NOT_PAIRED)
        assertThat(link.paired()).containsExactly(PairedDevice(speaker.address, "JBL Flip 5", false))
        // Paired in Flow meanwhile.
        shadowOf(adapter).setBondedDevices(setOf(speaker, bike))
        app.sendBroadcast(Intent(BluetoothDevice.ACTION_BOND_STATE_CHANGED).putExtra(BluetoothDevice.EXTRA_BOND_STATE, BluetoothDevice.BOND_BONDED))
        pass(100)
        assertThat(link.state.value.link).isEqualTo(Link.SEARCHING)
        assertThat(link.paired().first()).isEqualTo(PairedDevice(bike.address, "smart system eBike", true))
    }

    @Test fun thePairingIsRemovedUnderWay() {
        link.hold(this)
        upTo()
        shadowOf(bike).setBondState(BluetoothDevice.BOND_NONE)
        drop()
        pass(1_100)
        assertThat(gatts()).hasSize(1)
        assertThat(link.state.value.link).isEqualTo(Link.NOT_PAIRED)
    }

    /** A bike with a name nobody expects can be chosen by hand. */
    @Test fun theOneThatWasChosen() {
        val odd = device("AA:BB:CC:00:00:03", "Cube")
        shadowOf(adapter).setBondedDevices(setOf(speaker, bike, odd))
        chosen = odd.address
        link.hold(this)
        assertThat(gatts()).isEmpty()
        assertThat(gatts(odd)).hasSize(1)
        assertThat(link.state.value.name).isEqualTo("Cube")
    }

    @Test fun ofTwoBikesTheOneThatAnswers() {
        val other = device("AA:BB:CC:00:00:04", "eBike 77")
        shadowOf(adapter).setBondedDevices(setOf(other, bike))
        link.hold(this)
        assertThat(gatts(other)).hasSize(1)
        upTo()
        assertThat(link.state.value.name).isEqualTo("smart system eBike")
        assertThat(gatts(other).last().end().isClosed).isTrue()
        assertThat(found.map { it.first }).containsExactly(bike.address)
    }

    @Test fun itStaysWhileSomebodyNeedsIt() {
        link.hold("home")
        upTo()
        // The workout begins: another screen, the same connection.
        link.release("home")
        pass(500)
        link.hold("workout")
        answering(60_000) { BikeMessage.of(battery = 81) }
        assertThat(link.state.value.live).isTrue()
        assertThat(gatts()).hasSize(1)
        link.release("workout")
        assertThat(link.state.value.live).isTrue()
        pass(BikeLink.LINGER_MS + 100)
        assertThat(link.state.value).isEqualTo(BikeState())
        assertThat(gatt.end().isClosed).isTrue()
        assertThat(shadowOf(app).registeredReceivers.none { it.intentFilter.hasAction(BluetoothDevice.ACTION_BOND_STATE_CHANGED) }).isTrue()
    }

    @Test fun withoutBluetooth() {
        shadowOf(app.packageManager).setSystemFeature(PackageManager.FEATURE_BLUETOOTH_LE, false)
        link.hold(this)
        assertThat(link.state.value.link).isEqualTo(Link.UNSUPPORTED)
    }
}
