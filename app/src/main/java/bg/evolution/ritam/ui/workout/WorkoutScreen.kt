package bg.evolution.ritam.ui.workout

import android.app.Activity
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ElectricBike
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Flag
import androidx.compose.material.icons.rounded.GpsFixed
import androidx.compose.material.icons.rounded.GpsNotFixed
import androidx.compose.material.icons.rounded.GpsOff
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.NotificationsOff
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.foundation.ScrollState
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import bg.evolution.ritam.AppGraph
import bg.evolution.ritam.core.ActivityType
import bg.evolution.ritam.core.Fmt
import bg.evolution.ritam.core.PaceZone
import bg.evolution.ritam.core.Phase
import bg.evolution.ritam.core.PhaseKind
import bg.evolution.ritam.sensors.BikeState
import bg.evolution.ritam.sensors.GpsState
import bg.evolution.ritam.sensors.GpsStatus
import bg.evolution.ritam.sensors.HeartRateState
import bg.evolution.ritam.ui.components.ActivityBadge
import bg.evolution.ritam.ui.components.AuroraBackground
import bg.evolution.ritam.ui.components.FitText
import bg.evolution.ritam.ui.components.HoldButton
import bg.evolution.ritam.ui.components.LimitedLetters
import bg.evolution.ritam.ui.components.ModesBar
import bg.evolution.ritam.ui.components.ShareBar
import bg.evolution.ritam.ui.components.modeColor
import bg.evolution.ritam.ui.components.modeTitle
import bg.evolution.ritam.ui.components.NumberWithUnit
import bg.evolution.ritam.ui.components.GlassCard
import bg.evolution.ritam.ui.components.RollingClock
import bg.evolution.ritam.ui.components.RoundButton
import bg.evolution.ritam.ui.components.WaveRing
import bg.evolution.ritam.ui.components.fixedSize
import bg.evolution.ritam.ui.components.rememberLivingClock
import bg.evolution.ritam.ui.components.wakes
import bg.evolution.ritam.ui.components.RouteCanvas
import bg.evolution.ritam.ui.components.rememberTicker
import bg.evolution.ritam.ui.components.sheetColor
import bg.evolution.ritam.core.TIME_STEPS
import bg.evolution.ritam.ui.theme.Accent
import bg.evolution.ritam.ui.settings.PillButton
import bg.evolution.ritam.ui.theme.BikeAccent
import bg.evolution.ritam.ui.theme.LocalRitam
import bg.evolution.ritam.ui.theme.NumberStyle
import bg.evolution.ritam.ui.theme.RestAccent
import bg.evolution.ritam.ui.theme.accentOf
import bg.evolution.ritam.workout.LiveWorkout
import bg.evolution.ritam.workout.RideMeter
import bg.evolution.ritam.workout.WorkoutStatus
import bg.evolution.ritam.core.tr
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.draw.shadow
import bg.evolution.ritam.core.IntervalProgram
import bg.evolution.ritam.core.breathTitle
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

@Composable
fun WorkoutScreen(graph: AppGraph) {
    val live by graph.workout.state.collectAsStateWithLifecycle()
    val settings by graph.settings.flow.collectAsStateWithLifecycle()
    val voice by graph.voice.state.collectAsStateWithLifecycle()
    val gps by graph.gps.status.collectAsStateWithLifecycle()
    val c = LocalController(graph)
    val context = LocalContext.current
    BackHandler { (context as? Activity)?.moveTaskToBack(true) }
    // Breathing and the poses are followed on the screen, so it stays on.
    if (settings.keepScreenOn || live.breath != null || live.bio != null) {
        val view = LocalView.current
        DisposableEffect(Unit) {
            view.keepScreenOn = true
            onDispose { view.keepScreenOn = false }
        }
    }
    val scope = rememberCoroutineScope()
    Box(Modifier.fillMaxSize()) {
        WorkoutContent(live, voice.speaking, gps, c)
        // The first workout explains the buttons once.
        val showTip = "workout" !in settings.tipsSeen && live.status == WorkoutStatus.RUNNING
        AnimatedVisibility(
            showTip,
            Modifier.align(Alignment.TopCenter),
            enter = fadeIn(tween(400, 600)) + slideInVertically(tween(450, 600)) { -it / 3 },
            exit = fadeOut(tween(250)),
        ) {
            WorkoutTip { scope.launch { graph.settings.markTipSeen("workout") } }
        }
    }
}

@Composable
internal fun WorkoutTip(onDismiss: () -> Unit) {
    val c = LocalRitam.current
    Column(
        Modifier
            .statusBarsPadding()
            .padding(start = 16.dp, end = 16.dp, top = 64.dp)
            .fillMaxWidth()
            .shadow(20.dp, RoundedCornerShape(22.dp))
            .clip(RoundedCornerShape(22.dp))
            .background(if (c.dark) Color(0xFF1A1D25) else Color.White)
            .clickable(onClick = onDismiss)
            .padding(16.dp),
    ) {
        Text(tr("Тренировката тече", "Your workout is running"), style = MaterialTheme.typography.titleSmall, color = c.text)
        Spacer(Modifier.height(4.dp))
        Text(
            tr(
                "Големият бутон е пауза. За да приключиш и да запазиш, задръж бутона вдясно. На пауза задръж левия, за да върнеш часовника на 0:00 и да започнеш отначало. Катинарът горе заключва екрана, за да не натиснеш нещо случайно. Можеш да заключиш и телефона — гласът продължава.",
                "The big button pauses. To finish and save, hold the button on the right. While paused, hold the left one to set the clock back to 0:00 and start over. The padlock at the top locks the screen so nothing gets pressed by accident. You can lock the phone too — the voice keeps going.",
            ),
            style = MaterialTheme.typography.bodySmall, color = c.muted,
        )
        Spacer(Modifier.height(8.dp))
        Text(tr("Разбрах", "Got it"), style = MaterialTheme.typography.labelLarge, color = accentOf(ActivityType.RUN).main, modifier = Modifier.align(Alignment.End))
    }
}

/** What the workout screen can ask the controller to do. */
class WorkoutActions(
    val pause: () -> Unit,
    val resume: () -> Unit,
    val lap: () -> Unit,
    val finish: () -> Unit,
    val discard: () -> Unit,
    val skipCountdown: () -> Unit,
    /** The bioenergetic exercises: on to the next part, and holding the pose longer. */
    val next: () -> Unit = {},
    val longer: () -> Unit = {},
    /** Back to 0:00, from a pause. */
    val reset: () -> Unit = {},
    /** Tell the time so far every so many seconds from now on, 0 for never. */
    val tellEvery: (Int) -> Unit = {},
    /** Out of the countdown. */
    val cancelStart: () -> Unit = discard,
    /** What the bike has ridden before this workout is to count, too. */
    val takeFromBike: () -> Unit = {},
)

