package bg.evolution.ritam.ui.components

import android.os.SystemClock
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.DirectionsRun
import androidx.compose.material.icons.automirrored.rounded.DirectionsWalk
import androidx.compose.material.icons.rounded.Air
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import bg.evolution.ritam.core.ActivityType
import bg.evolution.ritam.ui.theme.Accent
import bg.evolution.ritam.ui.theme.LocalRitam
import bg.evolution.ritam.ui.theme.NumberStyle
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** The current monotonic time, updated every frame while [active]; read it in draw code for smooth motion. */
@Composable
fun rememberTicker(active: Boolean = true): State<Long> {
    val state = remember { mutableLongStateOf(SystemClock.elapsedRealtime()) }
    LaunchedEffect(active) {
        if (active) while (true) withFrameMillis { state.longValue = SystemClock.elapsedRealtime() }
    }
    return state
}

/** Slowly drifting colour glows behind the content, in the colours of the current activity. */
@Composable
fun AuroraBackground(accent: Accent, modifier: Modifier = Modifier, intensity: Float = 1f) {
    val c = LocalRitam.current
    val main by animateColorAsState(accent.main, tween(900), label = "auroraMain")
    val deep by animateColorAsState(accent.deep, tween(900), label = "auroraDeep")
    val strength by animateFloatAsState(intensity, tween(700), label = "auroraIntensity")
    val t = rememberInfiniteTransition(label = "aurora")
    val phase by t.animateFloat(0f, (2 * PI).toFloat(), infiniteRepeatable(tween(18_000, easing = LinearEasing)), label = "auroraPhase")
    Canvas(modifier.fillMaxSize()) {
        drawRect(c.background)
        val w = size.width
        val h = size.height
        val a = (if (c.dark) 0.42f else 0.24f) * strength
        blob(Offset(w * (0.15f + 0.12f * cos(phase)), h * (0.06f + 0.04f * sin(phase))), w * 0.95f, main.copy(alpha = a))
        blob(Offset(w * (0.98f + 0.07f * sin(phase * 2)), h * (0.26f + 0.05f * cos(phase))), w * 0.75f, deep.copy(alpha = a * 0.8f))
        blob(Offset(w * (0.35f + 0.15f * sin(phase)), h * (1.02f + 0.03f * cos(phase * 2))), w * 0.85f, deep.copy(alpha = a * 0.45f))
    }
}

private fun DrawScope.blob(center: Offset, radius: Float, color: Color) {
    drawCircle(Brush.radialGradient(listOf(color, color.copy(alpha = 0f)), center, radius), radius, center)
}

/** A rounded card with a hairline border that lets the background glow through a little. */
@Composable
fun GlassCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    padding: PaddingValues = PaddingValues(18.dp),
    shape: RoundedCornerShape = RoundedCornerShape(24.dp),
    content: @Composable ColumnScope.() -> Unit,
) {
    val c = LocalRitam.current
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) 0.98f else 1f, spring(stiffness = Spring.StiffnessMediumLow), label = "cardPress")
    Column(
        modifier
            .scale(scale)
            .clip(shape)
            .background(c.card.copy(alpha = if (c.dark) 0.78f else 0.92f))
            .border(1.dp, c.cardBorder, shape)
            .then(if (onClick != null) Modifier.clickable(interaction, indication = null, onClick = onClick) else Modifier)
            .padding(padding),
        content = content,
    )
}

/**
 * Numbers whose digits roll like a mechanical counter when they change. Every digit sits in a
 * fixed-width slot, so the number never jitters sideways.
 */
@Composable
fun RollingNumber(text: String, style: TextStyle, modifier: Modifier = Modifier, color: Color = Color.Unspecified, countingUp: Boolean = true) {
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val digitWidth = remember(style) { with(density) { measurer.measure("0", style).size.width.toDp() } }
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        text.forEachIndexed { i, ch ->
            key(text.length - i) {
                if (ch.isDigit()) {
                    AnimatedContent(
                        targetState = ch,
                        transitionSpec = {
                            val dir = if (countingUp) 1 else -1
                            (slideInVertically(tween(320)) { it * dir } + fadeIn(tween(220))) togetherWith
                                (slideOutVertically(tween(320)) { -it * dir } + fadeOut(tween(180))) using SizeTransform(clip = true)
                        },
                        contentAlignment = Alignment.Center,
                        modifier = Modifier.width(digitWidth),
                        label = "digit",
                    ) { d -> Text(d.toString(), style = style, color = color, textAlign = TextAlign.Center, maxLines = 1, softWrap = false) }
                } else {
                    Text(ch.toString(), style = style, color = color, maxLines = 1, softWrap = false)
                }
            }
        }
    }
}

