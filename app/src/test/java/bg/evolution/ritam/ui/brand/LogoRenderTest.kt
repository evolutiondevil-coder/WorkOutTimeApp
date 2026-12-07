package bg.evolution.ritam.ui.brand

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.RectF
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** Renders the logo to build/logo for a look, next to the original artwork. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class LogoRenderTest {
    /** Ring radius in the 108 dp icon: the whole stopwatch stays inside the 66 dp safe zone. */
    private val UNIT_DP = 24f

    private val out = File("build/logo").apply { mkdirs() }

    private fun save(bmp: Bitmap, name: String) = File(out, name).outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }

    @Test fun tile() {
        val size = 1100
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        c.drawColor(0xFF141820.toInt())
        LogoPainter.drawTile(c, RectF(10f, 10f, 1090f, 1090f))
        save(bmp, "tile.png")
    }

    /**
     * The launcher icon's layers (108 dp, adaptive): background colours edge to edge, the stopwatch
     * inside the 66 dp safe zone, and a one-colour version for themed icons.
     */
    @Test fun launcherLayers() {
        val densities = mapOf("mdpi" to 1f, "hdpi" to 1.5f, "xhdpi" to 2f, "xxhdpi" to 3f, "xxxhdpi" to 4f)
        for ((name, d) in densities) {
            val px = (108 * d).toInt()
            val dir = File(out, "mipmap-$name").apply { mkdirs() }
            fun layer(file: String, draw: (Canvas) -> Unit) {
                val bmp = Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888)
                draw(Canvas(bmp))
                File(dir, file).outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
            }
            val unit = UNIT_DP * d
            val cx = px / 2f
            val cy = px / 2f + 0.15f * unit
            layer("ic_launcher_background.png") { LogoPainter.drawBackground(it, RectF(0f, 0f, px.toFloat(), px.toFloat())) }
            layer("ic_launcher_foreground.png") { LogoPainter.drawMark(it, cx, cy, unit) }
            layer("ic_launcher_monochrome.png") { LogoPainter.drawMark(it, cx, cy, unit, mono = 0xFFFFFFFF.toInt()) }
        }
        // How it looks on a launcher with a circle and a squircle mask.
        val px = 432
        val bmp = Bitmap.createBitmap(px * 2 + 40, px, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        c.drawColor(0xFF2A2F3A.toInt())
        for (i in 0..1) {
            c.save()
            c.translate(i * (px + 40f), 0f)
            val clip = android.graphics.Path()
            val inset = px * 18f / 108f
            if (i == 0) clip.addCircle(px / 2f, px / 2f, px / 2f - inset, android.graphics.Path.Direction.CW)
            else clip.addRoundRect(RectF(inset, inset, px - inset, px - inset), px * 0.17f, px * 0.17f, android.graphics.Path.Direction.CW)
            c.clipPath(clip)
            LogoPainter.drawBackground(c, RectF(0f, 0f, px.toFloat(), px.toFloat()))
            val unit = UNIT_DP * 4
            LogoPainter.drawMark(c, px / 2f, px / 2f + 0.15f * unit, unit)
            c.restore()
        }
        save(bmp, "launcher-preview.png")
    }
}