@Composable
private fun LocalController(graph: AppGraph) = remember(graph) {
    val w = graph.workout
    WorkoutActions(w::pause, w::resume, w::lap, { w.finish() }, w::discard, w::skipCountdown, w::next, { w.extend() }, w::reset, w::tellTimeEvery, w::cancelStart, w::takeFromBike)
}

@Composable
fun WorkoutContent(
    live: LiveWorkout,
    speaking: String?,
    gps: GpsStatus,
    actions: WorkoutActions,
    // The clock stands still while paused, and so does the screen.
    ticker: State<Long> = rememberTicker(live.status == WorkoutStatus.RUNNING || live.status == WorkoutStatus.COUNTDOWN, smooth = live.breath != null || live.bio != null),
    startPage: Int = 0,
) {
    val phase = live.currentPhase?.takeIf { !live.programComplete }
    val calm = phase != null && phase.kind != PhaseKind.WORK && phase.kind != PhaseKind.POSE_HOLD && !phase.kind.breath
    val accent = if (calm) RestAccent else accentOf(live.activity)
    val paused = live.status == WorkoutStatus.PAUSED
    var locked by remember { mutableStateOf(false) }
    // The light moves for a while after each new phase, kilometre or lap, then rests.
    val light = rememberLivingClock(Triple(live.phaseIndex, live.kilometres.size, live.laps.size))

    Box(Modifier.fillMaxSize().wakes(light)) {
        AuroraBackground(accent, intensity = if (paused) 0.45f else 1f, clock = light)
        val top = @Composable { TopBar(live, gps, accent, locked) { locked = !locked } }
        val clock: @Composable ColumnScope.() -> Unit = {
            if (live.breath != null) {
                BreathView(live, ticker, actions.skipCountdown, Modifier.fillMaxWidth().weight(1f))
                Progress(live, ticker) { breathProgress(live, live.breath, it) }
            } else if (live.bio != null) {
                PoseView(live, ticker, accent, actions, Modifier.fillMaxWidth().weight(1f))
                LimitedLetters(1.1f) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally), verticalAlignment = Alignment.CenterVertically) {
                        Progress(live, ticker, Modifier.weight(1f, fill = false)) { poseProgress(live, it) }
                        TellsEvery(live, accent, actions, short = true)
                    }
                }
            } else {
                Dial(live, ticker, accent, actions, startPage, Modifier.fillMaxWidth().weight(1f))
                Subtitle(speaking, accent) { TellsEvery(live, accent, actions, visible = it) }
            }
            if (live.phases.isNotEmpty()) RoundDots(live, accent)
            Spacer(Modifier.height(10.dp))
        }
        val rest: @Composable (tall: Boolean) -> Unit = { tall ->
            StatsPanel(live, ticker, tall)
            Spacer(Modifier.height(14.dp))
            Controls(live, accent, actions)
            Spacer(Modifier.height(10.dp))
        }
        BoxWithConstraints(Modifier.fillMaxSize().safeDrawingPadding().padding(horizontal = 20.dp)) {
            if (maxWidth > maxHeight) {
                // The phone on its side: the clock on the left, the numbers and buttons on the right.
                Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                    Column(Modifier.weight(1f).fillMaxHeight(), horizontalAlignment = Alignment.CenterHorizontally, content = clock)
                    Column(Modifier.weight(1f).fillMaxHeight().verticalScroll(rememberScrollState()), Arrangement.SpaceEvenly, Alignment.CenterHorizontally) {
                        top()
                        rest(false)
                    }
                }
            } else {
                Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
                    top()
                    clock()
                    rest(this@BoxWithConstraints.maxHeight >= 700.dp)
                }
            }
        }
        AnimatedVisibility(locked, enter = fadeIn(), exit = fadeOut()) { LockOverlay(accent) { locked = false } }
    }
}

/** Over a clock that was just set back to zero. */
internal fun resetLabel() = tr("НУЛИРАНО", "RESET")

/** A workout set back to zero, and how much of it is still to be taken off the screen: from 1 to 0. */
internal class Rewind(val from: LiveWorkout?) {
    val run = Animatable(if (from == null) 0f else 1f)
    val left: Float get() = run.value
}

/** After a reset the clock runs back to zero instead of jumping there. */
@Composable
internal fun rememberRewind(live: LiveWorkout): Rewind {
    val before = remember { arrayOfNulls<LiveWorkout>(1) }
    val rewind = remember(live.ready) { Rewind(before[0].takeIf { live.ready }) }
    SideEffect { before[0] = live.takeIf { !it.ready } }
    LaunchedEffect(rewind) { if (rewind.from != null) rewind.run.animateTo(0f, tween(550, easing = FastOutSlowInEasing)) }
    return rewind
}

/** The clock in its ring; outdoors, one swipe away from the route so far, and on a bike from all it has to tell. */
@Composable
private fun Dial(live: LiveWorkout, ticker: State<Long>, accent: Accent, actions: WorkoutActions, startPage: Int, modifier: Modifier) {
    val pagesOf = buildList<@Composable () -> Unit> {
        add { Ring(live, ticker, accent, actions, Modifier.fillMaxSize()) }
        if (live.activity == ActivityType.BIKE && (live.usesGps || live.bikeLink != BikeState.Link.IDLE)) add { BikePage(live, actions.takeFromBike, Modifier.fillMaxSize()) }
        if (live.usesGps) add { LiveRoute(live, accent, Modifier.fillMaxSize()) }
    }
    if (pagesOf.size == 1 || live.status == WorkoutStatus.COUNTDOWN) {
        Ring(live, ticker, accent, actions, modifier)
        return
    }
    val pages = rememberPagerState(startPage) { pagesOf.size }
    val c = LocalRitam.current
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        HorizontalPager(pages, Modifier.fillMaxWidth().weight(1f), pageSpacing = 20.dp) { page -> pagesOf.getOrNull(page)?.invoke() }
        Row(Modifier.padding(top = 6.dp, bottom = 10.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            repeat(pagesOf.size) { i ->
                val on = pages.currentPage == i
                val w by animateDpAsState(if (on) 20.dp else 6.dp, spring(dampingRatio = 0.7f), label = "dialDot")
                Box(Modifier.width(w).height(6.dp).clip(CircleShape).background(if (on) accent.main else c.faint.copy(alpha = 0.5f)))
            }
        }
    }
}