/** The big ring: track, minute ticks, a gradient arc with a soft glow and a bright knob at its end. */
@Composable
fun ProgressRing(progress: () -> Float, accent: Accent, modifier: Modifier = Modifier, stroke: Dp = 14.dp, ticks: Int = 60) {
    val c = LocalRitam.current
    val main by animateColorAsState(accent.main, tween(700), label = "ringMain")
    val deep by animateColorAsState(accent.deep, tween(700), label = "ringDeep")
    val glow by animateColorAsState(accent.glow, tween(700), label = "ringGlow")
    Canvas(modifier) {
        val sw = stroke.toPx()
        val inset = sw * 1.6f
        val d = size.minDimension - inset * 2
        val topLeft = Offset((size.width - d) / 2, (size.height - d) / 2)
        val arcSize = Size(d, d)
        val center = Offset(size.width / 2, size.height / 2)
        val r = d / 2
        // Minute ticks outside the track.
        val tickColor = c.faint.copy(alpha = 0.45f)
        for (i in 0 until ticks) {
            val ang = (i.toFloat() / ticks) * 2 * PI.toFloat() - PI.toFloat() / 2
            val long = i % 5 == 0
            val r1 = r + sw * 0.95f
            val r2 = r1 + if (long) sw * 0.55f else sw * 0.3f
            drawLine(
                tickColor,
                Offset(center.x + r1 * cos(ang), center.y + r1 * sin(ang)),
                Offset(center.x + r2 * cos(ang), center.y + r2 * sin(ang)),
                strokeWidth = if (long) 2.2f * density else 1.2f * density,
                cap = StrokeCap.Round,
            )
        }
        drawArc(c.text.copy(alpha = if (c.dark) 0.08f else 0.07f), 0f, 360f, false, topLeft, arcSize, style = Stroke(sw, cap = StrokeCap.Round))
        val p = progress().coerceIn(0f, 1f)
        val sweep = 360f * p
        if (sweep > 0.5f) {
            rotate(-90f, center) {
                val brush = Brush.sweepGradient(0f to deep, (p * 0.6f) to main, p to glow, 1f to glow, center = center)
                // Soft glow under the arc.
                for (k in 1..3) {
                    drawArc(main.copy(alpha = 0.07f), 0f, sweep, false, topLeft, arcSize, style = Stroke(sw + k * sw * 0.55f, cap = StrokeCap.Round))
                }
                drawArc(brush, 0f, sweep, false, topLeft, arcSize, style = Stroke(sw, cap = StrokeCap.Round))
            }
        }
        val ang = sweep / 360f * 2 * PI.toFloat() - PI.toFloat() / 2
        val knob = Offset(center.x + r * cos(ang), center.y + r * sin(ang))
        drawCircle(glow.copy(alpha = 0.35f), sw * 1.05f, knob)
        drawCircle(Color.White, sw * 0.42f, knob)
    }
}

/** A round button that shrinks a little when pressed. */
@Composable
fun RoundButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 64.dp,
    background: Brush,
    content: @Composable () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) 0.9f else 1f, spring(dampingRatio = 0.5f, stiffness = Spring.StiffnessMedium), label = "press")
    val haptic = LocalHapticFeedback.current
    Box(
        modifier
            .size(size)
            .scale(scale)
            .clip(CircleShape)
            .background(background)
            .clickable(interaction, indication = null) {
                haptic.performHapticFeedback(HapticFeedbackType.VirtualKey)
                onClick()
            },
        contentAlignment = Alignment.Center,
    ) { content() }
}

/** Press and hold to confirm (finishing a workout), with a ring that fills while holding. */
@Composable
fun HoldButton(
    onConfirm: () -> Unit,
    accent: Accent,
    modifier: Modifier = Modifier,
    size: Dp = 64.dp,
    holdMs: Int = 900,
    background: Brush,
    content: @Composable () -> Unit,
) {
    val progress = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current
    val scale by animateFloatAsState(if (progress.value > 0f) 0.92f else 1f, spring(dampingRatio = 0.55f), label = "holdScale")
    Box(
        modifier
            .size(size)
            .scale(scale)
            .pointerInput(Unit) {
                detectTapGestures(onPress = {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    val job = scope.launch {
                        progress.animateTo(1f, tween(holdMs, easing = LinearEasing))
                        haptic.performHapticFeedback(HapticFeedbackType.Confirm)
                        onConfirm()
                    }
                    tryAwaitRelease()
                    if (progress.value < 1f) {
                        job.cancel()
                        scope.launch { progress.animateTo(0f, tween(250)) }
                    } else {
                        scope.launch { progress.snapTo(0f) }
                    }
                })
            },
        contentAlignment = Alignment.Center,
    ) {
        Box(Modifier.fillMaxSize().clip(CircleShape).background(background), contentAlignment = Alignment.Center) { content() }
        Canvas(Modifier.fillMaxSize()) {
            val sw = 4.dp.toPx()
            if (progress.value > 0f) {
                drawArc(
                    accent.glow, -90f, 360f * progress.value, false,
                    Offset(sw / 2, sw / 2), Size(this.size.width - sw, this.size.height - sw),
                    style = Stroke(sw, cap = StrokeCap.Round),
                )
            }
        }
    }
}

