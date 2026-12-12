package bg.evolution.ritam.ui.home

import android.content.Intent
import android.net.Uri
import android.os.PowerManager
import android.provider.Settings
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.BatteryAlert
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.GpsFixed
import androidx.compose.material.icons.rounded.GpsNotFixed
import androidx.compose.material.icons.rounded.GpsOff
import androidx.compose.material.icons.rounded.LocalFireDepartment
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import bg.evolution.ritam.AppGraph
import bg.evolution.ritam.core.ActivityType
import bg.evolution.ritam.core.DISTANCE_STEPS
import bg.evolution.ritam.core.Fmt
import bg.evolution.ritam.core.PaceCoach
import bg.evolution.ritam.core.IntervalProgram
import bg.evolution.ritam.core.JUMP_STEPS
import bg.evolution.ritam.core.PhaseKind
import bg.evolution.ritam.core.TIME_STEPS
import bg.evolution.ritam.ui.components.VoicePicker
import bg.evolution.ritam.ui.onboarding.TourSpot
import bg.evolution.ritam.ui.onboarding.tourSpot
import androidx.compose.ui.platform.LocalDensity
import bg.evolution.ritam.data.AppSettings
import bg.evolution.ritam.data.WorkoutRepository
import bg.evolution.ritam.sensors.GpsState
import bg.evolution.ritam.sensors.HeartRateState
import bg.evolution.ritam.ui.NavPillSpace
import bg.evolution.ritam.ui.components.ActivityBadge
import bg.evolution.ritam.ui.components.AuroraBackground
import bg.evolution.ritam.ui.components.ChoiceRow
import bg.evolution.ritam.ui.components.GlassCard
import bg.evolution.ritam.ui.components.PulseRings
import bg.evolution.ritam.ui.components.RoundButton
import bg.evolution.ritam.ui.components.SectionTitle
import bg.evolution.ritam.ui.components.Segmented
import bg.evolution.ritam.ui.theme.Accent
import bg.evolution.ritam.ui.theme.LocalRitam
import bg.evolution.ritam.ui.theme.NumberStyle
import bg.evolution.ritam.ui.theme.RestAccent
import bg.evolution.ritam.ui.theme.accentOf
import bg.evolution.ritam.update.UpdateState
import bg.evolution.ritam.voice.VoiceState
import kotlinx.coroutines.launch
import java.time.LocalTime
import bg.evolution.ritam.core.tr

