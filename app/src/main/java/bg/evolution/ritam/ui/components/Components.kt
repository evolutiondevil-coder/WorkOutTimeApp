package bg.evolution.ritam.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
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
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.material.icons.automirrored.rounded.DirectionsBike
import androidx.compose.material.icons.automirrored.rounded.DirectionsRun
import androidx.compose.material.icons.automirrored.rounded.DirectionsWalk
import androidx.compose.material.icons.rounded.Air
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import bg.evolution.ritam.core.ActivityType
import bg.evolution.ritam.ui.theme.Accent
import bg.evolution.ritam.ui.theme.LocalRitam
import bg.evolution.ritam.ui.theme.NumberStyle
import kotlinx.coroutines.launch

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

/** A round button that shrinks a little when pressed. */
@Composable
fun RoundButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 64.dp,
    background: Brush,
    shape: Shape = CircleShape,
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
            .clip(shape)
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
    shape: Shape = CircleShape,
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
        Box(
            Modifier
                .fillMaxSize()
                .clip(shape)
                .background(background)
                // Fills from the bottom while it is held.
                .drawBehind {
                    val h = this.size.height * progress.value
                    if (h > 0f) drawRect(Brush.verticalGradient(listOf(accent.glow, accent.main)), Offset(0f, this.size.height - h), Size(this.size.width, h))
                },
            contentAlignment = Alignment.Center,
        ) { content() }
    }
}

/** A row of pill choices, scrollable when it doesn't fit; the selected pill glows in [accent]. */
@Composable
fun <T> ChoiceRow(options: List<T>, selected: T, label: (T) -> String, onSelect: (T) -> Unit, accent: Accent, modifier: Modifier = Modifier) {
    Row(modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEach { o -> ChoicePill(label(o), o == selected, { onSelect(o) }, accent) }
    }
}

/** The same choices on as many lines as they need, so that all of them are seen. */
@Composable
fun <T> ChoiceFlow(options: List<T>, selected: T, label: (T) -> String, onSelect: (T) -> Unit, accent: Accent, modifier: Modifier = Modifier) {
    FlowRow(modifier, horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEach { o -> ChoicePill(label(o), o == selected, { onSelect(o) }, accent) }
    }
}

@Composable
private fun ChoicePill(label: String, on: Boolean, onClick: () -> Unit, accent: Accent) {
    val c = LocalRitam.current
    val haptic = LocalHapticFeedback.current
    val bg by animateColorAsState(if (on) accent.main else c.text.copy(alpha = if (c.dark) 0.07f else 0.05f), tween(250), label = "chipBg")
    val fg by animateColorAsState(if (on) accent.on else c.text, tween(250), label = "chipFg")
    Box(
        Modifier
            .clip(RoundedCornerShape(50))
            .background(bg)
            .clickable {
                haptic.performHapticFeedback(HapticFeedbackType.SegmentTick)
                onClick()
            }
            .padding(horizontal = 15.dp, vertical = 9.dp),
    ) { Text(label, color = fg, style = MaterialTheme.typography.labelLarge, maxLines = 1) }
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
                val fg by animateColorAsState(if (i == selected) accent.on else c.muted, tween(250), label = "segFg")
                Box(
                    Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(50))
                        .clickable {
                            haptic.performHapticFeedback(HapticFeedbackType.SegmentTick)
                            onSelect(i)
                        }
                        .padding(horizontal = 5.dp),
                    contentAlignment = Alignment.Center,
                ) { FitText(label, MaterialTheme.typography.labelLarge, fg) }
            }
        }
    }
}

/** One number with its label, e.g. "ТЕМПО 5:12 /км". */
@Composable
fun StatTile(label: String, value: String, modifier: Modifier = Modifier, unit: String? = null) {
    val c = LocalRitam.current
    GlassCard(modifier, padding = PaddingValues(horizontal = 16.dp, vertical = 13.dp), shape = RoundedCornerShape(22.dp)) {
        FitText(label.uppercase(), MaterialTheme.typography.labelSmall, c.muted)
        Spacer(Modifier.height(2.dp))
        LimitedLetters(1.2f) {
            NumberWithUnit(value, unit, NumberStyle.copy(fontSize = 34.sp, lineHeight = 36.sp), c.text, MaterialTheme.typography.labelMedium, c.muted)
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
    ActivityType.BIKE -> Icons.AutoMirrored.Rounded.DirectionsBike
    ActivityType.ROPE -> JumpRopeIcon
    ActivityType.FREE -> Icons.Rounded.Timer
    ActivityType.BREATH -> Icons.Rounded.Air
    ActivityType.BIO -> BowIcon
}

/** Someone in the bow: arched back, hips forward, fists in the small of the back. */
val BowIcon: ImageVector by lazy {
    ImageVector.Builder("Bow", 24.dp, 24.dp, 24f, 24f).apply {
        path(fill = SolidColor(Color.Black)) {
            moveTo(7.6f, 1.7f)
            arcTo(2.15f, 2.15f, 0f, true, true, 7.59f, 1.7f)
            close()
        }
        // From the neck over the hips to the feet, one line drawn like a bow.
        path(stroke = SolidColor(Color.Black), strokeLineWidth = 2.7f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
            moveTo(9.3f, 7.3f); quadTo(12.9f, 9.6f, 13.6f, 12.9f)
        }
        path(stroke = SolidColor(Color.Black), strokeLineWidth = 2.2f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
            moveTo(13.6f, 12.9f); lineTo(14.6f, 17.2f); lineTo(10.4f, 21.6f); lineTo(14.2f, 21.6f)
        }
        // The arm: the elbow behind, the fist at the waist.
        path(stroke = SolidColor(Color.Black), strokeLineWidth = 1.7f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
            moveTo(9.1f, 7.6f); lineTo(5.9f, 11.4f); lineTo(10.6f, 12.6f)
        }
        // The bow itself.
        path(stroke = SolidColor(Color.Black), strokeLineWidth = 1.2f, strokeLineCap = StrokeCap.Round) {
            moveTo(15.4f, 3.2f); quadTo(21.8f, 12.2f, 18.6f, 21.4f)
        }
    }.build()
}

/** Someone in the middle of a jump, the rope passing under the feet. */
val JumpRopeIcon: ImageVector by lazy {
    ImageVector.Builder("JumpRope", 24.dp, 24.dp, 24f, 24f).apply {
        path(fill = SolidColor(Color.Black)) {
            moveTo(12f, 1.6f)
            arcTo(2.1f, 2.1f, 0f, true, true, 11.99f, 1.6f)
            close()
        }
        path(stroke = SolidColor(Color.Black), strokeLineWidth = 2.6f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
            moveTo(12f, 8.2f); lineTo(12f, 12.2f)
        }
        path(stroke = SolidColor(Color.Black), strokeLineWidth = 1.9f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
            // Arms out to the handles.
            moveTo(5f, 11.2f); lineTo(8.2f, 10.4f); lineTo(12f, 7.6f); lineTo(15.8f, 10.4f); lineTo(19f, 11.2f)
            // Legs in the air.
            moveTo(12f, 12.4f); lineTo(10.4f, 15.2f); lineTo(9.4f, 18.2f)
            moveTo(12f, 12.4f); lineTo(13.6f, 15.2f); lineTo(14.6f, 18.2f)
        }
        path(stroke = SolidColor(Color.Black), strokeLineWidth = 1.4f, strokeLineCap = StrokeCap.Round) {
            moveTo(4.4f, 11.4f)
            curveTo(-0.6f, 26f, 24.6f, 26f, 19.6f, 11.4f)
        }
    }.build()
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
