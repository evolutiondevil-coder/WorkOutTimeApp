package bg.evolution.ritam

import android.app.Application
import android.content.Context
import android.os.PowerManager
import bg.evolution.ritam.core.I18n
import bg.evolution.ritam.core.TechLog
import bg.evolution.ritam.data.AppDatabase
import bg.evolution.ritam.data.SettingsRepository
import bg.evolution.ritam.data.WorkoutRepository
import bg.evolution.ritam.export.HealthConnect
import bg.evolution.ritam.sensors.BikeLink
import bg.evolution.ritam.sensors.GpsTracker
import bg.evolution.ritam.sensors.HeartRateMonitor
import bg.evolution.ritam.ui.Shortcuts
import bg.evolution.ritam.update.UpdateManager
import bg.evolution.ritam.voice.Chime
import bg.evolution.ritam.voice.VoiceCoach
import bg.evolution.ritam.watch.WatchApp
import bg.evolution.ritam.wear.WearBridge
import bg.evolution.ritam.workout.WorkoutController
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/** The app's long-lived objects, created once per process. */
class AppGraph private constructor(val context: Context) {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    val database = AppDatabase.create(context)
    val settings = SettingsRepository(context, scope).also { I18n.lang = I18n.resolve(it.current.language) }
    val repository = WorkoutRepository(database.workouts(), scope)
    /** What kept the voice from being on time, for when somebody looks into it. */
    val log = TechLog(File(context.filesDir, "voice-log.txt"))
    val voice = VoiceCoach(context, settings.flow, scope, log::note)
    val chime by lazy { Chime() }
    val gps = GpsTracker(context)
    val heartRate = HeartRateMonitor(context)
    val bike = BikeLink(context, { settings.current.bikeAddress }, { settings.current.bikeMayAsk }) { address, name -> scope.launch { settings.setBike(address, name) } }
    val workout = WorkoutController(this)
    val updates = UpdateManager(context, settings, scope)
    val healthConnect = HealthConnect(context, repository)
    val wear = WearBridge(this)

    init {
        // The language follows Settings (or the phone, when set to automatic).
        scope.launch { settings.flow.collect { I18n.lang = I18n.resolve(it.language) } }
        scope.launch {
            settings.flow.map { I18n.resolve(it.language) }.distinctUntilChanged().collect { withContext(Dispatchers.Default) { Shortcuts.update(context) } }
        }
        // Installing an update closes the app, so it waits until the workout is over.
        updates.busy = { workout.inProgress }
        // A workout that was still open when the app was closed by force is kept and closed now.
        scope.launch { if (!workout.inProgress) repository.closeUnfinished() }
        wear.start()
        scope.launch(Dispatchers.IO) { deleteOldVoice() }
    }

    /** The phone doesn't limit what the app does in the background. */
    fun batteryFree(): Boolean =
        context.getSystemService(PowerManager::class.java)?.isIgnoringBatteryOptimizations(context.packageName) ?: true

    /** Up to version 2.0.0 a man's voice of 63 MB was downloaded; the voices are in the app now. */
    private fun deleteOldVoice() {
        for (dir in listOf(context.noBackupFilesDir, context.filesDir)) File(dir, "voices").deleteRecursively()
        File(context.cacheDir, "voice").deleteRecursively()
    }

    companion object {
        @Volatile private var instance: AppGraph? = null

        fun get(context: Context): AppGraph = instance ?: synchronized(this) {
            instance ?: AppGraph(context.applicationContext).also { instance = it }
        }
    }
}

class RitamApp : Application() {
    override fun onCreate() {
        super.onCreate()
        // The same app runs on Wear OS watches, where only the watch part starts.
        if (WatchApp.isWatch(this)) WatchApp.start(this) else AppGraph.get(this)
    }
}
