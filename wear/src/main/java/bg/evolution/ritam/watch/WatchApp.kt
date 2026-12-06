package bg.evolution.ritam.watch

import android.app.Activity
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import bg.evolution.ritam.wearlink.WearPaths
import com.google.android.gms.wearable.Wearable

/**
 * Ritam is one app for the phone and the watch. On a watch these hooks take over from the phone
 * code: the app starts the watch part instead of the phone's workout machinery, and the launcher
 * opens the watch screen.
 */
object WatchApp {
    fun isWatch(context: Context): Boolean = context.packageManager.hasSystemFeature(PackageManager.FEATURE_WATCH)

    /** Called when the app's process starts on a watch. */
    fun start(context: Context) {
        PhoneLink.init(context)
        // The capability also comes from res/values-watch; announcing it here covers watches that
        // read the phone's resources instead.
        runCatching { Wearable.getCapabilityClient(context).addLocalCapability(WearPaths.WATCH_CAPABILITY) }
    }

    /**
     * The launcher started the phone's screen on a watch (the first time only): opens the watch
     * screen instead and puts the watch's own entry in the launcher from now on.
     */
    fun openFromLauncher(activity: Activity) {
        val pm = activity.packageManager
        pm.setComponentEnabledSetting(
            ComponentName(activity, "$PACKAGE.WatchLauncher"),
            PackageManager.COMPONENT_ENABLED_STATE_ENABLED, PackageManager.DONT_KILL_APP,
        )
        activity.startActivity(Intent(activity, WatchActivity::class.java))
        activity.finish()
        runCatching {
            pm.setComponentEnabledSetting(
                ComponentName(activity, activity.javaClass),
                PackageManager.COMPONENT_ENABLED_STATE_DISABLED, PackageManager.DONT_KILL_APP,
            )
        }
    }

    private const val PACKAGE = "bg.evolution.ritam.watch"
}