/** A row of pill choices, scrollable when it doesn't fit; the selected pill glows in [accent]. */
@Composable
fun <T> ChoiceRow(options: List<T>, selected: T, label: (T) -> String, onSelect: (T) -> Unit, accent: Accent, modifier: Modifier = Modifier) {
    val c = LocalRitam.current
    val haptic = LocalHapticFeedback.current
    Row(modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEach { o ->
            val on = o == selected
            val bg by animateColorAsState(if (on) accent.main else c.text.copy(alpha = if (c.dark) 0.07f else 0.05f), tween(250), label = "chipBg")
            val fg by animateColorAsState(if (on) Color.White else c.text, tween(250), label = "chipFg")
            Box(
                Modifier
                    .clip(RoundedCornerShape(50))
                    .background(bg)
                    .clickable {
                        haptic.performHapticFeedback(HapticFeedbackType.SegmentTick)
                        onSelect(o)
                    }
                    .padding(horizontal = 15.dp, vertical = 9.dp),
            ) { Text(label(o), color = fg, style = MaterialTheme.typography.labelLarge, maxLines = 1) }
        }
    }
}

/** A segmented switch with a sliding highlight. */
@Composable
fun Segmented(options: List<String>, selected: Int, onSelect: (Int) -> Unit, accent: Accent, modifier: Modifier = Modifier) {
    val c = LocalRitam.current
    val haptic = LocalHapticFeedback.current
    BoxWithConstraints(
        modifier
            .fillMaxWidth()
            .height(46.dp)
            .clip(RoundedCornerShape(50))
            .background(c.text.copy(alpha = if (c.dark) 0.07f else 0.05f))
            .padding(4.dp),
    ) {
        val w = maxWidth / options.size
        val x by animateDpAsState(w * selected, spring(dampingRatio = 0.75f, stiffness = Spring.StiffnessMediumLow), label = "segX")
        Box(
            Modifier
                .offset(x = x)
                .width(w)
                .fillMaxHeight()
                .clip(RoundedCornerShape(50))
                .background(Brush.horizontalGradient(listOf(accent.main, accent.deep))),
        )
        Row(Modifier.fillMaxSize()) {
            options.forEachIndexed { i, label ->
                val fg by animateColorAsState(if (i == selected) Color.White else c.muted, tween(250), label = "segFg")
                Box(
                    Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(50))
                        .clickable {
                            haptic.performHapticFeedback(HapticFeedbackType.SegmentTick)
                            onSelect(i)
                        },
                    contentAlignment = Alignment.Center,
                ) { Text(label, color = fg, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis) }
            }
        }
    }
}

/** One number with its label, e.g. "ТЕМПО 5:12 /км". */
@Composable
fun StatTile(label: String, value: String, modifier: Modifier = Modifier, unit: String? = null, valueColor: Color = Color.Unspecified, big: Boolean = false) {
    val c = LocalRitam.current
    GlassCard(modifier, padding = PaddingValues(horizontal = 16.dp, vertical = 13.dp), shape = RoundedCornerShape(22.dp)) {
        Text(label.uppercase(), style = MaterialTheme.typography.labelSmall, color = c.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Spacer(Modifier.height(2.dp))
        Row(verticalAlignment = Alignment.Bottom) {
            Text(
                value,
                style = NumberStyle.copy(fontSize = if (big) 44.sp else 34.sp, lineHeight = if (big) 46.sp else 36.sp),
                color = if (valueColor == Color.Unspecified) c.text else valueColor,
                maxLines = 1,
            )
            if (unit != null) {
                Spacer(Modifier.width(4.dp))
                Text(unit, style = MaterialTheme.typography.labelMedium, color = c.muted, modifier = Modifier.padding(bottom = 6.dp), maxLines = 1)
            }
        }
    }
}

@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier) {
    Text(
        text.uppercase(),
        style = MaterialTheme.typography.labelMedium.copy(letterSpacing = 1.2.sp),
        color = LocalRitam.current.muted,
        modifier = modifier.padding(start = 6.dp, bottom = 10.dp, top = 6.dp),
    )
}

