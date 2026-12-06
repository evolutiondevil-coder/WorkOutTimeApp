package bg.evolution.ritam.update

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.os.Build
import android.util.Log
import bg.evolution.ritam.AppGraph
import bg.evolution.ritam.watch.WatchApp

/** Receives the result of the install session started by [UpdateManager.install]. */
class InstallStatusReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val updates = AppGraph.get(context).updates
        when (val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                // Android shows its "Do you want to update this app?" screen.
                val confirm = if (Build.VERSION.SDK_INT >= 33) {
                    intent.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)
                } else {
                    @Suppress("DEPRECATION") intent.getParcelableExtra(Intent.EXTRA_INTENT)
                }
                if (confirm == null) {
                    updates.onInstallFailed()
                    return
                }
                runCatching { context.startActivity(confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                    .onFailure { updates.onInstallFailed() }
            }
            PackageInstaller.STATUS_SUCCESS -> Log.i("Updates", "Update installed")
            PackageInstaller.STATUS_FAILURE_ABORTED -> updates.onInstallFailed(cancelled = true)
            else -> {
                Log.w("Updates", "Install failed: $status ${intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE)}")
                updates.onInstallFailed()
            }
        }
    }
}

/** Runs in the new version right after an update: removes the downloaded APK. */
class AppUpdatedReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_MY_PACKAGE_REPLACED || WatchApp.isWatch(context)) return
        AppGraph.get(context).updates.cleanup(keep = null)
    }
}
