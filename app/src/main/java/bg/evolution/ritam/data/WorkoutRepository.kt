package bg.evolution.ritam.data

import bg.evolution.ritam.core.ActivityType
import bg.evolution.ritam.core.Split
import bg.evolution.ritam.core.SplitKind
import bg.evolution.ritam.sensors.RoutePoint
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.TemporalAdjusters

/** A saved workout with everything needed for its detail screen. */
data class WorkoutDetail(
    val workout: WorkoutEntity,
    val kilometres: List<Split>,
    val laps: List<Split>,
    val route: List<RoutePoint>,
    val heartRate: List<Pair<Int, Int>>,
)

/** Totals for the week strip and records on the history screen. */
data class Stats(
    val weekMinutes: List<Int>,
    val weekCount: Int,
    val weekDistanceM: Double,
    val weekActiveMs: Long,
    val totalCount: Int,
    val longestRunM: Double,
    val mostJumps: Int,
    val longestMs: Long,
    val streakDays: Int,
)

class WorkoutRepository(private val dao: WorkoutDao) {
    fun observeAll(): Flow<List<WorkoutEntity>> = dao.observeFinished()
    fun observe(id: Long): Flow<WorkoutEntity?> = dao.observe(id)
    fun observeFastestKm(): Flow<SplitEntity?> = dao.observeFastestKm()

    suspend fun all(): List<WorkoutEntity> = withContext(Dispatchers.IO) { dao.allFinished() }
    suspend fun insert(w: WorkoutEntity): Long = withContext(Dispatchers.IO) { dao.insert(w) }
    suspend fun update(w: WorkoutEntity) = withContext(Dispatchers.IO) { dao.update(w) }
    suspend fun delete(id: Long) = withContext(Dispatchers.IO) { dao.delete(id) }

    suspend fun addSplit(workoutId: Long, s: Split) = withContext(Dispatchers.IO) {
        dao.insertSplit(SplitEntity(0, workoutId, if (s.kind == SplitKind.KILOMETER) 0 else 1, s.index, s.atMs, s.durationMs, s.distanceM, s.segmentM))
    }

    suspend fun addPoints(workoutId: Long, points: List<RoutePoint>) = withContext(Dispatchers.IO) {
        if (points.isNotEmpty()) dao.insertPoints(points.map { PointEntity(0, workoutId, it.activeMs, it.lat, it.lon, it.altitude, it.segment, it.wallMs) })
    }

    suspend fun detail(id: Long): WorkoutDetail? = withContext(Dispatchers.IO) {
        val w = dao.get(id) ?: return@withContext null
        val splits = dao.splits(id).map {
            Split(if (it.kind == 0) SplitKind.KILOMETER else SplitKind.LAP, it.idx, it.atMs, it.durationMs, it.distanceM, it.segmentM)
        }
        WorkoutDetail(
            workout = w,
            kilometres = splits.filter { it.kind == SplitKind.KILOMETER },
            laps = splits.filter { it.kind == SplitKind.LAP },
            route = dao.points(id).map { RoutePoint(it.activeMs, it.lat, it.lon, it.altitude, it.segment, it.wallMs) },
            heartRate = parseHr(w.hrSeries),
        )
    }

    /** Closes workouts left open by a crash; very short ones are dropped. */
    suspend fun closeUnfinished() = withContext(Dispatchers.IO) {
        dao.unfinished().forEach { w ->
            if (w.activeMs < 10_000) dao.delete(w.id) else dao.update(w.copy(finished = true))
        }
    }

    companion object {
        fun parseHr(s: String?): List<Pair<Int, Int>> =
            s.orEmpty().split(',').mapNotNull { p ->
                val i = p.indexOf(':')
                if (i <= 0) null else p.substring(0, i).toIntOrNull()?.let { t -> p.substring(i + 1).toIntOrNull()?.let { t to it } }
            }

        fun stats(all: List<WorkoutEntity>, zone: ZoneId = ZoneId.systemDefault(), today: LocalDate = LocalDate.now(zone)): Stats {
            val monday = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
            val minutes = IntArray(7)
            var count = 0
            var dist = 0.0
            var active = 0L
            val days = HashSet<LocalDate>()
            all.forEach { w ->
                val d = Instant.ofEpochMilli(w.startedAt).atZone(zone).toLocalDate()
                days += d
                if (!d.isBefore(monday) && d.isBefore(monday.plusDays(7))) {
                    minutes[d.dayOfWeek.value - 1] += (w.activeMs / 60_000).toInt()
                    count++
                    dist += w.distanceM
                    active += w.activeMs
                }
            }
            // Days in a row with a workout, ending today or yesterday.
            var streak = 0
            var day = if (today in days) today else today.minusDays(1)
            while (day in days) { streak++; day = day.minusDays(1) }
            return Stats(
                weekMinutes = minutes.toList(),
                weekCount = count,
                weekDistanceM = dist,
                weekActiveMs = active,
                totalCount = all.size,
                longestRunM = all.filter { it.activity == ActivityType.RUN }.maxOfOrNull { it.distanceM } ?: 0.0,
                mostJumps = all.maxOfOrNull { it.jumps } ?: 0,
                longestMs = all.maxOfOrNull { it.activeMs } ?: 0,
                streakDays = streak,
            )
        }
    }
}