@Composable
private fun Ring(live: LiveWorkout, ticker: State<Long>, accent: Accent, actions: WorkoutActions, modifier: Modifier) {
    BoxWithConstraints(modifier, contentAlignment = Alignment.Center) {
        val ring = minOf(maxWidth * 0.94f, maxHeight * 0.98f)
        val rewind = rememberRewind(live)
        Box(Modifier.size(ring), contentAlignment = Alignment.Center) {
            WaveRing(
                progress = {
                    val now = ticker.value
                    if (live.status == WorkoutStatus.COUNTDOWN) ((live.countdownEndsAt - now).coerceAtLeast(0) % 1000) / 1000f
                    else rewind.from?.let { it.ringProgress(now) * rewind.left } ?: live.ringProgress(now)
                },
                time = { ticker.value },
                alive = live.status == WorkoutStatus.RUNNING,
                accent = accent,
                modifier = Modifier.fillMaxSize(),
            )
            RingCenter(live, ticker, accent, ring.value, actions, rewind)
        }
    }
}

/** What the bike and the hill have to say besides the main numbers under the clock. */
@Composable
private fun BikePage(live: LiveWorkout, onTake: () -> Unit, modifier: Modifier) = LimitedLetters(1.15f) {
    val scroll = rememberScrollState()
    fun metres(m: Int?) = m?.let { Fmt.int(it) } ?: "–"
    val slope = Tile(tr("Наклон", "Gradient"), live.gradient?.let { if (it > 0) "+$it" else "$it" } ?: "–", "%")
    val ascent = Tile(tr("Изкачване", "Climbed"), metres(live.ascentM), Fmt.unitM)
    val height = Tile(tr("Височина", "Altitude"), metres(live.altitudeM), Fmt.unitM)
    val e = live.battery != null || live.odometerM != null
    GlassCard(modifier.padding(vertical = 6.dp), padding = PaddingValues(horizontal = 6.dp)) {
        Column(Modifier.fillMaxSize().fadingEdges(scroll).verticalScroll(scroll).padding(vertical = 12.dp), Arrangement.SpaceEvenly) {
            if (e) {
                Row(Modifier.fillMaxWidth()) {
                    Metric(Tile(tr("Остават около", "Left, about"), live.rangeKm?.toString() ?: "–", Fmt.unitKm), big = true, Modifier.weight(1f))
                    live.mode?.let { Metric(Tile(tr("Режим", "Mode"), modeTitle(it), color = if (it.isEmpty()) Color.Unspecified else modeColor(it)), big = true, Modifier.weight(1f)) }
                }
                val rider = live.power ?: 0
                val motor = live.motorPower
                if (motor != null) {
                    Spacer(Modifier.height(7.dp))
                    // Coasting there is nothing to share: then it is how it was so far.
                    val share = if (rider + motor >= 10) (rider * 100f / (rider + motor)).roundToInt() else live.riderShare
                    ShareBar(share ?: 50, Modifier.padding(horizontal = 12.dp), rider, motor)
                }
                Spacer(Modifier.height(7.dp))
            }
            if (e) {
                Row(Modifier.fillMaxWidth()) { listOf(ascent, slope, height).forEach { Metric(it, big = false, Modifier.weight(1f)) } }
            } else {
                // Any bicycle: only the hill, and room to write it large.
                Row(Modifier.fillMaxWidth()) { listOf(ascent, slope).forEach { Metric(it, big = true, Modifier.weight(1f)) } }
                Spacer(Modifier.height(7.dp))
                Row(Modifier.fillMaxWidth()) { listOf(height, Tile(tr("Най-висока скорост", "Highest speed"), kmh(live.speedMax), Fmt.unitKmh)).forEach { Metric(it, big = true, Modifier.weight(1f)) } }
            }
            if (live.modes.isNotEmpty()) {
                Spacer(Modifier.height(7.dp))
                ModesBar(live.modes, Modifier.padding(horizontal = 12.dp))
            }
            live.bikeAheadM?.let {
                Spacer(Modifier.height(9.dp))
                Box(Modifier.fillMaxWidth().padding(horizontal = 12.dp), contentAlignment = Alignment.Center) {
                    PillButton(tr("Добави още ${Fmt.km(it, 1)} км от велосипеда", "Add ${Fmt.km(it, 1)} km more from the bike"), BikeAccent, onTake)
                }
            }
            if (live.bikeM != null && live.bikeMs != null) {
                Spacer(Modifier.height(7.dp))
                // What its own display shows for this ride.
                Row(Modifier.fillMaxWidth()) {
                    Metric(Tile(tr("По велосипеда", "By the bike"), Fmt.km(live.bikeM.toDouble(), 1), Fmt.unitKm), big = false, Modifier.weight(1f))
                    Metric(Tile(tr("В движение", "Moving"), Fmt.clock(live.bikeMs)), big = false, Modifier.weight(1f))
                    Metric(Tile(tr("Средно", "Average"), kmh(live.bikeAvg), Fmt.unitKmh), big = false, Modifier.weight(1f))
                }
            }
            live.odometerM?.let {
                Spacer(Modifier.height(7.dp))
                Row(Modifier.fillMaxWidth()) {
                    Metric(Tile(tr("Общ пробег", "Odometer"), Fmt.int((it / 1000).toInt()), Fmt.unitKm), big = false, Modifier.weight(1f))
                    Metric(Tile(tr("Най-висока скорост", "Highest speed"), kmh(live.speedMax), Fmt.unitKmh), big = false, Modifier.weight(1f))
                }
            }
        }
    }
}

