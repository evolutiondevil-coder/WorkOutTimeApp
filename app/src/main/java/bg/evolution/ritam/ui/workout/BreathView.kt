package bg.evolution.ritam.ui.workout

import bg.evolution.ritam.ui.components.fixedSize
import bg.evolution.ritam.ui.components.FitText
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import bg.evolution.ritam.core.BreathPattern
import bg.evolution.ritam.core.BreathTechnique
import bg.evolution.ritam.core.DrainPart
import bg.evolution.ritam.core.Phase
import bg.evolution.ritam.core.PhaseKind
import bg.evolution.ritam.core.breathHow
import bg.evolution.ritam.core.breathTitle
import bg.evolution.ritam.core.tr
import bg.evolution.ritam.ui.theme.LocalRitam
import bg.evolution.ritam.ui.theme.NumberStyle
import bg.evolution.ritam.workout.LiveWorkout
import bg.evolution.ritam.workout.WorkoutStatus
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** The colour of each breath: in mint, holding full gold, out blue, holding empty lilac. */
fun breathColor(kind: PhaseKind): Color = when (kind) {
    PhaseKind.INHALE -> Color(0xFF4ADE9A)
    PhaseKind.HOLD_IN -> Color(0xFFFCD34D)
    PhaseKind.EXHALE, PhaseKind.CLEANSE -> Color(0xFF8FA8FF)
    PhaseKind.HOLD_OUT -> Color(0xFFC4B5FD)
    else -> Color(0xFF4ADE9A)
}

/** How full the lungs are before the first breath, while getting ready. */
private const val READY_LUNGS = 0.55f

/**
 * How full the lungs are during [phase] at [active] on the exercise clock, from 0 (empty) to 1
 * (full): rising while breathing in, still while holding, falling while breathing out. With
 * autogenic drainage they fill only as far as the part says. Eased in
 * and out, the way a calm breath starts and ends slowly.
 */
fun lungs(phase: Phase, active: Long): Float {
    val f = ((active - phase.startMs).toFloat() / phase.durationMs).coerceIn(0f, 1f)
    val eased = (1f - cos(PI.toFloat() * f)) / 2f
    val full = phase.part?.fill ?: 1f
    return when (phase.kind) {
        PhaseKind.INHALE -> full * eased
        PhaseKind.HOLD_IN -> full
        PhaseKind.EXHALE -> full * (1f - eased)
        PhaseKind.CLEANSE -> READY_LUNGS * (1f - eased)
        PhaseKind.HOLD_OUT -> 0f
        else -> READY_LUNGS
    }
}

/**
 * The breathing exercise: a ball that fills and empties with the breath, inside a track with one
 * stretch per breath of the cycle (a square for box breathing), and a dot going round it. The
 * middle says what to do now and for how many more seconds.
 *
 * The ball, the track and the dot read the clock only while drawing; the words change with the
 * breath and the number once a second.
 */
