package bg.evolution.ritam.watch.ui

import android.os.SystemClock
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.DirectionsRun
import androidx.compose.material.icons.automirrored.rounded.DirectionsWalk
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Air
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Flag
import androidx.compose.material.icons.rounded.Loop
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.wear.compose.foundation.lazy.TransformingLazyColumn
import androidx.wear.compose.foundation.lazy.rememberTransformingLazyColumnState
import androidx.wear.compose.material3.AlertDialog
import androidx.wear.compose.material3.AlertDialogDefaults
import androidx.wear.compose.material3.AppScaffold
import androidx.wear.compose.material3.Button
import androidx.wear.compose.material3.ButtonDefaults
import androidx.wear.compose.material3.CircularProgressIndicator
import androidx.wear.compose.material3.ColorScheme
import androidx.wear.compose.material3.FilledIconButton
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.IconButtonDefaults
import androidx.wear.compose.material3.ListHeader
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.Text
import androidx.wear.compose.material3.TimeText
import bg.evolution.ritam.watch.HeartRateService
import bg.evolution.ritam.watch.PhoneLink
import bg.evolution.ritam.watch.PhoneState
import bg.evolution.ritam.watch.R
import bg.evolution.ritam.watch.Received
import bg.evolution.ritam.wearlink.Command
import bg.evolution.ritam.wearlink.LinkPaceZone
import bg.evolution.ritam.wearlink.LinkPhase
import bg.evolution.ritam.wearlink.LinkStatus
import bg.evolution.ritam.wearlink.Snapshot
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.delay
import java.util.Locale
import bg.evolution.ritam.watch.tr

private val Numbers = FontFamily(Font(R.font.sofia_sans_extra_condensed, FontWeight.SemiBold))
private val Sofia = FontFamily(Font(R.font.sofia_sans, FontWeight.Normal), Font(R.font.sofia_sans, FontWeight.SemiBold))
private val Muted = Color(0xFFA1A1AA)
private val Heart = Color(0xFFFF4D6D)
private val Rest = Color(0xFF38BDF8)

internal data class Kind(val key: String, val title: String, val color: Color, val deep: Color, val icon: ImageVector)

private val KINDS = listOf(
    Kind("RUN", tr("Бягане", "Run"), Color(0xFFFF5E3A), Color(0xFFE8265E), Icons.AutoMirrored.Rounded.DirectionsRun),
    Kind("WALK", tr("Ходене", "Walk"), Color(0xFFFFB020), Color(0xFFFF6A00), Icons.AutoMirrored.Rounded.DirectionsWalk),
    Kind("ROPE", tr("Въже", "Jump rope"), Color(0xFFA66BFF), Color(0xFF4F46E5), Icons.Rounded.Loop),
    Kind("FREE", tr("Хронометър", "Stopwatch"), Color(0xFF22D3B6), Color(0xFF0EA5E9), Icons.Rounded.Timer),
    Kind("BREATH", tr("Дишане", "Breathing"), Color(0xFF4ADE9A), Color(0xFF0E9F7A), Icons.Rounded.Air),
)

internal fun kind(key: String) = KINDS.firstOrNull { it.key == key } ?: KINDS.first { it.key == "FREE" }

private val BREATHS = setOf(LinkPhase.INHALE, LinkPhase.HOLD, LinkPhase.EXHALE)

/** The colour of a breath: in mint, hold gold, out blue. */
private fun breathColor(p: LinkPhase, fallback: Color) = when (p) {
    LinkPhase.INHALE -> Color(0xFF4ADE9A)
    LinkPhase.HOLD -> Color(0xFFFCD34D)
    LinkPhase.EXHALE -> Color(0xFF8FA8FF)
    else -> fallback
}