/** The route so far and the kilometres done, the newest first. */
@Composable
private fun LiveRoute(live: LiveWorkout, accent: Accent, modifier: Modifier) {
    val c = LocalRitam.current
    GlassCard(modifier.padding(vertical = 6.dp), padding = PaddingValues(12.dp)) {
        if (live.route.size >= 2) {
            RouteCanvas(live.route, accent, Modifier.fillMaxWidth().weight(1f), animate = false)
        } else {
            Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                Text(tr("Маршрутът се появява, щом тръгнеш.", "Your route appears once you get going."), style = MaterialTheme.typography.bodyMedium, color = c.muted, textAlign = TextAlign.Center)
            }
        }
        if (live.kilometres.isNotEmpty()) {
            Spacer(Modifier.height(8.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                live.kilometres.takeLast(3).reversed().forEach { k ->
                    Column(Modifier.weight(1f).clip(RoundedCornerShape(14.dp)).background(c.text.copy(alpha = 0.06f)).padding(horizontal = 12.dp, vertical = 8.dp)) {
                        Text(tr("${k.index} км", "km ${k.index}"), style = MaterialTheme.typography.labelSmall, color = c.muted)
                        Text(Fmt.clock(k.durationMs), style = NumberStyle.copy(fontSize = 22.sp, lineHeight = 24.sp), color = c.text)
                    }
                }
                repeat((3 - live.kilometres.size).coerceAtLeast(0)) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

/** "Цикъл 2 от 4 · остават 0:57": new text once a second, not once a frame. */
@Composable
private fun Progress(live: LiveWorkout, ticker: State<Long>, modifier: Modifier = Modifier, line: (activeMs: Long) -> String) {
    val text by remember(live) { derivedStateOf { line(live.activeMs(ticker.value)) } }
    FitText(text, MaterialTheme.typography.labelLarge, LocalRitam.current.muted, modifier.padding(vertical = 8.dp))
}

@Composable
private fun TopBar(live: LiveWorkout, gps: GpsStatus, accent: Accent, locked: Boolean, onLock: () -> Unit) {
    val c = LocalRitam.current
    Row(Modifier.fillMaxWidth().padding(top = 10.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        ActivityBadge(live.activity, accentOf(live.activity), size = 38.dp)
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            FitText(live.activity.title, MaterialTheme.typography.titleMedium, c.text)
            val sub = when {
                live.status == WorkoutStatus.COUNTDOWN -> tr("Приготви се", "Get ready")
                live.ready -> tr("Готово за старт", "Ready to start")
                live.autoPaused -> tr("Автопауза", "Auto pause")
                live.status == WorkoutStatus.PAUSED -> tr("Пауза", "Paused")
                live.breath != null -> live.breath.label
                live.bio != null -> live.bio.title
                live.program != null -> IntervalProgram.displayName(live.program.name)
                else -> tr("Свободно", "Free")
            }
            AnimatedContent(sub, transitionSpec = { fadeIn(tween(250)) togetherWith fadeOut(tween(200)) }, label = "sub") {
                FitText(it, MaterialTheme.typography.bodySmall, if (live.status == WorkoutStatus.PAUSED) accent.ink(c.dark) else c.muted)
            }
        }
        if (live.activity.usesGps) GpsDot(live, gps)
        if (live.bikeLink != BikeState.Link.IDLE) {
            Spacer(Modifier.width(8.dp))
            BikeDot(live.bikeLink)
        }
        if (live.hrConnection != HeartRateState.Connection.IDLE) {
            Spacer(Modifier.width(8.dp))
            HeartDot(live)
        }
        Spacer(Modifier.width(8.dp))
        Box(
            Modifier.size(40.dp).clip(CircleShape).background(c.text.copy(alpha = 0.08f)).clickable(onClick = onLock),
            contentAlignment = Alignment.Center,
        ) { Icon(if (locked) Icons.Rounded.Lock else Icons.Rounded.LockOpen, tr("Заключи екрана", "Lock the screen"), tint = c.text, modifier = Modifier.size(20.dp)) }
    }
}

@Composable
private fun GpsDot(live: LiveWorkout, gps: GpsStatus) {
    val (icon, color) = when {
        !live.usesGps -> Icons.Rounded.GpsOff to Color(0xFFF87171)
        gps.state == GpsState.GOOD -> Icons.Rounded.GpsFixed to Color(0xFF34D399)
        gps.state == GpsState.WEAK -> Icons.Rounded.GpsFixed to Color(0xFFFBBF24)
        gps.state == GpsState.DISABLED || gps.state == GpsState.NO_PERMISSION -> Icons.Rounded.GpsOff to Color(0xFFF87171)
        else -> Icons.Rounded.GpsNotFixed to Color(0xFFFBBF24)
    }
    if (gps.state == GpsState.SEARCHING) {
        val blink = rememberInfiniteTransition(label = "gps").animateFloat(1f, 0.35f, infiniteRepeatable(tween(700), RepeatMode.Reverse), label = "gpsBlink")
        Icon(icon, "GPS", tint = color, modifier = Modifier.size(22.dp).graphicsLayer { alpha = blink.value })
    } else {
        Icon(icon, "GPS", tint = color, modifier = Modifier.size(22.dp))
    }
}

/** Green while the bike tells its numbers, amber while it is looked for, red when it can't be. */
@Composable
private fun BikeDot(link: BikeState.Link) {
    val color = when (link) {
        BikeState.Link.LIVE -> Color(0xFF34D399)
        BikeState.Link.SEARCHING, BikeState.Link.CONNECTING, BikeState.Link.QUIET -> Color(0xFFFBBF24)
        else -> Color(0xFFF87171)
    }
    Icon(Icons.Rounded.ElectricBike, if (link == BikeState.Link.LIVE) tr("Велосипедът е свързан", "Bike connected") else tr("Няма връзка с велосипеда", "No link with the bike"), tint = color, modifier = Modifier.size(22.dp))
}

@Composable
private fun HeartDot(live: LiveWorkout) {
    val bpm = live.heartRate
    Row(verticalAlignment = Alignment.CenterVertically) {
        // One short beat per heartbeat, drawn without laying anything out again.
        val scale = remember { Animatable(1f) }
        LaunchedEffect(bpm == null) {
            if (bpm == null) scale.snapTo(1f)
        }
        val rate by rememberUpdatedState(bpm)
        LaunchedEffect(Unit) {
            while (true) {
                val now = rate
                if (now == null) { delay(1_000); continue }
                scale.animateTo(1.2f, tween(90))
                scale.animateTo(1f, tween(180))
                delay((60_000L / now.coerceIn(30, 230) - 270).coerceAtLeast(30))
            }
        }
        Icon(Icons.Rounded.Favorite, tr("Пулс", "Heart rate"), tint = Color(0xFFFF4D6D), modifier = Modifier.size(18.dp).graphicsLayer { scaleX = scale.value; scaleY = scale.value })
        Spacer(Modifier.width(3.dp))
        Text(live.heartRate?.toString() ?: "–", style = NumberStyle.copy(fontSize = 22.sp), color = Color(0xFFFF4D6D))
    }
}

@Composable
private fun RingCenter(live: LiveWorkout, ticker: State<Long>, accent: Accent, ringDp: Float, actions: WorkoutActions, rewind: Rewind) = LimitedLetters(1.1f) {
    val c = LocalRitam.current
    // Part of the drawing: as large as the ring lets it be, whatever the size of the letters.
    val big = (ringDp * 0.28f).coerceIn(30f, 108f)
    when (live.status) {
        WorkoutStatus.COUNTDOWN -> {
            val left by remember(live.countdownEndsAt) { derivedStateOf { (((live.countdownEndsAt - ticker.value) + 999) / 1000).toInt().coerceAtLeast(1) } }
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.clip(RoundedCornerShape(32.dp)).clickable(remember { MutableInteractionSource() }, null, onClick = actions.skipCountdown).padding(horizontal = 20.dp, vertical = 8.dp),
            ) {
                AnimatedContent(
                    left,
                    transitionSpec = {
                        (scaleIn(spring(dampingRatio = 0.5f), initialScale = 1.8f) + fadeIn(tween(200))) togetherWith
                            (scaleOut(tween(250), targetScale = 0.5f) + fadeOut(tween(200)))
                    },
                    label = "countdown",
                ) { n -> Text("$n", style = NumberStyle.copy(fontSize = fixedSize(big * 1.7f), fontWeight = FontWeight.Bold), color = c.text) }
                Text(tr("Докосни за старт", "Tap to start"), style = MaterialTheme.typography.labelMedium, color = c.muted)
            }
        }
        else -> {
            val phase = live.currentPhase?.takeIf { !live.programComplete }
            if (phase != null) PhaseClock(live, phase, ticker, accent, big) else Stopwatch(live, ticker, accent, big, small = ringDp < 170f, rewind)
        }
    }
}

@Composable
private fun Stopwatch(live: LiveWorkout, ticker: State<Long>, accent: Accent, big: Float, small: Boolean, rewind: Rewind) {
    val c = LocalRitam.current
    val now by rememberUpdatedState(live)
    val back by rememberUpdatedState(rewind)
    val time = { back.from?.let { (it.accumulatedMs * back.left).toLong() } ?: now.activeMs(ticker.value) }
    val paused = live.status == WorkoutStatus.PAUSED
    val dim by animateFloatAsState(if (paused && !live.ready) 0.55f else 1f, tween(400), label = "pausedDim")
    val hours by remember { derivedStateOf { time() >= 3_600_000 } }
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(if (live.ready) resetLabel() else if (paused) tr("ПАУЗА", "PAUSED") else tr("ВРЕМЕ", "TIME"), style = MaterialTheme.typography.labelMedium.copy(letterSpacing = 2.sp), color = if (paused) accent.main else c.muted)
        val size = if (hours) big * 0.78f else big
        RollingClock(
            ms = time,
            style = NumberStyle.copy(fontSize = fixedSize(size), lineHeight = fixedSize(size * 1.05f)),
            color = c.text,
            modifier = Modifier.graphicsLayer { alpha = dim },
            rolling = !paused,
            tenths = NumberStyle.copy(fontSize = fixedSize(big * 0.42f)) to accent.main,
        )
        val every = live.timeEveryMs
        // In a small ring there is room for the time only.
        if (every > 0 && !paused && !small) {
            val next by remember(every) { derivedStateOf { Fmt.countdown(every - now.activeMs(ticker.value) % every) } }
            Text(tr("следващо съобщение след $next", "next announcement in $next"), style = MaterialTheme.typography.labelSmall, color = c.faint)
        }
    }
}

@Composable
private fun PhaseClock(live: LiveWorkout, phase: Phase, ticker: State<Long>, accent: Accent, big: Float) {
    val c = LocalRitam.current
    val now by rememberUpdatedState(live)
    val end by rememberUpdatedState(phase.endMs)
    val paused = live.status == WorkoutStatus.PAUSED
    val label = when (phase.kind) {
        PhaseKind.WORK -> live.activity.workLabel
        PhaseKind.REST -> live.activity.restLabel
        PhaseKind.WARMUP -> tr("Загрявка", "Warm-up")
        PhaseKind.COOLDOWN -> tr("Разпускане", "Cool-down")
        else -> phase.kind.breathTitle
    }
    val labelColor by animateColorAsState(accent.main, tween(600), label = "phaseColor")
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        AnimatedContent(label, transitionSpec = { (slideInVertically { it / 2 } + fadeIn()) togetherWith (slideOutVertically { -it / 2 } + fadeOut()) }, label = "phaseLabel") {
            Text(it.uppercase(), style = MaterialTheme.typography.titleMedium.copy(letterSpacing = 3.sp, fontWeight = FontWeight.ExtraBold), color = labelColor)
        }
        RollingClock(
            ms = { (end - now.activeMs(ticker.value)).coerceAtLeast(0) },
            style = NumberStyle.copy(fontSize = fixedSize(big), lineHeight = fixedSize(big * 1.05f)),
            color = c.text,
            down = true,
            rolling = !paused,
        )
        if (phase.round > 0) {
            Text(tr("кръг ${phase.round} от ${live.rounds}", "round ${phase.round} of ${live.rounds}"), style = MaterialTheme.typography.labelLarge, color = c.muted)
        }
        val total by remember { derivedStateOf { Fmt.clock(now.wholeMs(ticker.value)) } }
        Text(tr("общо $total", "total $total"), style = MaterialTheme.typography.labelSmall, color = c.faint)
    }
}

/**
 * What the coach is saying, shown as a subtitle while it is spoken. An announcement with everything
 * in it can be ten lines long: those move up as it is read, and can be moved by hand too.
 * [silent] has the place while nothing is said.
 */
@Composable
private fun Subtitle(text: String?, accent: Accent, silent: @Composable (visible: Boolean) -> Unit) {
    val c = LocalRitam.current
    Box(Modifier.fillMaxWidth().heightIn(min = 44.dp), contentAlignment = Alignment.Center) {
        silent(text == null)
        AnimatedContent(
            text,
            transitionSpec = { (fadeIn(tween(250)) + slideInVertically { it / 3 }) togetherWith (fadeOut(tween(250)) + slideOutVertically { -it / 3 }) },
            label = "subtitle",
        ) { t ->
            if (t != null) {
                val scroll = rememberScrollState()
                LaunchedEffect(t) {
                    delay(SUBTITLE_STILL_MS)
                    // A little ahead of the voice, so that nothing is left unread.
                    if (scroll.maxValue > 0) scroll.animateScrollTo(scroll.maxValue, tween((t.length * 45 - SUBTITLE_STILL_MS.toInt()).coerceAtLeast(1_000), easing = LinearEasing))
                }
                LimitedLetters(1.3f) {
                    Text(
                        t, style = MaterialTheme.typography.bodyMedium, color = c.text, textAlign = TextAlign.Center,
                        modifier = Modifier
                            .clip(RoundedCornerShape(18.dp))
                            .background(accent.main.copy(alpha = 0.16f))
                            .padding(horizontal = 14.dp, vertical = 8.dp)
                            // Four lines.
                            .heightIn(max = with(LocalDensity.current) { 80.sp.toDp() })
                            .fadingEdges(scroll)
                            .verticalScroll(scroll),
                    )
                }
            }
        }
    }
}

/** How often the time so far is told, and a list to change it from in the middle of the workout. */
@Composable
private fun TellsEvery(live: LiveWorkout, accent: Accent, actions: WorkoutActions, short: Boolean = false, visible: Boolean = true) {
    val every = live.tellsEverySec ?: return
    val c = LocalRitam.current
    val haptic = LocalHapticFeedback.current
    var open by remember { mutableStateOf(false) }
    val shown = animateFloatAsState(if (visible) 1f else 0f, tween(250), label = "tells")
    // Gives way to the words on the screen, but not while something is being chosen from its list.
    val gone by remember { derivedStateOf { shown.value == 0f } }
    if (gone && !visible && !open) return
    val turn by animateFloatAsState(if (open) 180f else 0f, spring(dampingRatio = 0.7f), label = "tellsArrow")
    val title = tr("Изминало време — на всеки", "Time so far — every")
    LimitedLetters(1.3f) {
        Box {
            Row(
                Modifier
                    .graphicsLayer { alpha = shown.value }
                    .clip(CircleShape)
                    .background(c.text.copy(alpha = 0.08f))
                    .clickable(onClickLabel = title) { open = true }
                    .heightIn(min = 40.dp)
                    .padding(start = 12.dp, end = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(if (every > 0) Icons.Rounded.NotificationsActive else Icons.Rounded.NotificationsOff, title.takeIf { short }, tint = if (every > 0) accent.ink(c.dark) else c.muted, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(7.dp))
                val step = Fmt.timeStep(every)
                val text = when {
                    short -> step
                    every > 0 -> tr("Съобщение на $step", "Announces every $step")
                    else -> tr("Без съобщения за време", "No time announcements")
                }
                FitText(text, MaterialTheme.typography.labelLarge, c.text, Modifier.weight(1f, fill = false))
                Icon(Icons.Rounded.KeyboardArrowDown, null, tint = c.muted, modifier = Modifier.size(22.dp).graphicsLayer { rotationZ = turn })
            }
            DropdownMenu(open, { open = false }, shape = RoundedCornerShape(22.dp), containerColor = sheetColor()) {
                TellsList(every, accent) { sec ->
                    open = false
                    haptic.performHapticFeedback(HapticFeedbackType.Confirm)
                    actions.tellEvery(sec)
                }
            }
        }
    }
}

/** What the list has to choose from, the present choice ticked. */
@Composable
internal fun TellsList(every: Int, accent: Accent, onPick: (Int) -> Unit) {
    val c = LocalRitam.current
    Text(tr("Изминало време — на всеки", "Time so far — every"), style = MaterialTheme.typography.labelLarge, color = c.muted, modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp))
    TIME_STEPS.forEach { sec ->
        val on = sec == every
        DropdownMenuItem(
            text = { Text(Fmt.timeStep(sec), style = MaterialTheme.typography.titleMedium, color = if (on) accent.ink(c.dark) else c.text) },
            trailingIcon = if (on) { { Icon(Icons.Rounded.Check, tr("Избрано", "Chosen"), tint = accent.ink(c.dark)) } } else null,
            onClick = { onPick(sec) },
        )
    }
}

private const val SUBTITLE_STILL_MS = 2_500L

/** Text that goes on above or below fades out there instead of being cut across. */
private fun Modifier.fadingEdges(scroll: ScrollState) = graphicsLayer {
    compositingStrategy = if (scroll.maxValue in 1 until Int.MAX_VALUE) CompositingStrategy.Offscreen else CompositingStrategy.Auto
}.drawWithContent {
    drawContent()
    val edge = 14.dp.toPx()
    val above = (scroll.value / edge).coerceIn(0f, 1f)
    val below = ((scroll.maxValue - scroll.value) / edge).coerceIn(0f, 1f)
    if (above > 0f) drawRect(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 1f - above), Color.Black), 0f, edge), size = Size(size.width, edge), blendMode = BlendMode.DstIn)
    if (below > 0f) {
        drawRect(
            Brush.verticalGradient(listOf(Color.Black, Color.Black.copy(alpha = 1f - below)), size.height - edge, size.height),
            Offset(0f, size.height - edge), Size(size.width, edge), blendMode = BlendMode.DstIn,
        )
    }
}

