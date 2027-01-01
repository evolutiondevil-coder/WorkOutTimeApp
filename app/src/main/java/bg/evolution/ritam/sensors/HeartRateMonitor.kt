package bg.evolution.ritam.sensors

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanFilter
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.ParcelUuid
import android.os.SystemClock
import androidx.core.content.ContextCompat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.UUID
import bg.evolution.ritam.core.tr

data class FoundDevice(val address: String, val name: String, val rssi: Int)

data class HeartRateState(
    val connection: Connection = Connection.IDLE,
    val bpm: Int? = null,
    val deviceName: String? = null,
) {
    enum class Connection { IDLE, CONNECTING, CONNECTED, LOST }
}

/**
 * Live heart rate from any Bluetooth heart-rate sensor: chest straps (Polar, Garmin, Wahoo…) and
 * watches that broadcast their heart rate (Garmin "Broadcast Heart Rate", Polar, Amazfit, Huawei,
 * Coros, Suunto…). Uses the standard Bluetooth Heart Rate service, so no maker's app is needed.
 */
class HeartRateMonitor(private val context: Context) {
    private val manager = context.getSystemService(BluetoothManager::class.java)
    private val main = Handler(Looper.getMainLooper())

    private val _state = MutableStateFlow(HeartRateState())
    val state: StateFlow<HeartRateState> = _state.asStateFlow()

    private val _found = MutableStateFlow<List<FoundDevice>>(emptyList())
    val found: StateFlow<List<FoundDevice>> = _found.asStateFlow()

    private val _scanning = MutableStateFlow(false)
    val scanning: StateFlow<Boolean> = _scanning.asStateFlow()

    private var gatt: BluetoothGatt? = null
    private var wanted: String? = null
    private var retries = 0

    val supported: Boolean get() = manager?.adapter != null && context.packageManager.hasSystemFeature(PackageManager.FEATURE_BLUETOOTH_LE)
    val enabled: Boolean get() = manager?.adapter?.isEnabled == true

    fun permissions(): Array<String> = if (Build.VERSION.SDK_INT >= 31) {
        arrayOf(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT)
    } else {
        arrayOf(Manifest.permission.ACCESS_FINE_LOCATION)
    }

    fun hasPermissions() = permissions().all { ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED }

    private val scanCallback = object : ScanCallback() {
        @SuppressLint("MissingPermission")
        override fun onScanResult(callbackType: Int, result: ScanResult) {
            val d = result.device
            val name = runCatching { result.scanRecord?.deviceName ?: d.name }.getOrNull() ?: tr("Пулсомер ${d.address.takeLast(5)}", "Sensor ${d.address.takeLast(5)}")
            val list = _found.value.filterNot { it.address == d.address } + FoundDevice(d.address, name, result.rssi)
            _found.value = list.sortedByDescending { it.rssi }
        }
    }

    /** Looks for heart-rate sensors nearby for 20 seconds. */
    @SuppressLint("MissingPermission")
    fun scan() {
        val scanner = manager?.adapter?.bluetoothLeScanner ?: return
        if (!hasPermissions() || _scanning.value) return
        _found.value = emptyList()
        val filter = ScanFilter.Builder().setServiceUuid(ParcelUuid(HR_SERVICE)).build()
        val settings = ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build()
        runCatching { scanner.startScan(listOf(filter), settings, scanCallback) }.onSuccess {
            _scanning.value = true
            main.postAtTime({ stopScan() }, SCAN_TOKEN, SystemClock.uptimeMillis() + 20_000)
        }
    }

    @SuppressLint("MissingPermission")
    fun stopScan() {
        if (!_scanning.value) return
        _scanning.value = false
        main.removeCallbacksAndMessages(SCAN_TOKEN)
        runCatching { manager?.adapter?.bluetoothLeScanner?.stopScan(scanCallback) }
    }

