package bg.evolution.ritam.data

import android.content.Context
import androidx.room.AutoMigration
import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.Insert
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Transaction
import androidx.room.Update
import bg.evolution.ritam.core.ActivityType
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "workouts", indices = [Index("startedAt")])
data class WorkoutEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val activity: ActivityType,
    /** Wall-clock time of the start. */
    val startedAt: Long,
    val endedAt: Long,
    /** Time actually exercising, without pauses. */
    val activeMs: Long,
    val distanceM: Double = 0.0,
    val steps: Int = 0,
    val jumps: Int = 0,
    val avgHr: Int? = null,
    val maxHr: Int? = null,
    val kcal: Int? = null,
    /** Name of the interval program, null for a plain stopwatch. */
    val program: String? = null,
    val roundsDone: Int = 0,
    val rounds: Int = 0,
    /** False while the workout is running; an unfinished row after a crash is closed on the next start. */
    val finished: Boolean = false,
    /** Heart rate every 5 s, as "activeSec:bpm" pairs separated by commas. */
    val hrSeries: String? = null,
    val note: String? = null,
    /** The highest speed of a ride, in km/h. */
    val maxSpeed: Double? = null,
    /** From a connected e-bike: the rider's own power in watts, the turns of the pedals per minute and the battery in percent. */
    val avgPower: Int? = null,
    val maxPower: Int? = null,
    val avgCadence: Int? = null,
    val batteryStart: Int? = null,
    val batteryEnd: Int? = null,
    /** The ride every 5 s, as "activeSec:km/h:watts:rpm" separated by commas (see [bg.evolution.ritam.data.RideSample]). */
    val rideSeries: String? = null,
    /** Metres climbed on a ride. */
    val ascent: Int? = null,
    /** From an e-bike that tells it: the motor's power in watts, and how many percent of the work was the rider's. */
    val avgMotor: Int? = null,
    val riderShare: Int? = null,
    /** How far it went in each mode (see [bg.evolution.ritam.data.RideMode]). */
    val rideModes: String? = null,
    /** All that the bike had ever ridden by the end, in metres. */
    val odometerM: Long? = null,
    /** How much of the way and of the time was taken over from the bike: ridden before the app was started. */
    val takenM: Double? = null,
    val takenMs: Long? = null,
    /** The weight [kcal] was worked out with; null when it wasn't known, and for rides before version 2.11. */
    val bodyKg: Int? = null,
    /** How long the bike told the rider's power, and how long the pedals turned. */
    val poweredMs: Long? = null,
    val pedalMs: Long? = null,
)

@Entity(
    tableName = "splits",
    foreignKeys = [ForeignKey(entity = WorkoutEntity::class, parentColumns = ["id"], childColumns = ["workoutId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("workoutId")],
)
data class SplitEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val workoutId: Long,
    /** 0 = kilometre, 1 = lap, 2 = what the stopwatch had counted before a reset. */
    val kind: Int,
    val idx: Int,
    val atMs: Long,
    val durationMs: Long,
    val distanceM: Double,
    val segmentM: Double,
)

@Entity(
    tableName = "points",
    foreignKeys = [ForeignKey(entity = WorkoutEntity::class, parentColumns = ["id"], childColumns = ["workoutId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("workoutId")],
)
data class PointEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val workoutId: Long,
    val activeMs: Long,
    val lat: Double,
    val lon: Double,
    val altitude: Double?,
    val segment: Int,
    /** Wall-clock time of the fix; 0 for points saved by version 1.0. */
    @ColumnInfo(defaultValue = "0") val wallMs: Long = 0,
)

private const val LIST_COLUMNS = "id, activity, startedAt, endedAt, activeMs, distanceM, steps, jumps, avgHr, maxHr, kcal, " +
    "program, roundsDone, rounds, finished, NULL AS hrSeries, note, " +
    "maxSpeed, avgPower, maxPower, avgCadence, batteryStart, batteryEnd, NULL AS rideSeries, " +
    "ascent, avgMotor, riderShare, rideModes, odometerM, takenM, takenMs, bodyKg, poweredMs, pedalMs"

@Dao
interface WorkoutDao {
    @Insert suspend fun insert(w: WorkoutEntity): Long
    @Update suspend fun update(w: WorkoutEntity)
    @Insert suspend fun insertSplit(s: SplitEntity)
    @Insert suspend fun insertPoints(p: List<PointEntity>)

    /**
     * The finished workouts for lists and totals, without the heart-rate and ride series: they are by far
     * the biggest part of a row, and only the details of one workout show them.
     */
    @Query("SELECT $LIST_COLUMNS FROM workouts WHERE finished = 1 ORDER BY startedAt DESC")
    fun observeFinished(): Flow<List<WorkoutEntity>>

    @Query("SELECT * FROM workouts WHERE id = :id")
    fun observe(id: Long): Flow<WorkoutEntity?>

    @Query("SELECT * FROM workouts WHERE id = :id")
    suspend fun get(id: Long): WorkoutEntity?

    @Query("SELECT $LIST_COLUMNS FROM workouts WHERE finished = 1 ORDER BY startedAt")
    suspend fun allFinished(): List<WorkoutEntity>

    @Query("SELECT * FROM workouts WHERE finished = 0")
    suspend fun unfinished(): List<WorkoutEntity>

    @Query("SELECT * FROM splits WHERE workoutId = :id ORDER BY kind, idx")
    suspend fun splits(id: Long): List<SplitEntity>

    @Query("SELECT * FROM points WHERE workoutId = :id ORDER BY activeMs")
    suspend fun points(id: Long): List<PointEntity>

    /** Fastest kilometre splits of all runs, for personal records. */
    @Query(
        "SELECT s.* FROM splits s JOIN workouts w ON w.id = s.workoutId " +
            "WHERE s.kind = 0 AND w.finished = 1 AND w.activity = 'RUN' ORDER BY s.durationMs ASC LIMIT 1",
    )
    fun observeFastestKm(): Flow<SplitEntity?>

    @Query("DELETE FROM workouts WHERE id = :id")
    suspend fun delete(id: Long)

    @Query("DELETE FROM splits WHERE workoutId = :id")
    suspend fun deleteSplits(id: Long)

    @Query("DELETE FROM points WHERE workoutId = :id")
    suspend fun deletePoints(id: Long)

    @Transaction
    suspend fun clear(id: Long) { deleteSplits(id); deletePoints(id) }

    @Transaction
    suspend fun deleteAll(ids: List<Long>) { ids.forEach { delete(it) } }
}

@Database(
    entities = [WorkoutEntity::class, SplitEntity::class, PointEntity::class],
    version = 6,
    exportSchema = true,
    autoMigrations = [AutoMigration(from = 1, to = 2), AutoMigration(from = 2, to = 3), AutoMigration(from = 3, to = 4), AutoMigration(from = 4, to = 5), AutoMigration(from = 5, to = 6)],
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun workouts(): WorkoutDao

    companion object {
        fun create(context: Context): AppDatabase =
            Room.databaseBuilder(context, AppDatabase::class.java, "ritam.db").build()
    }
}
