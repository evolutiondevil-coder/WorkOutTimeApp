package bg.evolution.ritam.sensors

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Looper
import android.os.SystemClock
import androidx.core.content.ContextCompat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class GpsState { OFF, NO_PERMISSION, DISABLED, SEARCHING, WEAK, GOOD }

data class GpsStatus(val state: GpsState = GpsState.OFF, val accuracyM: Float? = null)

/** GPS positions from the phone's own receiver (no Google services needed). */
class GpsTracker(private val context: Context) {
    private val lm = context.getSystemService(LocationManager::class.java)
    private val _status = MutableStateFlow(GpsStatus())
    val status: StateFlow<GpsStatus> = _status.asStateFlow()

    private var listener: LocationListener? = null
    private var lastFixAt = 0L
    private val users = LinkedHashMap<Any, (Location) -> Unit>()

    fun hasPermission() =
        ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED

    fun isEnabled() = runCatching { lm?.isProviderEnabled(LocationManager.GPS_PROVIDER) == true }.getOrDefault(false)

    /** Starts listening for [owner]; GPS runs while at least one owner listens. */
    @SuppressLint("MissingPermission")
    fun start(owner: Any, onFix: (Location) -> Unit = {}) {
        users[owner] = onFix
        if (listener != null) return
        if (!hasPermission()) { _status.value = GpsStatus(GpsState.NO_PERMISSION); return }
        if (lm == null || !isEnabled()) { _status.value = GpsStatus(GpsState.DISABLED); return }
        _status.value = GpsStatus(GpsState.SEARCHING)
        val l = object : LocationListener {
            override fun onLocationChanged(location: Location) {
                lastFixAt = SystemClock.elapsedRealtime()
                val acc = if (location.hasAccuracy()) location.accuracy else 99f
                _status.value = GpsStatus(if (acc <= 12f) GpsState.GOOD else GpsState.WEAK, acc)
                users.values.toList().forEach { it(location) }
            }
            override fun onProviderDisabled(provider: String) { _status.value = GpsStatus(GpsState.DISABLED) }
            override fun onProviderEnabled(provider: String) { _status.value = GpsStatus(GpsState.SEARCHING) }
            @Deprecated("Deprecated in Java")
            override fun onStatusChanged(provider: String?, status: Int, extras: android.os.Bundle?) = Unit
        }
        listener = l
        runCatching { lm.requestLocationUpdates(LocationManager.GPS_PROVIDER, 1000L, 0f, l, Looper.getMainLooper()) }
            .onFailure { _status.value = GpsStatus(GpsState.DISABLED); listener = null }
    }

    fun stop(owner: Any) {
        users.remove(owner)
        if (users.isNotEmpty()) return
        listener?.let { runCatching { lm?.removeUpdates(it) } }
        listener = null
        _status.value = GpsStatus(GpsState.OFF)
    }

    /** Marks the signal as lost when no position came for a while (tunnel, between buildings). */
    fun checkStale() {
        if (listener == null) return
        val s = _status.value.state
        if ((s == GpsState.GOOD || s == GpsState.WEAK) && SystemClock.elapsedRealtime() - lastFixAt > 10_000) {
            _status.value = GpsStatus(GpsState.SEARCHING)
        }
    }
}

/** Steps from the phone's step-counter chip (very low battery use). */
class StepTracker(private val context: Context) {
    private val sm = context.getSystemService(SensorManager::class.java)
    private val sensor: Sensor? = sm?.getDefaultSensor(Sensor.TYPE_STEP_COUNTER)
    private var baseline = -1f
    private var listener: SensorEventListener? = null
    private val samples = ArrayDeque<Pair<Long, Int>>()

    /** Steps since [start]. */
    var steps = 0
        private set

    val available: Boolean get() = sensor != null

    fun hasPermission() = android.os.Build.VERSION.SDK_INT < 29 ||
        ContextCompat.checkSelfPermission(context, Manifest.permission.ACTIVITY_RECOGNITION) == PackageManager.PERMISSION_GRANTED

    fun start(onSteps: (Int) -> Unit) {
        val s = sensor ?: return
        if (!hasPermission() || listener != null) return
        baseline = -1f
        steps = 0
        samples.clear()
        val l = object : SensorEventListener {
            override fun onSensorChanged(e: SensorEvent) {
                val v = e.values[0]
                if (baseline < 0) baseline = v
                steps = (v - baseline).toInt().coerceAtLeast(0)
                val now = SystemClock.elapsedRealtime()
                samples.addLast(now to steps)
                while (samples.size > 2 && now - samples.first().first > 20_000) samples.removeFirst()
                onSteps(steps)
            }
            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
        }
        listener = l
        sm?.registerListener(l, s, SensorManager.SENSOR_DELAY_NORMAL)
    }

    /** Steps per minute over the last ~20 s. */
    fun cadence(): Int? {
        if (samples.size < 2) return null
        val now = SystemClock.elapsedRealtime()
        val (t0, s0) = samples.first()
        val (t1, s1) = samples.last()
        if (now - t1 > 6_000) return null
        val dt = (t1 - t0) / 60_000.0
        if (dt < 5.0 / 60) return null
        return ((s1 - s0) / dt).toInt().takeIf { it > 0 }
    }

    fun stop() {
        listener?.let { sm?.unregisterListener(it) }
        listener = null
    }
}

/** Feeds the accelerometer into [JumpDetector] during rope workouts. */
class JumpSensor(context: Context) {
    private val sm = context.getSystemService(SensorManager::class.java)
    private val sensor: Sensor? = sm?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
    private var listener: SensorEventListener? = null
    private var sensitivity = 1
    var detector = JumpDetector()
        private set

    val available: Boolean get() = sensor != null

    /** [onJump] is called on every counted jump; [active] decides whether jumps count right now. */
    fun start(sensitivity: Int, active: () -> Boolean, onJump: (Int) -> Unit) {
        val s = sensor ?: return
        if (listener != null) return
        this.sensitivity = sensitivity
        reset()
        val l = object : SensorEventListener {
            override fun onSensorChanged(e: SensorEvent) {
                if (!active()) return
                if (detector.onSample(e.timestamp, e.values[0], e.values[1], e.values[2])) onJump(detector.count)
            }
            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
        }
        listener = l
        sm?.registerListener(l, s, SensorManager.SENSOR_DELAY_GAME)
    }

    /** Counts from nothing again. */
    fun reset() { detector = JumpDetector(sensitivity) }

    fun rate(): Int? = detector.ratePerMinute(SystemClock.elapsedRealtimeNanos())

    fun stop() {
        listener?.let { sm?.unregisterListener(it) }
        listener = null
    }
}
