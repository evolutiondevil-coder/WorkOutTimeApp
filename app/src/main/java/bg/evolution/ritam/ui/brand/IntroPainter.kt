package bg.evolution.ritam.ui.brand

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.SweepGradient
import android.graphics.Typeface
import android.graphics.BlurMaskFilter
import androidx.core.content.res.ResourcesCompat
import bg.evolution.ritam.R
import bg.evolution.ritam.core.IntroStyle
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin

/**
 * Draws the launch animation for one moment in time with plain android.graphics, so that the app
 * and the preview renders in the tests paint exactly the same frames.
 */
class IntroPainter(context: Context) {
    private val density = context.resources.displayMetrics.density
    private val font: Typeface = runCatching { ResourcesCompat.getFont(context, R.font.sofia_sans) }.getOrNull() ?: Typeface.DEFAULT_BOLD
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = font
        color = Color.WHITE
        fontVariationSettings = "'wght' 560"
        textAlign = Paint.Align.LEFT
    }

    /** The brand name under the logo. */
    var wordmark: String = "Ритъм"

    /**
     * Paints frame [ms] of [style] over the whole [w] × [h] canvas; what is left transparent shows
     * the app. [logoSize] overrides the tile's size (for small previews).
     */
    fun draw(canvas: Canvas, w: Float, h: Float, style: IntroStyle, ms: Long, logoSize: Float? = null) {
        if (style == IntroStyle.NONE || ms >= style.durationMs) return
        val t = ms.toFloat()
        val size = logoSize ?: min(w * 0.44f, 190f * density)
        val cx = w / 2f
        val cy = h * 0.43f
        val frame = Frame(canvas, w, h, cx, cy, size, t)
        canvas.saveLayer(0f, 0f, w, h, null)
        when (style) {
            IntroStyle.LINE -> frame.line()
            IntroStyle.HEARTBEAT -> frame.heartbeat()
            IntroStyle.STOPWATCH -> frame.stopwatch()
            IntroStyle.GLASS -> frame.glass()
            IntroStyle.NONE -> Unit
        }
        canvas.restore()
    }

    private inner class Frame(
        val c: Canvas,
        val w: Float,
        val h: Float,
        val cx: Float,
        val cy: Float,
        val size: Float,
        val t: Float,
    ) {
        /** As in the logo: the name about two thirds of the tile's width, a sixth of it below. */
        private val wordSize = size * 0.66f / measureAt(1f)
        private val wordY = cy + size * 0.5f + size * 0.17f + wordSize * 0.7f

        private fun measureAt(textSize: Float): Float {
            textPaint.textSize = textSize * 100f
            textPaint.letterSpacing = 0.01f
            return textPaint.measureText(wordmark) / 100f
        }

        // ---- variants ------------------------------------------------------------------------

        fun line() {
            val exit = seg(2_150f, 2_600f)
            background(glow = easeOut(seg(0f, 700f)), alpha = 1f - easeIn(exit))
            val glowIn = easeOut(seg(560f, 900f))
            val flash = bump(1_080f, 120f, 420f)
            val state = LogoState(
                line = easeInOut(seg(120f, 1_150f)),
                crown = easeOutBack(seg(950f, 1_380f)),
                glow = glowIn + 0.7f * flash,
                shine = seg(1_480f, 2_080f),
                tile = easeOut(seg(1_150f, 1_560f)),
            )
            val grow = 0.92f + 0.08f * easeOutBack(seg(1_150f, 1_600f))
            withLayer(1f - easeIn(exit)) {
                tile(state, scale = grow * (1f + 0.1f * easeIn(exit)))
                letters(start = 1_330f, step = 70f, alpha = 1f)
            }
        }

        fun heartbeat() {
            val exit = seg(1_950f, 2_500f)
            background(glow = easeOut(seg(0f, 500f)) * 0.8f + 0.5f * beats(), alpha = 1f)
            // The app opens as a circle growing out of the logo.
            if (exit > 0f) {
                val r = hypot(max(cx, w - cx), max(cy, h - cy)) * easeInOut(exit) * 1.05f
                c.drawCircle(cx, cy, r, Paint(Paint.ANTI_ALIAS_FLAG).apply { xfermode = CLEAR })
            }
            // Ripples leave the tile on the strong beats.
            for (beatAt in floatArrayOf(640f, 1_340f)) ripple(seg(beatAt, beatAt + 950f))
            val pop = easeOutBack(seg(0f, 520f), 2.2f)
            val scale = (0.5f + 0.5f * pop) * (1f + 0.065f * beats()) * (1f + 0.12f * easeIn(exit))
            val state = LogoState(glow = 0.75f + 0.9f * beats() + 0.25f * easeOut(seg(300f, 600f)), shine = seg(300f, 900f))
            withLayer(min(1f, seg(0f, 220f) * 1.5f) * (1f - easeIn(seg(1_950f, 2_250f)))) {
                tile(state, scale = scale)
                letters(start = 820f, step = 55f, alpha = 1f)
            }
        }

        fun stopwatch() {
            val exit = seg(2_400f, 2_900f)
            val fadeOut = 1f - easeIn(exit)
            val flash = bump(1_420f, 90f, 520f)
            background(glow = 0.5f * easeOut(seg(0f, 500f)) + 0.6f * flash, alpha = fadeOut)
            val sweep = easeInOut(seg(150f, 1_300f))
            withLayer(fadeOut) {
                ticks(sweep, fade = 1f - easeOut(seg(1_650f, 1_950f)))
                if (sweep > 0f && sweep < 1f) hand(sweep)
                val press = bump(1_330f, 70f, 220f)
                val state = LogoState(
                    line = sweep,
                    crown = 1f,
                    press = press,
                    glow = easeOut(seg(1_400f, 1_520f)) + 0.8f * flash,
                    shine = seg(1_500f, 2_100f),
                    tile = 1f,
                )
                val scale = (0.88f + 0.12f * easeOutBack(seg(0f, 500f))) * (1f - 0.04f * press) * (1f - 0.12f * easeIn(exit))
                withLayer(seg(0f, 260f)) { tile(state, scale = scale, dy = -size * 0.25f * easeIn(exit)) }
                letters(start = 1_720f, step = 55f, alpha = 1f)
            }
        }

        fun glass() {
            val exit = seg(2_200f, 2_700f)
            background(glow = 0.35f * easeOut(seg(0f, 600f)), alpha = 1f - easeIn(exit))
            aurora(easeOut(seg(0f, 800f)) * (1f - easeIn(exit)))
            val flip = seg(180f, 1_050f)
            val angle = -78f * (1f - easeOutBack(flip, 1.4f))
            val state = LogoState(glow = 1.25f * easeOut(seg(1_250f, 1_620f)), shine = seg(1_000f, 1_650f))
            val zoom = 1f + 1.7f * easeIn(exit)
            withLayer(min(1f, seg(180f, 520f)) * (1f - easeIn(seg(2_250f, 2_650f)))) {
                tile(state, scale = (0.94f + 0.06f * easeOut(flip)) * zoom, rotateX = angle)
            }
            withLayer(1f - easeIn(seg(2_200f, 2_450f))) {
                letters(start = 1_120f, step = 65f, alpha = 1f, tracking = 1f - easeOut(seg(1_120f, 1_900f)))
            }
        }

        // ---- pieces --------------------------------------------------------------------------

        /** Night background with a soft red light behind the logo. */
        private fun background(glow: Float, alpha: Float) {
            if (alpha <= 0f) return
            val a = (255 * alpha.coerceIn(0f, 1f)).toInt()
            c.drawRect(0f, 0f, w, h, Paint().apply { color = NIGHT; this.alpha = a })
            if (glow > 0f) {
                val r = size * 1.9f
                c.drawCircle(cx, cy, r, Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    shader = RadialGradient(cx, cy, r, intArrayOf(withAlpha(0xFFE0245A.toInt(), 0.42f * min(glow, 1.6f) * alpha), 0x00E0245A), null, Shader.TileMode.CLAMP)
                })
            }
        }

        private fun tile(state: LogoState, scale: Float, rotateX: Float = 0f, dy: Float = 0f) {
            c.save()
            c.translate(cx, cy + dy)
            if (rotateX != 0f) c.concat(tilt(rotateX, size * 3.2f, size / 2f))
            c.scale(scale, scale)
            val half = size / 2f
            LogoPainter.drawTile(c, RectF(-half, -half, half, half), state)
            c.restore()
        }

        /**
         * Perspective for a turn of [degrees] about the horizontal axis, seen from [distance] px:
         * the corners of a square of half-size [half] mapped to where they appear.
         */
        private fun tilt(degrees: Float, distance: Float, half: Float): Matrix {
            val a = degrees * PI.toFloat() / 180f
            fun project(x: Float, y: Float): Pair<Float, Float> {
                val z = y * sin(a)
                val k = distance / (distance + z)
                return x * k to y * cos(a) * k
            }
            val src = floatArrayOf(-half, -half, half, -half, half, half, -half, half)
            val dst = FloatArray(8)
            for (i in 0 until 4) {
                val (x, y) = project(src[2 * i], src[2 * i + 1])
                dst[2 * i] = x; dst[2 * i + 1] = y
            }
            return Matrix().apply { setPolyToPoly(src, 0, dst, 0, 4) }
        }

        /** The brand name, each letter rising into place [step] ms after the one before. */
        private fun letters(start: Float, step: Float, alpha: Float, tracking: Float = 0f) {
            if (alpha <= 0f) return
            val text = wordmark
            textPaint.textSize = wordSize
            textPaint.letterSpacing = 0.01f + 0.35f * tracking
            val total = textPaint.measureText(text)
            var x = cx - total / 2f
            val rise = 18f * density
            for (i in text.indices) {
                val ch = text.substring(i, i + 1)
                val p = easeOut(seg(start + i * step, start + i * step + 520f))
                val advance = textPaint.measureText(text, 0, i + 1) - textPaint.measureText(text, 0, i)
                if (p > 0f) {
                    textPaint.alpha = (255 * p * alpha).toInt()
                    c.drawText(ch, x, wordY + rise * (1f - p), textPaint)
                }
                x += advance
            }
        }

        /** Rounded-square outline of the tile growing outwards and fading. */
        private fun ripple(p: Float) {
            if (p <= 0f || p >= 1f) return
            val e = easeOut(p)
            val s = size * (1f + 0.9f * e)
            val rect = RectF(cx - s / 2, cy - s / 2, cx + s / 2, cy + s / 2)
            val r = s * 0.235f
            val a = (1f - p).pow(1.6f)
            val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = size * 0.05f
                color = withAlpha(0xFFFF3358.toInt(), 0.55f * a)
                maskFilter = BlurMaskFilter(size * 0.04f, BlurMaskFilter.Blur.NORMAL)
            }
            c.drawRoundRect(rect, r, r, glowPaint)
            c.drawRoundRect(rect, r, r, Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = size * 0.012f
                color = withAlpha(0xFFFFB3BE.toInt(), 0.8f * a)
            })
        }

        /** Sixty marks around the logo that light up as the second hand passes them. */
        private fun ticks(sweep: Float, fade: Float) {
            if (fade <= 0f) return
            val inner = size * 0.70f
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeCap = Paint.Cap.ROUND }
            for (i in 0 until 60) {
                val f = i / 60f
                val major = i % 5 == 0
                val a = (-90f + 360f * f) * PI.toFloat() / 180f
                val r0 = inner + (if (major) 0f else size * 0.025f)
                val r1 = inner + size * 0.075f
                val since = sweep - f
                val lit = if (since >= 0f) 0.4f + 0.6f * exp(-since * 9f) else 0.12f
                paint.strokeWidth = size * (if (major) 0.018f else 0.010f)
                paint.color = if (since >= 0f && since < 0.05f) withAlpha(0xFFFF6A7A.toInt(), lit * fade) else withAlpha(Color.WHITE, lit * fade * (if (major) 1f else 0.75f))
                c.drawLine(cx + cos(a) * r0, cy + sin(a) * r0, cx + cos(a) * r1, cy + sin(a) * r1, paint)
            }
        }

        /** The second hand: a red glow trailing behind a bright needle. */
        private fun hand(sweep: Float) {
            val deg = -90f + 360f * sweep
            val r = size * 0.84f
            c.saveLayer(cx - r, cy - r, cx + r, cy + r, null)
            c.save()
            c.rotate(deg, cx, cy)
            val trail = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = SweepGradient(cx, cy, intArrayOf(0x00FF2D55, 0x00FF2D55, withAlpha(0xFFFF2D55.toInt(), 0.45f)), floatArrayOf(0f, 0.82f, 1f))
            }
            c.drawCircle(cx, cy, r, trail)
            c.restore()
            // Cut the trail out of the tile's area so it only lights the ring of marks.
            c.drawCircle(cx, cy, size * 0.64f, Paint(Paint.ANTI_ALIAS_FLAG).apply { xfermode = CLEAR })
            c.restore()
            val a = deg * PI.toFloat() / 180f
            val needle = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                strokeWidth = size * 0.016f
                strokeCap = Paint.Cap.ROUND
                color = 0xFFFFD6DB.toInt()
                setShadowLayer(size * 0.04f, 0f, 0f, 0xFFFF2D55.toInt())
            }
            c.drawLine(cx + cos(a) * size * 0.66f, cy + sin(a) * size * 0.66f, cx + cos(a) * r, cy + sin(a) * r, needle)
        }

        /** Slow, blurred colour behind the glass: magenta, crimson and orange. */
        private fun aurora(alpha: Float) {
            if (alpha <= 0f) return
            val drift = t / 1000f
            blob(cx - size * (0.75f - 0.18f * drift), cy - size * 0.55f, size * 1.25f, 0xFFE0247E.toInt(), 0.55f * alpha)
            blob(cx + size * (0.8f - 0.15f * drift), cy + size * 0.2f, size * 1.15f, 0xFFFF7A3D.toInt(), 0.45f * alpha)
            blob(cx - size * 0.1f, cy + size * (0.95f - 0.12f * drift), size * 1.2f, 0xFFB20634.toInt(), 0.5f * alpha)
        }

        private fun blob(x: Float, y: Float, r: Float, color: Int, a: Float) {
            c.drawCircle(x, y, r, Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = RadialGradient(x, y, r, intArrayOf(withAlpha(color, a), withAlpha(color, a * 0.35f), color and 0xFFFFFF), floatArrayOf(0f, 0.55f, 1f), Shader.TileMode.CLAMP)
            })
        }

        /** Strength of the "lub-dub" heartbeat at this moment, 0..1. */
        private fun beats(): Float =
            max(max(bump(640f, 70f, 260f), 0.6f * bump(880f, 70f, 260f)), max(bump(1_340f, 70f, 260f), 0.6f * bump(1_580f, 70f, 260f)))

        private inline fun withLayer(alpha: Float, block: () -> Unit) {
            val a = alpha.coerceIn(0f, 1f)
            if (a <= 0f) return
            if (a >= 1f) { block(); return }
            c.saveLayerAlpha(0f, 0f, w, h, (255 * a).toInt())
            block()
            c.restore()
        }

        // ---- timing --------------------------------------------------------------------------

        /** Progress from 0 at [from] ms to 1 at [to] ms. */
        fun seg(from: Float, to: Float): Float = ((t - from) / (to - from)).coerceIn(0f, 1f)

        /** Quick rise over [rise] ms from [at], then a slower fall over [fall] ms. */
        fun bump(at: Float, rise: Float, fall: Float): Float = when {
            t < at -> 0f
            t < at + rise -> easeOut((t - at) / rise)
            else -> 1f - easeInOut(((t - at - rise) / fall).coerceIn(0f, 1f))
        }
    }

    companion object {
        private const val NIGHT = 0xFF0B0C10.toInt()
        private val CLEAR = PorterDuffXfermode(PorterDuff.Mode.CLEAR)

        fun easeOut(x: Float) = 1f - (1f - x).pow(3)
        fun easeIn(x: Float) = x * x * x
        fun easeInOut(x: Float) = if (x < 0.5f) 4f * x * x * x else 1f - (-2f * x + 2f).pow(3) / 2f
        fun easeOutBack(x: Float, s: Float = 1.70158f): Float {
            if (x <= 0f) return 0f
            val c3 = s + 1f
            return 1f + c3 * (x - 1f).pow(3) + s * (x - 1f).pow(2)
        }

        fun withAlpha(color: Int, a: Float): Int = (((color ushr 24) * a.coerceIn(0f, 1f)).toInt() shl 24) or (color and 0xFFFFFF)
    }
}
