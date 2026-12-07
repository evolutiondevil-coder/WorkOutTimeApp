package bg.evolution.ritam.watch

import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.SystemClock
import androidx.core.app.NotificationCompat
import bg.evolution.ritam.wearlink.Command
import bg.evolution.ritam.wearlink.HeartRateMessage
import bg.evolution.ritam.wearlink.LinkStatus
import bg.evolution.ritam.wearlink.Snapshot
import bg.evolution.ritam.wearlink.WearPaths
import com.google.android.gms.wearable.CapabilityClient
import com.google.android.gms.wearable.Wearable
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await

/** A workout state from the phone and when it arrived (elapsedRealtime). */
data class Received(val snapshot: Snapshot, val at: Long)

enum class PhoneState { SEARCHING, CONNECTED, NOT_FOUND }

/** The watch's side of the conversation with Ritam on the phone. */
@SuppressLint("StaticFieldLeak") // It keeps only the application context, which lives as long as the process.
object PhoneLink {
    private lateinit var app: Context
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val _state = MutableStateFlow<Received?>(null)
    val state: StateFlow<Received?> = _state.asStateFlow()

    private val _phone = MutableStateFlow(PhoneState.SEARCHING)
    val phone: StateFlow<PhoneState> = _phone.asStateFlow()

    /** The activity the watch asked the phone to start, until the phone answers. */
    private val _pending = MutableStateFlow<String?>(null)
    val pending: StateFlow<String?> = _pending.asStateFlow()

    private var phoneNode: String? = null
    private var notifiedFor: Long = -1

    fun init(context: Context) {
        if (!::app.isInitialized) app = context.applicationContext
    }

    fun onMessage(path: String, data: ByteArray, node: String) {
        if (path != WearPaths.STATE) return
        val s = Snapshot.decode(data) ?: return
        phoneNode = node
        _phone.value = PhoneState.CONNECTED
        val previous = _state.value?.snapshot
        _state.value = Received(s, SystemClock.elapsedRealtime())
        if (s.isLive || s.problem.isNotEmpty() || s.status == LinkStatus.FINISHED) _pending.value = null
        when {
            !s.isLive -> {
                HeartRateService.stop(app)
                cancelNotice()
            }
            !HeartRateService.running && !WatchActivity.visible && previous?.isLive != true -> notice()
        }
    }

    /** Finds the phone with Ritam; null when none is reachable. */
    suspend fun findPhone(): String? {
        // The same app is installed on both devices, so leave out this watch itself.
        val self = runCatching { Wearable.getNodeClient(app).localNode.await().id }.getOrNull()
        val nodes = runCatching {
            Wearable.getCapabilityClient(app).getCapability(WearPaths.PHONE_CAPABILITY, CapabilityClient.FILTER_REACHABLE).await().nodes
        }.getOrNull().orEmpty().filter { it.id != self }
        val node = (nodes.firstOrNull { it.isNearby } ?: nodes.firstOrNull())?.id
        phoneNode = node
        _phone.value = if (node != null) PhoneState.CONNECTED else PhoneState.NOT_FOUND
        return node
    }

    private fun send(path: String, data: ByteArray = ByteArray(0)) {
        scope.launch {
            val client = Wearable.getMessageClient(app)
            val node = phoneNode ?: findPhone() ?: return@launch
            val ok = runCatching { client.sendMessage(node, path, data).await() }.isSuccess
            if (!ok) {
                // The phone may have changed (or Ritam was reinstalled): look again once.
                val again = findPhone() ?: return@launch
                runCatching { client.sendMessage(again, path, data).await() }
            }
        }
    }

    /** Asks the phone for the current state; marks the phone missing if it does not answer. */
    fun hello() {
        val asked = SystemClock.elapsedRealtime()
        _phone.value = if (phoneNode != null) PhoneState.CONNECTED else PhoneState.SEARCHING
        send(WearPaths.HELLO)
        scope.launch {
            delay(5_000)
            val answered = (_state.value?.at ?: 0) >= asked
            if (!answered && findPhone() == null) _phone.value = PhoneState.NOT_FOUND
        }
    }

    fun command(c: Command) {
        if (c is Command.Start) {
            _pending.value = c.activity
            scope.launch {
                // No answer: let the user try again.
                delay(12_000)
                if (_pending.value == c.activity) _pending.value = null
            }
        }
        send(WearPaths.COMMAND, c.encode())
    }

    fun heartRate(bpm: Int) = send(WearPaths.HEART_RATE, HeartRateMessage.encode(bpm))

    /** "A workout is running on the phone" – opens Ritam on the watch. */
    private fun notice() {
        val nm = app.getSystemService(NotificationManager::class.java) ?: return
        if (nm.getNotificationChannel(CHANNEL) == null) {
            nm.createNotificationChannel(NotificationChannel(CHANNEL, tr("Тренировка на телефона", "Workout on the phone"), NotificationManager.IMPORTANCE_HIGH))
        }
        val open = PendingIntent.getActivity(
            app, 0, Intent(app, WatchActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val n = NotificationCompat.Builder(app, CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(tr("Тренировка на телефона", "Workout on the phone"))
            .setContentText(tr("Докосни, за да я виждаш и управляваш тук.", "Tap to see and control it here."))
            .setContentIntent(open)
            .setAutoCancel(true)
            .setCategory(NotificationCompat.CATEGORY_WORKOUT)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .build()
        runCatching { nm.notify(NOTICE_ID, n) }
    }

    fun cancelNotice() {
        app.getSystemService(NotificationManager::class.java)?.cancel(NOTICE_ID)
    }

    private const val CHANNEL = "phone_workout"
    private const val NOTICE_ID = 2
}
