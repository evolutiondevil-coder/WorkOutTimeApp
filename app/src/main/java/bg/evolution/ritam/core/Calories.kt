package bg.evolution.ritam.core

import kotlin.math.roundToInt

/**
 * Rough energy estimate from the ACSM equations (running and walking) and the Compendium of
 * Physical Activities (cycling, rope, general training). Needs the user's weight, unless a bike
 * measures the work done.
 */
object Calories {
    fun estimate(type: ActivityType, weightKg: Int, activeMs: Long, distanceM: Double, jumps: Int): Int? {
        // Breathing at rest burns next to nothing; no number is better than a made-up one.
        if (weightKg <= 0 || activeMs < 30_000 || type == ActivityType.BREATH) return null
        val minutes = activeMs / 60_000.0
        val met = when (type) {
            ActivityType.RUN, ActivityType.WALK -> {
                val metersPerMin = distanceM / minutes
                if (metersPerMin < 20) 3.0
                else if (type == ActivityType.RUN && metersPerMin > 110) (3.5 + 0.2 * metersPerMin) / 3.5
                else (3.5 + 0.1 * metersPerMin) / 3.5
            }
            // With the motor helping: easy going on the flat, more when it is really ridden.
            ActivityType.BIKE -> if (distanceM / minutes < 170) RIDE_EASY_MET else RIDE_MET
            ActivityType.ROPE -> {
                val perMin = jumps / minutes
                when {
                    jumps == 0 -> 10.0
                    perMin >= 120 -> 12.3
                    perMin >= 90 -> 11.8
                    else -> 8.8
                }
            }
            ActivityType.FREE -> 6.0
            // Stretching and calisthenics, light effort.
            ActivityType.BIO -> 2.5
            ActivityType.BREATH -> return null
        }
        return (met * 3.5 * weightKg / 200.0 * minutes).roundToInt()
    }

    /**
     * A ride on a bike that tells how hard the rider pedals: [joules] of work over [measuredMs].
     * People turn about 24 % of what they burn into work on the pedals. Whatever time the bike said
     * nothing about is estimated from the speed when the weight is known.
     */
    fun ofRide(joules: Double, measuredMs: Long, weightKg: Int, activeMs: Long, distanceM: Double): Int? {
        val whole = estimate(ActivityType.BIKE, weightKg, activeMs, distanceM, 0)
        if (measuredMs <= 0 || activeMs < 30_000) return whole
        val measured = joules / 4184 / PEDALLING
        val part = (measuredMs.toDouble() / activeMs).coerceAtMost(1.0)
        return when {
            part >= 0.9 -> (measured / part).roundToInt()
            whole != null -> (measured + whole * (1 - part)).roundToInt()
            else -> null
        }
    }

    private const val PEDALLING = 0.24
    private const val RIDE_MET = 6.0
    private const val RIDE_EASY_MET = 4.0
}
