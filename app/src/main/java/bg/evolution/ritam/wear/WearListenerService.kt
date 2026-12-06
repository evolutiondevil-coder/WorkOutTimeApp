package bg.evolution.ritam.wear

import bg.evolution.ritam.AppGraph
import com.google.android.gms.wearable.MessageEvent
import com.google.android.gms.wearable.WearableListenerService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/** Receives the watch's messages even when Ritam is not open on the phone. */
class WearListenerService : WearableListenerService() {
    override fun onMessageReceived(event: MessageEvent) {
        val graph = AppGraph.get(applicationContext)
        val path = event.path
        val data = event.data ?: ByteArray(0)
        val node = event.sourceNodeId
        graph.scope.launch(Dispatchers.Main) { graph.wear.onMessage(path, data, node) }
    }
}
