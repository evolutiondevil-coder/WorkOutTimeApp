package bg.evolution.ritam.workout

import bg.evolution.ritam.data.RideMode
import bg.evolution.ritam.data.RideSample
import bg.evolution.ritam.sensors.BikeData
import bg.evolution.ritam.sensors.BikeTrip
import kotlin.math.roundToInt

/**
 * What a ride adds up to besides the way: speed, power, cadence, battery and the modes. Fed at
 * least once a second while the clock runs, with whatever the bike or the GPS says at that moment.
 */
class RideMeter(usual: Double? = null) {
    val range = RangeMeter(usual)
    val climb = ClimbMeter()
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

    /** The work of the rider and the motor while both were told, and over how long. */
    private var riderPart = 0.0
    private var motorPart = 0.0
    private var bothMs = 0L

    private class Use(var metres: Double = 0.0, var ms: Long = 0, var riderJ: Double? = null, var motorJ: Double = 0.0)
    private val uses = sortedMapOf<Int, Use>()
    private var lastBike: BikeData? = null
    private var lastM = 0.0
    /** All that the bike has ever ridden, as it last told. */
    var odometerM: Long? = null
        private set

    private var cadenceMs = 0L
    private var turnsMs = 0.0
    private var turnsTold = false
    private var lastMs = -1L
    private var lastSampleSec = -SAMPLE_SEC
    private val series = StringBuilder()
    private var lowest: Int? = null

    /** Null when no power was measured; standing still and rolling downhill count as nothing. */
    val avgPower: Int? get() = if (poweredMs < 1_000) null else (joules * 1000 / poweredMs).roundToInt()

    /** Over the time the pedals were turning. */
    val avgCadence: Int? get() = if (cadenceMs < 1_000) null else (turnsMs / cadenceMs).roundToInt()

    /** How long the pedals were turning; null when the bike doesn't tell. */
    val pedalMs: Long? get() = if (turnsTold) cadenceMs else null

    val avgMotorPower: Int? get() = if (bothMs < 1_000) null else (motorPart * 1000 / bothMs).roundToInt()

    /** How many percent of the work was the rider's; the rest was the motor's. */
    val riderShare: Int? get() = (riderPart + motorPart).let { if (it < 200) null else (riderPart * 100 / it).roundToInt() }

    /** How far and how long it went in each mode, in the order in which the bike has them. */
    val modes: List<RideMode> get() = uses.map { (m, u) -> RideMode(lastBike?.nameOf(m) ?: "#$m", u.metres, u.ms, u.riderJ, u.riderJ?.let { u.motorJ }) }.filter { it.metres >= 1 }

    /** The journal's record of the ride, a sample every five seconds. */
    val saved: String? get() = series.toString().ifEmpty { null }

    /** [bike] is null while no bike is connected. Not to be called while the clock stands. */
    fun tick(activeMs: Long, speedKmh: Double?, bike: BikeData?, distanceM: Double = 0.0) {
        // After a gap the last numbers say nothing about the time in between.
        val dt = if (lastMs < 0) 0 else (activeMs - lastMs).coerceIn(0, MAX_GAP_MS)
        lastMs = activeMs
        speedKmh?.let { maxSpeedKmh = maxOf(maxSpeedKmh, it) }
        bike?.riderPower?.let {
            maxPower = maxOf(maxPower, it)
            joules += it * dt / 1000.0
            poweredMs += dt
        }
        if (bike?.cadence != null) turnsTold = true
        bike?.cadence?.takeIf { it > 0 }?.let {
            turnsMs += it * dt.toDouble()
            cadenceMs += dt
        }
        val motor = bike?.motorPower
        if (motor != null && bike.riderPower != null) {
            riderPart += bike.riderPower * dt / 1000.0
            motorPart += motor * dt / 1000.0
            bothMs += dt
        }
        val metres = (distanceM - lastM).coerceAtLeast(0.0)
        lastM = distanceM
        if (bike != null) {
            lastBike = bike
            bike.odometerM?.let { odometerM = it }
            bike.mode?.let { m ->
                val use = uses.getOrPut(m, ::Use)
                use.metres += metres
                use.ms += dt
                bike.riderPower?.let { use.riderJ = (use.riderJ ?: 0.0) + it * dt / 1000.0 }
                motor?.let { use.motorJ += it * dt / 1000.0 }
            }
        }
        bike?.battery?.let {
            range.update(distanceM, it, bike.charge)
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

    /**
     * [ms] and [metres] of the ride were taken over from the bike; now it is at [activeMs] and
     * [distanceM]. With [trip], what the bike says about them counts, too.
     */
    fun takeOver(ms: Long, metres: Double, activeMs: Long, distanceM: Double, trip: BikeTrip?) {
        lastMs = activeMs
        lastM = distanceM
        range.shift(metres)
        climb.moved()
        if (trip == null) return
        trip.maxKmh?.let { maxSpeedKmh = maxOf(maxSpeedKmh, it) }
        trip.maxPower?.let { maxPower = maxOf(maxPower, it) }
        trip.avgCadence?.let { turnsMs += it * ms.toDouble(); cadenceMs += ms; turnsTold = true }
        val watts = trip.avgPower ?: return
        joules += watts * ms / 1000.0
        poweredMs += ms
        val share = trip.riderShare ?: return
        riderPart += watts * ms / 1000.0
        motorPart += watts * ms / 1000.0 * (100 - share) / share
        bothMs += ms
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
