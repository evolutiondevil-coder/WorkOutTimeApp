package bg.evolution.ritam.ui.brand

import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PathMeasure
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * How much of the logo is shown, for the launch animations. The defaults draw the whole logo.
 *
 * [line] is how much of the single stroke (ring, heartbeat, ring again) is drawn, [crown] the
 * stopwatch's buttons, [glow] the strength of the red heartbeat light, [shine] the position of a
 * light sweeping over the glass tile (0 or 1 = none) and [tile] the tile behind the stopwatch.
 */
data class LogoState(
    val line: Float = 1f,
    val crown: Float = 1f,
    val glow: Float = 1f,
    val shine: Float = 0f,
    val tile: Float = 1f,
    /** How far the top button is pushed in, 0..1 (the stopwatch "click"). */
    val press: Float = 0f,
)

/**
 * Ritam's logo: a glass stopwatch whose ring turns into a heartbeat, on a crimson-to-orange tile.
 *
 * One geometry, measured in units of the ring's radius, drawn with plain android.graphics so the
 * same code paints the logo in the app, in the launch animations and into the launcher icon.
 */
object LogoPainter {
    /** Width of the glass tube, in ring radii. */
    private const val W = 0.17f
    private const val LINE_Y = 0.035f

    /** Ring centre relative to the tile: the stopwatch sits as in the original artwork. */
    const val UNIT_PER_TILE = 0.318f
    const val CENTER_Y_IN_TILE = 0.535f

    /** The mark's extent around the ring centre, in ring radii (crown on top, button up right). */
    const val TOP = 1.39f
    const val BOTTOM = 1.09f

    private const val GLASS_EDGE = 0xF0F6F2F5.toInt()
    private const val GLASS_TOP = 0x8CFFFFFF.toInt()
    private const val GLASS_BOTTOM = 0x4DFFFFFF
    private const val NEON = 0xFFFF3348.toInt()
    private const val NEON_CORE = 0xFFFF5566.toInt()
    private const val SHADOW = 0xA03B0014.toInt()

    private class Geometry {
        val main = Path()
        var pulseStart = 0f
        var pulseEnd = 0f
        val crown = Path()
    }

    private val geometry: Geometry by lazy { build() }

    private fun build(): Geometry {
        val g = Geometry()
        val p = g.main
        val ring = RectF(-1f, -1f, 1f, 1f)
        // Upper ring: from the left, just above the heartbeat line, clockwise over the top.
        val startDeg = 181.5f
        val turnDeg = 349f
        p.arcTo(ring, startDeg, turnDeg - startDeg, true)
        val upper = PathMeasure(p, false).length
        // On the right the ring bends inwards into the line.
        val ta = Math.toRadians(turnDeg.toDouble())
        val ax = cos(ta).toFloat()
        val ay = sin(ta).toFloat()
        val tx = -sin(ta).toFloat()
        val ty = cos(ta).toFloat()
        val bx = 0.76f
        p.cubicTo(ax + 0.15f * tx, ay + 0.15f * ty, bx + 0.17f, LINE_Y, bx, LINE_Y)
        val beforeLine = PathMeasure(p, false).length
        // The heartbeat, read from right to left.
        p.lineTo(0.37f, LINE_Y)
        p.lineTo(0.185f, -0.19f)
        p.lineTo(0.0f, 0.455f)
        p.lineTo(-0.285f, -0.44f)
        p.lineTo(-0.47f, LINE_Y)
        val sx = -0.78f
        p.lineTo(sx, LINE_Y)
        val afterLine = PathMeasure(p, false).length
        // Out of the line on the left, down into the lower ring.
        val endTurn = 165f
        val ea = Math.toRadians(endTurn.toDouble())
        val ex = cos(ea).toFloat()
        val ey = sin(ea).toFloat()
        val ux = sin(ea).toFloat()
        val uy = -cos(ea).toFloat()
        p.cubicTo(sx - 0.16f, LINE_Y, ex - 0.14f * ux, ey - 0.14f * uy, ex, ey)
        // Lower ring, counter-clockwise, ending just under the bend on the right.
        p.arcTo(ring, endTurn, 10f - endTurn, false)
        g.pulseStart = (beforeLine + upper) / 2f
        g.pulseEnd = afterLine

        // The top button with its stem, and the side button up and to the right.
        g.crown.addRoundRect(RectF(-0.25f, -1.385f, 0.25f, -1.225f), 0.055f, 0.055f, Path.Direction.CW)
        g.crown.addRect(RectF(-0.085f, -1.226f, 0.085f, -1.083f), Path.Direction.CW)
        val side = Path().apply {
            addRoundRect(RectF(1.215f, -0.16f, 1.365f, 0.16f), 0.05f, 0.05f, Path.Direction.CW)
            addRect(RectF(1.083f, -0.06f, 1.216f, 0.06f), Path.Direction.CW)
            transform(Matrix().apply { setRotate(-45f) })
        }
        g.crown.addPath(side)
        return g
    }