    /** Connects (and keeps reconnecting) to the sensor with [address]. */
    @SuppressLint("MissingPermission")
    fun connect(address: String, name: String?) {
        if (!hasPermissions()) return
        if (wanted == address && gatt != null) return
        disconnect()
        wanted = address
        retries = 0
        _state.value = HeartRateState(HeartRateState.Connection.CONNECTING, null, name)
        open(address)
    }

    @SuppressLint("MissingPermission")
    private fun open(address: String) {
        val device: BluetoothDevice = runCatching { manager?.adapter?.getRemoteDevice(address) }.getOrNull() ?: return
        gatt = runCatching { device.connectGatt(context, false, callback, BluetoothDevice.TRANSPORT_LE) }.getOrNull()
        // Bluetooth is switched off: it may be on again in a while.
        if (gatt == null) openLater(address)
    }

    private fun openLater(address: String) {
        val delay = (2_000L * (1 + retries)).coerceAtMost(15_000)
        retries++
        main.removeCallbacksAndMessages(RECONNECT_TOKEN)
        main.postAtTime({ if (wanted == address && gatt == null) open(address) }, RECONNECT_TOKEN, SystemClock.uptimeMillis() + delay)
    }

    @SuppressLint("MissingPermission")
    fun disconnect() {
        wanted = null
        main.removeCallbacksAndMessages(RECONNECT_TOKEN)
        gatt?.let { runCatching { it.disconnect(); it.close() } }
        gatt = null
        _state.value = HeartRateState()
    }

    private val callback = object : BluetoothGattCallback() {
        @SuppressLint("MissingPermission")
        override fun onConnectionStateChange(g: BluetoothGatt, status: Int, newState: Int) {
            if (newState == BluetoothProfile.STATE_CONNECTED) {
                retries = 0
                g.discoverServices()
            } else if (newState == BluetoothProfile.STATE_DISCONNECTED) {
                runCatching { g.close() }
                if (gatt == g) gatt = null
                val address = wanted ?: return
                _state.value = _state.value.copy(connection = HeartRateState.Connection.LOST, bpm = null)
                // Out of range for a moment, or the watch stopped broadcasting: try again.
                openLater(address)
            }
        }

        @SuppressLint("MissingPermission")
        override fun onServicesDiscovered(g: BluetoothGatt, status: Int) {
            val ch = g.getService(HR_SERVICE)?.getCharacteristic(HR_MEASUREMENT) ?: return
            g.setCharacteristicNotification(ch, true)
            val ccc = ch.getDescriptor(CCC) ?: return
            if (Build.VERSION.SDK_INT >= 33) {
                g.writeDescriptor(ccc, BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE)
            } else {
                @Suppress("DEPRECATION")
                ccc.value = BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
                @Suppress("DEPRECATION")
                g.writeDescriptor(ccc)
            }
            _state.value = _state.value.copy(connection = HeartRateState.Connection.CONNECTED)
        }

        override fun onCharacteristicChanged(g: BluetoothGatt, ch: BluetoothGattCharacteristic, value: ByteArray) {
            if (ch.uuid == HR_MEASUREMENT) onValue(value)
        }

        @Deprecated("Deprecated in Java")
        override fun onCharacteristicChanged(g: BluetoothGatt, ch: BluetoothGattCharacteristic) {
            @Suppress("DEPRECATION")
            if (Build.VERSION.SDK_INT < 33 && ch.uuid == HR_MEASUREMENT) onValue(ch.value)
        }
    }

    private fun onValue(value: ByteArray?) {
        val bpm = HeartRateParser.parse(value) ?: return
        _state.value = _state.value.copy(connection = HeartRateState.Connection.CONNECTED, bpm = bpm)
    }

    companion object {
        val HR_SERVICE: UUID = UUID.fromString("0000180d-0000-1000-8000-00805f9b34fb")
        val HR_MEASUREMENT: UUID = UUID.fromString("00002a37-0000-1000-8000-00805f9b34fb")
        val CCC: UUID = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb")
        private val SCAN_TOKEN = Any()
        private val RECONNECT_TOKEN = Any()
    }
}
