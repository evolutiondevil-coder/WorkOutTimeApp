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
import android.os.SystemClock
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import androidx.core.graphics.drawable.IconCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ProcessLifecycleOwner
import androidx.compose.ui.graphics.toArgb
import bg.evolution.ritam.AppGraph
import bg.evolution.ritam.R
import bg.evolution.ritam.core.Fmt
import bg.evolution.ritam.core.breathTitle
import bg.evolution.ritam.core.PhaseKind
import bg.evolution.ritam.ui.MainActivity
import bg.evolution.ritam.ui.theme.RestAccent
import bg.evolution.ritam.ui.theme.accentArgb
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.roundToInt
import bg.evolution.ritam.core.tr

/**
 * Keeps the workout going with the screen off: a foreground service with a live notification
 * (stopwatch, distance, interval phase, pause/resume buttons). [Awake] keeps the phone from
 * sleeping meanwhile, so the voice announcements come exactly on time.
 */
class WorkoutService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var observer: Job? = null
    private var started = false
    private var lastStart = 0

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val controller = AppGraph.get(this).workout
        lastStart = startId
        when (intent?.action) {
            ACTION_PAUSE -> controller.pause()
            ACTION_RESUME -> controller.resume()
            ACTION_LAP -> controller.lap()
            ACTION_FINISH -> controller.finish()
        }
        if (!started || !foreground) {
            started = true
            goForeground(withLocation = controller.state.value.usesGps && hasLocation())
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
        var result = runCatching { ServiceCompat.startForeground(this, NOTIFICATION_ID, n, types) }
        // Location not allowed after all: keep timing without GPS rather than stopping.
        if (result.isFailure && Build.VERSION.SDK_INT >= 34 && withLocation) {
            result = runCatching { ServiceCompat.startForeground(this, NOTIFICATION_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_HEALTH) }
        }
        foreground = result.isSuccess
        result.exceptionOrNull()?.let {
            AppGraph.get(this).log.note(tr("Android не пусна тренировката на преден план: ", "Android didn’t let the workout run in the foreground: ") + it.javaClass.simpleName)
        }
    }

    private fun observe() {
        val nm = getSystemService(NotificationManager::class.java)
        val graph = AppGraph.get(this)
        observer?.cancel()
        observer = scope.launch {
            graph.workout.state
                .map { s ->
                    // Only what the notification shows, so it is not rebuilt for every tick.
                    NotificationKey(
                        s.status, s.phaseIndex, (s.distanceM / 10).roundToInt(), s.autoPaused, s.accumulatedMs.takeIf { s.runningSince == null },
                        s.runningSince, s.savedId, barStep(s), s.totalMs, s.ready,
                    ) to s
                }
                .distinctUntilChanged { a, b -> a.first == b.first }
                .collectLatest { (_, s) ->
                    when {
                        s.status == WorkoutStatus.IDLE -> stopSelfNow()
                        s.status == WorkoutStatus.FINISHED -> if (s.savedId != null) {
                            // With the screen locked Android may silence an app that has nothing running any more.
                            withTimeoutOrNull(LAST_WORDS_MS) { while (graph.voice.busy) delay(250) }
                            stopSelfNow()
                        }
                        else -> runCatching { nm?.notify(NOTIFICATION_ID, build(s)) }
                    }
                }
        }
    }

    private data class NotificationKey(
        val status: WorkoutStatus, val phase: Int, val dist10: Int, val auto: Boolean,
        val pausedAt: Long?, val since: Long?, val saved: Long?, val bar: Int,
        /** Changes when a pose is ended early or held longer. */
        val end: Long,
        val ready: Boolean,
    )

    /** How far the bar of a program has moved: a new notification every fiftieth of it, or every 5 s of a short one. */
    private fun barStep(s: LiveWorkout): Int {
        val total = totalSec(s) ?: return 0
        return (s.activeMs(SystemClock.elapsedRealtime()) / (total * 20L).coerceAtLeast(5_000)).toInt()
    }

    private fun totalSec(s: LiveWorkout): Int? = (s.totalMs / 1000).toInt().takeIf { it > 0 }

    private fun build(s: LiveWorkout): Notification {
        val open = PendingIntent.getActivity(
            this, 0,
            Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val now = SystemClock.elapsedRealtime()
        val active = s.activeMs(now)
        val total = Fmt.clock(s.wholeMs(now))
        val kept = s.earlier.isNotEmpty()
        val wallNow = System.currentTimeMillis()
        val phase = s.currentPhase?.takeIf { !s.programComplete }
        val title = buildString {
            append(s.activity.title)
            if (s.activity.usesGps && s.distanceM >= 10) append(" · ").append(Fmt.distance(s.distanceM))
        }
        val text = when {
            s.status == WorkoutStatus.FINISHED -> tr("Край · общо $total", "Finished · total $total")
            s.status == WorkoutStatus.COUNTDOWN -> tr("Започваме…", "Starting…")
            s.ready && kept -> tr("Нулирано · общо $total", "Reset · total $total")
            s.ready -> tr("Нулирано · готово за старт", "Reset · ready to start")
            s.status == WorkoutStatus.PAUSED -> (if (s.autoPaused) tr("Автоматична пауза · ", "Auto pause · ") else tr("Пауза · ", "Paused · ")) + Fmt.clock(active) + if (kept) tr(" · общо $total", " · total $total") else ""
            phase != null -> {
                val label = when (phase.kind) {
                    PhaseKind.WORK -> s.activity.workLabel + tr(" · кръг ${phase.round} от ${s.program?.rounds}", " · round ${phase.round} of ${s.program?.rounds}")
                    PhaseKind.REST -> s.activity.restLabel
                    PhaseKind.WARMUP -> tr("Загрявка", "Warm-up")
                    PhaseKind.COOLDOWN -> tr("Разпускане", "Cool-down")
                    PhaseKind.CLEANSE -> phase.kind.breathTitle
                    PhaseKind.POSE_READY -> tr("Приготви се: ${phase.pose?.title}", "Get ready: ${phase.pose?.title}")
                    PhaseKind.POSE_HOLD -> phase.pose?.title + tr(" · ${phase.round} от ${s.rounds}", " · ${phase.round} of ${s.rounds}")
                    PhaseKind.POSE_REST -> tr("Усети тялото", "Feel your body")
                    else -> phase.kind.breathTitle + if (phase.part != null) tr(" · дишане ${phase.round} от ${s.rounds}", " · breath ${phase.round} of ${s.rounds}")
                    else tr(" · цикъл ${phase.round} от ${s.rounds}", " · cycle ${phase.round} of ${s.rounds}")
                }
                tr("$label · общо $total", "$label · total $total")
            }
            s.activity.bySpeed && s.speedAvg != null -> tr("Средна скорост ${Fmt.decimal(s.speedAvg ?: 0.0)} ${Fmt.unitKmh}", "Avg speed ${Fmt.decimal(s.speedAvg ?: 0.0)} ${Fmt.unitKmh}")
            s.usesGps && s.paceAvg != null -> tr("Средно темпо ${Fmt.pace(s.paceAvg)} /км", "Avg pace ${Fmt.pace(s.paceAvg)} /km")
            kept -> Fmt.clock(s.earlierMs).let { tr("Преди нулирането: $it", "Before the reset: $it") }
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
                b.addAction(0, if (s.ready) tr("Старт", "Start") else tr("Продължи", "Resume"), action(ACTION_RESUME))
                b.addAction(0, if (s.ready && !kept) tr("Изход", "Leave") else tr("Край", "Finish"), action(ACTION_FINISH))
            }
            else -> b.setShowWhen(false)
        }
        totalSec(s)?.takeIf { phase != null }?.let { total ->
            val done = (active / 1000).toInt().coerceAtMost(total)
            // Android 16 shows the whole program in the notification, work and rest in their colours.
            if (Build.VERSION.SDK_INT >= 36) b.setStyle(programBar(s, done)) else b.setProgress(total, done, false)
        }
        return b.build()
    }

    /** The program as a bar of coloured stretches, with the app's mark where it has got to. */
    private fun programBar(s: LiveWorkout, doneSec: Int): NotificationCompat.ProgressStyle {
        val segments = ProgramBar.stretches(s.phases, byRound = s.breath != null || s.bio != null).map {
            NotificationCompat.ProgressStyle.Segment(it.sec).setColor(if (it.rest) RestAccent.main.toArgb() else accentArgb(s.activity))
        }
        return NotificationCompat.ProgressStyle().setProgressSegments(segments).setProgress(doneSec).setStyledByProgress(true)
            .setProgressTrackerIcon(IconCompat.createWithResource(this, R.drawable.ic_notification))
    }

    private fun action(name: String): PendingIntent = PendingIntent.getService(
        this, name.hashCode(), Intent(this, WorkoutService::class.java).setAction(name),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    private fun stopSelfNow() {
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        foreground = false
        started = false
        // Not if a new workout has asked for the service meanwhile: that one begins from here.
        stopSelf(lastStart)
        observer?.cancel()
    }

    override fun onDestroy() {
        foreground = false
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        const val CHANNEL_ID = "workout"
        private const val NOTIFICATION_ID = 7
        private const val LAST_WORDS_MS = 20_000L
        private const val CATEGORY_WORKOUT = "workout"
        const val ACTION_PAUSE = "bg.evolution.ritam.PAUSE"
        const val ACTION_RESUME = "bg.evolution.ritam.RESUME"
        const val ACTION_LAP = "bg.evolution.ritam.LAP"
        const val ACTION_FINISH = "bg.evolution.ritam.FINISH"

        /** Android counts the app as being in use, whatever is on the screen. */
        @Volatile private var foreground = false

        fun start(context: Context) {
            runCatching { ContextCompat.startForegroundService(context, Intent(context, WorkoutService::class.java)) }
        }

        /** Tries again if the workout runs without the service. Android allows that only with the app on the screen. */
        fun ensureForeground(context: Context) {
            if (foreground || !ProcessLifecycleOwner.get().lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) return
            runCatching { context.startService(Intent(context, WorkoutService::class.java)) }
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
