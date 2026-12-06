package bg.evolution.ritam.watch

import android.os.Bundle
import android.os.SystemClock
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.wear.ambient.AmbientLifecycleObserver
import bg.evolution.ritam.watch.ui.RitamWear

class WatchActivity : ComponentActivity() {
    private val ambient = mutableStateOf(false)
    private val ambientTick = mutableLongStateOf(0L)

    // Keeps the workout on screen (dimmed) instead of going back to the watch face.
    private val ambientObserver = AmbientLifecycleObserver(
        this,
        object : AmbientLifecycleObserver.AmbientLifecycleCallback {
            override fun onEnterAmbient(ambientDetails: AmbientLifecycleObserver.AmbientDetails) {
                ambient.value = true
                ambientTick.longValue = SystemClock.elapsedRealtime()
            }

            override fun onUpdateAmbient() {
                ambientTick.longValue = SystemClock.elapsedRealtime()
            }

            override fun onExitAmbient() {
                ambient.value = false
            }
        },
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        PhoneLink.init(this)
        lifecycle.addObserver(ambientObserver)
        setContent { RitamWear(ambient.value, ambientTick.longValue) }
    }

    override fun onStart() {
        super.onStart()
        visible = true
        PhoneLink.cancelNotice()
        PhoneLink.hello()
    }

    override fun onStop() {
        visible = false
        super.onStop()
    }

    companion object {
        @Volatile var visible = false
            private set
    }
}
