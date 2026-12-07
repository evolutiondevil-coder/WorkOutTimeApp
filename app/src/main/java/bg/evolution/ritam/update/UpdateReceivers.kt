package bg.evolution.ritam.update

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.os.Build
import android.util.Log
import androidx.core.app.NotificationCompat
import bg.evolution.ritam.AppGraph
import bg.evolution.ritam.BuildConfig
import bg.evolution.ritam.R
import bg.evolution.ritam.core.tr
import bg.evolution.ritam.ui.MainActivity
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

/**
 * Runs in the new version right after an update: removes the downloaded APK and, because Android
 * closes the app to update it, says that the update is done and opens the app on a tap.
 */
class AppUpdatedReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_MY_PACKAGE_REPLACED || WatchApp.isWatch(context)) return
        val updates = AppGraph.get(context).updates
        val updatedHere = updates.downloadedUpdate() != null
        updates.cleanup(keep = null)
        // Only for updates this app installed itself, not for ones put on with a cable.
        if (updatedHere) notifyUpdated(context)
    }

    private fun notifyUpdated(context: Context) {
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        if (!nm.areNotificationsEnabled()) return
        if (nm.getNotificationChannel(CHANNEL_ID) == null) {
            nm.createNotificationChannel(NotificationChannel(CHANNEL_ID, tr("Обновявания", "Updates"), NotificationManager.IMPORTANCE_DEFAULT))
        }
        val open = PendingIntent.getActivity(
            context, 0,
            Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val n = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(tr("Ритъм е обновен", "Ritam is updated"))
            .setContentText(tr("Версия ${BuildConfig.VERSION_NAME}. Докосни, за да отвориш.", "Version ${BuildConfig.VERSION_NAME}. Tap to open."))
            .setContentIntent(open)
            .setAutoCancel(true)
            .build()
        runCatching { nm.notify(NOTIFICATION_ID, n) }
    }

    private companion object {
        const val CHANNEL_ID = "updates"
        const val NOTIFICATION_ID = 7301
    }
}
