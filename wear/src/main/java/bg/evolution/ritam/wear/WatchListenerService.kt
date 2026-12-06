package bg.evolution.ritam.wear

import com.google.android.gms.wearable.MessageEvent
import com.google.android.gms.wearable.WearableListenerService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/** Receives the phone's messages, also when Ritam is not open on the watch. */
class WatchListenerService : WearableListenerService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    override fun onMessageReceived(event: MessageEvent) {
        PhoneLink.init(applicationContext)
        val path = event.path
        val data = event.data ?: ByteArray(0)
        val node = event.sourceNodeId
        scope.launch { PhoneLink.onMessage(path, data, node) }
    }
}
