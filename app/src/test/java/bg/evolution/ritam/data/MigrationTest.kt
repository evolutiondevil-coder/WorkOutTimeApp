package bg.evolution.ritam.data

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.test.core.app.ApplicationProvider
import bg.evolution.ritam.core.ActivityType
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/** The journals of earlier versions open in this one with everything in them. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class MigrationTest {
    private val context: Context = ApplicationProvider.getApplicationContext()

    /** A journal as [version] of the app would have made it, from the scheme that was kept with it. */
    private fun oldJournal(version: Int) {
        val db = JSONObject(File("schemas/${AppDatabase::class.java.name}/$version.json").readText()).getJSONObject("database")
        val file = context.getDatabasePath("ritam.db").apply { parentFile?.mkdirs() }
        context.deleteDatabase("ritam.db")
        SQLiteDatabase.openOrCreateDatabase(file, null).use { s ->
            val tables = db.getJSONArray("entities")
            for (i in 0 until tables.length()) {
                val t = tables.getJSONObject(i)
                val name = t.getString("tableName")
                s.execSQL(t.getString("createSql").replace("\${TABLE_NAME}", name))
                t.optJSONArray("indices")?.let { all -> for (k in 0 until all.length()) s.execSQL(all.getJSONObject(k).getString("createSql").replace("\${TABLE_NAME}", name)) }
            }
            val setup = db.getJSONArray("setupQueries")
            for (i in 0 until setup.length()) s.execSQL(setup.getString(i))
            s.version = version
            s.execSQL("INSERT INTO workouts (id, activity, startedAt, endedAt, activeMs, distanceM, steps, jumps, avgHr, roundsDone, rounds, finished, hrSeries) VALUES (4, 'RUN', 1000, 2000, 1515000, 5030.0, 4420, 0, 148, 0, 0, 1, '0:120,5:131')")
            s.execSQL("INSERT INTO splits (workoutId, kind, idx, atMs, durationMs, distanceM, segmentM) VALUES (4, 0, 1, 312000, 312000, 1000.0, 1000.0)")
            s.execSQL("INSERT INTO points (workoutId, activeMs, lat, lon, altitude, segment) VALUES (4, 0, 42.68, 23.33, NULL, 0)")
        }
    }

    @Test fun earlierJournalsAreKept() {
        for (version in 1..5) {
            oldJournal(version)
            val db = AppDatabase.create(context)
            try {
                val run = runBlocking(Dispatchers.IO) { db.workouts().get(4) }!!
                assertWithMessage("from $version").that(run.distanceM).isEqualTo(5030.0)
                assertThat(run.hrSeries).isEqualTo("0:120,5:131")
                assertThat(run.maxSpeed).isNull()
                assertThat(run.rideSeries).isNull()
                assertThat(listOf(run.ascent, run.avgMotor, run.riderShare, run.rideModes, run.odometerM)).containsExactly(null, null, null, null, null)
                val ride = WorkoutEntity(
                    activity = ActivityType.BIKE, startedAt = 3000, endedAt = 4000, activeMs = 60_000, distanceM = 400.0, finished = true,
                    maxSpeed = 31.4, avgPower = 118, maxPower = 402, avgCadence = 74, batteryStart = 81, batteryEnd = 78, rideSeries = "0:21.4:118:74",
                    ascent = 212, avgMotor = 143, riderShare = 41, rideModes = "ECO|300|40000,TURBO|100|20000", odometerM = 4_213_777, takenM = 3_012.0, takenMs = 754_000, bodyKg = 82, poweredMs = 59_000, pedalMs = 51_000,
                )
                runBlocking(Dispatchers.IO) {
                    val id = db.workouts().insert(ride)
                    assertThat(db.workouts().get(id)).isEqualTo(ride.copy(id = id))
                    // In lists without the long series.
                    assertThat(db.workouts().allFinished().last()).isEqualTo(ride.copy(id = id, rideSeries = null))
                    assertThat(db.workouts().splits(4)).hasSize(1)
                    assertThat(db.workouts().points(4)).hasSize(1)
                }
            } finally {
                db.close()
                context.deleteDatabase("ritam.db")
            }
        }
    }
}
