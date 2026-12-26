package bg.evolution.ritam.ui.home

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import bg.evolution.ritam.core.ActivityType
import bg.evolution.ritam.core.Fmt
import bg.evolution.ritam.core.tr
import bg.evolution.ritam.data.Best
import bg.evolution.ritam.data.WorkoutEntity
import bg.evolution.ritam.ui.components.FitText
import bg.evolution.ritam.ui.components.LivingClock
import bg.evolution.ritam.ui.components.activityIcon
import bg.evolution.ritam.ui.theme.LocalRitam
import bg.evolution.ritam.ui.theme.accentOf
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/** The outline of an activity's shape: a circle with [lobes] waves of [depth] of its radius. */
private class Petals(val lobes: Int, val depth: Float)

private fun petals(type: ActivityType) = when (type) {
    ActivityType.RUN -> Petals(9, 0.052f)
    ActivityType.WALK -> Petals(4, 0.085f)
    // The teeth of a chainring.
    ActivityType.BIKE -> Petals(22, 0.034f)
    ActivityType.ROPE -> Petals(14, 0.040f)
    ActivityType.FREE -> Petals(2, 0.0f)
    ActivityType.BREATH -> Petals(6, 0.105f)
    ActivityType.BIO -> Petals(3, 0.090f)
}

/** Room for the title and the line under it, also with large letters. */
@Composable
internal fun titleHeight() = (78 * LocalDensity.current.fontScale.coerceAtLeast(1f)).dp

/**
 * The radius of the shape in a space of [width] by [height]. Its outermost petals reach 1.32 times
 * as far, so they stay inside even when a notice above leaves little room.
 */
private fun shapeRadius(width: Float, height: Float) = minOf(width * 0.36f, height * 0.378f)

/** The page between two activities the pager is on right now, read while drawing: 1.4 is on the way from 1 to 2. */
private val PagerState.position: Float get() = (currentPage + currentPageOffsetFraction).coerceIn(0f, (pageCount - 1).coerceAtLeast(0).toFloat())

/**
 * The chosen activity, one swipe away from the next. A single shape stays in the middle and turns
 * from one activity's outline and colours into the next one's as the pages go by.
 */
@Composable
internal fun Hero(pager: PagerState, best: Map<ActivityType, Best>?, clock: LivingClock, modifier: Modifier = Modifier) {
    val types = ActivityType.entries
    Box(modifier) {
        Column(Modifier.fillMaxSize()) {
            HeroShape(pager, clock, Modifier.fillMaxWidth().weight(1f))
            Spacer(Modifier.height(titleHeight()))
        }
        HorizontalPager(pager, Modifier.fillMaxSize(), beyondViewportPageCount = 1) { page ->
            HeroPage(types[page], best?.get(types[page])) { abs(pager.position - page) }
        }
    }
}

@Composable
private fun HeroShape(pager: PagerState, clock: LivingClock, modifier: Modifier) {
    val types = ActivityType.entries
    val accents = remember { types.map(::accentOf) }
    val outlines = remember { types.map(::petals) }
    val dark = LocalRitam.current.dark
    Spacer(
        modifier.drawWithCache {
            val center = Offset(size.width / 2, size.height / 2)
            val r = shapeRadius(size.width, size.height)
            val path = Path()

            /** The outline at [pos] between two activities, turned by [turn] radians. */
            fun outline(pos: Float, radius: Float, turn: Float) {
                val a = pos.toInt().coerceIn(0, types.lastIndex)
                val b = (a + 1).coerceAtMost(types.lastIndex)
                val f = pos - a
                val from = outlines[a]
                val to = outlines[b]
                path.rewind()
                for (i in 0 until STEPS) {
                    val t = i * TURN / STEPS
                    val rr = radius * (1f + from.depth * (1f - f) * cos(from.lobes * t) + to.depth * f * cos(to.lobes * t))
                    val x = center.x + rr * cos(t + turn)
                    val y = center.y + rr * sin(t + turn)
                    if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
                }
                path.close()
            }

            onDrawBehind {
                val pos = pager.position
                val a = pos.toInt().coerceIn(0, types.lastIndex)
                val b = (a + 1).coerceAtMost(types.lastIndex)
                val f = pos - a
                val main = lerp(accents[a].main, accents[b].main, f)
                val deep = lerp(accents[a].deep, accents[b].deep, f)
                val glow = lerp(accents[a].glow, accents[b].glow, f)
                // It turns by itself for a while, and with the finger.
                val turn = clock.time * 0.10f + pos * 0.9f
                val breathe = 1f + 0.018f * sin(clock.time * 1.1f)

                drawCircle(
                    Brush.radialGradient(listOf(main.copy(alpha = if (dark) 0.34f else 0.26f), main.copy(alpha = 0f)), center, r * 1.75f),
                    r * 1.75f, center,
                )
                outline(pos, r * 1.17f * (2f - breathe), -turn * 0.7f)
                drawPath(path, main.copy(alpha = 0.16f))
                outline(pos, r * breathe, turn)
                drawPath(path, Brush.linearGradient(listOf(glow, main, deep), Offset(center.x - r * 0.7f, center.y - r), Offset(center.x + r * 0.7f, center.y + r)))
                // Light from the upper left.
                drawPath(path, Brush.radialGradient(listOf(Color.White.copy(alpha = 0.26f), Color.Transparent), Offset(center.x - r * 0.45f, center.y - r * 0.6f), r * 1.15f))
            }
        },
    )
}

