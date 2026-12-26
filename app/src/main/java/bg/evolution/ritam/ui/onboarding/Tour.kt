package bg.evolution.ritam.ui.onboarding

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import bg.evolution.ritam.core.ActivityType
import bg.evolution.ritam.core.tr
import bg.evolution.ritam.ui.theme.LocalRitam
import bg.evolution.ritam.ui.theme.RunAccent
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.launch
import kotlin.math.max
import kotlin.math.roundToInt

/** Places on the home screen that the tour points at, in order. */
enum class TourSpot {
    ACTIVITIES, MODE, VOICE, START, JOURNAL, SETTINGS;

    /** The title, for the home screen as it is: with breathing or the poses chosen, two spots are their own. */
    fun title(type: ActivityType?): String = when {
        bio(type) && this == MODE -> tr("Коя серия", "Which series")
        breath(type) && this == MODE -> tr("Упражнение за дишане", "Breathing exercise")
        breath(type) && this == VOICE -> tr("Глас при дишане", "Voice for breathing")
        else -> title
    }

    private fun breath(type: ActivityType?) = type == ActivityType.BREATH
    private fun bio(type: ActivityType?) = type == ActivityType.BIO

    fun text(type: ActivityType?): String = when {
        bio(type) && this == MODE -> tr(
            "Лъкът и наклонът на Лоуен, кратка, пълна или своя серия. Там виждаш и как се прави всяко упражнение и колко време се държи.",
            "Lowen’s bow and bend, a short, full or your own series. There you also see how each exercise is done and for how long.",
        )
        bio(type) && this == VOICE -> tr(
            "Гласът те води стъпка по стъпка. До него, в „Казва“, избираш колко да говори: подробно, кратко или само тонове.",
            "The voice guides you step by step. Next to it, under “Says”, choose how much it says: in full, briefly or just tones.",
        )
        breath(type) && this == MODE -> tr(
            "4-7-8 на д-р Андрю Уайл, кутия или свое. Там настройваш и секундите, и колко цикъла да направиш.",
            "Dr. Andrew Weil’s 4-7-8, box or your own. The seconds and the number of cycles are set there too.",
        )
        breath(type) && this == VOICE -> tr(
            "Глас, тонове или тишина: така разбираш кога да вдишаш, да задържиш и да издишаш.",
            "A voice, tones or silence: that’s how you know when to breathe in, hold and breathe out.",
        )
        else -> text
    }

    val title: String get() = when (this) {
        ACTIVITIES -> tr("Избери тренировка", "Pick a workout")
        MODE -> tr("Свободно или интервали", "Free or intervals")
        VOICE -> tr("Кой ти говори", "Who speaks to you")
        START -> tr("Старт", "Start")
        JOURNAL -> tr("Дневник", "Journal")
        SETTINGS -> tr("Настройки", "Settings")
    }

    val text: String get() = when (this) {
        ACTIVITIES -> tr(
            "Плъзни встрани или докосни икона: бягане, ходене и велосипед с GPS, въже с броене на скоковете, хронометър за всичко останало, дишане и биоенергетика.",
            "Swipe sideways or tap an icon: running, walking and cycling with GPS, the jump rope with a jump counter, a stopwatch for everything else, breathing and bioenergetics.",
        )
        MODE -> tr(
            "„Свободно“ е обикновен хронометър. „Интервали“ редува работа и почивка по програма: Табата, боксови рундове или твоя собствена.",
            "“Free” is a plain stopwatch. “Intervals” alternates work and rest by a program: Tabata, boxing rounds or your own.",
        )
        VOICE -> tr(
            "Тук избираш гласа за тази тренировка; докосни го в списъка, за да го чуеш. До него, в „Казва“, избираш колко често да ти казва времето и разстоянието.",
            "Choose the voice for this workout here; tap one in the list to hear it. Next to it, under “Says”, choose how often it tells you your time and distance.",
        )
        START -> tr(
            "Натисни и след кратко обратно броене тренировката започва. Можеш да заключиш телефона — гласът продължава.",
            "Tap it and the workout begins after a short countdown. You can lock the phone — the voice keeps going.",
        )
        JOURNAL -> tr(
            "Всяка тренировка се пази тук: с карта, отсечки, пулс и износ към Strava.",
            "Every workout is kept here: with a map, splits, heart rate and export to Strava.",
        )
        SETTINGS -> tr(
            "Език, гласове, анимацията при отваряне и още. Тази обиколка също е там, ако искаш да я видиш пак.",
            "Language, voices, the opening animation and more. This tour is there too, if you want to see it again.",
        )
    }
}

