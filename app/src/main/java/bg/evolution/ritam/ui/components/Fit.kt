package bg.evolution.ritam.ui.components

import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.text.modifiers.TextAutoSizeLayoutScope
import androidx.compose.material3.Text
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.Placeable
import androidx.compose.ui.layout.layoutId
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Text that always shows whole: where it doesn't fit, its letters get smaller, never cut off and
 * never broken in the middle of a word. For labels and numbers in a room of their own (a button, a
 * tile); paragraphs simply go on to the next line.
 *
 * @param smallest how small the letters may get, as a part of the size in [style]
 * @param widest what to choose the letters for, when [text] is still changing (counting up)
 */
@Composable
fun FitText(
    text: AnnotatedString, style: TextStyle, color: Color, modifier: Modifier = Modifier,
    maxLines: Int = 1, textAlign: TextAlign? = null, smallest: Float = 0.5f, widest: String? = null,
) {
    Text(
        text, modifier, color, style = style, textAlign = textAlign, maxLines = maxLines, softWrap = maxLines > 1, overflow = TextOverflow.Ellipsis,
        autoSize = remember(style.fontSize, smallest, widest) { FitLetters(style.fontSize.value, style.fontSize.value * smallest, widest) },
    )
}

@Composable
fun FitText(
    text: String, style: TextStyle, color: Color, modifier: Modifier = Modifier,
    maxLines: Int = 1, textAlign: TextAlign? = null, smallest: Float = 0.5f, widest: String? = null,
) = FitText(remember(text) { AnnotatedString(text) }, style, color, modifier, maxLines, textAlign, smallest, widest)

/** The largest letters between [min] and [max] sp that let the whole text in. */
private data class FitLetters(val max: Float, val min: Float, val widest: String?) : TextAutoSize {
    override fun TextAutoSizeLayoutScope.getFontSize(constraints: Constraints, text: AnnotatedString): TextUnit {
        val t = if (widest == null) text else AnnotatedString(widest)
        fun size(step: Int) = (min + (max - min) * step / STEPS).sp
        fun fits(step: Int) = performLayout(constraints, t, size(step)).showsWhole()
        // Nearly always it fits as it is.
        if (fits(STEPS)) return size(STEPS)
        var good = 0
        var bad = STEPS
        while (bad - good > 1) {
            val mid = (good + bad) / 2
            if (fits(mid)) good = mid else bad = mid
        }
        return size(good)
    }

    private fun TextLayoutResult.showsWhole(): Boolean {
        if (multiParagraph.didExceedMaxLines || multiParagraph.height > size.height + 1) return false
        val text = layoutInput.text.text
        for (i in 0 until lineCount) {
            if (isLineEllipsized(i) || getLineRight(i) - getLineLeft(i) > size.width + 1) return false
            val end = getLineEnd(i)
            if (i < lineCount - 1 && end in 1 until text.length && text[end - 1].isLetterOrDigit() && text[end].isLetterOrDigit()) return false
        }
        return true
    }

    private companion object {
        const val STEPS = 24
    }
}

/** A number and its unit on one line: the unit always shows, and the number takes the rest. */
@Composable
fun NumberWithUnit(
    value: String, unit: String?, style: TextStyle, color: Color, unitStyle: TextStyle, unitColor: Color,
    modifier: Modifier = Modifier, widest: String? = null,
) {
    Row(modifier) {
        FitText(value, style, color, Modifier.weight(1f, fill = false).alignByBaseline(), smallest = 0.4f, widest = widest)
        if (unit != null) Text(unit, style = unitStyle, color = unitColor, maxLines = 1, softWrap = false, modifier = Modifier.padding(start = 4.dp).alignByBaseline())
    }
}

/**
 * Follows the letter size chosen in the phone's settings only up to [most] times the normal one:
 * for places where the letters are large to begin with and there is no room to give them.
 */
@Composable
fun LimitedLetters(most: Float, content: @Composable () -> Unit) {
    val now = LocalDensity.current
    val limited = remember(now, most) { if (now.fontScale <= most) now else Density(now.density, most) }
    CompositionLocalProvider(LocalDensity provides limited, content = content)
}

/** A letter size in dp: for numbers that are part of a drawing and grow with it, not with the letters. */
@Composable
fun fixedSize(dp: Float): TextUnit = with(LocalDensity.current) { dp.dp.toSp() }

/** Marks the part of a [FillColumn] that takes what the others leave. */
val FillPart = Modifier.layoutId("fill")

/**
 * A column as tall as [height], with one part ([FillPart]) that takes the height the others leave,
 * but never less than [least]: then the column gets taller than [height], and scrolls.
 */
@Composable
fun FillColumn(height: Dp, least: Dp, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Layout(content, modifier) { parts, constraints ->
        val each = constraints.copy(minWidth = 0, minHeight = 0, maxHeight = Constraints.Infinity)
        val placed = arrayOfNulls<Placeable>(parts.size)
        var used = 0
        parts.forEachIndexed { i, p -> if (p.layoutId != "fill") placed[i] = p.measure(each).also { used += it.height } }
        val left = (height.roundToPx() - used).coerceAtLeast(least.roundToPx())
        parts.forEachIndexed { i, p -> if (p.layoutId == "fill") placed[i] = p.measure(Constraints.fixed(constraints.maxWidth, left)) }
        layout(constraints.maxWidth, placed.sumOf { it!!.height }) {
            var y = 0
            placed.forEach { it!!.placeRelative((constraints.maxWidth - it.width) / 2, y); y += it.height }
        }
    }
}
