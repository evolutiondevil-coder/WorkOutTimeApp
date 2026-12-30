package bg.evolution.ritam.workout

import kotlin.math.exp
import kotlin.math.roundToInt

/**
 * How high a ride is, how many metres it has climbed, and how steep it is right now. The GPS is
 * off by several metres all the time, so the phone's barometer is used where there is one: it feels
 * a metre up or down, and the GPS only says how high it all is.
 */
class ClimbMeter {
    /** Metres climbed; the way down doesn't take them back. */
    var ascent = 0.0
        private set
    /** Metres above the sea. */
    var altitude: Double? = null
        private set
    /** Percent, negative downhill; null before enough of the way is known. */
    var gradient: Int? = null
        private set
    /** Whether anything was measured at all. */
    var measured = false
        private set

    private class Point(val m: Double, val height: Double)

    private val way = ArrayDeque<Point>()
    /** The height from which the next metres up or down are counted. */
    private var base: Double? = null
    private var smooth: Double? = null
    private var smoothAt = 0L
    private var byAir = false
    /** How much higher the GPS says it is than the barometer. */
    private var offset = 0.0
    private var offsets = 0

    /** [gps]: the height of a new position, null when there is none; [air]: the height by the barometer. */
    fun tick(activeMs: Long, distanceM: Double, gps: Double?, air: Double?) {
        val height = if (air != null) {
            if (!byAir) { byAir = true; moved() }
            if (gps != null) {
                offsets = (offsets + 1).coerceAtMost(300)
                offset += (gps - air - offset) / offsets
            }
            if (offsets > 0) altitude = air + offset
            air
        } else {
            if (byAir || gps == null) return
            val s = smooth
            val h = if (s == null) gps else s + (gps - s) * (1 - exp(-(activeMs - smoothAt).coerceIn(0, 10_000) / SMOOTH_MS))
            smooth = h
            smoothAt = activeMs
            altitude = h
            h
        }
        measured = true
        val b = base
        val step = if (byAir) AIR_STEP else GPS_STEP
        when {
            b == null -> base = height
            height - b >= step -> { ascent += height - b; base = height }
            b - height >= step -> base = height
        }
        steepness(distanceM, height)
    }

    private fun steepness(m: Double, height: Double) {
        val last = way.lastOrNull()
        if (last != null && m - last.m < 4) return
        way += Point(m, height)
        val span = if (byAir) AIR_SPAN else GPS_SPAN
        while (way.size > 2 && m - way[1].m >= span) way.removeFirst()
        if (m - way.first().m < span * 0.6 || way.size < 4) return
        // The straight line that fits the last metres best.
        val x = way.sumOf { it.m } / way.size
        val y = way.sumOf { it.height } / way.size
        val slope = way.sumOf { (it.m - x) * (it.height - y) } / way.sumOf { (it.m - x) * (it.m - x) }
        gradient = (slope * 100).roundToInt().coerceIn(-40, 40)
    }

    /** After a pause it may go on somewhere else, higher or lower. */
    fun moved() {
        base = null
        smooth = null
        way.clear()
        gradient = null
    }

    private companion object {
        const val SMOOTH_MS = 6_000.0
        /** Smaller ups and downs are taken for noise. */
        const val AIR_STEP = 2.0
        const val GPS_STEP = 6.0
        /** Over how many metres of the way the gradient is worked out. */
        const val AIR_SPAN = 60.0
        const val GPS_SPAN = 150.0
    }
}
