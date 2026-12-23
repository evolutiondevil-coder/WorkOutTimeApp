package bg.evolution.ritam

import android.app.Application
import android.content.Context
import bg.evolution.ritam.core.I18n
import bg.evolution.ritam.core.Phrases
import bg.evolution.ritam.core.VoicePreset
import bg.evolution.ritam.data.AppDatabase
import bg.evolution.ritam.data.SettingsRepository
import bg.evolution.ritam.data.WorkoutRepository
import bg.evolution.ritam.export.HealthConnect
import bg.evolution.ritam.sensors.GpsTracker
import bg.evolution.ritam.sensors.HeartRateMonitor
import bg.evolution.ritam.ui.Shortcuts
import bg.evolution.ritam.update.UpdateManager
import bg.evolution.ritam.voice.VoiceCoach
import bg.evolution.ritam.voice.piper.DimitarModel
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

/** The app's long-lived objects, created once per process. */
class AppGraph private constructor(val context: Context) {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    val database = AppDatabase.create(context)
    val settings = SettingsRepository(context, scope).also { I18n.lang = I18n.resolve(it.current.language) }
    val repository = WorkoutRepository(database.workouts(), scope)
    val dimitar = DimitarModel(context, scope)
    val voice = VoiceCoach(context, settings.flow, scope, dimitar)
    val gps = GpsTracker(context)
    val heartRate = HeartRateMonitor(context)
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
        watchDimitar()
    }

    /** Set while Dimitar is downloading because he was just chosen. */
    @Volatile private var dimitarChosen = false

    /**
     * Downloads Dimitar (63 MB) after he was tapped; once he is on the phone he becomes the
     * coach's voice and says hello.
     */
    fun downloadDimitar() {
        dimitarChosen = true
        dimitar.download()
    }

    /** Removes Dimitar from the phone (63 MB); Maria speaks again if he was the voice. */
    fun deleteDimitar() {
        dimitarChosen = false
        dimitar.delete()
        scope.launch { if (settings.current.voice == VoicePreset.DIMITAR) settings.setVoice(VoicePreset.MARIA) }
    }

    private fun watchDimitar() {
        scope.launch {
            dimitar.state.collect { st ->
                if (st == DimitarModel.State.Ready && dimitarChosen) {
                    dimitarChosen = false
                    settings.setVoice(VoicePreset.DIMITAR)
                    voice.preview(Phrases.TEST, VoicePreset.DIMITAR)
                } else if (st is DimitarModel.State.Failed) {
                    dimitarChosen = false
                }
            }
        }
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
