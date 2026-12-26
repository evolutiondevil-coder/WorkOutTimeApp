package bg.evolution.ritam.export

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.PermissionController
import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.records.ActiveCaloriesBurnedRecord
import androidx.health.connect.client.records.DistanceRecord
import androidx.health.connect.client.records.ExerciseLap
import androidx.health.connect.client.records.ExerciseRoute
import androidx.health.connect.client.records.ExerciseSessionRecord
import androidx.health.connect.client.records.HeartRateRecord
import androidx.health.connect.client.records.Record
import androidx.health.connect.client.records.StepsRecord
import androidx.health.connect.client.records.metadata.Device
import androidx.health.connect.client.records.metadata.Metadata
import androidx.health.connect.client.units.Energy
import androidx.health.connect.client.units.Length
import bg.evolution.ritam.core.ActivityType
import bg.evolution.ritam.core.programTitle
import bg.evolution.ritam.data.WorkoutDetail
import bg.evolution.ritam.data.WorkoutRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.ZoneId
import kotlin.reflect.KClass
import bg.evolution.ritam.core.tr

/**
 * Writes finished workouts to Health Connect, from where Google Fit, Samsung Health and other
 * apps read them. Each record carries a stable client id, so sending a workout again updates it
 * instead of adding a copy.
 */
class HealthConnect(private val context: Context, private val repository: WorkoutRepository) {
    enum class Availability { AVAILABLE, NEEDS_INSTALL, UNSUPPORTED }

    enum class Outcome { SAVED, NO_PERMISSION, UNAVAILABLE, FAILED }

    private val recordTypes: List<KClass<out Record>> = listOf(
        ExerciseSessionRecord::class, DistanceRecord::class, StepsRecord::class,
        HeartRateRecord::class, ActiveCaloriesBurnedRecord::class,
    )

    /** The permissions Ritam asks for: writing only, it never reads anything. */
    val permissions: Set<String> = recordTypes.map { HealthPermission.getWritePermission(it) }.toSet() +
        HealthPermission.PERMISSION_WRITE_EXERCISE_ROUTE

    fun availability(): Availability {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return Availability.UNSUPPORTED
        return when (HealthConnectClient.getSdkStatus(context)) {
            HealthConnectClient.SDK_AVAILABLE -> Availability.AVAILABLE
            HealthConnectClient.SDK_UNAVAILABLE_PROVIDER_UPDATE_REQUIRED -> Availability.NEEDS_INSTALL
            else -> Availability.UNSUPPORTED
        }
    }

    /** Opens Google Play on Health Connect (Android 13 and older need it as an app). */
    fun installIntent(): Intent =
        Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=$PROVIDER&url=healthconnect%3A%2F%2Fonboarding"))
            .setPackage("com.android.vending")
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    fun permissionContract() = PermissionController.createRequestPermissionResultContract()

    private fun client(): HealthConnectClient? =
        if (availability() == Availability.AVAILABLE) runCatching { HealthConnectClient.getOrCreate(context) }.getOrNull() else null

    suspend fun grantedPermissions(): Set<String> =
        client()?.let { c -> runCatching { c.permissionController.getGrantedPermissions() }.getOrNull() }.orEmpty()

    /** True when at least the workout itself may be written. */
    suspend fun canWrite(): Boolean = HealthPermission.getWritePermission(ExerciseSessionRecord::class) in grantedPermissions()

    suspend fun export(id: Long): Outcome {
        val d = repository.detail(id) ?: return Outcome.FAILED
        return export(d)
    }

    suspend fun export(d: WorkoutDetail): Outcome = withContext(Dispatchers.IO) {
        val c = client() ?: return@withContext Outcome.UNAVAILABLE
        val granted = runCatching { c.permissionController.getGrantedPermissions() }.getOrElse { return@withContext Outcome.FAILED }
        if (HealthPermission.getWritePermission(ExerciseSessionRecord::class) !in granted) return@withContext Outcome.NO_PERMISSION
        val records = buildRecords(d, granted)
        runCatching { c.insertRecords(records) }.fold({ Outcome.SAVED }, { Outcome.FAILED })
    }

    /** Sends every saved workout; returns how many were written. */
    suspend fun exportAll(): Int {
        var n = 0
        for (w in repository.all()) if (w.finished && export(w.id) == Outcome.SAVED) n++
        return n
    }

    /** Removes a deleted workout from Health Connect as well. */
    suspend fun delete(id: Long) = withContext(Dispatchers.IO) {
        val c = client() ?: return@withContext
        val granted = runCatching { c.permissionController.getGrantedPermissions() }.getOrNull() ?: return@withContext
        for (type in recordTypes) {
            if (HealthPermission.getWritePermission(type) !in granted) continue
            runCatching { c.deleteRecords(type, emptyList(), listOf(clientId(id, type))) }
        }
    }

    private fun clientId(id: Long, type: KClass<out Record>) = "ritam-$id-" + (type.simpleName ?: "record")

