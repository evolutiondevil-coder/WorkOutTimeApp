package bg.evolution.ritam.ui

import android.Manifest
import android.app.Application
import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.test.core.app.ApplicationProvider
import bg.evolution.ritam.settle
import bg.evolution.ritam.AppGraph
import bg.evolution.ritam.core.ActivityType
import bg.evolution.ritam.core.Fmt
import bg.evolution.ritam.core.I18n
import bg.evolution.ritam.core.Lang
import bg.evolution.ritam.core.tr
import bg.evolution.ritam.data.WorkoutEntity
import bg.evolution.ritam.ui.theme.RitamTheme
import bg.evolution.ritam.workout.leaveForGood
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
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

    @org.junit.After fun settle() = graph.settle()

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
        // Past the week, the calories and the calendar.
        compose.waitForIdle()
        compose.onRoot().performTouchInput { swipeUp(bottom * 0.8f, bottom * 0.25f, 400) }
        compose.waitForIdle()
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
        picture("70-open-back")
        compose.onNodeWithText("Вчера", substring = true).assertIsDisplayed()
        compose.onNodeWithContentDescription("Назад").assertDoesNotExist()
    }

    /** Paused, a tap on the left button does nothing; held, it sets the stopwatch back to 0:00, ready to start again. */
    @Test fun holdingResetsTheStopwatchAndTheListChangesTheAnnouncements() {
        runBlocking { graph.settings.setLastActivity(ActivityType.FREE); graph.settings.markTipSeen("workout") }
        Shadows.shadowOf(ApplicationProvider.getApplicationContext<Application>()).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        graph.workout.start(ActivityType.FREE)
        graph.workout.skipCountdown()
        compose.mainClock.autoAdvance = false
        compose.setContent { RitamTheme { Box(Modifier.fillMaxSize()) { RitamRoot(graph) } } }
        fun pass(ms: Long) {
            shadowOf(Looper.getMainLooper()).idleFor(ms, java.util.concurrent.TimeUnit.MILLISECONDS)
            compose.mainClock.advanceTimeBy(ms)
        }
        try {
            pass(20_000)
            graph.voice.stop()
            pass(1_000)
            compose.onNodeWithText(tr("Съобщение на ${Fmt.timeStep(60)}", "")).performClick()
            pass(600)
            compose.onNodeWithText(Fmt.timeStep(30)).performClick()
            pass(600)
            compose.onNodeWithText(tr("Съобщение на ${Fmt.timeStep(30)}", "")).assertIsDisplayed()
            assertThat(graph.workout.state.value.timeEveryMs).isEqualTo(30_000)

            graph.workout.pause()
            graph.voice.stop()
            pass(600)
            val reset = compose.onNodeWithContentDescription("Нулирай", useUnmergedTree = true)
            reset.performTouchInput { down(center) }
            pass(300)
            reset.performTouchInput { up() }
            pass(600)
            assertThat(graph.workout.state.value.ready).isFalse()
            reset.performTouchInput { down(center) }
            pass(500)
            picture("97-reset-0")
            pass(450)
            for (i in 1..4) { compose.mainClock.advanceTimeBy(100); picture("97-reset-$i") }
            assertThat(graph.workout.state.value.ready).isTrue()
            // The finger is still down where "Start" is now, and lifting it doesn't start.
            compose.onNodeWithText("Старт").performTouchInput { up() }
            pass(1_000)
            assertThat(graph.workout.state.value.ready).isTrue()
            // The time so far is there, and there is no way out that loses it.
            compose.onNodeWithText("Общо време").assertIsDisplayed()
            compose.onNodeWithText(Fmt.clock(graph.workout.state.value.earlierMs)).assertIsDisplayed()
            compose.onNodeWithContentDescription("Изход", useUnmergedTree = true).assertDoesNotExist()
            picture("97-reset-done")
            compose.onNodeWithText("Старт").performClick()
            pass(100)
            assertThat(graph.workout.state.value.ready).isFalse()
            // Called off in the countdown, it waits again.
            compose.onNodeWithContentDescription("Отказ", useUnmergedTree = true).performClick()
            pass(600)
            assertThat(graph.workout.state.value.ready).isTrue()
            assertThat(graph.workout.state.value.earlierMs).isGreaterThan(0)
        } finally {
            graph.workout.leaveForGood()
        }
    }

    /** What to know before the bioenergetic exercises is told once, before the first series only. */
    @Test fun theWarningBeforeTheFirstSeriesComesOnce() {
        Shadows.shadowOf(ApplicationProvider.getApplicationContext<Application>()).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        runBlocking { graph.settings.setLastActivity(ActivityType.BIO) }
        compose.setContent { RitamTheme { Box(Modifier.fillMaxSize()) { RitamRoot(graph) } } }
        try {
            waitFor("Старт")
            compose.onNodeWithText("Старт").performClick()
            waitFor("Преди първия път")
            assertThat(graph.workout.inProgress).isFalse()
            compose.onNodeWithText("По-късно").performClick()
            compose.waitUntil(5_000) { compose.onAllNodesWithText("Преди първия път").fetchSemanticsNodes().isEmpty() }
            assertThat(graph.workout.inProgress).isFalse()

            compose.onNodeWithText("Старт").performClick()
            waitFor("Преди първия път")
            // From here on something always moves on the screen, so it is never idle.
            compose.mainClock.autoAdvance = false
            compose.onNodeWithText("Разбрах, започвам").performClick()
            fun soon(done: () -> Boolean) {
                for (i in 1..200) {
                    if (done()) return
                    compose.mainClock.advanceTimeBy(32)
                    shadowOf(Looper.getMainLooper()).idle()
                    Thread.sleep(10)
                }
                error("it never happened")
            }
            soon { graph.workout.inProgress }
            assertThat(graph.workout.state.value.activity).isEqualTo(ActivityType.BIO)
            soon { "bio" in graph.settings.current.tipsSeen }
            compose.mainClock.advanceTimeBy(1_500)
            assertThat(compose.onAllNodesWithText("Преди първия път").fetchSemanticsNodes()).isEmpty()
        } finally {
            graph.workout.leaveForGood()
        }
    }
}
