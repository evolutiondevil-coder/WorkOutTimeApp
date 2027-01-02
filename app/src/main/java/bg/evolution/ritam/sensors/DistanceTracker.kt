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
data class DistanceMark(
    val markM: Int, val atMs: Long, val splitMs: Long, val stepM: Int,
    /** False when a part of the last [stepM] wasn't seen here, so that [splitMs] says nothing. */
    val whole: Boolean = true,
)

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
    private var whole = true

    /** The total jumps to [toM]: the multiples in between were passed, nobody knows when. */
    fun jump(toM: Double, atMs: Long) {
        if (stepM <= 0) return
        lastIndex = (toM / stepM).toInt()
        lastAtMs = atMs
        whole = false
    }

    fun advance(fromM: Double, toM: Double, fromMs: Long, toMs: Long): List<DistanceMark> {
        if (stepM <= 0 || toM <= fromM) return emptyList()
        val out = ArrayList<DistanceMark>(1)
        while ((lastIndex + 1) * stepM.toDouble() <= toM) {
            lastIndex++
            val mark = lastIndex * stepM
            val f = ((mark - fromM) / (toM - fromM)).coerceIn(0.0, 1.0)
            val at = fromMs + ((toMs - fromMs) * f).toLong()
            out += DistanceMark(mark, at, at - lastAtMs, stepM, whole)
            whole = true
            lastAtMs = at
        }
        return out
    }
}

/**
 * Turns raw GPS fixes into distance, pace and route. Inaccurate fixes are dropped, standing-still
 * jitter is not counted as distance, and impossible jumps (faster than a sprinter) are ignored.
 *
 * A bike that tells its odometer counts the way better than the GPS does. While it tells, the GPS
 * only draws the route; when it falls silent, the GPS takes over from the last thing it told.
 */
class DistanceTracker(
    announceStepM: Int,
    private val maxAccuracyM: Float = 30f,
    private val maxSpeedMps: Double = MAX_RUN_MPS,
) {
    var distanceM: Double = 0.0
        private set
    val route = ArrayList<RoutePoint>()

    /** The bike's last odometer reading since the last pause and when it came; null while the GPS counts alone. */
    private var odometer: Long? = null
    private var odometerAt = 0L
    /** The odometer can be relied on right now. */
    private var told = false
    /** The bike says that it is standing: whatever the GPS sees meanwhile is noise. */
    private var still = false
    /** The way by GPS since that reading, and how much of it is in [distanceM] already. */
    private var gpsWay = 0.0
    private var gpsCounted = 0.0
    private var countedAt = 0L

    private val announce = MarkCounter(announceStepM)
    private val kilometres = MarkCounter(1000)
    private var last: GeoFix? = null
    private var segment = 0
    private var segmentHasPoints = false

    /** (active ms, total distance) of recent accepted fixes, for the current pace. */
    private val window = ArrayDeque<Pair<Long, Double>>()

    /**
     * Call after a pause: the way walked while paused is not counted. [stood]: it was the kind of
     * pause in which nobody goes anywhere, so a bike's odometer counts on from where it was.
     */
    fun newSegment(stood: Boolean = false) {
        last = null
        if (segmentHasPoints) segment++
        segmentHasPoints = false
        window.clear()
        if (stood) return
        odometer = null
        told = false
        still = false
        gpsWay = 0.0
        gpsCounted = 0.0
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
        val r = if (odometer == null) {
            add(d, prev.activeMs, fix.activeMs)
        } else {
            if (!still) gpsWay += d
            if (told) NOTHING else countGps(fix.activeMs)
        }
        accept(fix)
        return r.copy(accepted = true)
    }

    /**
     * The bike has ridden [metres] in all its life by [activeMs] of the workout. The first reading
     * after the start or a pause is what the next ones are measured from.
     */
    fun onOdometer(activeMs: Long, metres: Long, standing: Boolean = false): Result {
        still = standing
        if (standing) gpsWay = gpsCounted
        val before = odometer
        if (told && metres == before) return NOTHING
        val since = odometerAt
        val way = if (before == null) 0.0 else (metres - before).toDouble()
        val missing = way - gpsCounted
        odometer = metres
        odometerAt = activeMs
        told = true
        gpsWay = 0.0
        gpsCounted = 0.0
        // Another bike's odometer, or one that was reset: only good to measure from.
        val possible = way >= 0 && way <= maxSpeedMps * (activeMs - since) / 1000.0 + SLACK_M
        if (before == null) { countedAt = maxOf(countedAt, activeMs); return NOTHING }
        // Never backwards, also when the GPS has counted a little too much meanwhile.
        if (!possible || missing <= 0) return NOTHING
        val r = add(missing, countedAt, activeMs)
        remember(activeMs)
        return r
    }

    /** The bike no longer tells: what the GPS saw since its last word counts, and from now on it counts alone. */
    fun odometerLost(activeMs: Long): Result {
        if (!told) return NOTHING
        told = false
        still = false
        return countGps(activeMs)
    }

    /** [metres] more, ridden without being seen here and known from the bike. No mark is given for them. */
    fun takeOver(metres: Double, activeMs: Long) {
        if (metres <= 0) return
        distanceM += metres
        countedAt = activeMs
        announce.jump(distanceM, activeMs)
        kilometres.jump(distanceM, activeMs)
        window.clear()
    }

    private fun countGps(atMs: Long): Result {
        val d = gpsWay - gpsCounted
        gpsCounted = gpsWay
        return add(d, countedAt, atMs)
    }

    private fun add(d: Double, fromMs: Long, toMs: Long): Result {
        if (d <= 0) return NOTHING
        val from = distanceM
        distanceM += d
        countedAt = toMs
        return Result(false, announce.advance(from, distanceM, fromMs, toMs), kilometres.advance(from, distanceM, fromMs, toMs))
    }

    private fun accept(fix: GeoFix) {
        last = fix
        segmentHasPoints = true
        route += RoutePoint(fix.activeMs, fix.lat, fix.lon, fix.altitude, segment, fix.wallMs)
        remember(fix.activeMs)
    }

    private fun remember(activeMs: Long) {
        window.addLast(activeMs to distanceM)
        while (window.size > 2 && activeMs - window.first().first > 30_000) window.removeFirst()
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

    companion object {
        /** Faster than a sprinter on foot, and than an e-bike down a mountain. */
        const val MAX_RUN_MPS = 12.0
        const val MAX_RIDE_MPS = 28.0
        private const val SLACK_M = 100.0
        private val NOTHING = Result(false, emptyList(), emptyList())
    }
}
