package bg.evolution.ritam.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer

/** The ten digits and the colon in one style, measured once. */
private class Glyphs(measurer: TextMeasurer, style: TextStyle) {
    private val digits = Array(10) { measurer.measure(it.toString(), style, maxLines = 1, softWrap = false) }
    private val others = HashMap<Char, TextLayoutResult>()
    private val measure = { ch: Char -> measurer.measure(ch.toString(), style, maxLines = 1, softWrap = false) }

    val digitWidth: Float = digits.maxOf { it.size.width }.toFloat()
    val height: Float = digits[0].size.height.toFloat()
    val baseline: Float = digits[0].firstBaseline

    fun of(ch: Char): TextLayoutResult = if (ch in '0'..'9') digits[ch - '0'] else others.getOrPut(ch) { measure(ch) }
    fun width(ch: Char): Float = if (ch in '0'..'9') digitWidth else of(ch).size.width.toFloat()
    fun width(text: String): Float = text.sumOf { width(it).toDouble() }.toFloat()
}

/** "4:05", "1:02:03" for whole seconds, without the cost of a formatter: it runs while drawing. */
internal fun clockText(totalSec: Long): String {
    val s = totalSec.coerceAtLeast(0)
    val h = s / 3600
    val m = (s % 3600) / 60
    return buildString(8) {
        if (h > 0) {
            append(h).append(':')
            if (m < 10) append('0')
        }
        append(m).append(':')
        val sec = s % 60
        if (sec < 10) append('0')
        append(sec)
    }
}

/**
 * A clock whose digits roll like a mechanical counter. The roll is worked out from the time itself
 * and only drawn, so a running clock never rebuilds the screen around it.
 *
 * @param ms the time to show, read while drawing
 * @param down counts down: the time left, never "0:00" while some is left
 * @param rolling false for a clock that stands still (paused), so no digit stops halfway
 * @param tenths style and colour of the tenths after a running stopwatch, or null for none
 */
@Composable
fun RollingClock(
    ms: () -> Long,
    style: TextStyle,
    color: Color,
    modifier: Modifier = Modifier,
    down: Boolean = false,
    rolling: Boolean = true,
    tenths: Pair<TextStyle, Color>? = null,
) {
    val measurer = rememberTextMeasurer(cacheSize = 0)
    val density = LocalDensity.current
    val glyphs = remember(style, density) { Glyphs(measurer, style) }
    val small = tenths?.let { (st, _) -> remember(st, density) { Glyphs(measurer, st) } }
    val time by rememberUpdatedState(ms)
    fun seconds(): Long = time().coerceAtLeast(0).let { if (down) (it + 999) / 1000 else it / 1000 }
    // How many digits there are changes at ten minutes and at an hour, not every second.
    val slots by remember(down) { derivedStateOf { clockText(seconds()).length } }
    val width = remember(slots, glyphs, small) {
        // One colon in "12:34", two in "1:02:03".
        val colons = if (slots > 5) 2 else 1
        glyphs.digitWidth * (slots - colons) + glyphs.width(':') * colons + (small?.let { it.width('.') + it.digitWidth } ?: 0f)
    }
    val spoken = remember(down) { derivedStateOf { clockText(seconds()) } }
    val size = with(density) { Modifier.size(width.toDp(), glyphs.height.toDp()) }
    Canvas(modifier.then(size).clearAndSetSemantics { contentDescription = spoken.value }) {
        val t = time().coerceAtLeast(0)
        val sec = if (down) (t + 999) / 1000 else t / 1000
        val since = if (down) sec * 1000 - t else t - sec * 1000
        val text = clockText(sec)
        val before = if (!rolling || (!down && sec == 0L)) text else clockText(if (down) sec + 1 else sec - 1)
        val f = if (rolling) ease((since / ROLL_MS).coerceIn(0f, 1f)) else 1f
        var x = 0f
        text.forEachIndexed { i, ch ->
            val w = glyphs.width(ch)
            // Matched from the right, so "9:59" rolls into "10:00" digit by digit.
            val old = before.getOrNull(before.length - text.length + i)
            if (ch in '0'..'9' && old != ch && f < 1f) {
                roll(glyphs, old?.takeIf { it in '0'..'9' }, ch, x, w, f, if (down) -1 else 1, color)
            } else {
                glyph(glyphs, ch, x, w, 0f, color, 1f)
            }
            x += w
        }
        if (small != null && tenths != null) {
            // On the same line as the big digits.
            val y = glyphs.baseline - small.baseline
            glyph(small, '.', x, small.width('.'), y, tenths.second, 1f)
            glyph(small, '0' + ((t % 1000) / 100).toInt(), x + small.width('.'), small.digitWidth, y, tenths.second, 1f)
        }
    }
}

private const val ROLL_MS = 320f

private fun ease(f: Float): Float = 1f - (1f - f) * (1f - f) * (1f - f)

private fun DrawScope.glyph(g: Glyphs, ch: Char, x: Float, w: Float, y: Float, color: Color, alpha: Float) {
    val l = g.of(ch)
    drawText(l, color, Offset(x + (w - l.size.width) / 2f, y), alpha)
}

private fun DrawScope.roll(g: Glyphs, from: Char?, to: Char, x: Float, w: Float, f: Float, dir: Int, color: Color) {
    clipRect(x, 0f, x + w, g.height) {
        val h = g.height * 0.62f
        if (from != null) glyph(g, from, x, w, -h * f * dir, color, (1f - f * 1.4f).coerceIn(0f, 1f))
        glyph(g, to, x, w, h * (1f - f) * dir, color, (f * 1.4f).coerceIn(0f, 1f))
    }
}
