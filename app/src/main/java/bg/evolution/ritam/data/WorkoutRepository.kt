package bg.evolution.ritam.data

import bg.evolution.ritam.core.ActivityType
import bg.evolution.ritam.core.Split
import bg.evolution.ritam.core.SplitKind
import bg.evolution.ritam.sensors.RoutePoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.withContext
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.TemporalAdjusters
import kotlin.math.roundToInt

/** A saved workout with everything needed for its detail screen. */
data class WorkoutDetail(
    val workout: WorkoutEntity,
    val kilometres: List<Split>,
    val laps: List<Split>,
    val route: List<RoutePoint>,
    val heartRate: List<Pair<Int, Int>>,
    val ride: List<RideSample> = emptyList(),
    /** How long each count of the stopwatch was, when it was set back to zero on the way; otherwise empty. */
    val counts: List<Split> = emptyList(),
    val modes: List<RideMode> = emptyList(),
)

/** How far and how long a ride went in one of the bike's modes, called [name] by the bike (see [bg.evolution.ritam.sensors.BikeData.modeName]). */
data class RideMode(
    val name: String,
    val metres: Double,
    val ms: Long,
    /** The work of the rider and of the motor in it, in joules, when the bike has told their power. */
    val riderJ: Double? = null,
    val motorJ: Double? = null,
) {
    companion object {
        /** "ECO|12340|1800000", separated by commas; with the work "ECO|12340|1800000|96000|143000". */
        fun write(all: List<RideMode>): String? =
            all.joinToString(",") { "${it.name}|${it.metres.roundToInt()}|${it.ms}" + (it.riderJ?.let { j -> "|${j.roundToInt()}|${(it.motorJ ?: 0.0).roundToInt()}" } ?: "") }.ifEmpty { null }

        fun parse(s: String?): List<RideMode> = s.orEmpty().split(',').mapNotNull { one ->
            val p = one.split('|')
            if (p.size != 3 && p.size != 5) null
            else RideMode(p[0], p[1].toDoubleOrNull() ?: return@mapNotNull null, p[2].toLongOrNull() ?: return@mapNotNull null, p.getOrNull(3)?.toDoubleOrNull(), p.getOrNull(4)?.toDoubleOrNull())
        }
    }
}

/** A moment of a ride: [sec] of the workout clock; what nothing measured is null. */
data class RideSample(val sec: Int, val speedKmh: Double?, val power: Int? = null, val cadence: Int? = null) {
    /** "305:21.4:118:74", with nothing between the colons for what is missing. */
    fun write(to: StringBuilder) {
        to.append(sec).append(':')
        speedKmh?.let { to.append((it * 10).roundToInt() / 10.0) }
        to.append(':')
        power?.let(to::append)
        to.append(':')
        cadence?.let(to::append)
    }

    companion object {
        fun parse(s: String?): List<RideSample> = s.orEmpty().split(',').mapNotNull { one ->
            val p = one.split(':')
            if (p.size != 4) null else p[0].toIntOrNull()?.let { RideSample(it, p[1].toDoubleOrNull(), p[2].toIntOrNull(), p[3].toIntOrNull()) }
                ?.takeIf { it.speedKmh != null || it.power != null || it.cadence != null }
        }
    }
}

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
    /** Monday to Sunday: was there a workout, however short. */
    val weekDays: List<Boolean> = List(7) { false },
)

/** The journal as the lists show it: the workouts, newest first and without heart-rate series, and the totals. */
data class Journal(val workouts: List<WorkoutEntity>, val stats: Stats, val best: Map<ActivityType, Best>, val days: Map<LocalDate, DayTotal>) {
    companion object {
        val EMPTY = of(emptyList())

        fun of(all: List<WorkoutEntity>): Journal = Journal(all, WorkoutRepository.stats(all), WorkoutRepository.best(all), WorkoutRepository.days(all))
    }
}

/** One day of the calendar: how long, and what most of it was. */
data class DayTotal(val activeMs: Long, val activity: ActivityType)

/** The last workout of an activity and the best one before it was beaten. */
data class Best(val last: WorkoutEntity, val top: WorkoutEntity, val count: Int)

class WorkoutRepository(private val dao: WorkoutDao, scope: CoroutineScope) {
    /**
     * The journal, read and added up off the main thread and shared by the screens, so changing
     * tabs doesn't read it again. Null until the first read is done.
     */
    val journal: StateFlow<Journal?> = dao.observeFinished()
        .map(Journal::of)
        .flowOn(Dispatchers.Default)
        .stateIn(scope, SharingStarted.WhileSubscribed(30_000), null)