@Composable
fun HomeScreen(
    graph: AppGraph,
    onStart: (ActivityType) -> Unit,
    onOpenWorkout: (Long) -> Unit,
    onUpdate: () -> Unit = { graph.updates.install() },
) {
    val s by graph.settings.flow.collectAsStateWithLifecycle()
    val workouts by graph.repository.observeAll().collectAsStateWithLifecycle(emptyList())
    val voice by graph.voice.state.collectAsStateWithLifecycle()
    val gps by graph.gps.status.collectAsStateWithLifecycle()
    val hr by graph.heartRate.state.collectAsStateWithLifecycle()
    val update by graph.updates.state.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val type = s.lastActivity
    val accent = accentOf(type)
    val stats = remember(workouts) { WorkoutRepository.stats(workouts) }
    val preview = LocalInspectionMode.current

    // Warm up the GPS while a GPS activity is selected, so it's ready when "Start" is pressed,
    // and the voice, so the countdown is on time.
    if (!preview) {
        LaunchedEffect(Unit) {
            kotlinx.coroutines.delay(1_500)
            graph.voice.warmUp()
        }
        DisposableEffect(type.usesGps) {
            val owner = Any()
            if (type.usesGps && graph.gps.hasPermission()) graph.gps.start(owner)
            onDispose { graph.gps.stop(owner) }
        }
    }

    Box(Modifier.fillMaxSize()) {
        AuroraBackground(accent)
        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .statusBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(top = 12.dp)
                // Room under the last card for the start button, the navigation pill and the
                // phone's own navigation bar, so everything can be scrolled clear of them.
                .padding(bottom = NavPillSpace + StartButtonSpace)
                .navigationBarsPadding(),
        ) {
            Header(stats.streakDays)
            Spacer(Modifier.height(16.dp))
            WeekStrip(stats.weekCount, stats.weekDistanceM, stats.weekActiveMs)

            UpdateBanner(update, onInstall = onUpdate)
            if (voice.status == VoiceState.Status.NO_LANGUAGE || voice.status == VoiceState.Status.NO_ENGINE) {
                Spacer(Modifier.height(12.dp))
                InfoCard(
                    icon = Icons.Rounded.RecordVoiceOver,
                    title = tr("Няма български глас", "No English voice"),
                    text = tr(
                        "Изтегли българския глас за „Говорни услуги на Google“, за да ти казва времето.",
                        "Download an English voice for “Speech Services by Google” to hear your time.",
                    ),
                    action = tr("Изтегли", "Download"),
                    accent = accent,
                ) { runCatching { context.startActivity(graph.voice.installDataIntent()) } }
            }
            if (!preview && !s.batteryTipDismissed && !ignoringBattery(context)) {
                Spacer(Modifier.height(12.dp))
                InfoCard(
                    icon = Icons.Rounded.BatteryAlert,
                    title = tr("За точни съобщения при заключен екран", "For announcements on time with the screen locked"),
                    text = tr("Разреши на „Ритъм“ да работи без ограничение на батерията.", "Let Ritam run without battery restrictions."),
                    action = tr("Разреши", "Allow"),
                    accent = accent,
                    onDismiss = { scope.launch { graph.settings.dismissBatteryTip() } },
                ) {
                    runCatching {
                        context.startActivity(
                            Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:${context.packageName}")),
                        )
                    }
                }
            }

            Spacer(Modifier.height(22.dp))
            SectionTitle(tr("Избери тренировка", "Choose a workout"))
            ActivityGrid(type, Modifier.tourSpot(TourSpot.ACTIVITIES)) { scope.launch { graph.settings.setLastActivity(it) } }

            Spacer(Modifier.height(20.dp))
            val roomBelow = with(LocalDensity.current) { (NavPillSpace + StartButtonSpace).toPx() }
            if (type == ActivityType.BREATH) {
                BreathSetup(s, accent, graph, Modifier.tourSpot(TourSpot.MODE), Modifier.tourSpot(TourSpot.VOICE, roomBelowPx = roomBelow))
            } else {
                SectionTitle(tr("Режим", "Mode"))
                val intervals = s.intervalsOn[type] == true
                Segmented(listOf(tr("Свободно", "Free"), tr("Интервали", "Intervals")), if (intervals) 1 else 0, { scope.launch { graph.settings.setIntervalsOn(type, it == 1) } }, accent, Modifier.tourSpot(TourSpot.MODE))
                AnimatedVisibility(intervals, enter = expandVertically(tween(350)) + fadeIn(), exit = shrinkVertically(tween(300)) + fadeOut()) {
                    Column {
                        Spacer(Modifier.height(12.dp))
                        ProgramCard(s, type, accent, graph)
                    }
                }

                Spacer(Modifier.height(20.dp))
                SectionTitle(tr("Гласът ти казва", "The voice tells you"))
                VoiceCard(s, type, accent, graph, pickerModifier = Modifier.tourSpot(TourSpot.VOICE, roomBelowPx = roomBelow))
            }

            if (type.usesGps || s.hrAddress != null) {
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (type.usesGps) GpsPill(gps.state, gps.accuracyM) {
                        if (gps.state == GpsState.DISABLED) runCatching { context.startActivity(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS)) }
                    }
                    if (s.hrAddress != null) HrPill(s.hrName ?: tr("Пулсомер", "Heart rate sensor"), hr)
                }
            }
        }
        StartButton(accent, Modifier.align(Alignment.BottomCenter)) { onStart(type) }
    }
}

private fun ignoringBattery(context: android.content.Context): Boolean =
    context.getSystemService(PowerManager::class.java)?.isIgnoringBatteryOptimizations(context.packageName) ?: true

private fun greeting(): String {
    val h = LocalTime.now().hour
    return when (h) {
        in 5..10 -> tr("Добро утро", "Good morning")
        in 11..17 -> tr("Добър ден", "Good afternoon")
        else -> tr("Добър вечер", "Good evening")
    }
}

