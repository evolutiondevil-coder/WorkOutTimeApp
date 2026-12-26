package bg.evolution.ritam.ui

import android.content.Context
import android.content.Intent
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat
import bg.evolution.ritam.R
import bg.evolution.ritam.core.ActivityType

/** Press and hold the app's icon: start a workout without going through the home screen. */
object Shortcuts {
    private val icons = listOf(
        ActivityType.RUN to R.drawable.shortcut_run,
        ActivityType.BIKE to R.drawable.shortcut_bike,
        ActivityType.ROPE to R.drawable.shortcut_rope,
        ActivityType.BREATH to R.drawable.shortcut_breath,
        ActivityType.BIO to R.drawable.shortcut_bio,
        ActivityType.FREE to R.drawable.shortcut_free,
    )

    /** In the app's language, so it is called again when that changes. */
    fun update(context: Context) {
        // Some launchers take five and no more: the stopwatch is the one to do without.
        val all = icons.take(ShortcutManagerCompat.getMaxShortcutCountPerActivity(context).coerceAtLeast(1)).mapIndexed { i, (type, icon) ->
            ShortcutInfoCompat.Builder(context, "start-${type.name}")
                .setShortLabel(type.title)
                .setIcon(IconCompat.createWithResource(context, icon))
                .setRank(i)
                .setIntent(
                    Intent(context, MainActivity::class.java).setAction(Intent.ACTION_MAIN)
                        .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                        .putExtra(MainActivity.EXTRA_START, type.name),
                )
                .build()
        }
        // The launcher may refuse (too many changes in the background); the old ones stay then.
        runCatching { ShortcutManagerCompat.setDynamicShortcuts(context, all) }
    }
}
