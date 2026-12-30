package bg.evolution.ritam.wear

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.PowerManager
import android.os.SystemClock
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ProcessLifecycleOwner
import bg.evolution.ritam.AppGraph
import bg.evolution.ritam.R
import bg.evolution.ritam.core.ActivityType
import bg.evolution.ritam.core.PaceZone
import bg.evolution.ritam.core.PhaseKind
import bg.evolution.ritam.ui.MainActivity
import bg.evolution.ritam.wearlink.Command
import bg.evolution.ritam.wearlink.HeartRateMessage
import bg.evolution.ritam.wearlink.LinkPaceZone
import bg.evolution.ritam.wearlink.LinkPhase
import bg.evolution.ritam.wearlink.LinkStatus
import bg.evolution.ritam.wearlink.Snapshot
import bg.evolution.ritam.wearlink.WearPaths
import bg.evolution.ritam.workout.LiveWorkout
import com.google.android.gms.common.ConnectionResult
import com.google.android.gms.common.GoogleApiAvailability
import com.google.android.gms.wearable.CapabilityClient
import com.google.android.gms.wearable.Wearable
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt
import bg.evolution.ritam.core.tr

/** The Wear OS watch as the phone sees it, for Settings. */
data class WatchState(
    /** A watch with Ritam installed is reachable. */
    val connected: Boolean = false,
    val name: String? = null,
    /** The watch sent its heart rate within the last few seconds. */
    val heartRate: Int? = null,
)

/**
 * Talks to the Ritam app on a Wear OS watch: sends it the workout as it goes and takes its
 * commands (start, pause, lap, reset, finish) and its heart rate. Needs Google Play services, which every
 * phone paired with a Wear OS watch has; without them it does nothing.
 */
class WearBridge(private val graph: AppGraph) {
    private val context = graph.context
    private val scope = graph.scope

    private val _watch = MutableStateFlow(WatchState())
    val watch: StateFlow<WatchState> = _watch.asStateFlow()

    val available: Boolean by lazy {
        runCatching { GoogleApiAvailability.getInstance().isGooglePlayServicesAvailable(context) == ConnectionResult.SUCCESS }.getOrDefault(false)
    }

    private var nodes: List<String> = emptyList()
    private var nodesAt = 0L
    private var lastKey: Any? = null
    private var lastSentAt = 0L
    private var lastHrAt = 0L

    fun start() {
        if (!available) return
        scope.launch { refreshNodes(force = true) }
        scope.launch { graph.workout.state.collect(::onState) }
    }

    /** Looks for watches with Ritam installed; cached for a minute. */
    suspend fun refreshNodes(force: Boolean = false): List<String> {
        val now = SystemClock.elapsedRealtime()
        if (!force && now - nodesAt < 60_000) return nodes
        nodesAt = now
        // The same app is installed on both devices, so leave out this phone itself.
        val self = runCatching { Wearable.getNodeClient(context).localNode.await().id }.getOrNull()
        val watches = runCatching {
            Wearable.getCapabilityClient(context).getCapability(WearPaths.WATCH_CAPABILITY, CapabilityClient.FILTER_REACHABLE).await()
        }.getOrNull()?.nodes.orEmpty().filter { it.id != self }
        nodes = watches.map { it.id }
        val name = watches.firstOrNull()?.displayName
        _watch.value = _watch.value.copy(connected = nodes.isNotEmpty(), name = name ?: _watch.value.name)
        return nodes
    }

    private fun onState(live: LiveWorkout) {
        val now = SystemClock.elapsedRealtime()
        val speaking = graph.voice.state.value.speaking
        val key = listOf(live.status, live.phaseIndex, live.laps.size, live.kilometres.size, live.programComplete, live.paceZone, live.savedId, speaking, live.totalMs, live.ready, live.timeEveryMs, live.earlier.size)
        // A speed five seconds old is of no use to anybody.
        val due = live.isLive && now - lastSentAt >= if (live.activity.bySpeed) 2_000 else 5_000
        if (key == lastKey && !due) return
        lastKey = key
        lastSentAt = now
        send(snapshot(live, now))
    }

