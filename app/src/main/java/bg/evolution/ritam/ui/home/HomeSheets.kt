package bg.evolution.ritam.ui.home

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Remove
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
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import bg.evolution.ritam.AppGraph
import bg.evolution.ritam.core.ActivityType
import bg.evolution.ritam.core.DISTANCE_STEPS
import bg.evolution.ritam.core.Fmt
import bg.evolution.ritam.core.IntervalProgram
import bg.evolution.ritam.core.JUMP_STEPS
import bg.evolution.ritam.core.PaceCoach
import bg.evolution.ritam.core.PhaseKind
import bg.evolution.ritam.core.TIME_STEPS
import bg.evolution.ritam.core.tr
import bg.evolution.ritam.data.AppSettings
import bg.evolution.ritam.ui.components.ChoiceRow
import bg.evolution.ritam.ui.components.RitamSheet
import bg.evolution.ritam.ui.components.Segmented
import bg.evolution.ritam.ui.components.VoicePicker
import bg.evolution.ritam.ui.theme.Accent
import bg.evolution.ritam.ui.theme.LocalRitam
import bg.evolution.ritam.ui.theme.NumberStyle
import bg.evolution.ritam.ui.theme.RestAccent
import kotlinx.coroutines.launch

/** The panels that open from the home screen's tiles. */
enum class HomeSheet {
    MODE, TELLS, VOICE, EXERCISE, CUES;

    val title: String get() = when (this) {
        MODE -> tr("Режим", "Mode")
        TELLS -> tr("Гласът ти казва", "The voice tells you")
        VOICE -> tr("Кой говори", "Who speaks")
        EXERCISE -> tr("Упражнение", "Exercise")
        CUES -> tr("Подсказки", "Cues")
    }
}

@Composable
internal fun HomeSheetHost(sheet: HomeSheet?, type: ActivityType, accent: Accent, graph: AppGraph, onDismiss: () -> Unit) {
    if (sheet == null) return
    RitamSheet(sheet.title, onDismiss) { HomeSheetContent(sheet, type, accent, graph) }
}

@Composable
internal fun HomeSheetContent(sheet: HomeSheet, type: ActivityType, accent: Accent, graph: AppGraph) {
    val s by graph.settings.flow.collectAsStateWithLifecycle()
    when (sheet) {
        HomeSheet.MODE -> ModeSheet(s, type, accent, graph)
        HomeSheet.TELLS -> TellsSheet(s, type, accent, graph)
        HomeSheet.VOICE -> VoiceSheet(s, type, graph)
        HomeSheet.EXERCISE -> ExerciseSheet(s, accent, graph)
        HomeSheet.CUES -> CueSheet(s, accent, graph)
    }
}

/** A plain stopwatch, or work and rest by a program. */
@Composable
private fun ModeSheet(s: AppSettings, type: ActivityType, accent: Accent, graph: AppGraph) {
    val scope = rememberCoroutineScope()
    val c = LocalRitam.current
    val intervals = s.intervalsOn[type] == true
    Segmented(listOf(tr("Свободно", "Free"), tr("Интервали", "Intervals")), if (intervals) 1 else 0, { scope.launch { graph.settings.setIntervalsOn(type, it == 1) } }, accent)
    Spacer(Modifier.height(14.dp))
    AnimatedVisibility(!intervals, enter = expandVertically(tween(300)) + fadeIn(), exit = shrinkVertically(tween(250)) + fadeOut()) {
        Text(
            tr("Хронометърът върви, докато не го спреш.", "The clock runs until you stop it."),
            style = MaterialTheme.typography.bodyMedium, color = c.muted,
        )
    }
    AnimatedVisibility(intervals, enter = expandVertically(tween(350)) + fadeIn(), exit = shrinkVertically(tween(300)) + fadeOut()) {
        ProgramCard(s, type, accent, graph)
    }
}

/** How often the voice speaks up, and the pace it keeps you to. */
@Composable
private fun TellsSheet(s: AppSettings, type: ActivityType, accent: Accent, graph: AppGraph) {
    val scope = rememberCoroutineScope()
    val a = s.announceFor(type)
    Label(tr("Време — на всеки", "Time — every"))
    ChoiceRow(TIME_STEPS, a.timeEverySec, Fmt::timeStep, { scope.launch { graph.settings.setAnnounce(type, a.copy(timeEverySec = it)) } }, accent)
    if (type.usesGps) {
        Spacer(Modifier.height(20.dp))
        Label(tr("Разстояние — на всеки", "Distance — every"))
        ChoiceRow(DISTANCE_STEPS, a.distanceEveryM, Fmt::distanceStep, { scope.launch { graph.settings.setAnnounce(type, a.copy(distanceEveryM = it)) } }, accent)
        if (s.intervalsOn[type] != true) {
            Spacer(Modifier.height(20.dp))
            PaceTarget(a.targetPaceSec, s.paceToleranceSec, type) { v -> scope.launch { graph.settings.setAnnounce(type, a.copy(targetPaceSec = v)) } }
        }
    }
    if (type.countsJumps) {
        Spacer(Modifier.height(20.dp))
        Label(tr("Скокове — на всеки", "Jumps — every"))
        ChoiceRow(JUMP_STEPS, a.jumpsEvery, Fmt::jumpStep, { scope.launch { graph.settings.setAnnounce(type, a.copy(jumpsEvery = it)) } }, accent)
    }
}

@Composable
private fun VoiceSheet(s: AppSettings, type: ActivityType, graph: AppGraph) {
    val scope = rememberCoroutineScope()
    val c = LocalRitam.current
    val a = s.announceFor(type)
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
    Spacer(Modifier.height(12.dp))
    Text(
        if (s.voiceEnabled) tr("Докосни глас, за да го чуеш. Силата и скоростта са в Настройки.", "Tap a voice to hear it. Its volume and speed are in Settings.")
        else tr("Гласът е изключен в Настройки.", "The voice is turned off in Settings."),
        style = MaterialTheme.typography.bodySmall, color = c.muted,
    )
}

@Composable
private fun Label(text: String) {
    Text(text, style = MaterialTheme.typography.labelLarge, color = LocalRitam.current.muted, modifier = Modifier.padding(bottom = 10.dp))
}

@Composable
internal fun ProgramCard(s: AppSettings, type: ActivityType, accent: Accent, graph: AppGraph) {
    val c = LocalRitam.current
    val scope = rememberCoroutineScope()
    val program = s.programFor(type) ?: s.custom
    val options = IntervalProgram.PRESETS + s.custom
    Column(Modifier.fillMaxWidth().animateContentSize()) {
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
