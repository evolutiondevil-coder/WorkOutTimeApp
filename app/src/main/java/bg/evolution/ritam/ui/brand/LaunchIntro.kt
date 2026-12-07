package bg.evolution.ritam.ui.brand

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import bg.evolution.ritam.core.IntroStyle
import bg.evolution.ritam.core.trPlain

/**
 * Plays the launch animation over the app, then calls [onFinished]. A tap skips ahead to the
 * moment the app opens. While it plays, touches don't reach the app behind it.
 */
@Composable
fun LaunchIntro(style: IntroStyle, onFinished: () -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val painter = remember { IntroPainter(context) }
    painter.wordmark = trPlain("Ритъм", "Ritam")
    val done by rememberUpdatedState(onFinished)
    var ms by remember { mutableLongStateOf(0L) }
    var skipTo by remember { mutableLongStateOf(-1L) }
    LaunchedEffect(style) {
        if (style == IntroStyle.NONE) { done(); return@LaunchedEffect }
        val start = withFrameMillis { it }
        var offset = 0L
        while (true) {
            val now = withFrameMillis { it } - start
            if (skipTo >= 0 && now + offset < skipTo) offset = skipTo - now
            ms = now + offset
            if (ms >= style.durationMs) break
        }
        done()
    }
    Canvas(
        modifier
            .fillMaxSize()
            .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
            .pointerInput(style) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false).consume()
                    if (skipTo < 0) skipTo = style.exitAtMs
                    do {
                        val event = awaitPointerEvent()
                        event.changes.forEach { it.consume() }
                    } while (event.changes.any { it.pressed })
                }
            },
    ) {
        drawIntoCanvas { painter.draw(it.nativeCanvas, size.width, size.height, style, ms) }
    }
}