    /** Draws the stopwatch with its ring centre at ([cx], [cy]) and a ring radius of [unit] px. */
    fun drawMark(canvas: Canvas, cx: Float, cy: Float, unit: Float, state: LogoState = LogoState(), mono: Int? = null) {
        val g = geometry
        val toPx = Matrix().apply { setScale(unit, unit); postTranslate(cx, cy) }
        val measure = PathMeasure(g.main, false)
        val total = measure.length
        val len = total * state.line.coerceIn(0f, 1f)
        val line = Path()
        if (len > 0f) measure.getSegment(0f, len, line, true)
        line.transform(toPx)
        val pulse = Path()
        val pe = min(g.pulseEnd, len)
        if (pe > g.pulseStart) measure.getSegment(g.pulseStart, pe, pulse, true)
        pulse.transform(toPx)
        val crownAmount = state.crown.coerceIn(0f, 1f)
        val crown = Path(g.crown).apply {
            // The buttons drop into place from above.
            val s = 0.6f + 0.4f * crownAmount
            transform(Matrix().apply { setScale(s, s, 0f, -1.1f); postTranslate(0f, -(1f - crownAmount) * 0.35f + state.press * 0.07f) })
            transform(toPx)
        }
        val w = W * unit

        if (mono != null) {
            canvas.drawPath(line, stroke(w, mono))
            if (crownAmount > 0f) canvas.drawPath(crown, fill(mono).apply { alpha = (255 * crownAmount).toInt() })
            return
        }

        // Soft shadow around the glass (not under it, or the glass turns grey).
        val sb = RectF(cx - unit * 1.8f, cy - unit * 1.8f, cx + unit * 1.8f, cy + unit * 1.6f)
        canvas.saveLayer(sb, null)
        canvas.save()
        canvas.translate(-0.012f * unit, 0.03f * unit)
        canvas.drawPath(line, stroke(w * 1.1f, SHADOW).apply { maskFilter = blur(w * 0.35f) })
        if (crownAmount > 0f) canvas.drawPath(crown, fill(withAlpha(SHADOW, crownAmount)).apply { maskFilter = blur(w * 0.3f) })
        canvas.restore()
        val cut = PorterDuffXfermode(PorterDuff.Mode.DST_OUT)
        canvas.drawPath(line, stroke(w, 0xFF000000.toInt()).apply { xfermode = cut })
        if (crownAmount > 0f) canvas.drawPath(crown, fill(0xFF000000.toInt()).apply { xfermode = cut })
        canvas.restore()

        // Red light of the heartbeat, spilling onto the tile.
        val glow = state.glow.coerceAtLeast(0f)
        if (glow > 0f && !pulse.isEmpty) {
            canvas.drawPath(pulse, stroke(w * 3.0f, OPAQUE).apply {
                shader = fade(cx, unit, 0.95f, withAlpha(NEON, 0.62f * min(glow, 1.5f)))
                maskFilter = blur(w * 1.3f)
            })
        }

        if (crownAmount > 0f) glassShape(canvas, crown, w, crownAmount)
        glassTube(canvas, line, w)
        if (glow > 0f && !pulse.isEmpty) {
            // The heartbeat glows red inside its glass, with a light core.
            val a = min(glow, 1f)
            canvas.drawPath(pulse, stroke(w * 0.74f, OPAQUE).apply { shader = fade(cx, unit, 0.82f, withAlpha(NEON, 0.92f * a)); maskFilter = blur(w * 0.06f) })
            canvas.drawPath(pulse, stroke(w * 0.5f, OPAQUE).apply { shader = fade(cx, unit, 0.82f, withAlpha(NEON_CORE, a)); maskFilter = blur(w * 0.12f) })
            canvas.drawPath(pulse, stroke(w * 0.17f, OPAQUE).apply { shader = fade(cx, unit, 0.82f, withAlpha(0xFFFFC2C8.toInt(), 0.75f * a)); maskFilter = blur(w * 0.07f) })
        }
    }

