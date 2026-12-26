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

    @Implementation override fun requestMtu(mtu: Int): Boolean { asked += "mtu $mtu"; return true }
    @Implementation override fun discoverServices(): Boolean { asked += "services"; return true }
    @Implementation override fun getService(uuid: UUID): BluetoothGattService? = service?.takeIf { it.uuid == uuid }
    @Implementation override fun setCharacteristicNotification(c: BluetoothGattCharacteristic, on: Boolean): Boolean { asked += "notify $on"; return true }
    @Implementation(minSdk = 33) override fun writeDescriptor(d: BluetoothGattDescriptor, value: ByteArray): Int { asked += "subscribe"; return BluetoothStatusCodes.SUCCESS }
    @Implementation fun readCharacteristic(c: BluetoothGattCharacteristic): Boolean { asked += "read"; return true }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], shadows = [ShadowBikeGatt::class])
class BikeLinkTest {
    private val app = ApplicationProvider.getApplicationContext<Application>()
    private val adapter = app.getSystemService(BluetoothManager::class.java).adapter
    private var chosen: String? = null
    private val found = ArrayList<Pair<String, String>>()
    private val link by lazy { BikeLink(app, { chosen }) { a, n -> chosen = a; found += a to n } }

    private val liveData = BluetoothGattCharacteristic(BikeLink.LIVE_DATA, BluetoothGattCharacteristic.PROPERTY_NOTIFY or BluetoothGattCharacteristic.PROPERTY_READ, BluetoothGattCharacteristic.PERMISSION_READ)
        .apply { addDescriptor(BluetoothGattDescriptor(HeartRateMonitor.CCC, BluetoothGattDescriptor.PERMISSION_WRITE)) }
    private val service = BluetoothGattService(BikeLink.SERVICE, BluetoothGattService.SERVICE_TYPE_PRIMARY).apply { addCharacteristic(liveData) }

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
    private fun upTo(message: ByteArray = BikeMessage.of(speedKmh = 0.0, cadence = 0, power = 0, battery = 81, odometerM = 4_213_777, standing = true)) {
        connect()
        pass(BikeLink.SETTLE_MS)
        answers.onMtuChanged(gatt, 247, 0)
        gatt.end().service = service
        answers.onServicesDiscovered(gatt, 0)
        answers.onDescriptorWrite(gatt, liveData.descriptors[0], 0)
        answers.onCharacteristicRead(gatt, liveData, message, 0)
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
        // A single change that comes before the whole picture isn't shown yet, but isn't lost either.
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
        pass(60_000)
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
        pass(60_000)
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
