package bg.evolution.ritam.watch

import android.app.Application
import android.content.ComponentName
import android.content.pm.PackageManager
import androidx.test.core.app.ApplicationProvider
import bg.evolution.ritam.ui.MainActivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** The one APK on a watch: the launcher's phone entry hands over to the watch screen. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class WatchLaunchTest {
    private val app: Application = ApplicationProvider.getApplicationContext()

    @Test fun onAWatchTheLauncherOpensTheWatchScreen() {
        shadowOf(app.packageManager).setSystemFeature(PackageManager.FEATURE_WATCH, true)
        assertTrue(WatchApp.isWatch(app))

        val activity = Robolectric.buildActivity(MainActivity::class.java).create().get()

        assertTrue(activity.isFinishing)
        val next = shadowOf(activity).nextStartedActivity
        assertEquals(WatchActivity::class.java.name, next.component?.className)
        val pm = app.packageManager
        assertEquals(
            PackageManager.COMPONENT_ENABLED_STATE_ENABLED,
            pm.getComponentEnabledSetting(ComponentName(app, "bg.evolution.ritam.watch.WatchLauncher")),
        )
        assertEquals(
            PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
            pm.getComponentEnabledSetting(ComponentName(app, MainActivity::class.java)),
        )
    }

    @Test fun onAPhoneNothingChanges() {
        shadowOf(app.packageManager).setSystemFeature(PackageManager.FEATURE_WATCH, false)
        assertFalse(WatchApp.isWatch(app))
        assertEquals(
            PackageManager.COMPONENT_ENABLED_STATE_DEFAULT,
            app.packageManager.getComponentEnabledSetting(ComponentName(app, "bg.evolution.ritam.watch.WatchLauncher")),
        )
    }
}