    /** A glass tube along [path]: bright edges and a see-through body lit from the top right. */
    private fun glassTube(canvas: Canvas, path: Path, w: Float) {
        if (path.isEmpty) return
        val b = RectF()
        path.computeBounds(b, true)
        b.inset(-w * 2, -w * 2)
        val edge = w * 0.09f
        canvas.saveLayer(b, null)
        canvas.drawPath(path, stroke(w, GLASS_EDGE))
        canvas.drawPath(path, stroke(w - 2 * edge, 0xFF000000.toInt()).apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.CLEAR) })
        canvas.drawPath(path, stroke(w - 2 * edge, 0xFFFFFFFF.toInt()).apply { shader = glassShader(b) })
        canvas.drawPath(path, stroke(w * 0.3f, 0x24FFFFFF).apply { maskFilter = blur(w * 0.12f) })
        canvas.restore()
    }

    private fun glassShape(canvas: Canvas, shape: Path, w: Float, alpha: Float) {
        val b = RectF()
        shape.computeBounds(b, true)
        b.inset(-w, -w)
        canvas.saveLayerAlpha(b, (255 * alpha).toInt())
        canvas.drawPath(shape, fill(0xFFFFFFFF.toInt()).apply {
            shader = LinearGradient(b.right, b.top, b.left, b.bottom, 0xC8FFFFFF.toInt(), 0x80FFFFFF.toInt(), Shader.TileMode.CLAMP)
        })
        canvas.drawPath(shape, stroke(w * 0.13f, GLASS_EDGE))
        canvas.restore()
    }

    /** [color] along the heartbeat, fading out towards both bends where the line turns into the ring. */
    private fun fade(cx: Float, unit: Float, reach: Float, color: Int): Shader = LinearGradient(
        cx - reach * unit, 0f, cx + reach * unit, 0f,
        intArrayOf(color and 0xFFFFFF, color, color, color and 0xFFFFFF), floatArrayOf(0f, 0.22f, 0.8f, 1f),
        Shader.TileMode.CLAMP,
    )

    private const val OPAQUE = 0xFF000000.toInt()

    private fun glassShader(b: RectF): Shader =
        LinearGradient(b.right, b.top, b.left, b.bottom, GLASS_TOP, GLASS_BOTTOM, Shader.TileMode.CLAMP)

    /** The tile's colours, filling [rect] edge to edge (the launcher icon's background layer). */
    fun drawBackground(canvas: Canvas, rect: RectF) {
        val w = rect.width()
        val h = rect.height()
        val base = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                rect.left, rect.bottom, rect.right, rect.top,
                intArrayOf(0xFF6E0224.toInt(), 0xFFB20634.toInt(), 0xFFE22D37.toInt(), 0xFFFC733E.toInt(), 0xFFFF8E50.toInt()),
                floatArrayOf(0f, 0.3f, 0.56f, 0.8f, 1f),
                Shader.TileMode.CLAMP,
            )
        }
        canvas.drawRect(rect, base)
        // Magenta from the bottom right, pink in the top left, warm light in the middle.
        canvas.drawRect(rect, radial(rect.left + w * 1.0f, rect.top + h * 0.9f, w * 0.58f, 0xE6E0247E.toInt()))
        canvas.drawRect(rect, radial(rect.left + w * 0.05f, rect.top + h * 0.05f, w * 0.38f, 0x70C82860))
        canvas.drawRect(rect, radial(rect.left + w * 0.5f, rect.top + h * 0.47f, w * 0.36f, 0x4CFF5030))
        canvas.drawRect(rect, radial(rect.left + w * 0.05f, rect.top + h * 1.0f, w * 0.5f, 0x804A0014.toInt()))
    }

    private fun radial(x: Float, y: Float, r: Float, color: Int) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        shader = RadialGradient(x, y, max(r, 1f), intArrayOf(color, color and 0x00FFFFFF), null, Shader.TileMode.CLAMP)
    }

    /**
     * The whole logo: glass tile with the stopwatch, in the square [rect]. The tile casts a soft red
     * glow, so leave room around it on a dark background.
     */
    fun drawTile(canvas: Canvas, rect: RectF, state: LogoState = LogoState()) {
        val size = rect.width()
        val t = state.tile.coerceIn(0f, 1f)
        val radius = size * 0.235f
        if (t > 0f) {
            val outer = RectF(rect).apply { inset(-size * 0.3f, -size * 0.3f) }
            canvas.saveLayerAlpha(outer, (255 * t).toInt())
            val glowPaint = fill(0x70FF2D55).apply { maskFilter = blur(size * 0.09f) }
            canvas.drawRoundRect(RectF(rect.left + size * 0.04f, rect.top + size * 0.09f, rect.right - size * 0.04f, rect.bottom + size * 0.03f), radius, radius, glowPaint)
            val shape = Path().apply { addRoundRect(rect, radius, radius, Path.Direction.CW) }
            canvas.save()
            canvas.clipPath(shape)
            drawBackground(canvas, rect)
            // Glass sheen: lighter towards the top.
            canvas.drawRect(rect, Paint().apply {
                shader = LinearGradient(0f, rect.top, 0f, rect.bottom, intArrayOf(0x10FFFFFF, 0x00FFFFFF, 0x10000000), floatArrayOf(0f, 0.45f, 1f), Shader.TileMode.CLAMP)
            })
            if (state.shine > 0f && state.shine < 1f) {
                val x = rect.left - size * 0.6f + size * 2.2f * state.shine
                canvas.drawRect(rect, Paint().apply {
                    shader = LinearGradient(x - size * 0.22f, rect.top, x + size * 0.22f, rect.bottom, intArrayOf(0x00FFFFFF, 0x3DFFFFFF, 0x00FFFFFF), null, Shader.TileMode.CLAMP)
                })
            }
            canvas.restore()
            // Glass rim: a bright outer line and a softer one just inside it.
            val band = size * 0.022f
            val rim = RectF(rect).apply { inset(band / 2, band / 2) }
            canvas.drawRoundRect(rim, radius - band / 2, radius - band / 2, stroke(band, 0x26FFFFFF).apply {
                shader = LinearGradient(rect.right, rect.top, rect.left, rect.bottom, 0x66FFFFFF, 0x1FFFFFFF, Shader.TileMode.CLAMP)
            })
            canvas.drawRoundRect(RectF(rect).apply { inset(size * 0.003f, size * 0.003f) }, radius, radius, stroke(size * 0.005f, 0x80FFFFFF.toInt()))
            val inner = band + size * 0.002f
            canvas.drawRoundRect(RectF(rect).apply { inset(inner, inner) }, radius - inner, radius - inner, stroke(size * 0.004f, 0x55FFFFFF))
            canvas.restore()
        }
        drawMark(canvas, rect.centerX(), rect.top + size * CENTER_Y_IN_TILE, size * UNIT_PER_TILE, state)
    }

    private fun stroke(width: Float, color: Int) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = width
        strokeJoin = Paint.Join.ROUND
        strokeCap = Paint.Cap.BUTT
        this.color = color
    }

    private fun fill(color: Int) = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL; this.color = color }

    private fun blur(radiusPx: Float) = BlurMaskFilter(max(radiusPx, 0.5f), BlurMaskFilter.Blur.NORMAL)

    private fun withAlpha(color: Int, a: Float): Int = (((color ushr 24) * a.coerceIn(0f, 1f)).toInt() shl 24) or (color and 0xFFFFFF)
}