/** Ritam's dark look on the watch. */
@Composable
fun WearTheme(content: @Composable () -> Unit) {
    val scheme = ColorScheme(
        primary = Color(0xFFFF5E3A), onPrimary = Color.White, primaryContainer = Color(0xFF3A1A14), onPrimaryContainer = Color.White,
        surfaceContainer = Color(0xFF1C1C22), surfaceContainerLow = Color(0xFF141418), surfaceContainerHigh = Color(0xFF26262E),
        onSurface = Color.White, onSurfaceVariant = Muted, background = Color.Black, onBackground = Color.White,
    )
    MaterialTheme(colorScheme = scheme, content = content)
}

@Composable
fun RitamWear(ambient: Boolean, ambientTick: Long) {
    WearTheme {
        val received by PhoneLink.state.collectAsStateWithLifecycle()
        val phone by PhoneLink.phone.collectAsStateWithLifecycle()
        val pending by PhoneLink.pending.collectAsStateWithLifecycle()
        val ownHr by HeartRateService.bpm.collectAsStateWithLifecycle()
        val context = LocalContext.current

        // The watch's pulse needs the heart-rate permission; asked once, on the first open.
        val askSensors = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (granted && received?.snapshot?.isLive == true) HeartRateService.start(context)
        }
        LaunchedEffect(Unit) { if (!HeartRateService.hasPermission(context)) askSensors.launch(HeartRateService.PERMISSION) }

        val snap = received?.snapshot
        LaunchedEffect(snap?.isLive) { if (snap?.isLive == true) HeartRateService.start(context) }

        // The summary of a finished workout stays until tapped or for a minute.
        var doneSeen by remember { mutableLongStateOf(-1L) }
        AppScaffold(timeText = { if (!ambient) TimeText() }) {
            val r = received
            when {
                r != null && r.snapshot.isLive -> LiveScreen(r, ownHr, ambient, ambientTick)
                r != null && r.snapshot.status == LinkStatus.FINISHED && doneSeen != r.at && SystemClock.elapsedRealtime() - r.at < 60_000 ->
                    DoneScreen(r.snapshot) { doneSeen = r.at }
                pending != null -> Waiting(kind(pending!!))
                phone == PhoneState.NOT_FOUND -> NoPhone { PhoneLink.hello() }
                else -> StartList(r?.snapshot?.problem.orEmpty()) { PhoneLink.command(Command.Start(it)) }
            }
        }
    }
}

// ---- start ---------------------------------------------------------------------------------

@Composable
internal fun StartList(problem: String, onStart: (String) -> Unit) {
    val state = rememberTransformingLazyColumnState()
    ScreenScaffold(scrollState = state) { padding ->
        TransformingLazyColumn(state = state, contentPadding = padding, modifier = Modifier.fillMaxSize()) {
            item { ListHeader { Text(tr("Ритъм", "Ritam"), fontFamily = Sofia, fontWeight = FontWeight.SemiBold) } }
            if (problem.isNotEmpty()) {
                item {
                    Text(
                        problem, color = Color(0xFFFFB020), textAlign = TextAlign.Center, fontSize = 13.sp,
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp),
                    )
                }
            }
            KINDS.forEach { k ->
                item {
                    Button(
                        onClick = { onStart(k.key) },
                        modifier = Modifier.fillMaxWidth(),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = Color(0xFF1C1C22), contentColor = Color.White,
                            secondaryContentColor = Muted, iconColor = Color.White,
                        ),
                        icon = {
                            Box(
                                Modifier.size(32.dp).clip(CircleShape).background(Brush.linearGradient(listOf(k.color, k.deep))),
                                contentAlignment = Alignment.Center,
                            ) { Icon(k.icon, null, tint = Color.White, modifier = Modifier.size(18.dp)) }
                        },
                        label = { Text(k.title, fontFamily = Sofia, fontWeight = FontWeight.SemiBold) },
                        secondaryLabel = { Text(tr("Старт на телефона", "Start on the phone"), color = Muted, fontSize = 11.sp) },
                    )
                }
            }
        }
    }
}

