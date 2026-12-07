package bg.evolution.ritam.ui.brand

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Rect
import androidx.test.core.app.ApplicationProvider
import bg.evolution.ritam.core.IntroStyle
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * Renders every launch animation frame by frame into app/build/intro/<style>/, over the home
 * screen from [bg.evolution.ritam.ui.ScreenshotTest] when it has been rendered, so the
 * animations can be turned into preview videos and reviewed without a phone.
 *
 * Off by default because it is slow: run with the environment variable RITAM_INTRO=all, or one
 * style such as RITAM_INTRO=GLASS.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-xhdpi")
class IntroRenderTest {
    @Test
    fun frames() {
        val which = System.getenv("RITAM_INTRO").orEmpty()
        if (which.isEmpty()) return
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val painter = IntroPainter(context)
        val w = 822
        val h = 1782
        val home = File("build/screenshots/01-home-run.png").takeIf { it.exists() }?.let { BitmapFactory.decodeFile(it.path) }
        val fps = 30
        for (style in IntroStyle.entries) {
            if (style == IntroStyle.NONE || (which != "all" && which != style.name)) continue
            val dir = File("build/intro/${style.name.lowercase()}").apply { deleteRecursively(); mkdirs() }
            val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bmp)
            val frames = (style.durationMs * fps / 1000).toInt() + fps / 2
            for (i in 0..frames) {
                val ms = i * 1000L / fps
                if (home != null) canvas.drawBitmap(home, null, Rect(0, 0, w, h), null) else canvas.drawColor(Color.DKGRAY)
                painter.draw(canvas, w.toFloat(), h.toFloat(), style, ms)
                File(dir, "f%04d.png".format(i)).outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
            }
        }
    }
}