/** One dot per round: done ones filled, the current one pulsing. */
@Composable
private fun RoundDots(live: LiveWorkout, accent: Accent) {
    val c = LocalRitam.current
    val rounds = live.rounds.takeIf { it > 0 } ?: return
    // After the last pose all of them are over.
    val current = live.currentPhase?.let { if (it.kind == PhaseKind.POSE_REST) rounds + 1 else it.round } ?: 0
    // A round is done after its work; a breathing cycle only after its last breath, and a pose after its hold.
    val workNow = live.currentPhase?.kind == PhaseKind.WORK || live.breath != null || live.bio != null
    val skipped = remember(live.phases) { live.phases.filter { it.cut && it.kind == PhaseKind.POSE_HOLD }.map { it.round }.toSet() }
    val pulse = rememberInfiniteTransition(label = "dot").animateFloat(0.4f, 1f, infiniteRepeatable(tween(700, easing = LinearEasing), RepeatMode.Reverse), label = "dotPulse")
    val main = accentOf(live.activity)
    Canvas(Modifier.fillMaxWidth().height(12.dp).padding(horizontal = 8.dp)) {
        val n = rounds.coerceAtMost(40)
        val gap = 4.dp.toPx()
        val w = ((size.width - gap * (n - 1)) / n).coerceAtMost(26.dp.toPx())
        val total = w * n + gap * (n - 1)
        var x = (size.width - total) / 2
        for (i in 1..n) {
            val done = i < current || (i == current && !workNow) || live.programComplete
            val color = when {
                done && i in skipped -> main.main.copy(alpha = 0.35f)
                done -> main.main
                i == current -> main.main.copy(alpha = pulse.value)
                else -> c.text.copy(alpha = 0.12f)
            }
            drawRoundRect(color, androidx.compose.ui.geometry.Offset(x, size.height / 2 - 3.dp.toPx()), androidx.compose.ui.geometry.Size(w, 6.dp.toPx()), androidx.compose.ui.geometry.CornerRadius(3.dp.toPx()))
            x += w + gap
        }
    }
}

