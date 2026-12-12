package bg.evolution.ritam.ui.workout

import android.app.Activity
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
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
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Flag
import androidx.compose.material.icons.rounded.GpsFixed
import androidx.compose.material.icons.rounded.GpsNotFixed
import androidx.compose.material.icons.rounded.GpsOff
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import bg.evolution.ritam.AppGraph
import bg.evolution.ritam.core.ActivityType
import bg.evolution.ritam.core.Fmt
import bg.evolution.ritam.core.PaceZone
import bg.evolution.ritam.core.PhaseKind
import bg.evolution.ritam.sensors.GpsState
import bg.evolution.ritam.sensors.GpsStatus
import bg.evolution.ritam.sensors.HeartRateState
import bg.evolution.ritam.ui.components.ActivityBadge
import bg.evolution.ritam.ui.components.AuroraBackground
import bg.evolution.ritam.ui.components.HoldButton
import bg.evolution.ritam.ui.components.ProgressRing
import bg.evolution.ritam.ui.components.RollingNumber
import bg.evolution.ritam.ui.components.RoundButton
import bg.evolution.ritam.ui.components.StatTile
import bg.evolution.ritam.ui.components.rememberTicker
import bg.evolution.ritam.ui.theme.Accent
import bg.evolution.ritam.ui.theme.LocalRitam
import bg.evolution.ritam.ui.theme.NumberStyle
import bg.evolution.ritam.ui.theme.RestAccent
import bg.evolution.ritam.ui.theme.accentOf
import bg.evolution.ritam.workout.LiveWorkout
import bg.evolution.ritam.workout.WorkoutStatus
import bg.evolution.ritam.core.tr
import androidx.compose.animation.slideInVertically
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.draw.shadow
import bg.evolution.ritam.core.BreathPattern
import bg.evolution.ritam.core.IntervalProgram
import bg.evolution.ritam.core.breathTitle
import kotlinx.coroutines.launch

