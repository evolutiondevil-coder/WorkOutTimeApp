package bg.evolution.ritam.ui

import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import bg.evolution.ritam.AppGraph
import bg.evolution.ritam.core.ActivityType
import bg.evolution.ritam.core.I18n
import bg.evolution.ritam.core.Lang
import bg.evolution.ritam.data.WorkoutEntity
import bg.evolution.ritam.ui.theme.RitamTheme
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** A workout in the journal opens out of its card and goes back into it. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "bg-w411dp-h891dp-xhdpi")
class NavigationTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    private val graph by lazy { AppGraph.get(ApplicationProvider.getApplicationContext()) }

    @Before fun reset() {
        I18n.lang = Lang.BG
        runBlocking {
            graph.settings.resetAll(); graph.settings.dismissBatteryTip(); graph.settings.setOnboardingDone(true)
        }
        runBlocking(Dispatchers.IO) {
            graph.database.clearAllTables()
            val now = System.currentTimeMillis()
            graph.repository.insert(WorkoutEntity(activity = ActivityType.RUN, startedAt = now - 86_400_000, endedAt = now, activeMs = 1_515_000, distanceM = 5_030.0, kcal = 410, finished = true))
            graph.repository.insert(WorkoutEntity(activity = ActivityType.FREE, startedAt = now - 3 * 86_400_000, endedAt = now, activeMs = 1_260_000, finished = true))
        }
    }

    private fun picture(name: String) {
        val root = compose.activity.window.decorView
        val bmp = Bitmap.createBitmap(root.width, root.height, Bitmap.Config.ARGB_8888)
        PixelCopy.request(compose.activity.window, bmp, {}, Handler(Looper.getMainLooper()))
        shadowOf(Looper.getMainLooper()).idle()
        File("build/screenshots").apply { mkdirs() }.resolve("$name.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun waitFor(text: String) = compose.waitUntil(5_000) { compose.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() }

    @Test fun journalToWorkoutAndBack() {
        compose.setContent { RitamTheme { Box(Modifier.fillMaxSize()) { RitamRoot(graph) } } }
        compose.onNodeWithText("Дневник").performClick()
        waitFor("5,03 км")
        compose.mainClock.autoAdvance = false
        compose.onNodeWithText("Вчера", substring = true).performClick()
        repeat(4) { i ->
            compose.mainClock.advanceTimeBy(90)
            Thread.sleep(30); shadowOf(Looper.getMainLooper()).idle()
            picture("70-open-$i")
        }
        compose.mainClock.autoAdvance = true
        compose.onNodeWithText("Калории".uppercase()).assertIsDisplayed()
        picture("70-open-done")
        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
        compose.waitForIdle()
        assertThat(compose.onAllNodesWithText("Калории".uppercase()).fetchSemanticsNodes()).isEmpty()
        compose.onNodeWithText("Вчера", substring = true).assertIsDisplayed()
        compose.onNodeWithContentDescription("Назад").assertDoesNotExist()
    }
}
