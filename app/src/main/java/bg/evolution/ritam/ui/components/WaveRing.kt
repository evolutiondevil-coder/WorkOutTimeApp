package bg.evolution.ritam.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Spacer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Matrix
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import bg.evolution.ritam.ui.theme.Accent
import bg.evolution.ritam.ui.theme.LocalRitam
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

private const val TWO_PI = (2 * PI).toFloat()

/**
 * The big ring of a workout. What has passed is a wave that travels while the workout runs and
 * lies flat while it is paused; what is left is a quiet track. Everything that doesn't change from
 * frame to frame (ticks, track, wave, colours) is prepared once.
 *
 * @param progress 0..1, read while drawing
 * @param time milliseconds that drive the wave, read while drawing
 * @param alive the wave is up; false flattens it
 */
@Composable
fun WaveRing(progress: () -> Float, time: () -> Long, alive: Boolean, accent: Accent, modifier: Modifier = Modifier, stroke: Dp = 12.dp, ticks: Int = 60) {
    val c = LocalRitam.current
    val main by animateColorAsState(accent.main, tween(700), label = "ringMain")
    val deep by animateColorAsState(accent.deep, tween(700), label = "ringDeep")
    val glow by animateColorAsState(accent.glow, tween(700), label = "ringGlow")
    val amplitude by animateFloatAsState(if (alive) 1f else 0f, spring(dampingRatio = 0.7f, stiffness = 90f), label = "ringWave")
    Spacer(
        modifier.drawWithCache {
            val sw = stroke.toPx()
            val r = size.minDimension / 2 - sw * 2.1f
            val center = Offset(size.width / 2, size.height / 2)
            val topLeft = Offset(center.x - r, center.y - r)
            val box = Size(r * 2, r * 2)
            val hour = Path()
            val minute = Path()
            for (i in 0 until ticks) {
                val a = i.toFloat() / ticks * TWO_PI
                val long = i % 5 == 0
                val r1 = r + sw * 1.15f
                val r2 = r1 + if (long) sw * 0.55f else sw * 0.28f
                (if (long) hour else minute).apply {
                    moveTo(center.x + r1 * cos(a), center.y + r1 * sin(a))
                    lineTo(center.x + r2 * cos(a), center.y + r2 * sin(a))
                }
            }
            val tick = c.faint.copy(alpha = 0.45f)
            val track = c.text.copy(alpha = if (c.dark) 0.09f else 0.08f)
            val line = Stroke(sw, cap = StrokeCap.Round, join = StrokeJoin.Round)
            val halo = Stroke(sw * 2.1f, cap = StrokeCap.Round, join = StrokeJoin.Round)
            // A wave about every 46 dp, whatever the size of the ring.
            val lobes = (TWO_PI * r / 46.dp.toPx()).roundToInt().coerceAtLeast(8)
            val lobe = TWO_PI / lobes
            val wave = Path()
            val measure = PathMeasure()
            var waveFor = Float.NaN
            val lit = Path()
            val turn = Matrix()
            // The colours turn with the ring, so the gradient is prepared once too.
            val brush = Brush.sweepGradient(0f to deep, 0.35f to main, 0.9f to glow, 1f to deep, center = center)
            // The gap between what has passed and what is left.
            val gap = sw * 1.5f / r

            onDrawBehind {
                val amp = amplitude
                if (amp != waveFor) {
                    // One wave more at each end, so that the wave can travel under a fixed start.
                    waveFor = amp
                    wave.rewind()
                    val h = 3.2.dp.toPx() * amp
                    val steps = (lobes + 2) * 14
                    for (i in 0..steps) {
                        val a = -lobe + (TWO_PI + 2 * lobe) * i / steps
                        val rr = r + h * sin(a * lobes)
                        val x = center.x + rr * cos(a)
                        val y = center.y + rr * sin(a)
                        if (i == 0) wave.moveTo(x, y) else wave.lineTo(x, y)
                    }
                    measure.setPath(wave, false)
                }
                rotate(-90f, center) {
                    drawPath(hour, tick, style = Stroke(2.dp.toPx(), cap = StrokeCap.Round))
                    drawPath(minute, tick, style = Stroke(1.dp.toPx(), cap = StrokeCap.Round))

                    val sweep = progress().coerceIn(0f, 1f) * TWO_PI
                    val from = sweep + gap
                    val rest = TWO_PI - gap - from
                    if (rest > 0.01f) {
                        drawArc(track, from * DEG, rest * DEG, false, topLeft, box, style = line)
                    }
                    // Turning the prepared wave by a part of its length makes it travel; the piece
                    // that is shown starts that much earlier, so its ends stay in place.
                    val travel = (time() % WAVE_MS).toFloat() / WAVE_MS * lobe
                    val perRad = measure.length / (TWO_PI + 2 * lobe)
                    val start = (lobe - travel) * perRad
                    val end = (lobe - travel + sweep) * perRad
                    // The path turns, not the canvas: the colours must not travel with the wave.
                    turn.reset()
                    turn.translate(center.x, center.y)
                    turn.rotateZ(travel * DEG)
                    turn.translate(-center.x, -center.y)
                    if (sweep > 0.004f) {
                        lit.rewind()
                        measure.getSegment(start, end, lit, true)
                        lit.transform(turn)
                        drawPath(lit, main.copy(alpha = 0.16f), style = halo)
                        drawPath(lit, brush, style = line)
                    }
                    val knob = turn.map(measure.getPosition(end))
                    drawCircle(glow.copy(alpha = 0.35f), sw * 1.1f, knob)
                    drawCircle(Color.White, sw * 0.42f, knob)
                }
            }
        },
    )
}

private const val DEG = 180f / PI.toFloat()
private const val WAVE_MS = 1_800L
