package bg.evolution.ritam.sensors

import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.sqrt

/** One GPS position, stamped with the workout clock (active time) at which it was taken. */
data class GeoFix(
    val activeMs: Long,
    val lat: Double,
    val lon: Double,
    val accuracyM: Float,
    val altitude: Double? = null,
    val speedMps: Float? = null,
    /** Wall-clock time of the fix (UTC ms), for exports. */
    val wallMs: Long = 0,
)

/** A point of the recorded route; [segment] changes after every pause, so gaps are not drawn. */
data class RoutePoint(val activeMs: Long, val lat: Double, val lon: Double, val altitude: Double?, val segment: Int, val wallMs: Long = 0)

/** A distance milestone was passed: [markM] metres at [atMs] on the workout clock. */
data class DistanceMark(val markM: Int, val atMs: Long, val splitMs: Long, val stepM: Int)

object Geo {
    private const val EARTH_RADIUS_M = 6_371_008.8

    /** Great-circle distance in metres. */
    fun distance(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val p1 = Math.toRadians(lat1)
        val p2 = Math.toRadians(lat2)
        val dp = p2 - p1
        val dl = Math.toRadians(lon2 - lon1)
        val a = sin(dp / 2).let { it * it } + cos(p1) * cos(p2) * sin(dl / 2).let { it * it }
        return 2 * EARTH_RADIUS_M * asin(sqrt(a.coerceIn(0.0, 1.0)))
    }
}

/** Counts how many times a running total passes multiples of [stepM], interpolating the exact time. */
class MarkCounter(val stepM: Int) {
    private var lastIndex = 0
    private var lastAtMs = 0L

    fun advance(fromM: Double, toM: Double, fromMs: Long, toMs: Long): List<DistanceMark> {
        if (stepM <= 0 || toM <= fromM) return emptyList()
        val out = ArrayList<DistanceMark>(1)
        while ((lastIndex + 1) * stepM.toDouble() <= toM) {
            lastIndex++
            val mark = lastIndex * stepM
            val f = ((mark - fromM) / (toM - fromM)).coerceIn(0.0, 1.0)
            val at = fromMs + ((toMs - fromMs) * f).toLong()
            out += DistanceMark(mark, at, at - lastAtMs, stepM)
            lastAtMs = at
        }
        return out
    }
}

/**
 * Turns raw GPS fixes into distance, pace and route. Inaccurate fixes are dropped, standing-still
 * jitter is not counted as distance, and impossible jumps (faster than a sprinter) are ignored.
 */
class DistanceTracker(
    announceStepM: Int,
    private val maxAccuracyM: Float = 30f,
    private val maxSpeedMps: Double = 12.0,
) {
    var distanceM: Double = 0.0
        private set
    val route = ArrayList<RoutePoint>()

    private val announce = MarkCounter(announceStepM)
    private val kilometres = MarkCounter(1000)
    private var last: GeoFix? = null
    private var segment = 0
    private var segmentHasPoints = false

    /** (active ms, total distance) of recent accepted fixes, for the current pace. */
    private val window = ArrayDeque<Pair<Long, Double>>()

    /** Call after a pause: the way walked while paused is not counted. */
    fun newSegment() {
        last = null
        if (segmentHasPoints) segment++
        segmentHasPoints = false
        window.clear()
    }

    data class Result(val accepted: Boolean, val marks: List<DistanceMark>, val kilometres: List<DistanceMark>)

    fun onFix(fix: GeoFix): Result {
        if (fix.accuracyM > maxAccuracyM) return Result(false, emptyList(), emptyList())
        val prev = last
        if (prev == null) {
            accept(fix)
            return Result(true, emptyList(), emptyList())
        }
        val d = Geo.distance(prev.lat, prev.lon, fix.lat, fix.lon)
        val dtSec = (fix.activeMs - prev.activeMs) / 1000.0
        // Jitter while standing still: wait until the movement is clearly bigger than the noise.
        if (d < max(3.0, fix.accuracyM * 0.5)) return Result(false, emptyList(), emptyList())
        if (dtSec > 0 && d / dtSec > maxSpeedMps) return Result(false, emptyList(), emptyList())
        val from = distanceM
        distanceM += d
        val marks = announce.advance(from, distanceM, prev.activeMs, fix.activeMs)
        val kms = kilometres.advance(from, distanceM, prev.activeMs, fix.activeMs)
        accept(fix)
        return Result(true, marks, kms)
    }

    private fun accept(fix: GeoFix) {
        last = fix
        segmentHasPoints = true
        route += RoutePoint(fix.activeMs, fix.lat, fix.lon, fix.altitude, segment, fix.wallMs)
        window.addLast(fix.activeMs to distanceM)
        while (window.size > 2 && fix.activeMs - window.first().first > 30_000) window.removeFirst()
    }

    /** Pace over roughly the last 30 seconds, in seconds per kilometre; null when not moving. */
    fun currentPace(nowActiveMs: Long): Double? {
        if (window.size < 2) return null
        val (t0, d0) = window.first()
        val (t1, d1) = window.last()
        // No accepted movement for a while means standing still.
        if (nowActiveMs - t1 > 15_000) return null
        val dd = d1 - d0
        val dt = (t1 - t0) / 1000.0
        if (dd < 15 || dt < 5) return null
        return dt / dd * 1000.0
    }

    /** Average pace of the whole workout in seconds per kilometre. */
    fun averagePace(activeMs: Long): Double? =
        if (distanceM < 50) null else (activeMs / 1000.0) / distanceM * 1000.0
}