@Composable
private fun Header(streak: Int) {
    val c = LocalRitam.current
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(greeting(), style = MaterialTheme.typography.titleMedium, color = c.muted)
            Text(tr("Готов ли си?", "Ready to go?"), style = MaterialTheme.typography.headlineLarge, color = c.text)
        }
        if (streak > 0) {
            Row(
                Modifier
                    .clip(RoundedCornerShape(50))
                    .background(Color(0xFFFF7A1A).copy(alpha = 0.16f))
                    .padding(horizontal = 12.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Rounded.LocalFireDepartment, null, tint = Color(0xFFFF8A2A), modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(4.dp))
                Text("$streak", style = NumberStyle.copy(fontSize = 22.sp), color = Color(0xFFFF8A2A))
                Text(if (streak == 1) tr(" ден", " day") else tr(" дни", " days"), style = MaterialTheme.typography.labelMedium, color = Color(0xFFFF8A2A))
            }
        }
    }
}

@Composable
private fun WeekStrip(count: Int, distanceM: Double, activeMs: Long) {
    val c = LocalRitam.current
    GlassCard(Modifier.fillMaxWidth(), padding = PaddingValues(horizontal = 18.dp, vertical = 14.dp)) {
        Text(tr("Тази седмица", "This week"), style = MaterialTheme.typography.labelMedium, color = c.muted)
        Spacer(Modifier.height(6.dp))
        Row(verticalAlignment = Alignment.Bottom) {
            WeekNumber("$count", if (count == 1) tr("тренировка", "workout") else tr("тренировки", "workouts"), Modifier.weight(1f))
            WeekNumber(Fmt.km(distanceM, 1), tr("км", "km"), Modifier.weight(1f))
            WeekNumber(Fmt.clock(activeMs).let { if (activeMs >= 3_600_000) it.substringBeforeLast(':') else it }, if (activeMs >= 3_600_000) tr("ч:мин", "h:min") else tr("мин:сек", "min:sec"), Modifier.weight(1f))
        }
    }
}

@Composable
private fun WeekNumber(value: String, unit: String, modifier: Modifier) {
    val c = LocalRitam.current
    Column(modifier) {
        Text(value, style = NumberStyle.copy(fontSize = 30.sp, lineHeight = 32.sp), color = c.text, maxLines = 1)
        Text(unit, style = MaterialTheme.typography.labelSmall, color = c.muted, maxLines = 1)
    }
}

@Composable
private fun ActivityGrid(selected: ActivityType, modifier: Modifier = Modifier, onSelect: (ActivityType) -> Unit) {
    val types = ActivityType.entries
    Column(modifier, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        types.chunked(2).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                row.forEach { t -> ActivityCard(t, t == selected, Modifier.weight(1f)) { onSelect(t) } }
            }
        }
    }
}

