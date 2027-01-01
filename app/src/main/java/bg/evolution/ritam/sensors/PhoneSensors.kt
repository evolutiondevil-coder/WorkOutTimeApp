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
import android.location.OnNmeaMessageListener
import android.os.Build
import android.os.Handler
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

    /** How much higher the sea is here than the smooth globe the GPS measures from: about 40 m in Bulgaria. */
    private var seaLevel: Double? = null
    private var nmea: OnNmeaMessageListener? = null
    private var fixesWithout = 0

    /** Whether [altitude] is over the sea, as on a map; otherwise it is only good to compare heights. */
    var overSea = false
        private set

    /** The height of a position. It is measured the same way for as long as the GPS runs, so it never jumps. */
    fun altitude(loc: Location): Double? {
        if (!loc.hasAltitude()) return null
        if (Build.VERSION.SDK_INT >= 34 && loc.hasMslAltitude()) seaLevel = loc.altitude - loc.mslAltitudeMeters
        val sea = seaLevel
        if (sea != null && fixesWithout < MANY_FIXES) { overSea = true; return loc.altitude - sea }
        // It is told along with the first positions, or not at all.
        if (++fixesWithout < MANY_FIXES) return null
        fixesWithout = MANY_FIXES
        overSea = false
        return loc.altitude
    }

    /** The receiver's own messages have it on every phone; Android itself only since version 14. */
    @SuppressLint("MissingPermission")
    private fun findSeaLevel() {
        fixesWithout = 0
        if (nmea != null) return
        val l = OnNmeaMessageListener { message, _ ->
            seaLevelIn(message)?.let { seaLevel = it; stopNmea() }
        }
        nmea = l
        runCatching { lm.addNmeaListener(l, Handler(Looper.getMainLooper())) }.onFailure { nmea = null }
    }

    private fun stopNmea() {
        nmea?.let { runCatching { lm?.removeNmeaListener(it) } }
        nmea = null
    }

    fun hasPermission() =
        ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED

    fun isEnabled() = runCatching { lm?.isProviderEnabled(LocationManager.GPS_PROVIDER) == true }.getOrDefault(false)

    /** Starts listening for [owner]; GPS runs while at least one owner listens. */
    @SuppressLint("MissingPermission")
    fun start(owner: Any, onFix: (Location) -> Unit = {}) {
        users[owner] = onFix
        if (listener != null) return
        if (!hasPermission()) { _status.value = GpsStatus(GpsState.NO_PERMISSION); return }
        if (lm == null) { _status.value = GpsStatus(GpsState.DISABLED); return }
        // Switched off, it is listened to all the same: it begins as soon as it is switched on.
        _status.value = GpsStatus(if (isEnabled()) GpsState.SEARCHING else GpsState.DISABLED)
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
        findSeaLevel()
        runCatching { lm.requestLocationUpdates(LocationManager.GPS_PROVIDER, 1000L, 0f, l, Looper.getMainLooper()) }
            .onFailure { _status.value = GpsStatus(GpsState.DISABLED); listener = null }
    }

    fun stop(owner: Any) {
        users.remove(owner)
        if (users.isNotEmpty()) return
        listener?.let { runCatching { lm?.removeUpdates(it) } }
        listener = null
        stopNmea()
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

    companion object {
        private const val MANY_FIXES = 5

        /** From "$GPGGA,time,lat,N,lon,E,fix,satellites,hdop,altitude,M,sea level,M,…"; a plain 0 means that the receiver doesn't know. */
        internal fun seaLevelIn(message: String): Double? {
            if (message.length < 6 || message[0] != '$' || !message.startsWith("GGA", 3)) return null
            val p = message.split(',')
            if (p.size < 13 || p[9].toDoubleOrNull() == null) return null
            return p[11].toDoubleOrNull()?.takeIf { it != 0.0 && it in -120.0..100.0 }
        }
    }
}

/** The height by the pressure of the air: off by a lot as such, but exact to less than a metre from one moment to the next. */
class Barometer(context: Context) {
    private val sm = context.getSystemService(SensorManager::class.java)
    private val sensor: Sensor? = sm?.getDefaultSensor(Sensor.TYPE_PRESSURE)
    private var listener: SensorEventListener? = null
    private var sum = 0.0
    private var count = 0
    private var last: Double? = null
    private var lastAt = 0L

    fun start() {
        val s = sensor ?: return
        if (listener != null) return
        sum = 0.0; count = 0; last = null
        val l = object : SensorEventListener {
            override fun onSensorChanged(e: SensorEvent) {
                if (e.values[0] < 200) return
                sum += SensorManager.getAltitude(SensorManager.PRESSURE_STANDARD_ATMOSPHERE, e.values[0])
                count++
            }
            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
        }
        listener = l
        sm?.registerListener(l, s, SensorManager.SENSOR_DELAY_NORMAL)
    }

    /** The average since the last time this was asked, null without a barometer. */
    fun height(): Double? {
        val now = SystemClock.elapsedRealtime()
        if (count > 0) { last = sum / count; lastAt = now; sum = 0.0; count = 0 }
        return last.takeIf { now - lastAt < 5_000 }
    }

    fun stop() {
        listener?.let { sm?.unregisterListener(it) }
        listener = null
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
