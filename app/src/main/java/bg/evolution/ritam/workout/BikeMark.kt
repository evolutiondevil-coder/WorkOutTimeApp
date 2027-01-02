package bg.evolution.ritam.workout

import bg.evolution.ritam.sensors.BikeData
import bg.evolution.ritam.sensors.DistanceTracker
import kotlin.math.abs

/** What there is to take over from the bike: so far and so long it went without the app. */
data class Ridden(
    val metres: Double,
    val ms: Long,
    /** It is all of the bike's ride, so the bike's averages hold for it. */
    val whole: Boolean,
    /** Begun not long ago: a bike may also be set to count for a week. */
    val fresh: Boolean,
) {
    /** Less than this isn't worth a word: pushing the bike out of the garage. */
    val much: Boolean get() = metres >= LEAST_M

    companion object {
        const val LEAST_M = 100.0
    }
}

/**
 * Up to where the bike's own ride is in the journal already: the ride that began at [from] on the
 * odometer, at [odometer] and after [sec] seconds in motion. Without it, a second workout on the same
 * ride of the bike would count the first one again.
 */
data class BikeMark(val from: Long, val odometer: Long, val sec: Long) {
    override fun toString() = "$from:$odometer:$sec"

    companion object {
        /** Where the bike doesn't tell its beginning, it is worked out, a little different each time. */
        private const val SAME_M = 100L
        private const val FRESH_MS = 18 * 3_600_000L

        fun parse(s: String?): BikeMark? =
            s?.split(':')?.mapNotNull { it.toLongOrNull() }?.takeIf { it.size == 3 }?.let { (f, o, t) -> BikeMark(f, o, t) }

        /** How far [bike] is on its ride, null while it hasn't told everything for that. */
        fun of(bike: BikeData): BikeMark? {
            return BikeMark(bike.tripFrom ?: return null, bike.odometerM ?: return null, bike.trip.movingSec ?: return null)
        }

        fun same(a: BikeMark, b: BikeMark) = abs(a.from - b.from) <= SAME_M

        /** What of the ride of [bike] isn't in the journal, which has it up to [done]; null while the bike hasn't told enough. */
        fun ridden(bike: BikeData, done: BikeMark?, nowMs: Long): Ridden? {
            val at = of(bike) ?: return null
            val before = done?.takeIf { same(it, at) }
            val metres = (at.odometer - (before?.odometer ?: at.from)).coerceAtLeast(0).toDouble()
            val sec = (at.sec - (before?.sec ?: 0)).coerceAtLeast(0)
            // Nobody rides like that: then one of the two isn't what it is taken for.
            if (metres > sec * DistanceTracker.MAX_RIDE_MPS + Ridden.LEAST_M) return null
            return Ridden(metres, sec * 1000, before == null, fresh = bike.trip.startedAt?.let { nowMs - it < FRESH_MS } != false)
        }
    }
}