private data class Tile(val label: String, val value: String, val unit: String? = null, val color: Color = Color.Unspecified)

private val HeartRed = Color(0xFFFF4D6D)

private fun kmh(v: Double?) = v?.let { Fmt.decimal(it) } ?: "–"

/** The numbers under the clock, the most important first. */
private fun tiles(live: LiveWorkout, total: String?): List<Tile> = buildList {
    val hr = live.heartRate?.takeIf { live.hrConnection == HeartRateState.Connection.CONNECTED }
        ?.let { Tile(tr("Пулс", "Heart rate"), "$it", tr("уд/мин", "bpm"), HeartRed) }
    val kcal = live.kcal?.let { Tile(tr("Калории", "Calories"), "$it", tr("ккал", "kcal")) }
    when (live.activity) {
        ActivityType.RUN, ActivityType.WALK -> {
            add(Tile(tr("Разстояние", "Distance"), Fmt.km(live.distanceM), tr("км", "km")))
            if (live.targetPace > 0) {
                val target = Fmt.clock(live.targetPace * 1000L)
                add(Tile(tr("Темпо · цел $target", "Pace · target $target"), Fmt.pace(live.paceNow), tr("/км", "/km"), paceColor(live.paceZone)))
            } else {
                add(Tile(tr("Темпо", "Pace"), Fmt.pace(live.paceNow), tr("/км", "/km")))
            }
            hr?.let(::add)
            add(Tile(tr("Средно", "Average"), Fmt.pace(live.paceAvg), tr("/км", "/km")))
            if (live.cadence != null) add(Tile(tr("Каденс", "Cadence"), "${live.cadence}", tr("кр/мин", "spm"))) else add(Tile(tr("Крачки", "Steps"), Fmt.int(live.steps)))
        }
        ActivityType.BIKE -> {
            val average = Tile(tr("Средна", "Average"), kmh(live.speedAvg), Fmt.unitKmh)
            add(Tile(tr("Скорост", "Speed"), kmh(live.speedNow), Fmt.unitKmh))
            add(Tile(tr("Разстояние", "Distance"), Fmt.km(live.distanceM), Fmt.unitKm))
            if (live.bikeLink == BikeState.Link.LIVE) {
                add(Tile(tr("Мощност", "Power"), "${live.power ?: "–"}", tr("вата", "W")))
                add(Tile(tr("Каденс", "Cadence"), "${live.cadence ?: "–"}", tr("об/мин", "rpm")))
                val low = (live.battery ?: 100) <= RideMeter.LOW.first()
                add(Tile(tr("Батерия", "Battery"), "${live.battery ?: "–"}", "%", if (low) Color(0xFFFFB020) else Color.Unspecified))
                live.rangeKm?.let { add(Tile(tr("Остават около", "Left, about"), "$it", Fmt.unitKm)) }
                add(average)
            } else {
                add(average)
                add(Tile(tr("Най-висока", "Highest"), kmh(live.speedMax), Fmt.unitKmh))
            }
            hr?.let(::add)
            kcal?.let(::add)
        }
        ActivityType.ROPE -> {
            if (live.jumpCounter) {
                add(Tile(tr("Скокове", "Jumps"), Fmt.int(live.jumps)))
                add(Tile(tr("Честота", "Rate"), live.jumpRate?.toString() ?: "–", tr("ск/мин", "jumps/min")))
            }
            hr?.let(::add)
            kcal?.let(::add)
            if (live.program != null) add(Tile(tr("Кръг", "Round"), "${live.currentPhase?.round?.coerceAtLeast(1) ?: 1}/${live.program.rounds}"))
        }
        // The pulse is in the top bar; nothing else to look at while breathing or in a pose.
        ActivityType.BREATH, ActivityType.BIO -> Unit
        ActivityType.FREE -> {
            // Set back to zero on the way: the clock shows the count, and here is all of it.
            total?.let { add(Tile(tr("Общо време", "Total time"), it)) }
            add(Tile(tr("Обиколки", "Laps"), "${live.laps.size}"))
            add(Tile(tr("Последна", "Last"), live.laps.lastOrNull()?.let { Fmt.clock(it.durationMs) } ?: "–:––"))
            hr?.let(::add)
            kcal?.let(::add)
        }
    }
}

