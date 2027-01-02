package bg.evolution.ritam.data

import bg.evolution.ritam.core.ActivityType
import bg.evolution.ritam.core.Body
import bg.evolution.ritam.core.Calories
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.roundToInt

/** How long the rider's power was measured. Before version 2.11 that wasn't kept: then nearly all the time. */
private val WorkoutEntity.measuredMs: Long get() = if (avgPower == null) 0 else poweredMs ?: activeMs

/** The rider's own work on the pedals in joules, without the motor's. */
private val WorkoutEntity.riderJ: Double get() = (avgPower ?: 0) * measuredMs / 1000.0

/** The motor's, in joules; null when the bike didn't tell. */
private val WorkoutEntity.motorJ: Double?
    get() = riderShare?.let { if (it > 0) riderJ * (100 - it) / it else null } ?: avgMotor?.let { it * measuredMs / 1000.0 }

/**
 * The energy of a workout in kcal. What was worked out with the user's weight stays; where that wasn't
 * known then, and for rides from before it counted for them, it is worked out for [body].
 */
fun WorkoutEntity.burned(body: Body): Int? = when {
    body.weightKg <= 0 || bodyKg != null -> kcal
    activity == ActivityType.BIKE -> Calories.ofRide(riderJ, measuredMs, pedalMs, body, activeMs, distanceM) ?: kcal
    else -> kcal ?: Calories.estimate(activity, body.weightKg, activeMs, distanceM, jumps)
}

/** The same for each mode of a ride, in the order of [modes]; null where the bike hasn't told the power in it. */
fun WorkoutEntity.burnedInModes(body: Body, modes: List<RideMode>): List<Int?> {
    val all = burned(body)
    return modes.map { m -> if (all == null || m.riderJ == null) null else Calories.ofPart(m.riderJ, m.ms, riderJ, activeMs, all) }
}

/** What the workouts of a day or a week add up to. */
data class Burned(
    val kcal: Int = 0,
    /** What has burnt the most first. */
    val byActivity: List<Pair<ActivityType, Int>> = emptyList(),
    val workouts: Int = 0,
    val distanceM: Double = 0.0,
    val activeMs: Long = 0,
    /** How many percent of the work on the bike was the rider's, and what the motor's would have taken a rider. */
    val riderShare: Int? = null,
    val spared: Int? = null,
    val modes: List<Pair<RideMode, Int?>> = emptyList(),
    /** Workouts that say nothing about their energy while the weight isn't known. */
    val unknown: Int = 0,
) {
    val onlyRides: Boolean get() = workouts > 0 && byActivity.all { it.first == ActivityType.BIKE } && unknown == 0

    companion object {
        fun of(all: List<WorkoutEntity>, body: Body): Burned {
            val each = all.map { it to it.burned(body) }
            val assisted = all.filter { it.activity == ActivityType.BIKE && it.avgPower != null && it.motorJ != null }
            val rider = assisted.sumOf { it.riderJ }
            val motor = assisted.sumOf { it.motorJ!! }
            val modes = LinkedHashMap<String, Pair<RideMode, Int?>>()
            for (w in all.sortedBy { it.startedAt }) {
                val inIt = RideMode.parse(w.rideModes)
                inIt.zip(w.burnedInModes(body, inIt)).forEach { (m, kcal) ->
                    val (was, had) = modes[m.name] ?: (RideMode(m.name, 0.0, 0) to 0)
                    modes[m.name] = was.copy(metres = was.metres + m.metres, ms = was.ms + m.ms) to if (had == null || kcal == null) null else had + kcal
                }
            }
            return Burned(
                kcal = each.sumOf { it.second ?: 0 },
                byActivity = each.filter { it.second != null }.groupBy({ it.first.activity }, { it.second!! }).map { (t, k) -> t to k.sum() }.sortedByDescending { it.second },
                workouts = all.size,
                distanceM = all.sumOf { it.distanceM },
                activeMs = all.sumOf { it.activeMs },
                riderShare = if (rider + motor < 200) null else (rider * 100 / (rider + motor)).roundToInt(),
                spared = if (motor < 200) null else Calories.ofWork(motor),
                modes = modes.values.toList(),
                unknown = each.count { (w, k) -> k == null && w.activity != ActivityType.BREATH && w.activeMs >= 30_000 },
            )
        }

        /** The days from [first] on, [count] of them, each with its workouts. */
        fun days(all: List<WorkoutEntity>, first: LocalDate, count: Int, body: Body, zone: ZoneId = ZoneId.systemDefault()): List<Burned> {
            val by = all.groupBy { Instant.ofEpochMilli(it.startedAt).atZone(zone).toLocalDate() }
            return List(count) { of(by[first.plusDays(it.toLong())].orEmpty(), body) }
        }

        fun between(all: List<WorkoutEntity>, first: LocalDate, count: Int, body: Body, zone: ZoneId = ZoneId.systemDefault()): Burned {
            val from = first.atStartOfDay(zone).toInstant().toEpochMilli()
            val to = first.plusDays(count.toLong()).atStartOfDay(zone).toInstant().toEpochMilli()
            return of(all.filter { it.startedAt in from until to }, body)
        }
    }
}
