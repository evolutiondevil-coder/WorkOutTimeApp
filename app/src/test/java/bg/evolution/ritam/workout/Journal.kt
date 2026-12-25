package bg.evolution.ritam.workout

import android.os.Looper
import kotlinx.coroutines.sync.Mutex
import org.robolectric.Shadows.shadowOf
import org.robolectric.util.ReflectionHelpers

/** Leaves the workout and lets its last writing into the journal end, which the next test would wait for in vain. */
fun WorkoutController.leaveForGood() {
    discard()
    val journal = ReflectionHelpers.getField<Mutex>(this, "journal")
    for (i in 1..500) {
        shadowOf(Looper.getMainLooper()).idle()
        if (!inProgress && !journal.isLocked) return
        Thread.sleep(5)
    }
    error("still writing")
}