@Composable
private fun ActivityCard(type: ActivityType, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val c = LocalRitam.current
    val accent = accentOf(type)
    val scale by animateFloatAsState(if (selected) 1f else 0.97f, spring(dampingRatio = 0.6f, stiffness = Spring.StiffnessMediumLow), label = "cardScale")
    val border by animateColorAsState(if (selected) accent.main else c.cardBorder, tween(300), label = "cardBorder")
    val glow by animateFloatAsState(if (selected) 1f else 0f, tween(400), label = "cardGlow")
    val shape = RoundedCornerShape(24.dp)
    Box(
        modifier
            .scale(scale)
            .height(122.dp)
            .clip(shape)
            .background(c.card.copy(alpha = if (c.dark) 0.8f else 0.94f))
            .background(Brush.linearGradient(listOf(accent.main.copy(alpha = 0.22f * glow), accent.deep.copy(alpha = 0.06f * glow))))
            .border(if (selected) 1.6.dp else 1.dp, border, shape)
            .clickable(onClick = onClick)
            .padding(14.dp),
    ) {
        Column {
            ActivityBadge(type, accent, size = 42.dp)
            Spacer(Modifier.weight(1f))
            Text(type.title, style = MaterialTheme.typography.titleMedium, color = c.text, maxLines = 1)
            Text(type.subtitle, style = MaterialTheme.typography.bodySmall, color = c.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        AnimatedVisibility(selected, Modifier.align(Alignment.TopEnd), enter = fadeIn() + androidx.compose.animation.scaleIn(), exit = fadeOut() + androidx.compose.animation.scaleOut()) {
            Icon(Icons.Rounded.CheckCircle, null, tint = accent.main, modifier = Modifier.size(22.dp))
        }
    }
}

@Composable
private fun ProgramCard(s: AppSettings, type: ActivityType, accent: Accent, graph: AppGraph) {
    val c = LocalRitam.current
    val scope = rememberCoroutineScope()
    val program = s.programFor(type) ?: s.custom
    val options = IntervalProgram.PRESETS + s.custom
    GlassCard(Modifier.fillMaxWidth().animateContentSize()) {
        ChoiceRow(
            options = options,
            selected = options.firstOrNull { it.id == program.id } ?: s.custom,
            label = { it.name },
            onSelect = { scope.launch { graph.settings.setProgram(type, it.id) } },
            accent = accent,
        )
        Spacer(Modifier.height(14.dp))
        Text(programSummary(program, type), style = MaterialTheme.typography.bodyMedium, color = c.text)
        Spacer(Modifier.height(10.dp))
        Timeline(program, accent)
        if (program.id == IntervalProgram.CUSTOM_ID) {
            Spacer(Modifier.height(8.dp))
            val p = s.custom
            fun save(np: IntervalProgram) = scope.launch { graph.settings.setCustom(np) }
            Stepper(type.workLabel, Fmt.timeStep(p.workSec).let { if (p.workSec < 60) it else Fmt.clock(p.workSec * 1000L) }, { save(p.copy(workSec = stepDown(p.workSec, 5))) }, { save(p.copy(workSec = stepUp(p.workSec))) })
            Stepper(type.restLabel, Fmt.clock(p.restSec * 1000L), { save(p.copy(restSec = stepDown(p.restSec, 0))) }, { save(p.copy(restSec = stepUp(p.restSec))) })
            Stepper(tr("Кръгове", "Rounds"), "${p.rounds}", { save(p.copy(rounds = (p.rounds - 1).coerceAtLeast(1))) }, { save(p.copy(rounds = (p.rounds + 1).coerceAtMost(99))) })
            Stepper(tr("Загрявка", "Warm-up"), if (p.warmupSec == 0) tr("без", "none") else Fmt.clock(p.warmupSec * 1000L), { save(p.copy(warmupSec = (p.warmupSec - 30).coerceAtLeast(0))) }, { save(p.copy(warmupSec = (p.warmupSec + 30).coerceAtMost(1800))) })
            Stepper(tr("Разпускане", "Cool-down"), if (p.cooldownSec == 0) tr("без", "none") else Fmt.clock(p.cooldownSec * 1000L), { save(p.copy(cooldownSec = (p.cooldownSec - 30).coerceAtLeast(0))) }, { save(p.copy(cooldownSec = (p.cooldownSec + 30).coerceAtMost(1800))) })
        }
    }
}

private fun stepUp(sec: Int) = (sec + if (sec < 60) 5 else 15).coerceAtMost(3600)
private fun stepDown(sec: Int, min: Int) = (sec - if (sec <= 60) 5 else 15).coerceAtLeast(min)

fun programSummary(p: IntervalProgram, type: ActivityType): String = buildString {
    append(p.rounds).append(" × ").append(Fmt.timeStep(p.workSec)).append(' ').append(type.workLabel.lowercase())
    if (p.restSec > 0 && p.rounds > 1) append(" / ").append(Fmt.timeStep(p.restSec)).append(' ').append(type.restLabel.lowercase())
    if (p.warmupSec > 0) append(tr(" · загрявка ", " · warm-up ")).append(Fmt.timeStep(p.warmupSec))
    if (p.cooldownSec > 0) append(tr(" · разпускане ", " · cool-down ")).append(Fmt.timeStep(p.cooldownSec))
    append(tr(" · общо ", " · total ")).append(Fmt.durationShort(p.totalSec * 1000L))
}

/** The program drawn as coloured blocks: work in the activity colour, rest in blue. */
@Composable
private fun Timeline(p: IntervalProgram, accent: Accent) {
    val c = LocalRitam.current
    val phases = remember(p) { p.phases() }
    val total = phases.sumOf { it.durationMs }.coerceAtLeast(1)
    Canvas(Modifier.fillMaxWidth().height(14.dp)) {
        val gap = 2.dp.toPx()
        var x = 0f
        phases.forEach { ph ->
            val w = size.width * ph.durationMs / total
            val color = when (ph.kind) {
                PhaseKind.WORK -> accent.main
                PhaseKind.REST -> RestAccent.main
                else -> c.faint
            }
            drawRoundRect(color, Offset(x, 0f), Size((w - gap).coerceAtLeast(1f), size.height), CornerRadius(4.dp.toPx()))
            x += w
        }
    }
}

@Composable
internal fun Stepper(label: String, value: String, onMinus: () -> Unit, onPlus: () -> Unit) {
    val c = LocalRitam.current
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = MaterialTheme.typography.bodyLarge, color = c.text, modifier = Modifier.weight(1f))
        StepButton(Icons.Rounded.Remove, onMinus)
        Text(value, style = NumberStyle.copy(fontSize = 24.sp), color = c.text, modifier = Modifier.width(76.dp), textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        StepButton(Icons.Rounded.Add, onPlus)
    }
}

@Composable
internal fun StepButton(icon: androidx.compose.ui.graphics.vector.ImageVector, onClick: () -> Unit) {
    val c = LocalRitam.current
    Box(
        Modifier.size(38.dp).clip(CircleShape).background(c.text.copy(alpha = 0.08f)).clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Icon(icon, null, tint = c.text, modifier = Modifier.size(20.dp)) }
}

@Composable
private fun VoiceCard(s: AppSettings, type: ActivityType, accent: Accent, graph: AppGraph, modifier: Modifier = Modifier, pickerModifier: Modifier = Modifier) {
    val c = LocalRitam.current
    val scope = rememberCoroutineScope()
    val a = s.announceFor(type)
    GlassCard(modifier.fillMaxWidth()) {
        Text(tr("Време — на всеки", "Time — every"), style = MaterialTheme.typography.labelLarge, color = c.muted)
        Spacer(Modifier.height(8.dp))
        ChoiceRow(TIME_STEPS, a.timeEverySec, Fmt::timeStep, { scope.launch { graph.settings.setAnnounce(type, a.copy(timeEverySec = it)) } }, accent)
        if (type.usesGps) {
            Spacer(Modifier.height(14.dp))
            Text(tr("Разстояние — на всеки", "Distance — every"), style = MaterialTheme.typography.labelLarge, color = c.muted)
            Spacer(Modifier.height(8.dp))
            ChoiceRow(DISTANCE_STEPS, a.distanceEveryM, Fmt::distanceStep, { scope.launch { graph.settings.setAnnounce(type, a.copy(distanceEveryM = it)) } }, accent)
            if (s.intervalsOn[type] != true) {
                Spacer(Modifier.height(14.dp))
                PaceTarget(a.targetPaceSec, s.paceToleranceSec, type) { v -> scope.launch { graph.settings.setAnnounce(type, a.copy(targetPaceSec = v)) } }
            }
        }
        if (type.countsJumps) {
            Spacer(Modifier.height(14.dp))
            Text(tr("Скокове — на всеки", "Jumps — every"), style = MaterialTheme.typography.labelLarge, color = c.muted)
            Spacer(Modifier.height(8.dp))
            ChoiceRow(JUMP_STEPS, a.jumpsEvery, Fmt::jumpStep, { scope.launch { graph.settings.setAnnounce(type, a.copy(jumpsEvery = it)) } }, accent)
        }
        Spacer(Modifier.height(16.dp))
        Column(pickerModifier) {
            Text(tr("Кой говори", "Who speaks"), style = MaterialTheme.typography.labelLarge, color = c.muted)
            Spacer(Modifier.height(8.dp))
            val speaking by graph.voice.state.collectAsStateWithLifecycle()
            val dimitarState by graph.dimitar.state.collectAsStateWithLifecycle()
            VoicePicker(
                selected = s.voice,
                speaking = speaking.speakingVoice,
                onPick = { v ->
                    scope.launch { graph.settings.setVoice(v) }
                    graph.voice.preview(samplePhrase(type, a.timeEverySec, a.distanceEveryM), v)
                },
                dimitar = dimitarState,
                onDownloadDimitar = { graph.downloadDimitar() },
            )
        }
        if (!s.voiceEnabled) {
            Spacer(Modifier.height(8.dp))
            Text(tr("Гласът е изключен в Настройки.", "The voice is turned off in Settings."), style = MaterialTheme.typography.bodySmall, color = c.muted)
        }
    }
}

/** "Цел темпо": the voice says "по-бързо" / "по-бавно" when the pace drifts from it. */
@Composable
private fun PaceTarget(target: Int, tolerance: Int, type: ActivityType, onChange: (Int) -> Unit) {
    val c = LocalRitam.current
    val on = target > 0
    Text(tr("Цел темпо", "Target pace"), style = MaterialTheme.typography.labelLarge, color = c.muted)
    Row(Modifier.fillMaxWidth().padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(
            if (on) tr("„По-бързо“ или „по-бавно“ при ±$tolerance с", "“Speed up” or “slow down” beyond ±$tolerance s") else tr("Без цел", "No target"),
            style = MaterialTheme.typography.bodySmall, color = c.muted, modifier = Modifier.weight(1f),
        )
        StepButton(Icons.Rounded.Remove) { onChange(if (on) PaceCoach.stepDown(target) else PaceCoach.defaultTarget(type)) }
        Text(
            if (on) Fmt.clock(target * 1000L) else "–:––",
            style = NumberStyle.copy(fontSize = 24.sp), color = if (on) c.text else c.muted,
            modifier = Modifier.width(76.dp), textAlign = androidx.compose.ui.text.style.TextAlign.Center,
        )
        StepButton(Icons.Rounded.Add) { onChange(if (on) PaceCoach.stepUp(target) else PaceCoach.defaultTarget(type)) }
        if (on) {
            Spacer(Modifier.width(6.dp))
            StepButton(Icons.Rounded.Close) { onChange(0) }
        }
    }
}

private fun samplePhrase(type: ActivityType, timeSec: Int, distM: Int): String = when {
    type.usesGps && distM > 0 -> bg.evolution.ritam.core.Phrases.distanceMark(
        distM * 2, distM, distM * 2 * 330L, distM * 330L,
        bg.evolution.ritam.core.SpeechStats(distM * 2 * 330L),
        bg.evolution.ritam.core.SpeechContent(pace = false, heartRate = false),
    )
    else -> bg.evolution.ritam.core.Phrases.elapsed(((if (timeSec > 0) timeSec else 60) * 3) * 1000L)
}

@Composable
private fun GpsPill(state: GpsState, accuracy: Float?, onClick: () -> Unit) {
    val (icon, text, color) = when (state) {
        GpsState.GOOD -> Triple(Icons.Rounded.GpsFixed, tr("GPS готов", "GPS ready") + (accuracy?.let { tr(" · ±${it.toInt()} м", " · ±${it.toInt()} m") } ?: ""), Color(0xFF34D399))
        GpsState.WEAK -> Triple(Icons.Rounded.GpsNotFixed, tr("Слаб GPS", "Weak GPS") + (accuracy?.let { tr(" · ±${it.toInt()} м", " · ±${it.toInt()} m") } ?: ""), Color(0xFFFBBF24))
        GpsState.SEARCHING -> Triple(Icons.Rounded.GpsNotFixed, tr("Търсене на GPS…", "Looking for GPS…"), Color(0xFFFBBF24))
        GpsState.DISABLED -> Triple(Icons.Rounded.GpsOff, tr("GPS е изключен — включи", "GPS is off — turn it on"), Color(0xFFF87171))
        GpsState.NO_PERMISSION -> Triple(Icons.Rounded.GpsOff, tr("GPS ще се включи при старт", "GPS turns on at the start"), LocalRitam.current.muted)
        GpsState.OFF -> Triple(Icons.Rounded.GpsOff, tr("GPS ще се включи при старт", "GPS turns on at the start"), LocalRitam.current.muted)
    }
    Pill(icon, text, color, onClick)
}

@Composable
private fun HrPill(name: String, hr: HeartRateState) {
    val text = when (hr.connection) {
        HeartRateState.Connection.CONNECTED -> hr.bpm?.let { tr("$it уд/мин", "$it bpm") } ?: name
        else -> tr("$name · при старт", "$name · at the start")
    }
    Pill(Icons.Rounded.Favorite, text, Color(0xFFFF4D6D)) {}
}

@Composable
private fun Pill(icon: androidx.compose.ui.graphics.vector.ImageVector, text: String, color: Color, onClick: () -> Unit) {
    Row(
        Modifier
            .clip(RoundedCornerShape(50))
            .background(color.copy(alpha = 0.14f))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, tint = color, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(6.dp))
        Text(text, style = MaterialTheme.typography.labelMedium, color = color, maxLines = 1)
    }
}

