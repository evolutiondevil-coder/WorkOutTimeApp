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
     * A ride on a bike that tells how hard the rider pedals: [joules] of the rider's own work, without the
     * motor's, over [measuredMs], in [pedalMs] of which the pedals turned. Whatever time the bike said
     * nothing about is estimated from the speed when the weight is known.
     */
    fun ofRide(joules: Double, measuredMs: Long, pedalMs: Long?, body: Body, activeMs: Long, distanceM: Double): Int? {
        val whole = estimate(ActivityType.BIKE, body.weightKg, activeMs, distanceM, 0)
        if (measuredMs <= 0 || activeMs < 30_000) return whole
        val measured = if (body.weightKg <= 0) joules / 4184 / PEDALLING else {
            val turning = (pedalMs ?: (measuredMs * TURNING).toLong()).coerceAtMost(measuredMs)
            joules * PER_JOULE + LEGS_PER_KG * body.weightKg * turning / 60_000 + body.restPerMinute * measuredMs / 60_000
        }
        val part = (measuredMs.toDouble() / activeMs).coerceAtMost(1.0)
        return when {
            part >= 0.9 -> (measured / part).roundToInt()
            whole != null -> (measured + whole * (1 - part)).roundToInt()
            else -> null
        }
    }

    /** What it would take a rider to do [joules] of work: what the motor has spared, for one. */
    fun ofWork(joules: Double): Int = (joules * PER_JOULE).roundToInt()

    /**
     * What a part of a ride took, with [joules] of the rider's work in [ms], when all [activeMs] of it with
     * [allJoules] took [kcal]: what isn't work goes by the time.
     */
    fun ofPart(joules: Double, ms: Long, allJoules: Double, activeMs: Long, kcal: Int): Int {
        if (activeMs <= 0) return 0
        val rest = (kcal - allJoules * PER_JOULE).coerceAtLeast(0.0)
        return (joules * PER_JOULE + rest * ms / activeMs).roundToInt()
    }

    /**
     * The ACSM equation for cycling: 10.8 ml of oxygen a minute for a watt and 3.5 ml for a kilogram of
     * body to move the legs alone, 5 kcal for a litre of it. Its third part, the body at rest, is
     * [Body.restPerMinute], which knows more about the rider.
     */
    private const val PER_JOULE = 10.8 / 1000 * 5 / 60
    private const val LEGS_PER_KG = 3.5 / 1000 * 5
    /** How much of a ride the pedals usually turn, where nobody counted. */
    private const val TURNING = 0.85

    /** Without the weight: people turn about 24 % of what they burn into work on the pedals. */
    private const val PEDALLING = 0.24
    private const val RIDE_MET = 6.0
    private const val RIDE_EASY_MET = 4.0
}

enum class Sex { MAN, WOMAN }

/** What the user has told about themself; 0 and null for what they haven't. */
data class Body(val weightKg: Int = 0, val age: Int = 0, val heightCm: Int = 0, val sex: Sex? = null) {
    /** The energy of the body at rest, in kcal a minute, by Mifflin and St Jeor; what isn't told is taken as average. */
    val restPerMinute: Double
        get() {
            val height = if (heightCm > 0) heightCm else when (sex) { Sex.MAN -> 176; Sex.WOMAN -> 163; null -> 170 }
            val of = when (sex) { Sex.MAN -> 5; Sex.WOMAN -> -161; null -> -78 }
            return (10.0 * weightKg + 6.25 * height - 5.0 * (if (age > 0) age else 40) + of).coerceAtLeast(500.0) / 1440
        }
}
