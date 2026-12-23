package bg.evolution.ritam.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Spacer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.unit.dp
import bg.evolution.ritam.sensors.RoutePoint
import bg.evolution.ritam.ui.theme.Accent
import bg.evolution.ritam.ui.theme.LocalRitam
import kotlin.math.PI
import kotlin.math.cos

/**
 * The route, from the green start dot to the end. With [animate] it draws itself the way it was
 * run; without it (the live map) it simply grows with every new point.
 */
@Composable
fun RouteCanvas(route: List<RoutePoint>, accent: Accent, modifier: Modifier = Modifier, animate: Boolean = true) {
    val c = LocalRitam.current
    val still = LocalInspectionMode.current || !animate
    val progress = remember { Animatable(if (still) 1f else 0f) }
    if (!still) LaunchedEffect(Unit) { progress.animateTo(1f, tween(2_000, easing = FastOutSlowInEasing)) }
    if (route.isEmpty()) return
    Spacer(
        modifier.drawWithCache {
            // Metres-like units: a degree of longitude is shorter than one of latitude.
            val k = cos(route.sumOf { it.lat } / route.size * PI / 180)
            val minX = route.minOf { it.lon } * k
            val minY = -route.maxOf { it.lat }
            val spanX = (route.maxOf { it.lon } * k - minX).coerceAtLeast(1e-9)
            val spanY = (-route.minOf { it.lat } - minY).coerceAtLeast(1e-9)
            val pad = 22.dp.toPx()
            val scale = minOf((size.width - pad * 2) / spanX, (size.height - pad * 2) / spanY)
            val ox = (size.width - spanX * scale) / 2
            val oy = (size.height - spanY * scale) / 2
            fun pt(p: RoutePoint) = Offset((ox + (p.lon * k - minX) * scale).toFloat(), (oy + (-p.lat - minY) * scale).toFloat())
            val first = pt(route.first())
            val last = pt(route.last())

            // One piece for each stretch between pauses.
            val pieces = ArrayList<Path>()
            var segment = Int.MIN_VALUE
            for (p in route) {
                val at = pt(p)
                if (p.segment != segment) {
                    segment = p.segment
                    pieces += Path().apply { moveTo(at.x, at.y) }
                } else pieces.last().lineTo(at.x, at.y)
            }
            val measures = pieces.map { PathMeasure().apply { setPath(it, false) } }
            val total = measures.sumOf { it.length.toDouble() }.toFloat()

            // A faint grid, like a map.
            val grid = Path()
            val step = 28.dp.toPx()
            var gx = 0f
            while (gx < size.width) { grid.moveTo(gx, 0f); grid.lineTo(gx, size.height); gx += step }
            var gy = 0f
            while (gy < size.height) { grid.moveTo(0f, gy); grid.lineTo(size.width, gy); gy += step }

            val brush = if ((last - first).getDistance() > 1f) {
                Brush.linearGradient(listOf(accent.deep, accent.main, accent.glow), first, last)
            } else Brush.linearGradient(listOf(accent.main, accent.glow))
            val halo = Stroke(14.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
            val line = Stroke(5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
            val gridLine = Stroke(1f)
            val part = Path()

            onDrawBehind {
                drawPath(grid, c.text.copy(alpha = 0.05f), style = gridLine)
                val f = progress.value
                var end = last
                if (f >= 1f) {
                    pieces.forEach { drawPath(it, accent.main.copy(alpha = 0.18f), style = halo) }
                    pieces.forEach { drawPath(it, brush, style = line) }
                } else {
                    var left = total * f
                    end = first
                    part.rewind()
                    for (m in measures) {
                        if (left <= 0f) break
                        val upTo = minOf(left, m.length)
                        m.getSegment(0f, upTo, part, true)
                        if (m.length > 0f) end = m.getPosition(upTo)
                        left -= m.length
                    }
                    drawPath(part, accent.main.copy(alpha = 0.18f), style = halo)
                    drawPath(part, brush, style = line)
                }
                drawCircle(Color(0xFF34D399), 7.dp.toPx(), first)
                drawCircle(Color.White, 3.dp.toPx(), first)
                drawCircle(accent.main, 8.dp.toPx(), end)
                drawCircle(Color.White, 3.5.dp.toPx(), end)
            }
        },
    )
}
