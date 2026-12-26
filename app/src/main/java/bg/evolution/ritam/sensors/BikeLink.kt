package bg.evolution.ritam.sensors

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.bluetooth.BluetoothStatusCodes
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.core.content.ContextCompat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.UUID

/** How the link with the bike is doing, and what the bike last told over it. */
data class BikeState(val link: Link = Link.IDLE, val data: BikeData = BikeData(), val name: String? = null) {
    enum class Link {
        /** Nobody needs the bike right now. */
        IDLE,
        UNSUPPORTED,
        NO_PERMISSION,
        BLUETOOTH_OFF,
        /** The phone isn't paired with a bike. */
        NOT_PAIRED,
        /** Paired, but the bike is off or too far away. */
        SEARCHING,
        /** The bike answers; its numbers aren't here yet. */
        CONNECTING,
        /** The bike answers, but its software is too old to tell its numbers. */
        NO_LIVE_DATA,
        LIVE,
    }

    val live: Boolean get() = link == Link.LIVE
}

/** A device this phone is paired with; [likely] when its name is that of a Bosch bike. */
data class PairedDevice(val address: String, val name: String, val likely: Boolean)

/**
 * The numbers of a Bosch bike of the smart system (Purion 200, Kiox, LED Remote…), live over
 * Bluetooth, by the Live Data Interface Bosch has published.
 *
 * The phone must already be paired with the bike by Bosch's own app, eBike Flow: Ritam connects
 * over that pairing and only reads. It never pairs with the bike itself and never offers itself as
 * an accessory for the bike to connect to. Phones change their Bluetooth address all the time, and
 * bikes have been reported to keep such an accessory for good without ever finding it again.
 */