@Composable
private fun InfoCard(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    text: String,
    action: String,
    accent: Accent,
    onDismiss: (() -> Unit)? = null,
    onAction: () -> Unit,
) {
    val c = LocalRitam.current
    GlassCard(Modifier.fillMaxWidth(), padding = PaddingValues(16.dp)) {
        Row(verticalAlignment = Alignment.Top) {
            Icon(icon, null, tint = accent.main, modifier = Modifier.size(26.dp))
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleSmall, color = c.text)
                Spacer(Modifier.height(2.dp))
                Text(text, style = MaterialTheme.typography.bodySmall, color = c.muted)
                Spacer(Modifier.height(10.dp))
                Text(
                    action,
                    style = MaterialTheme.typography.labelLarge,
                    color = Color.White,
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(Brush.horizontalGradient(listOf(accent.main, accent.deep)))
                        .clickable(onClick = onAction)
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                )
            }
            if (onDismiss != null) {
                Icon(Icons.Rounded.Close, tr("Скрий", "Hide"), tint = c.faint, modifier = Modifier.size(22.dp).clip(CircleShape).clickable(onClick = onDismiss))
            }
        }
    }
}

@Composable
private fun UpdateBanner(state: UpdateState, onInstall: () -> Unit) {
    val ready = state as? UpdateState.ReadyToInstall
    val downloading = state as? UpdateState.Downloading
    AnimatedVisibility(ready != null || downloading != null) {
        Column {
            Spacer(Modifier.height(12.dp))
            val version = ready?.release?.version ?: downloading?.release?.version ?: ""
            InfoCard(
                icon = Icons.Rounded.SystemUpdate,
                title = tr("Нова версия $version", "New version $version"),
                text = if (ready != null) tr("Изтеглена е и е готова за инсталиране.", "Downloaded and ready to install.") else tr("Изтегля се… ${((downloading?.progress ?: 0f) * 100).toInt()}%", "Downloading… ${((downloading?.progress ?: 0f) * 100).toInt()}%"),
                action = tr("Инсталирай", "Install"),
                accent = bg.evolution.ritam.ui.theme.FreeAccent,
            ) { if (ready != null) onInstall() }
        }
    }
}

/** Height the start button takes above the navigation pill. */
private val StartButtonSpace = 190.dp

@Composable
private fun StartButton(accent: Accent, modifier: Modifier, onClick: () -> Unit) {
    val c = LocalRitam.current
    Box(
        modifier
            .fillMaxWidth()
            .background(Brush.verticalGradient(listOf(Color.Transparent, c.background.copy(alpha = 0.92f), c.background)))
            .navigationBarsPadding()
            .padding(bottom = NavPillSpace - 8.dp, top = 24.dp),
        contentAlignment = Alignment.Center,
    ) {
        PulseRings(accent, Modifier.size(150.dp))
        RoundButton(onClick, Modifier.tourSpot(TourSpot.START), size = 104.dp, background = Brush.linearGradient(listOf(accent.glow, accent.main, accent.deep))) {
            Text(tr("СТАРТ", "START"), style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.ExtraBold, letterSpacing = 1.5.sp), color = Color.White)
        }
    }
}