    private fun snapshot(live: LiveWorkout, now: Long, problem: String = ""): Snapshot {
        val active = live.activeMs(now)
        val phase = live.currentPhase?.takeIf { !live.programComplete }
        return Snapshot(
            activity = live.activity.name,
            status = LinkStatus.valueOf(live.status.name),
            activeMs = active,
            countdownLeftMs = if (live.status.name == "COUNTDOWN") (live.countdownEndsAt - now).coerceAtLeast(0) else 0,
            phase = phase?.let { linkPhase(it.kind) } ?: LinkPhase.NONE,
            phaseLeftMs = phase?.let { (it.endMs - active).coerceAtLeast(0) } ?: 0,
            phaseDurationMs = phase?.durationMs ?: 0,
            round = phase?.round ?: 0,
            rounds = live.rounds,
            timeEveryMs = live.timeEveryMs,
            distanceM = live.distanceM,
            paceNow = live.paceNow?.roundToInt() ?: 0,
            paceAvg = live.paceAvg?.roundToInt() ?: 0,
            targetPace = live.targetPace,
            paceZone = when (live.paceZone) {
                PaceZone.SLOW -> LinkPaceZone.SLOW
                PaceZone.ON_TARGET -> LinkPaceZone.ON_TARGET
                PaceZone.FAST -> LinkPaceZone.FAST
                null -> LinkPaceZone.NONE
            },
            heartRate = live.heartRate ?: 0,
            jumps = live.jumps,
            laps = live.laps.size,
            lastLapMs = live.laps.lastOrNull()?.durationMs ?: 0,
            speaking = graph.voice.state.value.speaking.orEmpty(),
            problem = problem,
            label = phase?.pose?.title.orEmpty(),
            earlierMs = live.earlierMs,
            speed10 = live.speedNow?.let { (it * 10).roundToInt() } ?: -1,
            battery = live.battery ?: -1,
        )
    }

    private fun linkPhase(k: PhaseKind): LinkPhase = when (k) {
        PhaseKind.WARMUP -> LinkPhase.WARMUP
        PhaseKind.WORK -> LinkPhase.WORK
        PhaseKind.REST -> LinkPhase.REST
        PhaseKind.COOLDOWN -> LinkPhase.COOLDOWN
        PhaseKind.INHALE -> LinkPhase.INHALE
        PhaseKind.HOLD_IN, PhaseKind.HOLD_OUT -> LinkPhase.HOLD
        PhaseKind.EXHALE, PhaseKind.CLEANSE -> LinkPhase.EXHALE
        PhaseKind.POSE_READY -> LinkPhase.READY
        PhaseKind.POSE_HOLD -> LinkPhase.POSE
        PhaseKind.POSE_REST -> LinkPhase.FEEL
    }

    private fun send(s: Snapshot, to: String? = null) {
        if (!available) return
        scope.launch(Dispatchers.IO) {
            val targets = to?.let { listOf(it) } ?: refreshNodes()
            if (targets.isEmpty()) return@launch
            val data = s.encode()
            val client = Wearable.getMessageClient(context)
            for (node in targets) runCatching { client.sendMessage(node, WearPaths.STATE, data).await() }
        }
    }

    /** A message from the watch, delivered by [WearListenerService] on the main thread. */
    fun onMessage(path: String, data: ByteArray, nodeId: String) {
        if (nodeId !in nodes) {
            nodes = nodes + nodeId
            _watch.value = _watch.value.copy(connected = true)
        }
        when (path) {
            WearPaths.HELLO -> send(snapshot(graph.workout.state.value, SystemClock.elapsedRealtime()), nodeId)
            WearPaths.HEART_RATE -> HeartRateMessage.decode(data)?.let { bpm ->
                lastHrAt = SystemClock.elapsedRealtime()
                _watch.value = _watch.value.copy(heartRate = bpm, connected = true)
                graph.workout.onWatchHeartRate(bpm)
                scope.launch {
                    kotlinx.coroutines.delay(10_000)
                    if (SystemClock.elapsedRealtime() - lastHrAt >= 10_000) _watch.value = _watch.value.copy(heartRate = null)
                }
            }
            WearPaths.COMMAND -> Command.decode(data)?.let { onCommand(it, nodeId) }
        }
    }