@Composable
fun BreathView(live: LiveWorkout, ticker: State<Long>, onSkipCountdown: () -> Unit, modifier: Modifier = Modifier) {
    val c = LocalRitam.current
    val b = live.breath ?: return
    val counting = live.status == WorkoutStatus.COUNTDOWN
    val phase = live.currentPhase?.takeIf { !counting }
    val kind = phase?.kind ?: PhaseKind.INHALE
    val color by animateColorAsState(breathColor(kind), tween(700), label = "breathColor")
    // The breaths of the cycle under way, for the track; before the first one, the first cycle's.
    val cycle = (phase?.round ?: 1).coerceAtLeast(1)
    val cyclePhases = remember(live.phases, cycle) { live.phases.filter { it.round == cycle } }
    val box = b.technique == BreathTechnique.BOX
    // Holding the breath: the ball breathes ever so slightly, so the screen doesn't look frozen.
    val holding = live.status == WorkoutStatus.RUNNING && (kind == PhaseKind.HOLD_IN || kind == PhaseKind.HOLD_OUT)
    val trackBase = c.text.copy(alpha = 0.08f)
    val rewind = rememberRewind(live)

    BoxWithConstraints(modifier, contentAlignment = Alignment.Center) {
        val ball = minOf(maxWidth, maxHeight).value
        Spacer(
            Modifier.fillMaxSize().drawWithCache {
                val stroke = 10.dp.toPx()
                val side = size.minDimension
                val center = Offset(size.width / 2, size.height / 2)
                val track = if (box) boxTrack(center, side * 0.84f, side * 0.84f * 0.2f) else circleTrack(center, side * 0.44f)
                val measure = PathMeasure().apply { setPath(track, false) }
                val length = measure.length
                val line = Stroke(stroke, cap = StrokeCap.Round)
                val inner = if (box) side * 0.84f / 2f - stroke * 2 else side * 0.44f - stroke * 2

                // One stretch per breath of the cycle, as long as the breath.
                val cycleStart = cyclePhases.firstOrNull()?.startMs ?: 0L
                val cycleMs = cyclePhases.sumOf { it.durationMs }.coerceAtLeast(1)
                val gap = if (cyclePhases.size > 1) 6.dp.toPx() else 0f
                val stretches = cyclePhases.map { p ->
                    val from = (p.startMs - cycleStart).toFloat() / cycleMs * length + gap / 2
                    val to = (p.endMs - cycleStart).toFloat() / cycleMs * length - gap / 2
                    val whole = Path().also { if (to - from > 0.5f) measure.getSegment(from, to, it, true) }
                    Stretch(from, to, whole, breathColor(p.kind))
                }
                val part = Path()

                onDrawBehind {
                    val now = ticker.value
                    val active = live.activeMs(now)
                    val pos = if (phase != null && phase.round > 0) ((active - cycleStart).toFloat() / cycleMs).coerceIn(0f, 1f) * length else 0f
                    drawPath(track, trackBase, style = line)
                    for (s in stretches) {
                        when {
                            // Done ones are lit whole, the one under way as far as the dot.
                            pos >= s.to -> drawPath(s.path, s.color, style = line)
                            else -> {
                                drawPath(s.path, s.color.copy(alpha = 0.28f), style = line)
                                if (pos > s.from + 0.5f) {
                                    part.rewind()
                                    measure.getSegment(s.from, pos, part, true)
                                    drawPath(part, s.color, style = line)
                                }
                            }
                        }
                    }

                    // The ball. Its glow stays inside the track, even with the lungs full.
                    val shimmer = if (holding) 0.012f * sin(now / 380.0).toFloat() else 0f
                    val full = if (phase == null) {
                        // After a reset the ball goes back to how it waits.
                        val before = rewind.from?.let { from -> from.currentPhase?.let { lungs(it, from.accumulatedMs) } } ?: READY_LUNGS
                        READY_LUNGS + (before - READY_LUNGS) * rewind.left
                    } else lungs(phase, active)
                    val r = inner * (0.5f + 0.48f * (full + shimmer).coerceIn(0f, 1f))
                    drawCircle(color.copy(alpha = 0.10f), minOf(r * 1.22f, inner + stroke * 0.8f), center)
                    drawCircle(
                        Brush.radialGradient(listOf(color.copy(alpha = 0.95f), color.copy(alpha = 0.55f), color.copy(alpha = 0.18f)), center, r),
                        r, center,
                    )

                    // The dot that goes round.
                    if (phase != null && phase.round > 0) {
                        val at = measure.getPosition(pos.coerceIn(0.5f, length - 0.5f))
                        drawCircle(color.copy(alpha = 0.35f), stroke * 1.3f, at)
                        drawCircle(Color.White, stroke * 0.62f, at)
                    }
                }
            },
        )

        // What to do now.
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = if (counting) {
                Modifier.clip(RoundedCornerShape(32.dp)).clickable(remember { MutableInteractionSource() }, null, onClick = onSkipCountdown).padding(16.dp)
            } else Modifier,
        ) {
            val label = when {
                counting -> tr("Приготви се", "Get ready")
                live.ready -> resetLabel()
                live.status == WorkoutStatus.PAUSED -> tr("Пауза", "Paused")
                phase != null -> kind.breathTitle
                else -> ""
            }
            AnimatedContent(label, transitionSpec = { fadeIn(tween(350)) togetherWith fadeOut(tween(250)) }, label = "breathLabel") {
                FitText(
                    it.uppercase(), MaterialTheme.typography.titleMedium.copy(letterSpacing = 3.sp, fontWeight = FontWeight.ExtraBold), c.text,
                    Modifier.widthIn(max = (ball * 0.62f).dp), textAlign = TextAlign.Center,
                )
            }
            val seconds by remember(live) {
                derivedStateOf {
                    val now = ticker.value
                    when {
                        counting -> ((live.countdownEndsAt - now + 999) / 1000).coerceAtLeast(1)
                        phase != null -> ((phase.endMs - live.activeMs(now) + 999) / 1000).coerceAtLeast(1)
                        else -> null
                    }
                }
            }
            seconds?.let { left ->
                AnimatedContent(left, transitionSpec = { fadeIn(tween(220)) togetherWith fadeOut(tween(180)) }, label = "breathSeconds") {
                    // Part of the drawing: it grows with the ball, not with the letters.
                    val size = (ball * 0.27f).coerceIn(30f, 84f)
                    Text("$it", style = NumberStyle.copy(fontSize = fixedSize(size), lineHeight = fixedSize(size * 1.02f)), color = c.text)
                }
            }
            val sub = when {
                counting -> tr("Докосни за старт", "Tap to start")
                phase != null -> kind.breathHow(b.technique, phase.part)
                else -> null
            }
            if (sub != null) FitText(sub, MaterialTheme.typography.labelMedium, c.text.copy(alpha = 0.8f), Modifier.widthIn(max = (ball * 0.48f).dp), maxLines = 3, textAlign = TextAlign.Center)
        }
    }
}

