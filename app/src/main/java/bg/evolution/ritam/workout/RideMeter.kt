package bg.evolution.ritam.workout

import bg.evolution.ritam.data.RideSample
import bg.evolution.ritam.sensors.BikeData
import kotlin.math.roundToInt

/**
 * What a ride adds up to besides the way: speed, the rider's power, cadence and battery. Fed at
 * least once a second while the clock runs, with whatever the bike or the GPS says at that moment.
 */
class RideMeter {
    var maxSpeedKmh = 0.0
        private set
    var maxPower = 0
        private set
    var batteryStart: Int? = null
        private set
    var batteryEnd: Int? = null
        private set

    /** The rider's work so far, and over how much of the ride it was measured. */
    var joules = 0.0
        private set
    var poweredMs = 0L
        private set

    private var cadenceMs = 0L
    private var turnsMs = 0.0
    private var lastMs = -1L
    private var lastSampleSec = -SAMPLE_SEC
    private val series = StringBuilder()
    private var lowest: Int? = null

    /** Null when no power was measured; standing still and rolling downhill count as nothing. */
    val avgPower: Int? get() = if (poweredMs < 1_000) null else (joules * 1000 / poweredMs).roundToInt()

    /** Over the time the pedals were turning. */
    val avgCadence: Int? get() = if (cadenceMs < 1_000) null else (turnsMs / cadenceMs).roundToInt()

    /** The journal's record of the ride, a sample every five seconds. */
    val saved: String? get() = series.toString().ifEmpty { null }

    /** [bike] is null while no bike is connected. Not to be called while the clock stands. */
    fun tick(activeMs: Long, speedKmh: Double?, bike: BikeData?) {
        // After a gap the last numbers say nothing about the time in between.
        val dt = if (lastMs < 0) 0 else (activeMs - lastMs).coerceIn(0, MAX_GAP_MS)
        lastMs = activeMs
        speedKmh?.let { maxSpeedKmh = maxOf(maxSpeedKmh, it) }
        bike?.riderPower?.let {
            maxPower = maxOf(maxPower, it)
            joules += it * dt / 1000.0
            poweredMs += dt
        }
        bike?.cadence?.takeIf { it > 0 }?.let {
            turnsMs += it * dt.toDouble()
            cadenceMs += dt
        }
        bike?.battery?.let {
            if (batteryStart == null) batteryStart = it
            batteryEnd = it
        }
        val sec = (activeMs / 1000).toInt()
        if (sec - lastSampleSec >= SAMPLE_SEC && (speedKmh != null || bike != null)) {
            lastSampleSec = sec
            if (series.isNotEmpty()) series.append(',')
            RideSample(sec, speedKmh, bike?.riderPower, bike?.cadence).write(series)
        }
    }

    /** Whether the battery has just fallen to one of the [LOW] marks. How it is at the start is told anyway. */
    fun lowBattery(percent: Int): Boolean {
        val before = lowest
        lowest = minOf(before ?: percent, percent)
        return before != null && LOW.any { it in percent until before }
    }

    companion object {
        const val SAMPLE_SEC = 5
        private const val MAX_GAP_MS = 3_000L
        /** Percent of the battery at which the voice speaks up. */
        val LOW = listOf(20, 10, 5)
    }
}