/**
 * One panel instead of a pile of cards: the two main numbers big enough to read while running,
 * the rest in a row under them, or in two on a [tall] screen.
 */
@Composable
private fun StatsPanel(live: LiveWorkout, ticker: State<Long>, tall: Boolean) = LimitedLetters(1.15f) {
    val c = LocalRitam.current
    val total by remember(live) { derivedStateOf { if (live.earlier.isEmpty()) null else Fmt.clock(live.wholeMs(ticker.value)) } }
    val all = tiles(live, total)
    if (all.isEmpty()) return@LimitedLetters
    val main = all.take(2)
    // Only a bike has that much to tell.
    val rows = if (live.activity == ActivityType.BIKE && tall) 2 else 1
    val rest = all.drop(2).chunked(3).take(rows)
    val line = c.text.copy(alpha = 0.08f)
    GlassCard(Modifier.fillMaxWidth(), padding = PaddingValues(horizontal = 6.dp, vertical = 12.dp), shape = RoundedCornerShape(28.dp)) {
        Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
            main.forEachIndexed { i, t ->
                if (i > 0) Box(Modifier.width(1.dp).fillMaxHeight().padding(vertical = 4.dp).background(line))
                Metric(t, big = true, Modifier.weight(1f))
            }
        }
        if (rest.isNotEmpty()) {
            Box(Modifier.padding(horizontal = 12.dp, vertical = 9.dp).fillMaxWidth().height(1.dp).background(line))
            rest.forEachIndexed { i, row ->
                if (i > 0) Spacer(Modifier.height(8.dp))
                Row(Modifier.fillMaxWidth()) {
                    row.forEach { t -> Metric(t, big = false, Modifier.weight(1f)) }
                    // Under one another, also when the last row is shorter.
                    if (i > 0) repeat(rest[0].size - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }
}

@Composable
private fun Metric(t: Tile, big: Boolean, modifier: Modifier) {
    val c = LocalRitam.current
    Column(modifier.padding(start = 12.dp, end = if (big) 12.dp else 0.dp)) {
        FitText(t.label, MaterialTheme.typography.labelSmall, c.muted)
        NumberWithUnit(
            t.value, t.unit,
            if (big) NumberStyle.copy(fontSize = 44.sp, lineHeight = 46.sp) else NumberStyle.copy(fontSize = 27.sp, lineHeight = 30.sp),
            if (t.color == Color.Unspecified) c.text else t.color,
            if (big) MaterialTheme.typography.labelMedium else MaterialTheme.typography.labelSmall.copy(letterSpacing = 0.sp), c.muted,
        )
    }
}

/** Green on target, amber when too slow, blue when too fast. */
private fun paceColor(zone: PaceZone?): Color = when (zone) {
    PaceZone.ON_TARGET -> Color(0xFF34D399)
    PaceZone.SLOW -> Color(0xFFFFB020)
    PaceZone.FAST -> Color(0xFF38BDF8)
    null -> Color.Unspecified
}

/** A wide main button that is easy to hit on the run, with the rarer ones at its sides. */
@Composable
private fun Controls(live: LiveWorkout, accent: Accent, actions: WorkoutActions) {
    val c = LocalRitam.current
    val sideBg = Brush.linearGradient(listOf(c.text.copy(alpha = 0.12f), c.text.copy(alpha = 0.08f)))
    val counting = live.status == WorkoutStatus.COUNTDOWN
    val paused = live.status == WorkoutStatus.PAUSED
    // Nothing done yet: nothing to save, and nothing to lose by leaving.
    val begins = counting || live.ready
    val kept = live.earlier.isNotEmpty()
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.Top) {
        when {
            counting -> Side(tr("Отказ", "Cancel")) { RoundButton(actions.cancelStart, size = SIDE, background = sideBg, shape = SideShape) { Icon(Icons.Rounded.Close, tr("Отказ", "Cancel"), tint = c.text) } }
            // What was counted before the reset is only left by saving it.
            live.ready && kept -> Unit
            live.ready -> Side(tr("Изход", "Leave")) { RoundButton(actions.discard, size = SIDE, background = sideBg, shape = SideShape) { Icon(Icons.Rounded.Close, tr("Изход", "Leave"), tint = c.text) } }
            paused -> Side(tr("Задръж за нулиране", "Hold to reset")) { HoldButton(actions.reset, accent, size = SIDE, background = sideBg, shape = SideShape) { Icon(Icons.Rounded.RestartAlt, tr("Нулирай", "Reset"), tint = c.text) } }
            live.currentPhase?.kind == PhaseKind.POSE_READY -> Side(tr("Започни", "Begin")) { RoundButton(actions.next, size = SIDE, background = sideBg, shape = SideShape) { Icon(Icons.Rounded.SkipNext, tr("Започни", "Begin"), tint = c.text) } }
            live.currentPhase?.kind == PhaseKind.POSE_HOLD -> Side(tr("Следващо", "Next")) { RoundButton(actions.next, size = SIDE, background = sideBg, shape = SideShape) { Icon(Icons.Rounded.SkipNext, tr("Следващо", "Next"), tint = c.text) } }
            live.phases.isEmpty() -> Side(tr("Обиколка", "Lap")) { RoundButton(actions.lap, size = SIDE, background = sideBg, shape = SideShape) { Icon(Icons.Rounded.Flag, tr("Обиколка", "Lap"), tint = c.text) } }
        }
        MainButton(
            icon = if (counting || paused) Icons.Rounded.PlayArrow else Icons.Rounded.Pause,
            label = if (begins) tr("Старт", "Start") else if (paused) tr("Продължи", "Resume") else tr("Пауза", "Pause"),
            accent = accent,
            // Running it is a soft square; at rest it becomes round, like the play button it is.
            round = counting || paused,
            onClick = if (counting) actions.skipCountdown else if (paused) actions.resume else actions.pause,
            modifier = Modifier.weight(1f),
        )
        if (!begins || (live.ready && kept)) Side(tr("Задръж за край", "Hold to finish")) { HoldButton(actions.finish, accent, size = SIDE, background = sideBg, shape = SideShape) { Icon(Icons.Rounded.Stop, tr("Край", "Finish"), tint = c.text) } }
    }
}

private val SIDE = 72.dp
private val SideShape = RoundedCornerShape(24.dp)

@Composable
private fun MainButton(icon: ImageVector, label: String, accent: Accent, round: Boolean, onClick: () -> Unit, modifier: Modifier) {
    val haptic = LocalHapticFeedback.current
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val corner by animateDpAsState(if (pressed) 18.dp else if (round) 36.dp else 26.dp, spring(dampingRatio = 0.5f, stiffness = 500f), label = "mainCorner")
    val scale by animateFloatAsState(if (pressed) 0.96f else 1f, spring(dampingRatio = 0.5f, stiffness = 500f), label = "mainScale")
    val style = MaterialTheme.typography.titleLarge.copy(fontSize = 21.sp)
    // As wide as the longest thing it ever says, so that it doesn't change its shape between them.
    val longest = tr("Продължи", "Resume")
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val wordWidth = remember(longest, style, density) { with(density) { measurer.measure(longest, style, maxLines = 1, softWrap = false).size.width.toDp() } }
    BoxWithConstraints(
        modifier
            .height(SIDE)
            .graphicsLayer {
                scaleX = scale; scaleY = scale
                shape = RoundedCornerShape(corner)
                clip = true
            }
            .background(Brush.linearGradient(listOf(accent.glow, accent.main, accent.deep)))
            .clickable(interaction, indication = null) {
                haptic.performHapticFeedback(HapticFeedbackType.Confirm)
                onClick()
            }
            .padding(horizontal = 12.dp),
        contentAlignment = Alignment.Center,
    ) {
        val sign = @Composable { size: Dp ->
            AnimatedContent(icon, transitionSpec = { (scaleIn(spring(dampingRatio = 0.5f), initialScale = 0.4f) + fadeIn(tween(150))) togetherWith (scaleOut(tween(150), targetScale = 0.4f) + fadeOut(tween(150))) }, label = "mainIcon") {
                Icon(it, null, tint = accent.on, modifier = Modifier.size(size))
            }
        }
        if (wordWidth + 44.dp <= maxWidth) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                sign(38.dp)
                Spacer(Modifier.width(6.dp))
                FitText(label, style, accent.on)
            }
        } else {
            // Beside the sign there is no room for the word (a narrow phone, large letters): under it there is.
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                sign(34.dp)
                LimitedLetters(1.3f) { FitText(label, style.copy(fontSize = 19.sp, lineHeight = 22.sp), accent.on) }
            }
        }
    }
}