    private fun onCommand(c: Command, nodeId: String) {
        val w = graph.workout
        when (c) {
            is Command.Start -> {
                if (w.inProgress) {
                    send(snapshot(w.state.value, SystemClock.elapsedRealtime()), nodeId)
                    return
                }
                val type = ActivityType.valueOf(c.activity)
                val problem = startProblem(type)
                if (problem == null) {
                    scope.launch { graph.settings.setLastActivity(type) }
                    w.start(type)
                } else {
                    askOnPhone(type)
                    send(snapshot(w.state.value, SystemClock.elapsedRealtime(), problem), nodeId)
                }
            }
            Command.Pause -> w.pause()
            Command.Resume -> w.resume()
            Command.Lap -> w.lap()
            Command.Finish -> w.finish()
            Command.Next -> w.next()
            Command.SkipCountdown -> w.skipCountdown()
            Command.Reset -> w.reset()
        }
    }

    /**
     * Android lets an app start a workout from the background only in some cases: the battery
     * must not be optimised for it, and GPS needs location "all the time". Null when it can start.
     */
    private fun startProblem(type: ActivityType): String? {
        val foreground = ProcessLifecycleOwner.get().lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)
        if (foreground) return null
        val granted = { p: String -> ContextCompat.checkSelfPermission(context, p) == PackageManager.PERMISSION_GRANTED }
        if (Build.VERSION.SDK_INT >= 33 && !granted(Manifest.permission.POST_NOTIFICATIONS)) return OPEN_PHONE
        val pm = context.getSystemService(PowerManager::class.java)
        if (pm != null && !pm.isIgnoringBatteryOptimizations(context.packageName)) return OPEN_PHONE
        if (type.usesGps) {
            if (!graph.gps.hasPermission()) return OPEN_PHONE
            if (Build.VERSION.SDK_INT >= 29 && !granted(Manifest.permission.ACCESS_BACKGROUND_LOCATION)) return OPEN_PHONE
        }
        return null
    }

    /** A notification on the phone that starts the workout with one tap. */
    private fun askOnPhone(type: ActivityType) {
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        if (Build.VERSION.SDK_INT >= 26 && nm.getNotificationChannel(CHANNEL_ID) == null) {
            nm.createNotificationChannel(NotificationChannel(CHANNEL_ID, tr("Старт от часовника", "Start from the watch"), NotificationManager.IMPORTANCE_HIGH))
        }
        val open = Intent(context, MainActivity::class.java)
            .setFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            .putExtra(MainActivity.EXTRA_START, type.name)
        val pi = PendingIntent.getActivity(context, 7, open, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val n = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(tr("Старт от часовника: ${type.title}", "Start from the watch: ${type.title}"))
            .setContentText(tr("Докосни, за да започне на телефона.", "Tap to start it on the phone."))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_WORKOUT)
            .setContentIntent(pi)
            .setAutoCancel(true)
            .setTimeoutAfter(120_000)
            .build()
        runCatching { nm.notify(NOTIFICATION_ID, n) }
    }

    /** Re-reads which watches are around, for the Settings screen. */
    fun check() {
        if (available) scope.launch { withContext(Dispatchers.IO) { refreshNodes(force = true) } }
    }

    companion object {
        const val CHANNEL_ID = "watch"
        const val NOTIFICATION_ID = 31
        val OPEN_PHONE: String get() = tr("Отвори Ритъм на телефона", "Open Ritam on the phone")
    }
}
