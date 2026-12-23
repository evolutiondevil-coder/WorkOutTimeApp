package bg.evolution.ritam.ui.components

import android.os.SystemClock
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay

/**
 * The current monotonic time, for things that move with the clock. Read it in draw code, not in
 * composition: then a tick only repaints what moves instead of rebuilding the screen.
 *
 * A workout screen can be on for hours, so by default it ticks about 30 times a second: the ring
 * and the digits move slowly enough that more would only cost battery. [smooth] follows every
 * frame of the display, for big movements such as the breathing ball.
 */
@Composable
fun rememberTicker(active: Boolean = true, smooth: Boolean = false): State<Long> {
    val state = remember { mutableLongStateOf(SystemClock.elapsedRealtime()) }
    LaunchedEffect(active, smooth) {
        if (active) while (true) {
            withFrameMillis { state.longValue = SystemClock.elapsedRealtime() }
            if (!smooth) delay(22)
        }
    }
    return state
}

/**
 * Time for decoration (the drifting background, the slowly turning start button). It runs for a
 * while after something happened on the screen, slows down and stops, so a screen nobody touches
 * draws nothing at all. [wake] starts it again.
 */
@Stable
class LivingClock {
    internal val seconds = mutableFloatStateOf(0f)
    internal var wakes by mutableIntStateOf(0)
    private var restsAt = 0L

    /** Seconds of movement so far; read it in draw code. */
    val time: Float get() = seconds.floatValue

    fun wake() {
        // Already moving and with plenty of time left: nothing to restart.
        if (SystemClock.uptimeMillis() < restsAt - (AWAKE_S - 4) * 1000L) return
        wakes++
    }

    internal suspend fun run() {
        // "Remove animations" in the phone's settings.
        if (currentCoroutineContext()[MotionDurationScale]?.scaleFactor == 0f) return
        restsAt = SystemClock.uptimeMillis() + AWAKE_S * 1000L
        var left = AWAKE_S.toFloat()
        while (left > 0f) {
            delay(FRAME_MS)
            left -= FRAME_MS / 1000f
            // Full speed, then a gentle stop over the last seconds.
            val speed = (left / SLOWING_S).coerceIn(0f, 1f)
            seconds.floatValue += FRAME_MS / 1000f * speed
        }
    }

    private companion object {
        const val AWAKE_S = 20
        const val SLOWING_S = 5f
        /** About 24 frames a second, plenty for something that drifts. */
        const val FRAME_MS = 42L
    }
}

/** A [LivingClock] that wakes up when the screen opens and whenever [key] changes. */
@Composable
fun rememberLivingClock(key: Any? = Unit): LivingClock {
    val clock = remember { LivingClock() }
    LaunchedEffect(clock, key, clock.wakes) { clock.run() }
    return clock
}

/** Any touch inside wakes [clock], without taking the touch from what is under it. */
fun Modifier.wakes(clock: LivingClock): Modifier = pointerInput(clock) {
    awaitPointerEventScope {
        while (true) {
            awaitPointerEvent(PointerEventPass.Initial)
            clock.wake()
        }
    }
}