@Composable
internal fun Waiting(k: Kind) {
    Column(Modifier.fillMaxSize().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        CircularProgressIndicator(modifier = Modifier.size(42.dp))
        Spacer(Modifier.height(10.dp))
        Text(k.title, fontFamily = Sofia, fontWeight = FontWeight.SemiBold, fontSize = 18.sp)
        Text(tr("Стартира на телефона…", "Starting on the phone…"), color = Muted, fontSize = 12.sp, textAlign = TextAlign.Center)
    }
}

@Composable
internal fun NoPhone(onRetry: () -> Unit) {
    Column(Modifier.fillMaxSize().padding(22.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        Icon(Icons.Rounded.PhoneAndroid, null, tint = Muted, modifier = Modifier.size(28.dp))
        Spacer(Modifier.height(6.dp))
        Text(tr("Няма връзка с Ритъм на телефона", "Can’t reach Ritam on the phone"), textAlign = TextAlign.Center, fontSize = 14.sp)
        Spacer(Modifier.height(8.dp))
        FilledIconButton(onClick = onRetry) { Icon(Icons.Rounded.Loop, tr("Опитай пак", "Try again")) }
    }
}

// ---- live workout --------------------------------------------------------------------------

private fun clock(ms: Long): String {
    val s = (ms.coerceAtLeast(0) / 1000).toInt()
    return if (s >= 3600) String.format(Locale.ROOT, "%d:%02d:%02d", s / 3600, s / 60 % 60, s % 60)
    else String.format(Locale.ROOT, "%d:%02d", s / 60, s % 60)
}

/** Counts down: whole seconds rounded up, so "0:01" shows until the very end. */
private fun countdown(ms: Long): String = clock(((ms.coerceAtLeast(0) + 999) / 1000) * 1000)

private fun km(m: Double) = String.format(Locale.ROOT, "%.2f", m / 1000).replace('.', ',')

private fun pace(sec: Int) = if (sec <= 0) "–:––" else String.format(Locale.ROOT, "%d:%02d", sec / 60, sec % 60)

private fun paceColor(z: LinkPaceZone) = when (z) {
    LinkPaceZone.ON_TARGET -> Color(0xFF34D399)
    LinkPaceZone.SLOW -> Color(0xFFFFB020)
    LinkPaceZone.FAST -> Rest
    LinkPaceZone.NONE -> Color.White
}

@Composable
internal fun LiveScreen(r: Received, ownHr: Int?, ambient: Boolean, ambientTick: Long) {
    val s = r.snapshot
    val k = kind(s.activity)
    val now by produceState(SystemClock.elapsedRealtime(), ambient, ambientTick) {
        while (true) {
            value = SystemClock.elapsedRealtime()
            if (ambient) break
            delay(200)
        }
    }
    val since = (now - r.at).coerceAtLeast(0)
    val running = s.status == LinkStatus.RUNNING
    val active = s.activeMs + if (running) since else 0
    val phaseLeft = (s.phaseLeftMs - if (running) since else 0).coerceAtLeast(0)
    val countdownLeft = (s.countdownLeftMs - since).coerceAtLeast(0)
    val rest = s.phase == LinkPhase.REST || s.phase == LinkPhase.COOLDOWN
    val breath = s.phase in BREATHS
    val color = if (rest) Rest else breathColor(s.phase, k.color)
    val gps = s.activity == "RUN" || s.activity == "WALK"
    val hr = ownHr ?: s.heartRate.takeIf { it > 0 }
    var confirmFinish by remember { mutableStateOf(false) }

    val progress = when {
        s.status == LinkStatus.COUNTDOWN -> (countdownLeft % 1000) / 1000f
        s.phase != LinkPhase.NONE && s.phaseDurationMs > 0 -> 1f - phaseLeft.toFloat() / s.phaseDurationMs
        else -> (active % (if (s.timeEveryMs > 0) s.timeEveryMs else 60_000)).toFloat() / (if (s.timeEveryMs > 0) s.timeEveryMs else 60_000)
    }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        if (!ambient) {
            Canvas(Modifier.fillMaxSize().padding(3.dp)) {
                val stroke = 6.dp.toPx()
                val inset = stroke / 2
                val arcSize = Size(size.width - stroke, size.height - stroke)
                drawArc(Color.White.copy(alpha = 0.12f), -90f, 360f, false, Offset(inset, inset), arcSize, style = Stroke(stroke))
                drawArc(
                    Brush.sweepGradient(listOf(color.copy(alpha = 0.6f), color, color)), -90f, 360f * progress.coerceIn(0f, 1f), false,
                    Offset(inset, inset), arcSize, style = Stroke(stroke, cap = StrokeCap.Round),
                )
            }
        }
        Column(
            Modifier.fillMaxSize().padding(horizontal = 18.dp, vertical = 26.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            val label = when {
                s.status == LinkStatus.COUNTDOWN -> tr("ГОТОВИ", "READY")
                s.status == LinkStatus.PAUSED -> tr("ПАУЗА", "PAUSED")
                s.phase == LinkPhase.WORK -> if (gps) tr("БЪРЗО", "FAST") else tr("РАБОТА", "WORK")
                s.phase == LinkPhase.REST -> if (gps) tr("БАВНО", "EASY") else tr("ПОЧИВКА", "REST")
                s.phase == LinkPhase.WARMUP -> tr("ЗАГРЯВКА", "WARM-UP")
                s.phase == LinkPhase.COOLDOWN -> tr("РАЗПУСКАНЕ", "COOL-DOWN")
                s.phase == LinkPhase.INHALE -> tr("ВДИШАЙ", "BREATHE IN")
                s.phase == LinkPhase.HOLD -> tr("ЗАДРЪЖ", "HOLD")
                s.phase == LinkPhase.EXHALE -> tr("ИЗДИШАЙ", "BREATHE OUT")
                else -> k.title.uppercase()
            }
            Text(label, color = if (ambient) Muted else color, fontSize = 12.sp, fontFamily = Sofia, fontWeight = FontWeight.SemiBold, letterSpacing = 1.5.sp)
            val big = when {
                s.status == LinkStatus.COUNTDOWN -> "${((countdownLeft + 999) / 1000).coerceAtLeast(1)}"
                ambient && s.phase == LinkPhase.NONE -> tr("${active / 60_000} мин", "${active / 60_000} min")
                breath -> "${(phaseLeft + 999) / 1000}"
                s.phase != LinkPhase.NONE -> countdown(phaseLeft)
                else -> clock(active)
            }
            Text(big, style = TextStyle(fontFamily = Numbers, fontSize = if (big.length > 5) 40.sp else 50.sp, color = Color.White))
            val line = when {
                gps -> tr("${km(s.distanceM)} км · ${pace(s.paceNow)}", "${km(s.distanceM)} km · ${pace(s.paceNow)}")
                breath && s.rounds > 0 -> tr("Цикъл ${s.round.coerceAtLeast(1)}/${s.rounds}", "Cycle ${s.round.coerceAtLeast(1)}/${s.rounds}")
                s.rounds > 0 -> tr("Кръг ${s.round.coerceAtLeast(1)}/${s.rounds}", "Round ${s.round.coerceAtLeast(1)}/${s.rounds}") + if (s.jumps > 0) " · ${s.jumps}" else ""
                s.jumps > 0 -> tr("${s.jumps} скока", "${s.jumps} jumps")
                s.laps > 0 -> tr("Обиколки ${s.laps} · ${clock(s.lastLapMs)}", "Laps ${s.laps} · ${clock(s.lastLapMs)}")
                else -> null
            }
            if (line != null) {
                Text(
                    line, fontFamily = Numbers, fontSize = 18.sp, maxLines = 1,
                    color = if (gps && !ambient) paceColor(s.paceZone) else Color.White,
                )
            }
            if (s.phase != LinkPhase.NONE && !ambient) Text(tr("общо ${clock(active)}", "total ${clock(active)}"), color = Muted, fontSize = 11.sp)
            if (hr != null) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Favorite, null, tint = if (ambient) Muted else Heart, modifier = Modifier.size(13.dp))
                    Spacer(Modifier.width(3.dp))
                    Text("$hr", fontFamily = Numbers, fontSize = 18.sp, color = if (ambient) Color.White else Heart)
                }
            }
            if (!ambient) {
                Spacer(Modifier.height(6.dp))
                Controls(s, color, onFinish = { confirmFinish = true })
            }
        }
    }

    AlertDialog(
        visible = confirmFinish,
        onDismissRequest = { confirmFinish = false },
        title = { Text(tr("Край на тренировката?", "Finish the workout?"), textAlign = TextAlign.Center) },
        confirmButton = {
            AlertDialogDefaults.ConfirmButton(onClick = {
                confirmFinish = false
                PhoneLink.command(Command.Finish)
            })
        },
    )
}