/** The activity's symbol in a small gradient bubble. */
@Composable
fun ActivityBadge(type: ActivityType, accent: Accent, modifier: Modifier = Modifier, size: Dp = 44.dp) {
    Box(
        modifier
            .size(size)
            .clip(RoundedCornerShape(size * 0.34f))
            .background(Brush.linearGradient(listOf(accent.main, accent.deep))),
        contentAlignment = Alignment.Center,
    ) {
        Icon(activityIcon(type), null, tint = Color.White, modifier = Modifier.size(size * 0.56f))
    }
}

fun activityIcon(type: ActivityType): ImageVector = when (type) {
    ActivityType.RUN -> Icons.AutoMirrored.Rounded.DirectionsRun
    ActivityType.WALK -> Icons.AutoMirrored.Rounded.DirectionsWalk
    ActivityType.ROPE -> JumpRopeIcon
    ActivityType.FREE -> Icons.Rounded.Timer
    ActivityType.BREATH -> Icons.Rounded.Air
}

/** A skipping rope: two handles and the rope swinging over them. */
val JumpRopeIcon: ImageVector by lazy {
    ImageVector.Builder("JumpRope", 24.dp, 24.dp, 24f, 24f).apply {
        path(stroke = SolidColor(Color.Black), strokeLineWidth = 1.7f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
            moveTo(5f, 14.5f)
            curveTo(5f, 1.5f, 19f, 1.5f, 19f, 14.5f)
        }
        path(stroke = SolidColor(Color.Black), strokeLineWidth = 3.2f, strokeLineCap = StrokeCap.Round) {
            moveTo(5f, 15.5f); lineTo(5f, 21f)
            moveTo(19f, 15.5f); lineTo(19f, 21f)
        }
        path(fill = SolidColor(Color.Black)) {
            moveTo(12f, 13.2f)
            arcTo(1.9f, 1.9f, 0f, true, true, 11.99f, 13.2f)
            close()
        }
        path(stroke = SolidColor(Color.Black), strokeLineWidth = 1.8f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
            moveTo(12f, 15.2f); lineTo(12f, 19f)
            moveTo(9.6f, 16.4f); lineTo(12f, 17.2f); lineTo(14.4f, 16.4f)
            moveTo(10.4f, 22f); lineTo(12f, 19f); lineTo(13.6f, 22f)
        }
    }.build()
}

/** A gentle pulsing scale for things that invite a tap (the start button). */
@Composable
fun rememberPulse(enabled: Boolean = true): State<Float> {
    val t = rememberInfiniteTransition(label = "pulse")
    return t.animateFloat(0f, 1f, infiniteRepeatable(tween(2200, easing = LinearEasing)), label = "pulseT").let { anim ->
        if (enabled) anim else remember { androidx.compose.runtime.mutableFloatStateOf(0f) }
    }
}

/** Expanding glow rings behind a button. */
@Composable
fun PulseRings(accent: Accent, modifier: Modifier = Modifier) {
    val t by rememberPulse()
    Canvas(modifier) {
        val base = size.minDimension / 2
        for (k in 0..1) {
            val p = (t + k * 0.5f) % 1f
            drawCircle(accent.main.copy(alpha = 0.32f * (1f - p)), base * (0.72f + 0.42f * p))
        }
    }
}

/** A thin progress bar with rounded ends. */
@Composable
fun Bar(fraction: Float, accent: Accent, modifier: Modifier = Modifier, height: Dp = 8.dp) {
    val c = LocalRitam.current
    val f by animateFloatAsState(fraction.coerceIn(0f, 1f), tween(900), label = "bar")
    Box(modifier.height(height).clip(RoundedCornerShape(50)).background(c.text.copy(alpha = 0.07f))) {
        Box(
            Modifier
                .fillMaxHeight()
                .fillMaxWidth(f)
                .clip(RoundedCornerShape(50))
                .background(Brush.horizontalGradient(listOf(accent.deep, accent.main))),
        )
    }
}

/** Fades content in and up when it first appears, for a lively list. */
fun Modifier.appear(visible: Float): Modifier = graphicsLayer {
    alpha = visible
    translationY = (1f - visible) * 24.dp.toPx()
}