class BikeLink(
    private val context: Context,
    /** The address of the bike in use, null before one was found. */
    private val chosen: () -> String?,
    /** A bike told its numbers for the first time: its address and name. */
    private val onFound: (String, String) -> Unit,
) {
    private val manager = context.getSystemService(BluetoothManager::class.java)
    private val main = Handler(Looper.getMainLooper())

    private val _state = MutableStateFlow(BikeState())
    val state: StateFlow<BikeState> = _state.asStateFlow()

    private val users = LinkedHashSet<Any>()
    private val sessions = ArrayList<Session>()
    private var receiver: BroadcastReceiver? = null

    val supported: Boolean get() = manager?.adapter != null && context.packageManager.hasSystemFeature(PackageManager.FEATURE_BLUETOOTH_LE)
    val enabled: Boolean get() = runCatching { manager?.adapter?.isEnabled }.getOrNull() == true

    /** Only connecting: nothing is searched for and nothing is offered. */
    val permission: String? get() = if (Build.VERSION.SDK_INT >= 31) Manifest.permission.BLUETOOTH_CONNECT else null

    fun hasPermission() = permission?.let { ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED } ?: true

    /** Keeps the link up for [owner]; it stays while at least one owner needs it. */
    fun hold(owner: Any) {
        main.removeCallbacksAndMessages(LINGER)
        val first = users.isEmpty()
        users += owner
        if (first && sessions.isEmpty()) begin()
    }

    /** [owner] doesn't need it any more. The link lingers a little: the next screen may want it again. */
    fun release(owner: Any) {
        if (!users.remove(owner) || users.isNotEmpty()) return
        main.postAtTime(::end, LINGER, SystemClock.uptimeMillis() + LINGER_MS)
    }

    /** Looks at everything again: after a permission was given, Bluetooth turned on or another bike chosen. */
    fun restart() {
        if (users.isEmpty()) return
        closeAll()
        begin()
    }

    private fun end() {
        closeAll()
        receiver?.let { runCatching { context.unregisterReceiver(it) } }
        receiver = null
        _state.value = BikeState()
    }

    private fun closeAll() {
        sessions.toList().forEach(Session::close)
        sessions.clear()
    }

    private fun show(link: BikeState.Link, name: String? = null) { _state.value = BikeState(link, name = name) }

    private fun begin() {
        listen()
        when {
            !supported -> return show(BikeState.Link.UNSUPPORTED)
            !hasPermission() -> return show(BikeState.Link.NO_PERMISSION)
            !enabled -> return show(BikeState.Link.BLUETOOTH_OFF)
        }
        val paired = bonded()
        val mine = chosen()
        val targets = paired.filter { it.address == mine }.ifEmpty { paired.filter { isBike(nameOf(it)) }.take(MAX_AT_ONCE) }
        if (targets.isEmpty()) return show(BikeState.Link.NOT_PAIRED)
        show(BikeState.Link.SEARCHING, nameOf(targets.first()))
        targets.forEach { d -> sessions += Session(d).also(Session::open) }
    }

    /** Bluetooth turned on or off, or the phone was just paired with something. */
    private fun listen() {
        if (receiver != null) return
        val r = object : BroadcastReceiver() {
            override fun onReceive(c: Context, i: Intent) {
                when (i.action) {
                    BluetoothAdapter.ACTION_STATE_CHANGED -> when (i.getIntExtra(BluetoothAdapter.EXTRA_STATE, -1)) {
                        BluetoothAdapter.STATE_ON, BluetoothAdapter.STATE_OFF -> restart()
                    }
                    BluetoothDevice.ACTION_BOND_STATE_CHANGED ->
                        if (_state.value.link == BikeState.Link.NOT_PAIRED && i.getIntExtra(BluetoothDevice.EXTRA_BOND_STATE, -1) == BluetoothDevice.BOND_BONDED) restart()
                }
            }
        }
        val what = IntentFilter(BluetoothAdapter.ACTION_STATE_CHANGED).apply { addAction(BluetoothDevice.ACTION_BOND_STATE_CHANGED) }
        // Only the system can send these two, so nobody else gets in through "exported".
        runCatching { ContextCompat.registerReceiver(context, r, what, ContextCompat.RECEIVER_EXPORTED) }.onSuccess { receiver = r }
    }

    @SuppressLint("MissingPermission")
    private fun bonded(): List<BluetoothDevice> = runCatching { manager?.adapter?.bondedDevices }.getOrNull().orEmpty()
        .filter { it.type != BluetoothDevice.DEVICE_TYPE_CLASSIC }

    @SuppressLint("MissingPermission")
    private fun nameOf(d: BluetoothDevice): String = runCatching { d.name }.getOrNull()?.takeIf { it.isNotBlank() } ?: d.address

    /** Everything the phone is paired with, the likely bikes first, to choose from by hand. */
    fun paired(): List<PairedDevice> =
        if (!supported || !hasPermission() || !enabled) emptyList()
        else bonded().map { PairedDevice(it.address, nameOf(it), isBike(nameOf(it))) }.sortedWith(compareBy({ !it.likely }, { it.name }))

    /** One paired device, from connecting to the numbers, over and over until closed. */
    private inner class Session(private val device: BluetoothDevice) {
        private val token = Any()
        private var gatt: BluetoothGatt? = null
        private var step = Step.CLOSED
        private var misses = 0
        private var refusals = 0
        private var data = BikeData()

        private fun later(ms: Long, what: () -> Unit) { main.postAtTime(what, token, SystemClock.uptimeMillis() + ms) }

        @SuppressLint("MissingPermission")
        fun open() {
            forget()
            if (runCatching { device.bondState }.getOrNull() != BluetoothDevice.BOND_BONDED) {
                // The pairing was removed meanwhile. Only eBike Flow can make a new one.
                if (sessions.none { it !== this && it.step != Step.CLOSED }) show(BikeState.Link.NOT_PAIRED)
                return
            }
            data = BikeData()
            step = Step.OPENING
            // Once straight away; then the phone waits by itself for the bike to be turned on.
            val wait = misses > 0
            gatt = runCatching {
                device.connectGatt(context, wait, callback, BluetoothDevice.TRANSPORT_LE, BluetoothDevice.PHY_LE_1M_MASK, main)
            }.getOrNull()
            if (gatt == null) again()
        }

        @SuppressLint("MissingPermission")
        private fun forget() {
            main.removeCallbacksAndMessages(token)
            gatt?.let { g -> runCatching { g.disconnect() }; runCatching { g.close() } }
            gatt = null
            step = Step.CLOSED
        }

        fun close() = forget()

        /** Starts over after a while, longer after each miss. */
        private fun again() {
            forget()
            if (_state.value.link != BikeState.Link.NO_LIVE_DATA) show(BikeState.Link.SEARCHING, nameOf(device))
            misses++
            later((1_000L * misses).coerceAtMost(20_000), ::open)
        }

        /** The next step was asked for; if its answer never comes, everything starts over. */
        private fun expect(next: Step, asked: Boolean) {
            step = next
            main.removeCallbacksAndMessages(token)
            if (asked) later(ANSWER_MS, ::again) else again()
        }

        private val callback = object : BluetoothGattCallback() {
            @SuppressLint("MissingPermission")
            override fun onConnectionStateChange(g: BluetoothGatt, status: Int, newState: Int) {
                if (g != gatt) return
                if (newState == BluetoothProfile.STATE_CONNECTED && status == BluetoothGatt.GATT_SUCCESS) {
                    if (step != Step.OPENING) return
                    if (_state.value.link == BikeState.Link.SEARCHING) show(BikeState.Link.CONNECTING, nameOf(device))
                    step = Step.SETTLING
                    // eBike Flow, too, talks to the bike as soon as it sees it, and it goes first.
                    later(SETTLE_MS) {
                        // Without a larger message size the bike's messages arrive cut off.
                        if (step == Step.SETTLING) {
                            if (g.requestMtu(MTU)) { expect(Step.SIZING, true) } else expect(Step.DISCOVERING, g.discoverServices())
                        }
                    }
                } else if (newState == BluetoothProfile.STATE_DISCONNECTED) {
                    again()
                }
            }

            /** The bike's software was updated under way: its services are to be looked up again. */
            override fun onServiceChanged(g: BluetoothGatt) { if (g == gatt) again() }

            @SuppressLint("MissingPermission")
            override fun onMtuChanged(g: BluetoothGatt, mtu: Int, status: Int) {
                if (g != gatt || step != Step.SIZING) return
                expect(Step.DISCOVERING, g.discoverServices())
            }

            @SuppressLint("MissingPermission")
            override fun onServicesDiscovered(g: BluetoothGatt, status: Int) {
                if (g != gatt || step != Step.DISCOVERING) return
                if (status != BluetoothGatt.GATT_SUCCESS) return again()
                val ch = g.getService(SERVICE)?.getCharacteristic(LIVE_DATA)
                val ccc = ch?.getDescriptor(HeartRateMonitor.CCC)
                if (ch == null || ccc == null) return noLiveData()
                subscribe(g, ch, ccc)
            }

            @SuppressLint("MissingPermission")
            private fun subscribe(g: BluetoothGatt, ch: BluetoothGattCharacteristic, ccc: BluetoothGattDescriptor) {
                g.setCharacteristicNotification(ch, true)
                val asked = if (Build.VERSION.SDK_INT >= 33) {
                    g.writeDescriptor(ccc, BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE) == BluetoothStatusCodes.SUCCESS
                } else {
                    @Suppress("DEPRECATION")
                    ccc.value = BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
                    @Suppress("DEPRECATION")
                    g.writeDescriptor(ccc)
                }
                expect(Step.SUBSCRIBING, asked)
            }

            @SuppressLint("MissingPermission")
            override fun onDescriptorWrite(g: BluetoothGatt, ccc: BluetoothGattDescriptor, status: Int) {
                if (g != gatt || step != Step.SUBSCRIBING) return
                if (status != BluetoothGatt.GATT_SUCCESS) {
                    // Refused until the link is encrypted, which the phone sees to meanwhile.
                    if (refusals++ >= MAX_REFUSALS) { refusals = 0; return again() }
                    step = Step.SUBSCRIBING
                    main.removeCallbacksAndMessages(token)
                    later(1_000) { if (step == Step.SUBSCRIBING) subscribe(g, ccc.characteristic, ccc) }
                    return
                }
                refusals = 0
                // From now on it tells what changes; how things are now it has to be asked once.
                expect(Step.READING, g.readCharacteristic(ccc.characteristic))
            }

            override fun onCharacteristicRead(g: BluetoothGatt, ch: BluetoothGattCharacteristic, value: ByteArray, status: Int) {
                if (g != gatt || ch.uuid != LIVE_DATA) return
                if (status == BluetoothGatt.GATT_SUCCESS) told(value) else if (step == Step.READING) again()
            }

            @Deprecated("Deprecated in Java")
            @Suppress("DEPRECATION")
            override fun onCharacteristicRead(g: BluetoothGatt, ch: BluetoothGattCharacteristic, status: Int) {
                if (Build.VERSION.SDK_INT < 33) onCharacteristicRead(g, ch, ch.value ?: ByteArray(0), status)
            }

            override fun onCharacteristicChanged(g: BluetoothGatt, ch: BluetoothGattCharacteristic, value: ByteArray) {
                if (g == gatt && ch.uuid == LIVE_DATA) told(value)
            }

            @Deprecated("Deprecated in Java")
            @Suppress("DEPRECATION")
            override fun onCharacteristicChanged(g: BluetoothGatt, ch: BluetoothGattCharacteristic) {
                if (Build.VERSION.SDK_INT < 33) onCharacteristicChanged(g, ch, ch.value ?: return)
            }
        }

        private fun noLiveData() {
            forget()
            if (sessions.none { it !== this && it.step != Step.CLOSED }) show(BikeState.Link.NO_LIVE_DATA, nameOf(device))
            // The bike may be updated while the screen is open.
            misses = 1
            later(60_000, ::open)
        }

        private fun told(message: ByteArray) {
            data = BikeLiveData.merge(data, message) ?: return
            if (step != Step.LIVE) {
                // What comes before the bike was asked for everything may hold a single number.
                if (step != Step.READING) return
                step = Step.LIVE
                main.removeCallbacksAndMessages(token)
                misses = 0
                sessions.filter { it !== this }.forEach(Session::close)
                sessions.retainAll { it === this }
                if (chosen() != device.address) onFound(device.address, nameOf(device))
            }
            _state.value = BikeState(BikeState.Link.LIVE, data, nameOf(device))
        }
    }

    private enum class Step { CLOSED, OPENING, SETTLING, SIZING, DISCOVERING, SUBSCRIBING, READING, LIVE }

    companion object {
        val SERVICE: UUID = UUID.fromString("0000eb20-eaa2-11e9-81b4-2a2ae2dbcce4")
        val LIVE_DATA: UUID = UUID.fromString("0000eb21-eaa2-11e9-81b4-2a2ae2dbcce4")
        const val MTU = 247
        internal const val SETTLE_MS = 2_500L
        internal const val ANSWER_MS = 12_000L
        internal const val LINGER_MS = 10_000L
        private const val MAX_REFUSALS = 4
        private const val MAX_AT_ONCE = 3
        private val LINGER = Any()
        private val NAMES = listOf("smart system", "ebike", "e-bike", "bosch", "purion", "kiox", "brc3")

        internal fun isBike(name: String): Boolean = name.lowercase().let { n -> NAMES.any { it in n } }
    }
}