    private fun buildRecords(d: WorkoutDetail, granted: Set<String>): List<Record> {
        val w = d.workout
        val zone = ZoneId.systemDefault()
        val start = Instant.ofEpochMilli(w.startedAt)
        val end = Instant.ofEpochMilli(maxOf(w.endedAt, w.startedAt + maxOf(w.activeMs, 1_000)))
        val startOffset = zone.rules.getOffset(start)
        val endOffset = zone.rules.getOffset(end)
        val clock = WallClock(w.startedAt, d.route)
        val version = w.endedAt
        val device = Device(type = Device.TYPE_PHONE)
        fun meta(type: KClass<out Record>) = Metadata.activelyRecorded(device = device, clientRecordId = clientId(w.id, type), clientRecordVersion = version)
        fun inside(t: Instant) = !t.isBefore(start) && !t.isAfter(end)
        fun allowed(type: KClass<out Record>) = HealthPermission.getWritePermission(type) in granted

        val route = if (HealthPermission.PERMISSION_WRITE_EXERCISE_ROUTE in granted && d.route.size >= 2) {
            val points = d.route.map { p ->
                ExerciseRoute.Location(
                    time = Instant.ofEpochMilli(if (p.wallMs > 0) p.wallMs else clock.at(p.activeMs)),
                    latitude = p.lat,
                    longitude = p.lon,
                    altitude = p.altitude?.let { Length.meters(it) },
                )
            }.filter { inside(it.time) }.distinctBy { it.time }.sortedBy { it.time }
            if (points.size >= 2) ExerciseRoute(points) else null
        } else {
            null
        }

        var lastLapEnd = start
        val laps = d.kilometres.mapNotNull { k ->
            val lapStart = Instant.ofEpochMilli(clock.at(k.atMs - k.durationMs))
            val lapEnd = Instant.ofEpochMilli(clock.at(k.atMs))
            if (lapStart.isBefore(lastLapEnd) || !lapEnd.isAfter(lapStart) || lapEnd.isAfter(end)) return@mapNotNull null
            lastLapEnd = lapEnd
            ExerciseLap(lapStart, lapEnd, Length.meters(k.segmentM))
        }

        val exerciseType = when {
            w.activity == ActivityType.RUN -> ExerciseSessionRecord.EXERCISE_TYPE_RUNNING
            w.activity == ActivityType.WALK -> ExerciseSessionRecord.EXERCISE_TYPE_WALKING
            w.activity == ActivityType.BIKE -> ExerciseSessionRecord.EXERCISE_TYPE_BIKING
            w.activity == ActivityType.BREATH -> ExerciseSessionRecord.EXERCISE_TYPE_GUIDED_BREATHING
            w.activity == ActivityType.BIO -> ExerciseSessionRecord.EXERCISE_TYPE_STRETCHING
            w.rounds > 0 -> ExerciseSessionRecord.EXERCISE_TYPE_HIGH_INTENSITY_INTERVAL_TRAINING
            else -> ExerciseSessionRecord.EXERCISE_TYPE_OTHER_WORKOUT
        }
        val title = w.program?.let { programTitle(w.activity, it) } ?: w.activity.title
        val notes = if (w.jumps > 0) tr("${w.jumps} скока", "${w.jumps} jumps") else null

        return buildList {
            add(
                ExerciseSessionRecord(
                    startTime = start, startZoneOffset = startOffset, endTime = end, endZoneOffset = endOffset,
                    metadata = meta(ExerciseSessionRecord::class),
                    exerciseType = exerciseType, title = title, notes = notes,
                    laps = laps, exerciseRoute = route,
                ),
            )
            if (w.distanceM >= 10 && allowed(DistanceRecord::class)) {
                add(DistanceRecord(start, startOffset, end, endOffset, Length.meters(w.distanceM), meta(DistanceRecord::class)))
            }
            if (w.steps > 0 && allowed(StepsRecord::class)) {
                add(StepsRecord(start, startOffset, end, endOffset, w.steps.toLong(), meta(StepsRecord::class)))
            }
            val kcal = w.kcal
            if (kcal != null && kcal > 0 && allowed(ActiveCaloriesBurnedRecord::class)) {
                add(ActiveCaloriesBurnedRecord(start, startOffset, end, endOffset, Energy.kilocalories(kcal.toDouble()), meta(ActiveCaloriesBurnedRecord::class)))
            }
            if (allowed(HeartRateRecord::class)) {
                val samples = d.heartRate
                    .map { (sec, bpm) -> HeartRateRecord.Sample(Instant.ofEpochMilli(clock.at(sec * 1000L)), bpm.toLong()) }
                    .filter { inside(it.time) && it.beatsPerMinute in 1..300 }
                    .distinctBy { it.time }
                    .sortedBy { it.time }
                if (samples.isNotEmpty()) add(HeartRateRecord(start, startOffset, end, endOffset, samples, meta(HeartRateRecord::class)))
            }
        }
    }

    companion object {
        const val PROVIDER = "com.google.android.apps.healthdata"
    }
}
