package bg.evolution.ritam.ui

import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import bg.evolution.ritam.core.ActivityType
import bg.evolution.ritam.core.BioSeries
import bg.evolution.ritam.core.BioSession
import bg.evolution.ritam.core.PhaseKind
import bg.evolution.ritam.core.Pose
import bg.evolution.ritam.core.PoseStep
import bg.evolution.ritam.core.Side
import bg.evolution.ritam.core.ThemeMode
import bg.evolution.ritam.ui.components.Bodies
import bg.evolution.ritam.ui.components.Body
import bg.evolution.ritam.ui.components.BodyPicture
import bg.evolution.ritam.ui.components.FeetPicture
import bg.evolution.ritam.ui.components.PoseMotion
import bg.evolution.ritam.ui.theme.LocalRitam
import bg.evolution.ritam.ui.theme.RitamTheme
import bg.evolution.ritam.ui.theme.accentOf
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** All the drawings of the poses on one sheet, to look at them side by side. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "bg-w800dp-h1000dp-xhdpi")
class PoseSheetTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private fun sheet(name: String, theme: ThemeMode, rows: List<List<Pair<String, Body>>>, feet: Boolean = false) {
        compose.mainClock.autoAdvance = false
        compose.setContent {
            RitamTheme(theme) {
                val c = LocalRitam.current
                Column(Modifier.fillMaxSize().background(c.background)) {
                    rows.forEach { row ->
                        Row {
                            row.forEach { (label, body) ->
                                Box { BodyPicture(body, accentOf(ActivityType.BIO), Modifier.size(131.dp, 118.dp), 0.86f); Text(label, fontSize = 9.sp, color = c.muted) }
                            }
                        }
                    }
                    if (feet) Row { Pose.entries.forEach { FeetPicture(it, if (it == Pose.ONE_LEG) Side.LEFT else null, accentOf(ActivityType.BIO), Modifier.size(100.dp, 50.dp)) } }
                }
            }
        }
        compose.mainClock.advanceTimeBy(500)
        val root = compose.activity.window.decorView
        val bmp = Bitmap.createBitmap(root.width, root.height, Bitmap.Config.ARGB_8888)
        var copied = -1
        PixelCopy.request(compose.activity.window, bmp, { copied = it }, Handler(Looper.getMainLooper()))
        shadowOf(Looper.getMainLooper()).idle()
        check(copied == PixelCopy.SUCCESS)
        File("build/screenshots").apply { mkdirs() }.resolve("$name.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun steps(p: Pose, side: Side? = null) = Bodies.steps(p, side).mapIndexed { i, b -> "$p $i" to b }

    @Test fun steps() = sheet(
        "70-pose-steps", ThemeMode.DARK,
        Pose.entries.map { if (it == Pose.ONE_LEG) steps(it) + steps(it, Side.RIGHT) else steps(it) }, feet = false,
    )

    @Test fun light() = sheet("71-pose-light", ThemeMode.LIGHT, Pose.entries.map { "$it" to Bodies.held(it) }.chunked(4), feet = true)

    /** Moments of getting from one pose into the next, and of the moving ones. */
    @Test fun motion() {
        val s = BioSession(BioSeries.FULL, Pose.entries.map { PoseStep(it, 60) })
        fun strip(kind: PhaseKind, pose: Pose, vararg at: Int) = s.phases().first { it.kind == kind && it.pose == pose }.let { p ->
            at.map { "$pose $it" to Body(PoseMotion(s, p).at(it.toLong()).v.copyOf()) }
        }
        sheet(
            "72-pose-motion", ThemeMode.DARK,
            listOf(
                strip(PhaseKind.POSE_READY, Pose.BEND, 0, 900, 4_500, 6_500, 8_500, 10_500),
                strip(PhaseKind.POSE_READY, Pose.KICK, 0, 2_000, 5_000, 7_300, 8_200, 9_500),
                strip(PhaseKind.POSE_HOLD, Pose.KICK, 4_000, 4_150, 4_300, 4_600, 4_900, 5_200),
                strip(PhaseKind.POSE_HOLD, Pose.HIPS, 4_200, 5_250, 6_300, 7_350, 35_000, 36_000),
                strip(PhaseKind.POSE_HOLD, Pose.SHAKE, 4_000, 4_060, 4_120, 4_180, 4_240, 4_300),
                strip(PhaseKind.POSE_REST, Pose.LEGS_UP, 0, 1_000, 18_300, 20_300, 21_800, 24_000),
            ),
        )
    }
}