@Composable
fun WorkoutScreen(graph: AppGraph) {
    val live by graph.workout.state.collectAsStateWithLifecycle()
    val settings by graph.settings.flow.collectAsStateWithLifecycle()
    val voice by graph.voice.state.collectAsStateWithLifecycle()
    val gps by graph.gps.status.collectAsStateWithLifecycle()
    val c = LocalController(graph)
    val context = LocalContext.current
    BackHandler { (context as? Activity)?.moveTaskToBack(true) }
    // Breathing is followed on the screen, so it stays on.
    if (settings.keepScreenOn || live.activity == ActivityType.BREATH) {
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
private fun WorkoutTip(onDismiss: () -> Unit) {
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
                "Големият бутон е пауза. За да приключиш и да запазиш, задръж бутона вдясно. Катинарът горе заключва екрана, за да не натиснеш нещо случайно. Можеш да заключиш и телефона — гласът продължава.",
                "The big button pauses. To finish and save, hold the button on the right. The padlock at the top locks the screen so nothing gets pressed by accident. You can lock the phone too — the voice keeps going.",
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
)

@Composable
private fun LocalController(graph: AppGraph) = remember(graph) {
    val w = graph.workout
    WorkoutActions(w::pause, w::resume, w::lap, { w.finish() }, w::discard, w::skipCountdown)
}

@Composable
fun WorkoutContent(live: LiveWorkout, speaking: String?, gps: GpsStatus, actions: WorkoutActions, ticker: State<Long> = rememberTicker(live.isLive)) {
    val phase = live.currentPhase?.takeIf { !live.programComplete }
    val calm = phase != null && phase.kind != PhaseKind.WORK && !phase.kind.breath
    val accent = if (calm) RestAccent else accentOf(live.activity)
    val paused = live.status == WorkoutStatus.PAUSED
    var locked by remember { mutableStateOf(false) }
    var confirmDiscard by remember { mutableStateOf(false) }

    Box(Modifier.fillMaxSize()) {
        AuroraBackground(accent, intensity = if (paused) 0.45f else 1f)
        Column(
            Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            TopBar(live, gps, accent, locked) { locked = !locked }
            if (live.breath != null) {
                BreathView(live, ticker, actions.skipCountdown, Modifier.fillMaxWidth().weight(1f))
                Text(
                    breathProgress(live, live.breath, live.activeMs(ticker.value)),
                    style = MaterialTheme.typography.labelLarge, color = LocalRitam.current.muted,
                    modifier = Modifier.padding(vertical = 8.dp),
                )
                RoundDots(live, accent)
                Spacer(Modifier.height(10.dp))
                StatsGrid(live)
                Spacer(Modifier.height(14.dp))
                Controls(live, accent, actions) { confirmDiscard = true }
                Spacer(Modifier.height(12.dp))
            } else {
            BoxWithConstraints(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                val ring = minOf(maxWidth * 0.92f, maxHeight * 0.98f)
                Box(Modifier.size(ring), contentAlignment = Alignment.Center) {
                    ProgressRing(
                        progress = {
                            val now = ticker.value
                            if (live.status == WorkoutStatus.COUNTDOWN) ((live.countdownEndsAt - now).coerceAtLeast(0) % 1000) / 1000f else live.ringProgress(now)
                        },
                        accent = accent,
                        modifier = Modifier.fillMaxSize(),
                        stroke = 13.dp,
                    )
                    RingCenter(live, ticker, accent, ring.value, actions)
                }
            }
            Subtitle(speaking, accent)
            if (live.phases.isNotEmpty()) RoundDots(live, accent)
            Spacer(Modifier.height(10.dp))
            StatsGrid(live)
            Spacer(Modifier.height(14.dp))
            Controls(live, accent, actions) { confirmDiscard = true }
            Spacer(Modifier.height(12.dp))
            }
        }
        AnimatedVisibility(locked, enter = fadeIn(), exit = fadeOut()) { LockOverlay(accent) { locked = false } }
    }

    if (confirmDiscard) {
        AlertDialog(
            onDismissRequest = { confirmDiscard = false },
            title = { Text(tr("Да изтрия ли тренировката?", "Delete this workout?")) },
            text = { Text(tr("Няма да бъде запазена в дневника.", "It won’t be saved in the journal.")) },
            confirmButton = { TextButton({ confirmDiscard = false; actions.discard() }) { Text(tr("Изтрий", "Delete")) } },
            dismissButton = { TextButton({ confirmDiscard = false }) { Text(tr("Отказ", "Cancel")) } },
        )
    }
}

@Composable
private fun TopBar(live: LiveWorkout, gps: GpsStatus, accent: Accent, locked: Boolean, onLock: () -> Unit) {
    val c = LocalRitam.current
    Row(Modifier.fillMaxWidth().padding(top = 10.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        ActivityBadge(live.activity, accentOf(live.activity), size = 38.dp)
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(live.activity.title, style = MaterialTheme.typography.titleMedium, color = c.text, maxLines = 1)
            val sub = when {
                live.status == WorkoutStatus.COUNTDOWN -> tr("Приготви се", "Get ready")
                live.autoPaused -> tr("Автоматична пауза", "Auto pause")
                live.status == WorkoutStatus.PAUSED -> tr("Пауза", "Paused")
                live.breath != null -> BreathPattern.displayName(live.breath.saved)
                live.program != null -> IntervalProgram.displayName(live.program.name)
                else -> tr("Свободна тренировка", "Free workout")
            }
            AnimatedContent(sub, transitionSpec = { fadeIn(tween(250)) togetherWith fadeOut(tween(200)) }, label = "sub") {
                Text(it, style = MaterialTheme.typography.bodySmall, color = if (live.status == WorkoutStatus.PAUSED) accent.main else c.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        if (live.activity.usesGps) GpsDot(live, gps)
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
    val blink = rememberInfiniteTransition(label = "gps").animateFloat(1f, 0.35f, infiniteRepeatable(tween(700), RepeatMode.Reverse), label = "gpsBlink")
    val searching = gps.state == GpsState.SEARCHING
    Icon(icon, "GPS", tint = color, modifier = Modifier.size(22.dp).alpha(if (searching) blink.value else 1f))
}

@Composable
private fun HeartDot(live: LiveWorkout) {
    val beat = rememberInfiniteTransition(label = "heart")
    val bpm = live.heartRate ?: 60
    val s by beat.animateFloat(1f, 1.18f, infiniteRepeatable(tween((60_000 / bpm / 2).coerceIn(150, 600)), RepeatMode.Reverse), label = "heartBeat")
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Rounded.Favorite, tr("Пулс", "Heart rate"), tint = Color(0xFFFF4D6D), modifier = Modifier.size((18 * if (live.heartRate != null) s else 1f).dp))
        Spacer(Modifier.width(3.dp))
        Text(live.heartRate?.toString() ?: "–", style = NumberStyle.copy(fontSize = 22.sp), color = Color(0xFFFF4D6D))
    }
}

@Composable
private fun RingCenter(live: LiveWorkout, ticker: State<Long>, accent: Accent, ringDp: Float, actions: WorkoutActions) {
    val c = LocalRitam.current
    val big = (ringDp * 0.27f).coerceIn(58f, 104f)
    when (live.status) {
        WorkoutStatus.COUNTDOWN -> {
            val left = (((live.countdownEndsAt - ticker.value) + 999) / 1000).toInt().coerceAtLeast(1)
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
                ) { n -> Text("$n", style = NumberStyle.copy(fontSize = (big * 1.7f).sp, fontWeight = FontWeight.Bold), color = c.text) }
                Text(tr("Докосни за старт", "Tap to start"), style = MaterialTheme.typography.labelMedium, color = c.muted)
            }
        }
        else -> {
            val phase = live.currentPhase?.takeIf { !live.programComplete }
            if (phase != null) PhaseClock(live, ticker, accent, big) else Stopwatch(live, ticker, accent, big)
        }
    }
}

@Composable
private fun Stopwatch(live: LiveWorkout, ticker: State<Long>, accent: Accent, big: Float) {
    val c = LocalRitam.current
    val active = live.activeMs(ticker.value)
    val paused = live.status == WorkoutStatus.PAUSED
    val blink = rememberInfiniteTransition(label = "pausedBlink").animateFloat(1f, 0.3f, infiniteRepeatable(tween(800), RepeatMode.Reverse), label = "blink")
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.alpha(if (paused) blink.value else 1f)) {
        Text(if (paused) tr("ПАУЗА", "PAUSED") else tr("ВРЕМЕ", "TIME"), style = MaterialTheme.typography.labelMedium.copy(letterSpacing = 2.sp), color = if (paused) accent.main else c.muted)
        val hours = active >= 3_600_000
        Row(verticalAlignment = Alignment.Bottom) {
            RollingNumber(Fmt.clock(active), NumberStyle.copy(fontSize = (if (hours) big * 0.78f else big).sp, lineHeight = (big * 1.05f).sp), color = c.text)
            Text(
                ".${Fmt.tenths(active)}",
                style = NumberStyle.copy(fontSize = (big * 0.42f).sp),
                color = accent.main,
                modifier = Modifier.padding(bottom = (big * 0.14f).dp),
            )
        }
        val every = live.timeEveryMs
        if (every > 0 && !paused) {
            val next = every - active % every
            Text(tr("следващо съобщение след ${Fmt.countdown(next)}", "next announcement in ${Fmt.countdown(next)}"), style = MaterialTheme.typography.labelSmall, color = c.faint)
        }
    }
}

@Composable
private fun PhaseClock(live: LiveWorkout, ticker: State<Long>, accent: Accent, big: Float) {
    val c = LocalRitam.current
    val phase = live.currentPhase ?: return
    val active = live.activeMs(ticker.value)
    val left = (phase.endMs - active).coerceAtLeast(0)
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
        RollingNumber(Fmt.countdown(left), NumberStyle.copy(fontSize = big.sp, lineHeight = (big * 1.05f).sp), color = c.text, countingUp = false)
        if (phase.round > 0) {
            Text(tr("кръг ${phase.round} от ${live.rounds}", "round ${phase.round} of ${live.rounds}"), style = MaterialTheme.typography.labelLarge, color = c.muted)
        }
        Text(tr("общо ${Fmt.clock(active)}", "total ${Fmt.clock(active)}"), style = MaterialTheme.typography.labelSmall, color = c.faint)
    }
}

