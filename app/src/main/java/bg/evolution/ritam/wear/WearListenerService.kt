package bg.evolution.ritam.wear

import bg.evolution.ritam.AppGraph
import bg.evolution.ritam.watch.PhoneLink
import bg.evolution.ritam.watch.WatchApp
import com.google.android.gms.wearable.MessageEvent
import com.google.android.gms.wearable.WearableListenerService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Messages between the phone and the watch, also when Ritam is not open. The same app runs on both:
 * on the phone they come from the watch, on the watch from the phone.
 */
class WearListenerService : WearableListenerService() {
    private val watchScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    override fun onMessageReceived(event: MessageEvent) {
        val path = event.path
        val data = event.data ?: ByteArray(0)
        val node = event.sourceNodeId
        if (WatchApp.isWatch(this)) {
            PhoneLink.init(applicationContext)
            watchScope.launch { PhoneLink.onMessage(path, data, node) }
        } else {
            val graph = AppGraph.get(applicationContext)
            graph.scope.launch(Dispatchers.Main) { graph.wear.onMessage(path, data, node) }
        }
    }
}
