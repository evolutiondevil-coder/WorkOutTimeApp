package bg.evolution.ritam.workout

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.os.SystemClock
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import bg.evolution.ritam.AppGraph
import bg.evolution.ritam.R
import bg.evolution.ritam.core.Fmt
import bg.evolution.ritam.core.breathTitle
import bg.evolution.ritam.core.PhaseKind
import bg.evolution.ritam.ui.MainActivity
import bg.evolution.ritam.ui.theme.accentArgb
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlin.math.roundToInt
import bg.evolution.ritam.core.tr

/**
 * Keeps the workout going with the screen off: a foreground service with a live notification
 * (stopwatch, distance, interval phase, pause/resume buttons) and a partial wake lock, so the voice
 * announcements come exactly on time.
 */
class WorkoutService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var wakeLock: PowerManager.WakeLock? = null
    private var observer: Job? = null
    private var started = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val controller = AppGraph.get(this).workout
        when (intent?.action) {
            ACTION_PAUSE -> controller.pause()
            ACTION_RESUME -> controller.resume()
            ACTION_LAP -> controller.lap()
            ACTION_FINISH -> controller.finish()
            ACTION_STOP -> { stopSelfNow(); return START_NOT_STICKY }
        }
        if (!started) {
            started = true
            val withLocation = intent?.getBooleanExtra(EXTRA_LOCATION, false) == true && hasLocation()
            goForeground(withLocation)
            acquireWakeLock()
            observe()
        }
        if (!controller.inProgress && controller.state.value.status != WorkoutStatus.FINISHED) stopSelfNow()
        return START_NOT_STICKY
    }

    private fun hasLocation() =
        ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED

    private fun goForeground(withLocation: Boolean) {
        createChannel(this)
        val types = when {
            Build.VERSION.SDK_INT >= 34 -> ServiceInfo.FOREGROUND_SERVICE_TYPE_HEALTH or
                (if (withLocation) ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION else 0)
            Build.VERSION.SDK_INT >= 29 -> if (withLocation) ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION else 0
            else -> 0
        }
        val n = build(AppGraph.get(this).workout.state.value)
        runCatching { ServiceCompat.startForeground(this, NOTIFICATION_ID, n, types) }
            .onFailure {
                // Location not allowed after all: keep timing without GPS rather than stopping.
                if (Build.VERSION.SDK_INT >= 34) {
                    runCatching { ServiceCompat.startForeground(this, NOTIFICATION_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_HEALTH) }
                }
            }
    }

    private fun acquireWakeLock() {
        val pm = getSystemService(PowerManager::class.java) ?: return
        wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "Ritam:workout").apply {
            setReferenceCounted(false)
            acquire(6 * 60 * 60 * 1000L)
        }
    }

    private fun observe() {
        val nm = getSystemService(NotificationManager::class.java)
        observer = scope.launch {
            AppGraph.get(this@WorkoutService).workout.state
                .map { s ->
                    // Only what the notification shows, so it is not rebuilt for every tick.
                    NotificationKey(s.status, s.phaseIndex, (s.distanceM / 10).roundToInt(), s.autoPaused, s.accumulatedMs.takeIf { s.runningSince == null }, s.runningSince, s.savedId) to s
                }
                .distinctUntilChanged { a, b -> a.first == b.first }
                .collect { (_, s) ->
                    when {
                        s.status == WorkoutStatus.IDLE -> stopSelfNow()
                        s.status == WorkoutStatus.FINISHED -> if (s.savedId != null) stopSelfNow()
                        else -> runCatching { nm?.notify(NOTIFICATION_ID, build(s)) }
                    }
                }
        }
    }

    private data class NotificationKey(
        val status: WorkoutStatus, val phase: Int, val dist10: Int, val auto: Boolean,
        val pausedAt: Long?, val since: Long?, val saved: Long?,
    )

    private fun build(s: LiveWorkout): Notification {
        val open = PendingIntent.getActivity(
            this, 0,
            Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val now = SystemClock.elapsedRealtime()
        val active = s.activeMs(now)
        val wallNow = System.currentTimeMillis()
        val phase = s.currentPhase?.takeIf { !s.programComplete }
        val title = buildString {
            append(s.activity.title)
            if (s.usesGps && s.distanceM >= 10) append(" · ").append(Fmt.distance(s.distanceM))
        }
        val text = when {
            s.status == WorkoutStatus.COUNTDOWN -> tr("Започваме…", "Starting…")
            s.status == WorkoutStatus.PAUSED -> (if (s.autoPaused) tr("Автоматична пауза · ", "Auto pause · ") else tr("Пауза · ", "Paused · ")) + Fmt.clock(active)
            phase != null -> {
                val label = when (phase.kind) {
                    PhaseKind.WORK -> s.activity.workLabel + tr(" · кръг ${phase.round} от ${s.program?.rounds}", " · round ${phase.round} of ${s.program?.rounds}")
                    PhaseKind.REST -> s.activity.restLabel
                    PhaseKind.WARMUP -> tr("Загрявка", "Warm-up")
                    PhaseKind.COOLDOWN -> tr("Разпускане", "Cool-down")
                    PhaseKind.CLEANSE -> phase.kind.breathTitle
                    else -> phase.kind.breathTitle + tr(" · цикъл ${phase.round} от ${s.rounds}", " · cycle ${phase.round} of ${s.rounds}")
                }
                tr("$label · общо ${Fmt.clock(active)}", "$label · total ${Fmt.clock(active)}")
            }
            s.usesGps && s.paceAvg != null -> tr("Средно темпо ${Fmt.pace(s.paceAvg)} /км", "Avg pace ${Fmt.pace(s.paceAvg)} /km")
            else -> tr("Тренировката върви", "Workout in progress")
        }
        val b = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title)
            .setContentText(text)
            .setContentIntent(open)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setCategory(CATEGORY_WORKOUT)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setColor(accentArgb(s.activity))
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .setRequestPromotedOngoing(true)
        when (s.status) {
            WorkoutStatus.RUNNING -> {
                b.setUsesChronometer(true).setShowWhen(true)
                if (phase != null) {
                    // Counts down to the end of the interval phase.
                    b.setWhen(wallNow + (phase.endMs - active)).setChronometerCountDown(true)
                } else {
                    b.setWhen(wallNow - active)
                }
                b.addAction(0, tr("Пауза", "Pause"), action(ACTION_PAUSE))
                if (phase == null) b.addAction(0, tr("Обиколка", "Lap"), action(ACTION_LAP))
            }
            WorkoutStatus.PAUSED -> {
                b.setShowWhen(false)
                b.addAction(0, tr("Продължи", "Resume"), action(ACTION_RESUME))
                b.addAction(0, tr("Край", "Finish"), action(ACTION_FINISH))
            }
            else -> b.setShowWhen(false)
        }
        (s.breath?.totalSec ?: s.program?.totalSec)?.takeIf { phase != null }?.let { total ->
            if (total > 0) b.setProgress(total, (active / 1000).toInt().coerceAtMost(total), false)
        }
        return b.build()
    }

    private fun action(name: String): PendingIntent = PendingIntent.getService(
        this, name.hashCode(), Intent(this, WorkoutService::class.java).setAction(name),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    private fun stopSelfNow() {
        observer?.cancel()
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        wakeLock?.let { if (it.isHeld) it.release() }
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        const val CHANNEL_ID = "workout"
        private const val NOTIFICATION_ID = 7
        private const val CATEGORY_WORKOUT = "workout"
        private const val EXTRA_LOCATION = "location"
        const val ACTION_PAUSE = "bg.evolution.ritam.PAUSE"
        const val ACTION_RESUME = "bg.evolution.ritam.RESUME"
        const val ACTION_LAP = "bg.evolution.ritam.LAP"
        const val ACTION_FINISH = "bg.evolution.ritam.FINISH"
        private const val ACTION_STOP = "bg.evolution.ritam.STOP"

        fun start(context: Context, withLocation: Boolean) {
            val i = Intent(context, WorkoutService::class.java).putExtra(EXTRA_LOCATION, withLocation)
            runCatching { ContextCompat.startForegroundService(context, i) }
        }

        fun stop(context: Context) {
            runCatching { context.startService(Intent(context, WorkoutService::class.java).setAction(ACTION_STOP)) }
        }

        fun createChannel(context: Context) {
            val nm = context.getSystemService(NotificationManager::class.java) ?: return
            if (nm.getNotificationChannel(CHANNEL_ID) != null) return
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, tr("Тренировка", "Workout"), NotificationManager.IMPORTANCE_LOW).apply {
                    description = tr("Хронометър и бутони по време на тренировка", "Stopwatch and buttons during a workout")
                    setShowBadge(false)
                    lockscreenVisibility = Notification.VISIBILITY_PUBLIC
                },
            )
        }
    }
}