/** The coach's last sentence, shown as a subtitle while it is spoken. */
@Composable
private fun Subtitle(text: String?, accent: Accent) {
    val c = LocalRitam.current
    Box(Modifier.fillMaxWidth().heightIn(min = 44.dp), contentAlignment = Alignment.Center) {
        AnimatedContent(
            text,
            transitionSpec = { (fadeIn(tween(250)) + slideInVertically { it / 3 }) togetherWith (fadeOut(tween(250)) + slideOutVertically { -it / 3 }) },
            label = "subtitle",
        ) { t ->
            if (t != null) {
                Text(
                    t,
                    style = MaterialTheme.typography.bodyMedium,
                    color = c.text,
                    textAlign = TextAlign.Center,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .clip(RoundedCornerShape(18.dp))
                        .background(accent.main.copy(alpha = 0.16f))
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                )
            }
        }
    }
}

/** One dot per round: done ones filled, the current one pulsing. */
@Composable
private fun RoundDots(live: LiveWorkout, accent: Accent) {
    val c = LocalRitam.current
    val rounds = live.rounds.takeIf { it > 0 } ?: return
    val current = live.currentPhase?.round ?: 0
    // A round is done after its work; a breathing cycle only after its last breath.
    val workNow = live.currentPhase?.kind == PhaseKind.WORK || live.breath != null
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

@Composable
private fun StatsGrid(live: LiveWorkout) {
    val tiles = buildList {
        val hr = live.heartRate?.takeIf { live.hrConnection == HeartRateState.Connection.CONNECTED }
        when (live.activity) {
            ActivityType.RUN, ActivityType.WALK -> {
                add(Tile(tr("Разстояние", "Distance"), Fmt.km(live.distanceM), tr("км", "km")))
                if (live.targetPace > 0) {
                    add(Tile(tr("Темпо · цел ${Fmt.clock(live.targetPace * 1000L)}", "Pace · target ${Fmt.clock(live.targetPace * 1000L)}"), Fmt.pace(live.paceNow), tr("/км", "/km"), paceColor(live.paceZone)))
                } else {
                    add(Tile(tr("Темпо", "Pace"), Fmt.pace(live.paceNow), tr("/км", "/km")))
                }
                if (hr != null) add(Tile(tr("Пулс", "Heart rate"), "$hr", tr("уд/мин", "bpm"), Color(0xFFFF4D6D)))
                add(Tile(tr("Средно темпо", "Avg pace"), Fmt.pace(live.paceAvg), tr("/км", "/km")))
                if (live.cadence != null) add(Tile(tr("Каденс", "Cadence"), "${live.cadence}", tr("кр/мин", "spm"))) else add(Tile(tr("Крачки", "Steps"), Fmt.int(live.steps)))
            }
            ActivityType.ROPE -> {
                if (live.jumpCounter) {
                    add(Tile(tr("Скокове", "Jumps"), Fmt.int(live.jumps)))
                    add(Tile(tr("Честота", "Rate"), live.jumpRate?.toString() ?: "–", tr("ск/мин", "jumps/min")))
                }
                if (hr != null) add(Tile(tr("Пулс", "Heart rate"), "$hr", tr("уд/мин", "bpm"), Color(0xFFFF4D6D)))
                live.kcal?.let { add(Tile(tr("Калории", "Calories"), "$it", tr("ккал", "kcal"))) }
                if (live.program != null) add(Tile(tr("Кръг", "Round"), "${live.currentPhase?.round?.coerceAtLeast(1) ?: 1}/${live.program.rounds}"))
            }
            ActivityType.BREATH -> {
                if (hr != null) add(Tile(tr("Пулс", "Heart rate"), "$hr", tr("уд/мин", "bpm"), Color(0xFFFF4D6D)))
            }
            ActivityType.FREE -> {
                if (hr != null) add(Tile(tr("Пулс", "Heart rate"), "$hr", tr("уд/мин", "bpm"), Color(0xFFFF4D6D)))
                add(Tile(tr("Обиколки", "Laps"), "${live.laps.size}"))
                add(Tile(tr("Последна", "Last"), live.laps.lastOrNull()?.let { Fmt.clock(it.durationMs) } ?: "–:––"))
                live.kcal?.let { add(Tile(tr("Калории", "Calories"), "$it", tr("ккал", "kcal"))) }
            }
        }
    }.take(4)
    if (tiles.isEmpty()) return
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        tiles.chunked(2).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                row.forEach { t -> StatTile(t.label, t.value, Modifier.weight(1f), t.unit, t.color) }
                if (row.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}

/** Green on target, amber when too slow, blue when too fast. */
private fun paceColor(zone: PaceZone?): Color = when (zone) {
    PaceZone.ON_TARGET -> Color(0xFF34D399)
    PaceZone.SLOW -> Color(0xFFFFB020)
    PaceZone.FAST -> Color(0xFF38BDF8)
    null -> Color.Unspecified
}

@Composable
private fun Controls(live: LiveWorkout, accent: Accent, actions: WorkoutActions, onDiscard: () -> Unit) {
    val c = LocalRitam.current
    val side = 62.dp
    val sideBg = Brush.linearGradient(listOf(c.text.copy(alpha = 0.1f), c.text.copy(alpha = 0.06f)))
    val mainBg = Brush.linearGradient(listOf(accent.glow, accent.main, accent.deep))
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.Top) {
        when (live.status) {
            WorkoutStatus.COUNTDOWN -> {
                Labeled(tr("Отказ", "Cancel")) { RoundButton(actions.discard, size = side, background = sideBg) { Icon(Icons.Rounded.Close, null, tint = c.text) } }
                Labeled(tr("Старт", "Start")) { RoundButton(actions.skipCountdown, size = 88.dp, background = mainBg) { Icon(Icons.Rounded.PlayArrow, null, tint = Color.White, modifier = Modifier.size(44.dp)) } }
                Spacer(Modifier.width(side))
            }
            WorkoutStatus.PAUSED -> {
                Labeled(tr("Изтрий", "Delete")) { RoundButton(onDiscard, size = side, background = sideBg) { Icon(Icons.Rounded.DeleteOutline, null, tint = c.text) } }
                Labeled(tr("Продължи", "Resume")) { RoundButton(actions.resume, size = 88.dp, background = mainBg) { Icon(Icons.Rounded.PlayArrow, null, tint = Color.White, modifier = Modifier.size(46.dp)) } }
                Labeled(tr("Задръж за край", "Hold to finish")) { HoldButton(actions.finish, accent, size = side, background = sideBg) { Icon(Icons.Rounded.Stop, null, tint = c.text) } }
            }
            else -> {
                if (live.phases.isEmpty()) {
                    Labeled(tr("Обиколка", "Lap")) { RoundButton(actions.lap, size = side, background = sideBg) { Icon(Icons.Rounded.Flag, null, tint = c.text) } }
                } else {
                    Spacer(Modifier.width(side))
                }
                Labeled(tr("Пауза", "Pause")) { RoundButton(actions.pause, size = 88.dp, background = mainBg) { Icon(Icons.Rounded.Pause, null, tint = Color.White, modifier = Modifier.size(44.dp)) } }
                Labeled(tr("Задръж за край", "Hold to finish")) { HoldButton(actions.finish, accent, size = side, background = sideBg) { Icon(Icons.Rounded.Stop, null, tint = c.text) } }
            }
        }
    }
}

@Composable
private fun Labeled(label: String, content: @Composable () -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.width(96.dp)) {
        Box(Modifier.height(88.dp), contentAlignment = Alignment.Center) { content() }
        Spacer(Modifier.height(4.dp))
        Text(label, style = MaterialTheme.typography.labelSmall, color = LocalRitam.current.muted, maxLines = 1)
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

