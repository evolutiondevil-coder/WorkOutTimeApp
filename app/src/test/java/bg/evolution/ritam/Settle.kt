package bg.evolution.ritam

import android.os.Looper
import bg.evolution.ritam.core.AppLanguage
import org.robolectric.Shadows.shadowOf

/**
 * For the end of a test: lets whatever a changed setting has set off arrive. The graph lives on into the
 * next test, but the main thread's messages don't, and a part of the app still waiting for one would
 * never hear of a setting again.
 */
fun AppGraph.settle() {
    val main = shadowOf(Looper.getMainLooper())
    var left = 200
    main.idle()
    while (settings.current.language != AppLanguage.AUTO && left-- > 0) { Thread.sleep(10); main.idle() }
    repeat(3) { Thread.sleep(10); main.idle() }
}