@Composable
private fun Side(label: String, content: @Composable () -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.width(76.dp)) {
        content()
        Spacer(Modifier.height(5.dp))
        // Always as high as two lines, so that nothing above it moves when a longer word comes.
        Box(Modifier.heightIn(min = with(LocalDensity.current) { 28.sp.toDp() })) {
            FitText(label, MaterialTheme.typography.labelSmall.copy(letterSpacing = 0.sp, lineHeight = 14.sp), LocalRitam.current.muted, maxLines = 2, textAlign = TextAlign.Center)
        }
    }
}

/** Blocks accidental taps (phone in hand while running); hold the button to unlock. */
@Composable
private fun LockOverlay(accent: Accent, onUnlock: () -> Unit) {
    val c = LocalRitam.current
    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.25f))
            .pointerInput(Unit) { awaitEachGesture { awaitFirstDown().consume() } },
        contentAlignment = Alignment.BottomCenter,
    ) {
        Column(
            Modifier.navigationBarsPadding().padding(bottom = 36.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            HoldButton(onUnlock, accent, size = 76.dp, holdMs = 1200, background = Brush.linearGradient(listOf(accent.main, accent.deep))) {
                Icon(Icons.Rounded.Lock, null, tint = Color.White, modifier = Modifier.size(32.dp))
            }
            Spacer(Modifier.height(10.dp))
            Text(tr("Задръж за отключване", "Hold to unlock"), style = MaterialTheme.typography.labelLarge, color = c.text)
        }
    }
}

