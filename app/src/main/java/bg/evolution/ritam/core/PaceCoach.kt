package bg.evolution.ritam.core

import kotlin.math.abs
import kotlin.math.roundToInt

/** Where the current pace is compared with the target. */
enum class PaceZone { SLOW, ON_TARGET, FAST }

/**
 * Compares the current pace with a target and decides when the voice says "По-бързо",
 * "По-бавно" or "Добро темпо".
 *
 * It waits for a stable reading before it speaks: the first [warmupMs] and [warmupM] are ignored,
 * a new zone must hold for [confirmMs], and the same advice is repeated at most every [repeatMs].
 * Coming back into the target range needs a little more than the tolerance (hysteresis), so a
 * pace right at the edge does not make it talk on every step.
 */
class PaceCoach(
    val targetSecPerKm: Int,
    val toleranceSec: Int,
    private val warmupMs: Long = 60_000,
    private val warmupM: Double = 200.0,
    private val confirmMs: Long = 12_000,
    private val repeatMs: Long = 75_000,
) {
    /** The zone shown on screen; null until the pace is known. */
    var zone: PaceZone? = null
        private set

    private var candidate: PaceZone? = null
    private var candidateSince = 0L
    private var spoken: PaceZone? = null
    private var spokenAt = 0L

    /**
     * Feeds the current pace (seconds per km, or null when unknown, e.g. standing still) at
     * [activeMs] of workout time. Returns the zone to announce now, or null to stay quiet.
     */
    fun update(activeMs: Long, paceSecPerKm: Double?, distanceM: Double): PaceZone? {
        if (targetSecPerKm <= 0 || paceSecPerKm == null || paceSecPerKm !in 120.0..1800.0) {
            candidate = null
            if (paceSecPerKm == null) zone = null
            return null
        }
        val diff = paceSecPerKm - targetSecPerKm
        val now = when {
            diff > toleranceSec -> PaceZone.SLOW
            diff < -toleranceSec -> PaceZone.FAST
            // Back in range only when clearly inside it.
            zone != null && zone != PaceZone.ON_TARGET && abs(diff) > toleranceSec * 0.6 -> zone!!
            else -> PaceZone.ON_TARGET
        }
        zone = now
        if (activeMs < warmupMs || distanceM < warmupM) return null

        if (now != candidate) {
            candidate = now
            candidateSince = activeMs
            return null
        }
        if (activeMs - candidateSince < confirmMs) return null

        return when {
            now == PaceZone.ON_TARGET -> {
                // Only worth saying after a correction.
                if (spoken != null && spoken != PaceZone.ON_TARGET) say(now, activeMs) else null
            }
            now != spoken -> say(now, activeMs)
            activeMs - spokenAt >= repeatMs -> say(now, activeMs)
            else -> null
        }
    }

    private fun say(z: PaceZone, at: Long): PaceZone {
        spoken = z
        spokenAt = at
        return z
    }

    companion object {
        /** Target choices offered: 3:00 to 15:00 per km. */
        const val MIN_TARGET = 180
        const val MAX_TARGET = 900

        fun defaultTarget(type: ActivityType) = if (type == ActivityType.WALK) 600 else 360

        /** One step of the target stepper: 5 s under 10 min/km, else 15 s. */
        fun stepUp(sec: Int) = (sec + if (sec < 600) 5 else 15).coerceAtMost(MAX_TARGET)
        fun stepDown(sec: Int) = (sec - if (sec <= 600) 5 else 15).coerceAtLeast(MIN_TARGET)

        /** Rounds a pace to 5 s, the precision the voice uses. */
        fun round5(sec: Double): Int = ((sec / 5).roundToInt() * 5)
    }
}