@Composable
private fun Controls(s: Snapshot, color: Color, onFinish: () -> Unit) {
    val main = IconButtonDefaults.filledIconButtonColors(containerColor = color, contentColor = Color.White)
    val side = IconButtonDefaults.filledIconButtonColors(containerColor = Color(0xFF26262E), contentColor = Color.White)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        when (s.status) {
            LinkStatus.COUNTDOWN -> FilledIconButton(onClick = { PhoneLink.command(Command.SkipCountdown) }, colors = main) { Icon(Icons.Rounded.PlayArrow, tr("Старт", "Start")) }
            LinkStatus.PAUSED -> {
                FilledIconButton(onClick = onFinish, colors = side, modifier = Modifier.size(42.dp)) { Icon(Icons.Rounded.Stop, tr("Край", "Finish")) }
                FilledIconButton(onClick = { PhoneLink.command(Command.Resume) }, colors = main) { Icon(Icons.Rounded.PlayArrow, tr("Продължи", "Resume")) }
            }
            else -> {
                if (s.phase == LinkPhase.NONE) {
                    FilledIconButton(onClick = { PhoneLink.command(Command.Lap) }, colors = side, modifier = Modifier.size(42.dp)) { Icon(Icons.Rounded.Flag, tr("Обиколка", "Lap")) }
                }
                FilledIconButton(onClick = { PhoneLink.command(Command.Pause) }, colors = main) { Icon(Icons.Rounded.Pause, tr("Пауза", "Paused")) }
            }
        }
    }
}

