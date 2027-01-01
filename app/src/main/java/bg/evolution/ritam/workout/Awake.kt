package bg.evolution.ritam.workout

import android.app.AlarmManager
import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

/**
 * Keeps the phone awake while a workout runs, also with the screen locked, in three ways that
 * don't depend on each other, because phone makers switch some of them off to save battery:
 *
 * - a wake lock, which is how Android wants it;
 * - silence, played without an end: a phone never sleeps while it plays sound, whoever plays it;
 * - an alarm for the next thing to say, which wakes the phone if it fell asleep all the same.
 *
 * Used on the main thread.
 */
class Awake(context: Context, scope: CoroutineScope) {
    private val lock = context.getSystemService(PowerManager::class.java)
        ?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "Ritam:workout")?.apply { setReferenceCounted(false) }
    private val alarms = context.getSystemService(AlarmManager::class.java)
    private val main = Handler(Looper.getMainLooper())
    private var lockedAt = 0L
    private var alarmAt = 0L
    private var listener: AlarmManager.OnAlarmListener? = null

    /** Which silence should be playing, counted from 1; 0 for none. */
    private val silence = MutableStateFlow(0)
    private var silences = 0
    @Volatile private var track: AudioTrack? = null

    init {
        // Opening a sound takes a moment, which the screen doesn't have to wait for.
        scope.launch(Dispatchers.Default) {
            silence.collect { n ->
                close()
                if (n > 0) track = open()
            }
        }
    }

    /** Called all the time during a workout. [quiet]: silence is played, for the clock has to go on. */
    fun hold(quiet: Boolean) {
        val now = SystemClock.elapsedRealtime()
        // With a time limit, so that nothing can keep the phone awake for good.
        if (lockedAt == 0L || now - lockedAt > LOCK_MS / 2) {
            lockedAt = now
            runCatching { lock?.acquire(LOCK_MS) }
        }
        if (!quiet) silence.value = 0
        else if (silence.value == 0 || track?.playState == AudioTrack.PLAYSTATE_STOPPED) silence.value = ++silences
    }

    /** The phone slept although it shouldn't have: everything that keeps it awake is set up again. */
    fun renew() {
        lockedAt = 0
        if (silence.value > 0) silence.value = ++silences
    }

    /** [onAlarm] is called in [ms], even if the phone sleeps by then; maybe earlier, if that was asked for before. */
    fun wakeIn(ms: Long, onAlarm: () -> Unit) {
        val now = SystemClock.elapsedRealtime()
        // Android sets no alarm for sooner than this.
        val at = now + ms.coerceIn(SOONEST_MS, LATEST_MS)
        if (listener != null && alarmAt > now && alarmAt < at + 1_000) return
        cancelAlarm()
        val l = AlarmManager.OnAlarmListener { listener = null; onAlarm() }
        runCatching { alarms?.setExact(AlarmManager.ELAPSED_REALTIME_WAKEUP, at, "Ritam:voice", l, main) }
            .onSuccess { listener = l; alarmAt = at }.onFailure { Log.w("Awake", "No alarm", it) }
    }

    fun cancelAlarm() {
        listener?.let { l -> runCatching { alarms?.cancel(l) } }
        listener = null
    }

    fun release() {
        cancelAlarm()
        silence.value = 0
        lockedAt = 0
        runCatching { if (lock?.isHeld == true) lock.release() }
    }

    private fun open(): AudioTrack? = try {
        // A second of it, two bytes for a sample.
        val samples = ByteArray(RATE * 2)
        AudioTrack.Builder()
            // The same kind of sound as the voice: nothing else on the phone is lowered or stopped for it.
            .setAudioAttributes(
                AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build(),
            )
            .setAudioFormat(AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT).setSampleRate(RATE).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
            // Given to the phone once and repeated by it, so the app itself has nothing to do.
            .setTransferMode(AudioTrack.MODE_STATIC)
            .setBufferSizeInBytes(samples.size)
            .build()
            .also {
                it.write(samples, 0, samples.size)
                it.setLoopPoints(0, RATE, -1)
                it.play()
            }
    } catch (e: Exception) {
        Log.w("Awake", "No silence", e)
        null
    }

    private fun close() {
        val t = track ?: return
        track = null
        runCatching { t.pause() }
        runCatching { t.release() }
    }

    private companion object {
        const val LOCK_MS = 10 * 60_000L
        const val SOONEST_MS = 5_300L
        const val LATEST_MS = 60 * 60_000L
        const val RATE = 24_000
    }
}