/** Where the tour's spots are on screen, and how to scroll each into view. */
@Stable
class TourState {
    val bounds = mutableStateMapOf<TourSpot, Rect>()
    internal val requesters = HashMap<TourSpot, BringIntoViewRequester>()
    internal val extraBelow = HashMap<TourSpot, Float>()
}

val LocalTour = staticCompositionLocalOf<TourState?> { null }

/**
 * Marks this element as [spot] for the tour. [roomBelowPx] asks for that much space under it
 * when it is scrolled into view (so it isn't hidden behind the start button).
 */
fun Modifier.tourSpot(spot: TourSpot, roomBelowPx: Float = 0f): Modifier = composed {
    val tour = LocalTour.current ?: return@composed this
    val requester = remember { BringIntoViewRequester() }
    tour.requesters[spot] = requester
    tour.extraBelow[spot] = roomBelowPx
    this
        .bringIntoViewRequester(requester)
        .onGloballyPositioned { tour.bounds[spot] = it.boundsInRoot() }
}

/**
 * The tour over the home screen: everything dims except the spot being explained, which a soft
 * ring circles, with a card that says what it is. Tap anywhere to go on.
 */
@Composable
fun TourOverlay(tour: TourState, onFinish: () -> Unit, modifier: Modifier = Modifier, startIndex: Int = 0, type: ActivityType? = null) {
    val c = LocalRitam.current
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    var index by remember { mutableIntStateOf(startIndex) }
    val spots = TourSpot.entries
    val spot = spots[index]
    val appear = remember { Animatable(0f) }
    // The hole moves smoothly from one spot to the next.
    val hx = remember { Animatable(0f) }
    val hy = remember { Animatable(0f) }
    val hw = remember { Animatable(0f) }
    val hh = remember { Animatable(0f) }
    var placed by remember { mutableIntStateOf(0) }

    LaunchedEffect(spot) {
        // The spot may not be laid out yet (the tour can open before the screen has settled).
        withTimeoutOrNull(1_000) { snapshotFlow { tour.bounds[spot] }.first { it != null } }
        val pad = with(density) { 8.dp.toPx() }
        val spec = spring<Float>(dampingRatio = 0.82f, stiffness = Spring.StiffnessMediumLow)

        suspend fun reveal() {
            val r = tour.requesters[spot] ?: return
            val b = tour.bounds[spot]
            val extra = tour.extraBelow[spot] ?: 0f
            runCatching { if (b != null) r.bringIntoView(Rect(0f, 0f, b.width, b.height + extra)) else r.bringIntoView() }
        }

        suspend fun moveHole(b: Rect, snap: Boolean) {
            val target = Rect(b.left - pad, b.top - pad, b.right + pad, b.bottom + pad)
            if (snap) {
                hx.snapTo(target.left); hy.snapTo(target.top); hw.snapTo(target.width); hh.snapTo(target.height)
            } else coroutineScope {
                launch { hx.animateTo(target.left, spec) }
                launch { hy.animateTo(target.top, spec) }
                launch { hw.animateTo(target.width, spec) }
                hh.animateTo(target.height, spec)
            }
        }

        reveal()
        delay(if (placed == 0) 250 else 60)
        val b = tour.bounds[spot] ?: return@LaunchedEffect
        if (placed == 0) {
            moveHole(b, snap = true)
            launch { appear.animateTo(1f, tween(450)) }
        } else moveHole(b, snap = false)
        placed++

        // Follow the spot if the screen under the tour changes (its data arriving, a card growing):
        // scroll it back into view and move the hole to it once it has settled.
        // One change at a time: the scroll that reveal() starts moves the spot too, and must not
        // be cancelled by it.
        snapshotFlow { tour.bounds[spot] }.conflate().collect { now ->
            if (now == null) return@collect
            delay(150)
            reveal()
            delay(60)
            tour.bounds[spot]?.let { moveHole(it, snap = false) }
        }
    }

    fun next() {
        haptic.performHapticFeedback(HapticFeedbackType.SegmentTick)
        if (index < spots.lastIndex) index++ else scope.launch {
            appear.animateTo(0f, tween(300))
            onFinish()
        }
    }

    val pulse by rememberInfiniteTransition(label = "tourPulse").animateFloat(0f, 1f, infiniteRepeatable(tween(1600, easing = FastOutSlowInEasing), RepeatMode.Restart), label = "tourPulseT")

    BoxWithConstraints(
        modifier
            .fillMaxSize()
            .graphicsLayer { alpha = appear.value; compositingStrategy = CompositingStrategy.Offscreen }
            .pointerInput(Unit) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false).consume()
                    do {
                        val e = awaitPointerEvent()
                        e.changes.forEach { it.consume() }
                    } while (e.changes.any { it.pressed })
                    next()
                }
            },
    ) {
        val hole = Rect(Offset(hx.value, hy.value), Size(hw.value, hh.value))
        val round = with(density) { 22.dp.toPx() }
        Canvas(Modifier.fillMaxSize()) {
            drawRect(Color(0xE6050608))
            if (placed > 0) {
                // Round things (the start button) get a round hole.
                val r = if (kotlin.math.abs(hole.width - hole.height) < hole.minDimension * 0.15f) hole.minDimension / 2 else minOf(round, hole.minDimension / 2)
                drawRoundRect(Color.Black, hole.topLeft, hole.size, CornerRadius(r), blendMode = BlendMode.Clear)
                // A ring that breathes out of the spot.
                val grow = with(density) { 14.dp.toPx() } * pulse
                drawRoundRect(
                    RunAccent.main.copy(alpha = 0.9f * (1f - pulse)),
                    Offset(hole.left - grow, hole.top - grow), Size(hole.width + 2 * grow, hole.height + 2 * grow),
                    CornerRadius(r + grow), style = Stroke(with(density) { 2.dp.toPx() }),
                )
                drawRoundRect(Color.White.copy(alpha = 0.5f), hole.topLeft, hole.size, CornerRadius(r), style = Stroke(with(density) { 1.dp.toPx() }))
            }
        }

        // The card goes below the spot when there is room, otherwise above it.
        val screenH = with(density) { maxHeight.toPx() }
        val margin = with(density) { 16.dp.toPx() }
        val below = hole.bottom + margin
        // Its height depends on the text, the phone and the size of the letters.
        var cardHeight by remember { mutableIntStateOf(with(density) { 190.dp.roundToPx() }) }
        val placeBelow = below + cardHeight < screenH - with(density) { 24.dp.toPx() }
        val lowest = screenH - margin - cardHeight
        val y = if (placeBelow) below else max(with(density) { 40.dp.toPx() }, minOf(hole.top - margin - cardHeight, lowest))
        AnimatedContent(
            index,
            transitionSpec = { (fadeIn(tween(260, 120)) + slideInVertically(tween(320, 100)) { it / 6 }) togetherWith fadeOut(tween(150)) },
            modifier = Modifier.offset { IntOffset(0, y.roundToInt()) }.onSizeChanged { cardHeight = it.height }.padding(horizontal = 20.dp),
            label = "tourCard",
        ) { i ->
            val s = spots[i]
            Column(
                Modifier
                    .fillMaxWidth()
                    .shadow(24.dp, RoundedCornerShape(24.dp))
                    .clip(RoundedCornerShape(24.dp))
                    .background(if (c.dark) Color(0xFF181B23) else Color.White)
                    .border(1.dp, Color.White.copy(alpha = if (c.dark) 0.09f else 0f), RoundedCornerShape(24.dp))
                    .padding(18.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(s.title(type), style = MaterialTheme.typography.titleMedium, color = c.text, modifier = Modifier.weight(1f))
                    Text("${i + 1}/${spots.size}", style = MaterialTheme.typography.labelMedium, color = c.faint)
                }
                Spacer(Modifier.height(6.dp))
                Text(s.text(type), style = MaterialTheme.typography.bodyMedium, color = c.muted)
                Spacer(Modifier.height(14.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    BoxWithConstraints(Modifier.weight(1f)) {
                        // All of them or none: the number above says the same.
                        if (maxWidth >= 18.dp + 11.dp * spots.lastIndex) Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                            spots.indices.forEach { d ->
                                Box(
                                    Modifier
                                        .height(6.dp)
                                        .width(if (d == i) 18.dp else 6.dp)
                                        .clip(CircleShape)
                                        .background(if (d == i) RunAccent.main else c.faint.copy(alpha = 0.5f)),
                                )
                            }
                        }
                    }
                    if (i < spots.lastIndex) {
                        Text(
                            tr("Пропусни", "Skip"),
                            style = MaterialTheme.typography.labelLarge, color = c.muted,
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .clickable(remember { MutableInteractionSource() }, null) {
                                    scope.launch { appear.animateTo(0f, tween(250)); onFinish() }
                                }
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                        )
                        Spacer(Modifier.width(4.dp))
                    }
                    Text(
                        if (i < spots.lastIndex) tr("Напред", "Next") else tr("Готово", "Done"),
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                        color = Color.White,
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(Brush.horizontalGradient(listOf(RunAccent.main, RunAccent.deep)))
                            .clickable { next() }
                            .padding(horizontal = 18.dp, vertical = 9.dp),
                    )
                }
            }
        }
    }
}