    fun observe(id: Long): Flow<WorkoutEntity?> = dao.observe(id)
    fun observeFastestKm(): Flow<SplitEntity?> = dao.observeFastestKm()

    suspend fun all(): List<WorkoutEntity> = withContext(Dispatchers.IO) { dao.allFinished() }
    suspend fun insert(w: WorkoutEntity): Long = withContext(Dispatchers.IO) { dao.insert(w) }
    suspend fun update(w: WorkoutEntity) = withContext(Dispatchers.IO) { dao.update(w) }
    suspend fun delete(id: Long) = withContext(Dispatchers.IO) { dao.delete(id) }
    /** Forgets the laps, kilometres and route of a workout that begins again. */
    suspend fun clear(id: Long) = withContext(Dispatchers.IO) { dao.clear(id) }

    suspend fun addSplit(workoutId: Long, s: Split) = withContext(Dispatchers.IO) {
        dao.insertSplit(SplitEntity(0, workoutId, s.kind.ordinal, s.index, s.atMs, s.durationMs, s.distanceM, s.segmentM))
    }

    suspend fun addPoints(workoutId: Long, points: List<RoutePoint>) = withContext(Dispatchers.IO) {
        if (points.isNotEmpty()) dao.insertPoints(points.map { PointEntity(0, workoutId, it.activeMs, it.lat, it.lon, it.altitude, it.segment, it.wallMs) })
    }

    suspend fun detail(id: Long): WorkoutDetail? = withContext(Dispatchers.IO) {
        val w = dao.get(id) ?: return@withContext null
        val splits = dao.splits(id).map {
            Split(SplitKind.entries[it.kind], it.idx, it.atMs, it.durationMs, it.distanceM, it.segmentM)
        }
        WorkoutDetail(
            workout = w,
            kilometres = splits.filter { it.kind == SplitKind.KILOMETER },
            laps = splits.filter { it.kind == SplitKind.LAP },
            route = dao.points(id).map { RoutePoint(it.activeMs, it.lat, it.lon, it.altitude, it.segment, it.wallMs) },
            heartRate = parseHr(w.hrSeries),
            ride = RideSample.parse(w.rideSeries),
            modes = RideMode.parse(w.rideModes),
            counts = counts(splits.filter { it.kind == SplitKind.COUNT }, w.activeMs),
        )
    }

    /** Closes workouts left open by a crash; very short ones are dropped. */
    suspend fun closeUnfinished() = withContext(Dispatchers.IO) {
        dao.unfinished().forEach { w ->
            if (w.activeMs < 10_000) dao.delete(w.id) else dao.update(w.copy(finished = true))
        }
    }

    companion object {
        /** The counts that ended with a reset, and the last one, which is what is left of the [totalMs]. */
        fun counts(reset: List<Split>, totalMs: Long): List<Split> {
            if (reset.isEmpty()) return emptyList()
            val last = totalMs - reset.sumOf { it.durationMs }
            return if (last < 1_000) reset else reset + Split(SplitKind.COUNT, reset.size + 1, totalMs, last, 0.0, 0.0)
        }

        fun parseHr(s: String?): List<Pair<Int, Int>> =
            s.orEmpty().split(',').mapNotNull { p ->
                val i = p.indexOf(':')
                if (i <= 0) null else p.substring(0, i).toIntOrNull()?.let { t -> p.substring(i + 1).toIntOrNull()?.let { t to it } }
            }

        /** Every day with a workout, for the calendar. */
        fun days(all: List<WorkoutEntity>, zone: ZoneId = ZoneId.systemDefault()): Map<LocalDate, DayTotal> =
            all.groupBy { Instant.ofEpochMilli(it.startedAt).atZone(zone).toLocalDate() }.mapValues { (_, ws) ->
                val most = ws.groupBy { it.activity }.maxBy { (_, same) -> same.sumOf { it.activeMs } }.key
                DayTotal(ws.sumOf { it.activeMs }, most)
            }

        /** The last and the best workout of each activity: the longest way, the most jumps or the longest time. */
        fun best(all: List<WorkoutEntity>): Map<ActivityType, Best> = all.groupBy { it.activity }.mapValues { (type, ws) ->
            val top = when {
                type.usesGps -> ws.maxWith(compareBy({ it.distanceM }, { it.activeMs }))
                type.countsJumps -> ws.maxWith(compareBy({ it.jumps }, { it.activeMs }))
                else -> ws.maxBy { it.activeMs }
            }
            Best(ws.maxBy { it.startedAt }, top, ws.size)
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
                weekDays = List(7) { monday.plusDays(it.toLong()) in days },
            )
        }
    }
}
