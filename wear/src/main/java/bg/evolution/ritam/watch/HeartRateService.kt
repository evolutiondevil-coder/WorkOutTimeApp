package bg.evolution.ritam.watch

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.os.SystemClock
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import androidx.wear.ongoing.OngoingActivity
import androidx.wear.ongoing.Status
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * Reads the watch's heart-rate sensor while a workout runs on the phone and sends it there. Runs
 * in the foreground (as a Wear OS "ongoing activity", so the workout shows on the watch face) and
 * stops by itself when the phone's workout ends or the phone goes quiet.
 */
class HeartRateService : Service(), SensorEventListener {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var wakeLock: PowerManager.WakeLock? = null
    private var lastSentAt = 0L
    private var lastSent = 0

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        PhoneLink.init(this)
        running = true
        goForeground()
        val sm = getSystemService(SensorManager::class.java)
        sm?.getDefaultSensor(Sensor.TYPE_HEART_RATE)?.let { sm.registerListener(this, it, SensorManager.SENSOR_DELAY_NORMAL) }
        wakeLock = getSystemService(PowerManager::class.java)
            ?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "ritam:heart-rate")
            ?.apply { acquire(4 * 60 * 60 * 1000L) }
        scope.launch {
            while (isActive) {
                delay(15_000)
                val r = PhoneLink.state.value
                val age = SystemClock.elapsedRealtime() - (r?.at ?: 0)
                // The phone sends every few seconds during a workout; a long silence means it ended.
                if (r == null || !r.snapshot.isLive || age > 90_000) stopSelf() else if (age > 20_000) PhoneLink.hello()
            }
        }
    }

    private fun goForeground() {
        val nm = getSystemService(NotificationManager::class.java)
        if (nm != null && nm.getNotificationChannel(CHANNEL) == null) {
            nm.createNotificationChannel(NotificationChannel(CHANNEL, tr("Пулс за тренировката", "Heart rate for the workout"), NotificationManager.IMPORTANCE_LOW))
        }
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, WatchActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val builder = NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(tr("Ритъм", "Ritam"))
            .setContentText(tr("Тренировка на телефона", "Workout on the phone"))
            .setCategory(NotificationCompat.CATEGORY_WORKOUT)
            .setOngoing(true)
            .setContentIntent(open)
        val started = PhoneLink.state.value?.let { SystemClock.elapsedRealtime() - it.snapshot.activeMs } ?: SystemClock.elapsedRealtime()
        OngoingActivity.Builder(this, NOTIFICATION_ID, builder)
            .setStaticIcon(R.drawable.ic_notification)
            .setTouchIntent(open)
            .setCategory(NotificationCompat.CATEGORY_WORKOUT)
            .setStatus(Status.Builder().addTemplate("#time#").addPart("time", Status.StopwatchPart(started)).build())
            .build()
            .apply(this)
        runCatching {
            // The "health" type exists from Wear OS 5 (API 34); before that the manifest's type is used.
            if (Build.VERSION.SDK_INT >= 34) {
                ServiceCompat.startForeground(this, NOTIFICATION_ID, builder.build(), ServiceInfo.FOREGROUND_SERVICE_TYPE_HEALTH)
            } else {
                startForeground(NOTIFICATION_ID, builder.build())
            }
        }.onFailure { stopSelf() }
    }

    override fun onSensorChanged(event: SensorEvent) {
        if (event.sensor.type != Sensor.TYPE_HEART_RATE || event.accuracy == SensorManager.SENSOR_STATUS_NO_CONTACT) return
        val v = event.values.firstOrNull()?.roundToInt() ?: return
        if (v !in 30..230) return
        _bpm.value = v
        val now = SystemClock.elapsedRealtime()
        if (now - lastSentAt >= 5_000 || (now - lastSentAt >= 2_000 && v != lastSent)) {
            lastSentAt = now
            lastSent = v
            PhoneLink.heartRate(v)
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit

    override fun onDestroy() {
        running = false
        _bpm.value = null
        getSystemService(SensorManager::class.java)?.unregisterListener(this)
        wakeLock?.let { if (it.isHeld) it.release() }
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        private const val CHANNEL = "heart_rate"
        private const val NOTIFICATION_ID = 1

        @Volatile var running = false
            private set

        private val _bpm = MutableStateFlow<Int?>(null)
        val bpm: StateFlow<Int?> = _bpm.asStateFlow()

        /** The heart-rate sensor's permission: from Wear OS 6 (API 36) a health permission. */
        val PERMISSION: String =
            if (Build.VERSION.SDK_INT >= 36) "android.permission.health.READ_HEART_RATE" else Manifest.permission.BODY_SENSORS

        fun hasPermission(context: Context) =
            ContextCompat.checkSelfPermission(context, PERMISSION) == PackageManager.PERMISSION_GRANTED

        /** Starts reading the pulse; call it while Ritam is open on the watch. */
        fun start(context: Context) {
            if (running || !hasPermission(context)) return
            runCatching { ContextCompat.startForegroundService(context, Intent(context, HeartRateService::class.java)) }
        }

        fun stop(context: Context) {
            if (running) context.stopService(Intent(context, HeartRateService::class.java))
        }
    }
}
