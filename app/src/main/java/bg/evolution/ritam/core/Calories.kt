package bg.evolution.ritam.core

import kotlin.math.roundToInt

/**
 * Rough energy estimate from the ACSM equations (running and walking) and the Compendium of
 * Physical Activities (rope, general training). Only shown when the user entered their weight.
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
}
