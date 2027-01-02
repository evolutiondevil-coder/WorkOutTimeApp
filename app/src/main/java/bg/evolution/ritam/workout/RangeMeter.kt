package bg.evolution.ritam.workout

import bg.evolution.ritam.core.ActivityType
import bg.evolution.ritam.data.WorkoutEntity

/**
 * How far the battery of an e-bike will do, going by how much of it the last kilometres have
 * taken. Until there are enough of them, what [usual] rides take has to do.
 */
class RangeMeter(
    /** Percent of the battery per kilometre on earlier rides, null when there were none. */
    var usual: Double? = null,
) {
    /** Where on the way the battery stood at how many percent. */
    private class Point(var m: Double, val percent: Double)

    private val points = ArrayDeque<Point>()
    private var lastM = 0.0
    private var last: Double? = null
    private var exact = false
    /** Percent per kilometre by the last kilometres, and by all that was measured. */
    private var now: Double? = null
    private var measuredM = 0.0
    private var measuredUse = 0.0
    private var chargeAtM = 0.0
    private var shown: Int? = null

    /** The kilometres left at [distanceM] of the ride, null while nothing is known about it. */
    fun left(distanceM: Double): Double? {
        val percent = shown ?: return null
        val use = use() ?: return null
        // Within a percent it goes down with every kilometre, too, and so it does when the bike no longer tells anything.
        val since = (lastM - chargeAtM).coerceIn(0.0, 1000 / use) + (distanceM - lastM).coerceAtLeast(0.0)
        return (percent / use - since / 1000).coerceIn(0.0, MOST_KM)
    }

    private fun use(): Double? {
        val own = now
        val before = usual
        if (own == null) return before
        // Coasting down a mountain takes nothing, but it doesn't go on like that for ever.
        val floor = if (measuredM > 0) measuredUse / measuredM * 1000 / 2 else 0.0
        val mine = maxOf(own, floor, LEAST_USE)
        if (before == null) return mine
        val trust = (measuredM / TRUST_M).coerceIn(0.0, 1.0)
        return mine * trust + before * (1 - trust)
    }

    /** The way is [metres] longer than it was: what was measured on it stays as it is. */
    fun shift(metres: Double) {
        points.forEach { it.m += metres }
        lastM += metres
        chargeAtM += metres
    }

    /** The bike shows [battery] percent at [distanceM] of the ride; [charge] is the same with its decimals, when it tells them. */
    fun update(distanceM: Double, battery: Int, charge: Double?) {
        if (battery != shown) { shown = battery; chargeAtM = distanceM }
        val percent = charge ?: battery.toDouble()
        val before = last
        // Charged, or drained by riding on during a pause: that tells nothing about the kilometres.
        val jumped = before != null && (percent - before > 0.5 || before - percent > 1.5 + 5 * (distanceM - lastM) / 1000)
        if (jumped || exact != (charge != null) || distanceM < lastM) { points.clear(); last = null }
        exact = charge != null
        lastM = distanceM
        val known = last
        last = percent
        if (exact) {
            if (points.isEmpty() || distanceM - points.last().m >= STEP_M) add(Point(distanceM, percent))
        } else if (known != null && percent < known) {
            // Only where the number changes is it known how much there really is.
            add(Point(distanceM, percent))
        }
    }

    private fun add(p: Point) {
        points.lastOrNull()?.let {
            measuredM += p.m - it.m
            measuredUse += it.percent - p.percent
        }
        points += p
        while (points.size > MIN_POINTS && p.m - points[1].m >= WINDOW_M) points.removeFirst()
        val first = points.first()
        val m = p.m - first.m
        val used = first.percent - p.percent
        if (m >= MIN_M && (exact || used >= MIN_STEPS)) now = (used / m * 1000).coerceAtLeast(0.0)
    }

    companion object {
        private const val WINDOW_M = 6_000.0
        private const val STEP_M = 100.0
        private const val MIN_M = 1_000.0
        private const val MIN_STEPS = 2.0
        private const val MIN_POINTS = 4
        /** From this far on, only this ride counts. */
        private const val TRUST_M = 4_000.0
        private const val LEAST_USE = 0.2
        private const val MOST_KM = 300.0

        /** What the last rides took, in percent per kilometre. */
        fun usual(rides: List<WorkoutEntity>): Double? {
            val r = rides.asSequence()
                .filter { it.activity == ActivityType.BIKE && it.measuredM >= 3_000 && it.used >= 3 }
                .sortedByDescending { it.startedAt }.take(5).toList()
            return if (r.isEmpty()) null else r.sumOf { it.used } * 1000 / r.sumOf { it.measuredM }
        }

        /** What was ridden before the battery was watched, says nothing about it. */
        private val WorkoutEntity.measuredM: Double get() = distanceM - (takenM ?: 0.0)
        private val WorkoutEntity.used: Int get() = (batteryStart ?: 0) - (batteryEnd ?: batteryStart ?: 0)
    }
}