private const val TURN = (2 * PI).toFloat()
private const val STEPS = 180

@Composable
private fun HeroPage(type: ActivityType, best: Best?, distance: () -> Float) {
    val c = LocalRitam.current
    Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
            Icon(
                activityIcon(type), null, tint = Color.White,
                modifier = Modifier
                    // As large as the shape it is on leaves room for.
                    .layout { measurable, constraints ->
                        val side = (shapeRadius(constraints.maxWidth.toFloat(), constraints.maxHeight.toFloat()) * 1.02f).toInt()
                        val p = measurable.measure(androidx.compose.ui.unit.Constraints.fixed(side, side))
                        layout(side, side) { p.place(0, 0) }
                    }
                    .graphicsLayer {
                        val d = distance().coerceIn(0f, 1f)
                        val s = 1f - 0.45f * d
                        scaleX = s; scaleY = s
                        alpha = (1f - 1.6f * d).coerceIn(0f, 1f)
                    },
            )
        }
        Column(
            Modifier.fillMaxWidth().height(titleHeight()).padding(horizontal = 24.dp).graphicsLayer { alpha = (1f - 1.5f * distance()).coerceIn(0f, 1f) },
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            FitText(type.title, MaterialTheme.typography.displaySmall, c.text)
            FitText(resultLine(type, best, c.text), MaterialTheme.typography.bodyMedium, c.muted)
        }
    }
}

/** "Последно 5,03 км · Рекорд 6,52 км", or what the activity measures while there is nothing yet. */
private fun resultLine(type: ActivityType, best: Best?, strong: Color) = buildAnnotatedString {
    if (best == null) {
        append(type.subtitle)
        return@buildAnnotatedString
    }
    val bold = SpanStyle(color = strong, fontWeight = FontWeight.SemiBold)
    append(tr("Последно ", "Last "))
    withStyle(bold) { append(result(best.last)) }
    append(" · ")
    if (best.count > 1 && type != ActivityType.BREATH && type != ActivityType.BIO && best.top.id != best.last.id) {
        append(tr("рекорд ", "best "))
        withStyle(bold) { append(result(best.top)) }
    } else {
        append(Fmt.dayShort(best.last.startedAt).replaceFirstChar { it.lowercase() })
    }
}

private fun result(w: WorkoutEntity): String = when {
    w.activity.usesGps && w.distanceM >= 10 -> Fmt.distance(w.distanceM)
    w.jumps > 0 -> Fmt.int(w.jumps) + tr(" скока", " jumps")
    else -> Fmt.durationShort(w.activeMs)
}

/** All activities as small icons under the shape; the highlight slides along with the pages. */
@Composable
internal fun ActivityDock(pager: PagerState, modifier: Modifier = Modifier) {
    val c = LocalRitam.current
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current
    val types = ActivityType.entries
    val accents = remember { types.map(::accentOf) }
    val shape = RoundedCornerShape(24.dp)
    Row(
        modifier
            .fillMaxWidth()
            .height(56.dp)
            .clip(shape)
            .background(c.card.copy(alpha = if (c.dark) 0.62f else 0.85f))
            .border(1.dp, c.cardBorder, shape)
            .drawBehind {
                val pos = pager.position
                val a = pos.toInt().coerceIn(0, types.lastIndex)
                val b = (a + 1).coerceAtMost(types.lastIndex)
                val color = lerp(accents[a].main, accents[b].main, pos - a)
                val w = size.width / types.size
                val pad = 5.dp.toPx()
                drawRoundRect(color.copy(alpha = if (c.dark) 0.24f else 0.18f), Offset(w * pos + pad, pad), Size(w - pad * 2, size.height - pad * 2), CornerRadius(19.dp.toPx()))
            },
    ) {
        types.forEachIndexed { i, t ->
            val on = pager.targetPage == i
            val tint by animateColorAsState(if (on) accents[i].ink(c.dark) else c.muted, tween(250), label = "dockTint")
            Box(
                Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .semantics { selected = on }
                    .clickable(remember { MutableInteractionSource() }, indication = null, role = Role.Tab) {
                        if (!on) haptic.performHapticFeedback(HapticFeedbackType.SegmentTick)
                        scope.launch { pager.animateScrollToPage(i, animationSpec = tween(450)) }
                    },
                contentAlignment = Alignment.Center,
            ) { Icon(activityIcon(t), t.title, tint = tint, modifier = Modifier.size(26.dp)) }
        }
    }
}