// ---- done ----------------------------------------------------------------------------------

@Composable
internal fun DoneScreen(s: Snapshot, onDone: () -> Unit = {}) {
    val k = kind(s.activity)
    LaunchedEffect(s) {
        delay(60_000)
        onDone()
    }
    Column(Modifier.fillMaxSize().clickable(onClick = onDone).padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        Box(
            Modifier.size(36.dp).clip(CircleShape).background(Brush.linearGradient(listOf(k.color, k.deep))),
            contentAlignment = Alignment.Center,
        ) { Icon(Icons.Rounded.Check, null, tint = Color.White, modifier = Modifier.size(22.dp)) }
        Spacer(Modifier.height(6.dp))
        Text(tr("Браво!", "Well done!"), fontFamily = Sofia, fontWeight = FontWeight.SemiBold, fontSize = 18.sp)
        Text(clock(s.activeMs), style = TextStyle(fontFamily = Numbers, fontSize = 36.sp, color = Color.White))
        val extra = when {
            s.distanceM >= 10 -> tr("${km(s.distanceM)} км · ${pace(s.paceAvg)} /км", "${km(s.distanceM)} km · ${pace(s.paceAvg)} /km")
            s.jumps > 0 -> tr("${s.jumps} скока", "${s.jumps} jumps")
            else -> null
        }
        if (extra != null) Text(extra, color = Muted, fontSize = 13.sp, textAlign = TextAlign.Center)
        Text(tr("Подробности на телефона", "Details on the phone"), color = Muted, fontSize = 11.sp)
    }
}