/** One breath's part of the track. */
private class Stretch(val from: Float, val to: Float, val path: Path, val color: Color)

/** "1 цикъл", "4 цикъла". */
fun cyclesText(n: Int): String = if (n == 1) tr("1 цикъл", "1 cycle") else tr("$n цикъла", "$n cycles")

/** "4 цикъла", or for autogenic drainage "10 дишания". */
fun breathsText(b: BreathPattern): String =
    if (b.technique == BreathTechnique.DRAIN) tr("${b.rounds} дишания", "${b.rounds} breaths") else cyclesText(b.cycles)

/** "Цикъл 2 от 4 · остават 0:57", under the ball; with autogenic drainage "Малко въздух: 2 от 3 · остават 1:10". */
fun breathProgress(live: LiveWorkout, b: BreathPattern, active: Long): String {
    val phase = live.currentPhase
    val left = (b.totalSec * 1000L - active).coerceAtLeast(0)
    val leftText = bg.evolution.ritam.core.Fmt.countdown(left)
    return when {
        phase?.part != null -> {
            val part = phase.part
            // Its first breath in this series.
            val first = (phase.round - 1) / DrainPart.BREATHS * DrainPart.BREATHS + DrainPart.entries.take(part.ordinal).sumOf { it.breaths }
            val which = if (part.breaths > 1) tr(": ${phase.round - first} от ${part.breaths}", ": ${phase.round - first} of ${part.breaths}") else ""
            part.title + which + tr(" · остават $leftText", " · $leftText left")
        }
        phase == null || phase.round == 0 -> breathsText(b) + tr(" · общо $leftText", " · $leftText in all")
        else -> tr("Цикъл ${phase.round} от ${b.cycles} · остават $leftText", "Cycle ${phase.round} of ${b.cycles} · $leftText left")
    }
}

/** A circle from the top, clockwise. */
private fun circleTrack(center: Offset, radius: Float): Path = Path().apply {
    arcTo(Rect(center, radius), -90f, 359.99f, true)
}

/**
 * A rounded square that starts in the middle of its top-left corner and goes clockwise, so its
 * four quarters are its four sides: in along the top, hold down the right, out along the bottom,
 * hold up the left.
 */
private fun boxTrack(center: Offset, side: Float, radius: Float): Path {
    val l = center.x - side / 2
    val t = center.y - side / 2
    val r = center.x + side / 2
    val b = center.y + side / 2
    val d = radius * 2
    return Path().apply {
        arcTo(Rect(l, t, l + d, t + d), 225f, 45f, true)
        lineTo(r - radius, t)
        arcTo(Rect(r - d, t, r, t + d), 270f, 90f, false)
        lineTo(r, b - radius)
        arcTo(Rect(r - d, b - d, r, b), 0f, 90f, false)
        lineTo(l + radius, b)
        arcTo(Rect(l, b - d, l + d, b), 90f, 90f, false)
        lineTo(l, t + radius)
        arcTo(Rect(l, t, l + d, t + d), 180f, 45f, false)
    }
}
