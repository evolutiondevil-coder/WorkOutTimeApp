package bg.evolution.ritam.ui.home

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.MedicalServices
import androidx.compose.material.icons.rounded.PanTool
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.Vibration
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import bg.evolution.ritam.AppGraph
import bg.evolution.ritam.core.ActivityType
import bg.evolution.ritam.core.BioGuide
import bg.evolution.ritam.core.BioSeries
import bg.evolution.ritam.core.BioSession
import bg.evolution.ritam.core.Fmt
import bg.evolution.ritam.core.I18n
import bg.evolution.ritam.core.PhaseKind
import bg.evolution.ritam.core.Pose
import bg.evolution.ritam.core.PoseStep
import bg.evolution.ritam.core.PoseTalk
import bg.evolution.ritam.core.Side
import bg.evolution.ritam.core.TIME_STEPS
import bg.evolution.ritam.core.tr
import bg.evolution.ritam.data.AppSettings
import bg.evolution.ritam.ui.components.ChoiceRow
import bg.evolution.ritam.ui.components.FitText
import bg.evolution.ritam.ui.components.LivePoseFigure
import bg.evolution.ritam.ui.components.PosePicture
import bg.evolution.ritam.ui.components.RitamSheet
import bg.evolution.ritam.ui.components.Segmented
import bg.evolution.ritam.ui.components.fixedSize
import bg.evolution.ritam.ui.components.rememberTicker
import bg.evolution.ritam.ui.theme.Accent
import bg.evolution.ritam.ui.theme.LocalRitam
import bg.evolution.ritam.ui.theme.NumberStyle
import bg.evolution.ritam.ui.theme.accentOf
import bg.evolution.ritam.ui.workout.posesText
import kotlinx.coroutines.launch

/** Which bioenergetic exercises, how long each is held and how to do them. */
@Composable
internal fun BioSheet(s: AppSettings, accent: Accent, graph: AppGraph, startOpen: Pose? = null) {
    val c = LocalRitam.current
    val scope = rememberCoroutineScope()
    val series = s.bioSeries
    val session = s.bio
    val own = series == BioSeries.OWN
    // One at a time shows how it is done.
    var open by rememberSaveable { mutableStateOf(startOpen) }
    Column(Modifier.fillMaxWidth()) {
        Segmented(BioSeries.entries.map { it.label }, series.ordinal, { scope.launch { graph.settings.setBioSeries(BioSeries.entries[it]) } }, accent)
        Spacer(Modifier.height(16.dp))
        Column(Modifier.fillMaxWidth().animateContentSize()) {
            Text(series.title, style = MaterialTheme.typography.titleMedium, color = c.text)
            Spacer(Modifier.height(4.dp))
            Text(series.about, style = MaterialTheme.typography.bodyMedium, color = c.muted)
            Spacer(Modifier.height(12.dp))
            val chosen = session.poses.map { it.pose }
            (if (own) Pose.entries else chosen).forEach { pose ->
                PoseRow(
                    pose, s.bioHold[pose] ?: pose.defaultSec, accent,
                    on = pose in chosen,
                    onPick = if (own) ({ scope.launch { graph.settings.setBioOwn(picked(s.bioOwn, pose)) } }) else null,
                    open = open == pose, onOpen = { open = if (open == pose) null else pose },
                ) { scope.launch { graph.settings.setBioHold(pose, it) } }
            }
        }
        Spacer(Modifier.height(6.dp))
        val rounds = session.rounds
        Stepper(tr("Повторения", "Repeats"), "$rounds", { scope.launch { graph.settings.setBioRounds(series, rounds - 1) } }, { scope.launch { graph.settings.setBioRounds(series, rounds + 1) } })
        Stepper(
            tr("Подготовка", "To get ready"), "${s.bioReadySec} " + tr("с", "s"),
            { scope.launch { graph.settings.setBioReady(s.bioReadySec - 5) } }, { scope.launch { graph.settings.setBioReady(s.bioReadySec + 5) } },
        )
        Text(
            if (session.guide == BioGuide.FULL) {
                tr("Първия път преди всяка поза има повече време: гласът обяснява как се прави.", "The first time, there is longer before each pose: the voice explains how it is done.")
            } else tr("Толкова време имаш, за да застанеш в следващата поза.", "This is the time you have to get into the next pose."),
            style = MaterialTheme.typography.bodySmall, color = c.muted,
        )
        Spacer(Modifier.height(12.dp))
        Text(
            posesText(session.steps.size) + tr(" · общо ", " · ") + Fmt.countdown(session.totalSec * 1000L) + tr("", " in all"),
            style = MaterialTheme.typography.bodyMedium, color = c.text, fontWeight = FontWeight.SemiBold,
        )
        Spacer(Modifier.height(10.dp))
        Text(bioSafety(), style = MaterialTheme.typography.bodySmall, color = c.muted)
        Spacer(Modifier.height(8.dp))
        Text(
            tr("По Александър Лоуен, „The Way to Vibrant Health“ (1977).", "After Alexander Lowen, “The Way to Vibrant Health” (1977)."),
            style = MaterialTheme.typography.bodySmall, color = c.faint,
        )
    }
}

/** [pose] in or out of the user's own series; the forward bend stays for as long as the bow does. */
internal fun picked(now: Set<Pose>, pose: Pose): Set<Pose> {
    val shown = BioSeries.ordered(now).toSet()
    return when {
        pose !in shown -> BioSeries.ordered(now + pose).toSet()
        pose == Pose.BEND && Pose.BOW in shown -> shown
        shown.size == 1 -> shown
        else -> shown - pose
    }
}

private fun bioSafety() = tr(
    "Трептенето на краката е нормално. Спри при болка или замайване и винаги се изправяй бавно.",
    "It is normal for your legs to tremble. Stop if anything hurts or you feel dizzy, and always come up slowly.",
)

/** "1 мин", "1:30" or, for the ones done on each leg, "45 с на крак". */
internal fun holdText(pose: Pose, sec: Int): String = Fmt.timeStep(sec) + if (pose.sides) tr(" на крак", " a leg") else ""

@Composable
private fun PoseRow(
    pose: Pose, sec: Int, accent: Accent, on: Boolean, onPick: (() -> Unit)?, open: Boolean, onOpen: () -> Unit, onHold: (Int) -> Unit,
) {
    val c = LocalRitam.current
    val shape = RoundedCornerShape(20.dp)
    val back by animateColorAsState(c.text.copy(alpha = if (open) 0.07f else 0.04f), tween(250), label = "poseBack")
    Column(Modifier.fillMaxWidth().padding(vertical = 4.dp).clip(shape).background(back).animateContentSize()) {
        Row(Modifier.fillMaxWidth().clickable(onClick = onOpen).padding(start = 8.dp, end = 10.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(54.dp).graphicsLayer { alpha = if (on) 1f else 0.4f }.clip(RoundedCornerShape(14.dp)).background(c.text.copy(alpha = 0.05f)), contentAlignment = Alignment.Center) {
                PosePicture(pose, accent, Modifier.size(50.dp))
            }
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                FitText(pose.title, MaterialTheme.typography.titleSmall.copy(fontSize = 16.sp), if (on) c.text else c.muted, maxLines = 2)
                FitText(if (open) tr("Скрий", "Hide") else tr("Как се прави", "How to do it"), MaterialTheme.typography.labelSmall.copy(letterSpacing = 0.sp), accent.ink(c.dark))
            }
            if (onPick != null) {
                val state = if (on) tr("Избрано", "Picked") else tr("Не е избрано", "Not picked")
                Box(
                    Modifier.size(38.dp).clip(CircleShape)
                        .background(if (on) accent.main else c.text.copy(alpha = 0.08f))
                        .semantics { stateDescription = state }
                        .clickable(role = Role.Checkbox, onClick = onPick),
                    contentAlignment = Alignment.Center,
                ) { Icon(if (on) Icons.Rounded.Check else Icons.Rounded.Add, pose.title, tint = if (on) accent.on else c.muted, modifier = Modifier.size(20.dp)) }
            }
        }
        // The time has a row of its own: beside the name there is no room for both on a narrow phone.
        AnimatedVisibility(on, enter = expandVertically(tween(250)) + fadeIn(), exit = shrinkVertically(tween(200)) + fadeOut()) {
            Row(Modifier.fillMaxWidth().padding(start = 72.dp, end = 10.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                StepButton(Icons.Rounded.Remove) { onHold(Pose.shorter(sec)) }
                FitText(holdText(pose, sec), NumberStyle.copy(fontSize = 22.sp), c.text, Modifier.weight(1f), textAlign = TextAlign.Center)
                StepButton(Icons.Rounded.Add) { onHold(Pose.longer(sec)) }
            }
        }
        AnimatedVisibility(open, enter = expandVertically(tween(300)) + fadeIn(), exit = shrinkVertically(tween(250)) + fadeOut()) { HowTo(pose, accent) }
    }
}

/** How a pose is done: the figure does it over and over, and the step it is at is lit. */
@Composable
private fun HowTo(pose: Pose, accent: Accent) {
    val c = LocalRitam.current
    val demo = remember(pose, I18n.lang) { BioSession(BioSeries.OWN, listOf(PoseStep(pose, 60)), everySec = 0) }
    val phases = remember(demo) { demo.phases().take(if (pose.sides) 4 else 2) }
    val ticker = rememberTicker(smooth = true)
    val since = remember(demo) { ticker.value }
    // Getting into it, and a while of it.
    val length = phases.sumOf { shownMs(it.durationMs, it.kind == PhaseKind.POSE_HOLD) }
    fun at(now: Long): Pair<Int, Long> {
        var t = (now - since).coerceAtLeast(0) % length
        phases.forEachIndexed { i, p ->
            val ms = shownMs(p.durationMs, p.kind == PhaseKind.POSE_HOLD)
            if (t < ms) return i to t
            t -= ms
        }
        return 0 to 0L
    }
    val index by remember(demo) { derivedStateOf { at(ticker.value).first } }
    val phase = phases[index]
    val step by remember(demo) {
        derivedStateOf { at(ticker.value).let { (i, t) -> if (phases[i].kind == PhaseKind.POSE_READY) demo.stepAt(phases[i], t) else -1 } }
    }
    Column(Modifier.fillMaxWidth().padding(start = 14.dp, end = 14.dp, bottom = 14.dp)) {
        LivePoseFigure(
            demo, phase, accent, now = { ticker.value }, ms = { at(ticker.value).second },
            Modifier.align(Alignment.CenterHorizontally).size(190.dp),
        )
        Spacer(Modifier.height(8.dp))
        PoseTalk.steps(pose, null).forEachIndexed { i, text ->
            val now = i == step && phase.side != Side.RIGHT
            val ink by animateColorAsState(if (now) c.text else c.muted, tween(250), label = "stepInk")
            val dot by animateColorAsState(if (now) accent.main else c.text.copy(alpha = 0.10f), tween(250), label = "stepDot")
            Row(Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
                Box(Modifier.size(22.dp).clip(CircleShape).background(dot), contentAlignment = Alignment.Center) {
                    Text("${i + 1}", style = NumberStyle.copy(fontSize = fixedSize(13f), lineHeight = fixedSize(15f)), color = if (now) accent.on else c.muted, maxLines = 1)
                }
                Spacer(Modifier.width(10.dp))
                Text(text, style = MaterialTheme.typography.bodyMedium, color = ink, modifier = Modifier.weight(1f))
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(pose.about, style = MaterialTheme.typography.bodySmall, color = c.muted)
    }
}

private fun shownMs(ms: Long, hold: Boolean) = if (hold) 9_000L else ms

/** How much the voice says during the exercises, and how often the time. */
@Composable
internal fun BioTellsSheet(s: AppSettings, accent: Accent, graph: AppGraph) {
    val c = LocalRitam.current
    val scope = rememberCoroutineScope()
    val a = s.announceFor(ActivityType.BIO)
    Column(Modifier.fillMaxWidth().animateContentSize()) {
        Segmented(BioGuide.entries.map(::guideTitle), s.bio.guide.ordinal, { i ->
            scope.launch {
                graph.settings.setBioGuide(BioGuide.entries[i])
                // Asking for words turns the voice on.
                if (i != BioGuide.TONES.ordinal && !s.voiceEnabled) graph.settings.setVoiceEnabled(true)
            }
        }, accent)
        Spacer(Modifier.height(12.dp))
        Text(guideAbout(s.bio.guide), style = MaterialTheme.typography.bodyMedium, color = c.muted)
        Spacer(Modifier.height(20.dp))
        Text(tr("Изминало време — на всеки", "Time so far — every"), style = MaterialTheme.typography.labelLarge, color = c.muted)
        Spacer(Modifier.height(10.dp))
        ChoiceRow(TIME_STEPS, a.timeEverySec, Fmt::timeStep, { scope.launch { graph.settings.setAnnounce(ActivityType.BIO, a.copy(timeEverySec = it)) } }, accent)
    }
}

/** Who guides the exercises; a tap on a voice turns it on. */
@Composable
internal fun BioVoiceSheet(s: AppSettings, accent: Accent, graph: AppGraph) {
    val c = LocalRitam.current
    val spoken = s.bioGuide != BioGuide.TONES
    if (!spoken) {
        Text(
            tr("Сега упражненията са само с тонове. Докосни глас, за да те води.", "The exercises have only tones now. Tap a voice to have it guide you."),
            style = MaterialTheme.typography.labelLarge, color = accent.ink(c.dark),
        )
        Spacer(Modifier.height(12.dp))
    }
    ActivityVoice(s, ActivityType.BIO, s.voiceFor(ActivityType.BIO).takeIf { spoken }, PoseTalk.name(Pose.BOW) + " " + PoseTalk.hold(Pose.BOW, 60_000), graph)
}

internal fun guideTitle(g: BioGuide): String = when (g) {
    BioGuide.FULL -> tr("Подробно", "In full")
    BioGuide.BRIEF -> tr("Кратко", "Briefly")
    BioGuide.TONES -> tr("Тонове", "Tones")
}

private fun guideAbout(g: BioGuide): String = when (g) {
    BioGuide.FULL -> tr(
        "Обяснява всяка поза стъпка по стъпка, казва кога да започнеш и подсеща за дишането, петите и челюстта, докато държиш.",
        "Explains each pose step by step, says when to begin, and reminds you of your breath, heels and jaw while you hold.",
    )
    BioGuide.BRIEF -> tr(
        "Казва само името на позата, колко я държиш, времето и кога да спреш. За когато вече знаеш упражненията.",
        "Says only the name of the pose, how long you hold it, the time and when to stop. For when you know the exercises.",
    )
    BioGuide.TONES -> tr(
        "Без думи: звън в началото и в края на всяка поза и кратък тон за времето. Стъпките са на екрана.",
        "No words: a bell as each pose begins and ends, and a short tone for the time. The steps are on the screen.",
    )
}

/** Shown once, before the first series. */
@Composable
internal fun BioSafetySheet(onStart: () -> Unit, onLater: () -> Unit) {
    RitamSheet(tr("Преди първия път", "Before the first time"), onLater) { BioSafety(onStart, onLater) }
}

@Composable
internal fun BioSafety(onStart: () -> Unit, onLater: () -> Unit) {
    val c = LocalRitam.current
    val accent = accentOf(ActivityType.BIO)
    bioSafetyText().forEach { (icon, text) ->
        Row(Modifier.fillMaxWidth().padding(bottom = 16.dp)) {
            Box(Modifier.size(38.dp).clip(RoundedCornerShape(12.dp)).background(accent.main.copy(alpha = 0.16f)), contentAlignment = Alignment.Center) {
                Icon(icon, null, tint = accent.ink(c.dark), modifier = Modifier.size(21.dp))
            }
            Spacer(Modifier.width(14.dp))
            Text(text, style = MaterialTheme.typography.bodyMedium, color = c.text, modifier = Modifier.weight(1f))
        }
    }
    Spacer(Modifier.height(4.dp))
    Box(
        Modifier.fillMaxWidth().heightIn(min = 54.dp).clip(CircleShape).background(Brush.horizontalGradient(listOf(accent.main, accent.deep))).clickable(role = Role.Button, onClick = onStart).padding(horizontal = 16.dp),
        contentAlignment = Alignment.Center,
    ) { FitText(tr("Разбрах, започвам", "Got it, let’s start"), MaterialTheme.typography.titleSmall, accent.on) }
    TextButton(onLater, Modifier.fillMaxWidth().padding(top = 4.dp)) { Text(tr("По-късно", "Later"), color = c.muted) }
}

private fun bioSafetyText(): List<Pair<ImageVector, String>> = listOf(
    Icons.Rounded.MedicalServices to tr(
        "Попитай лекар, преди да започнеш, ако си бременна или имаш високо кръвно, сърдечно заболяване, глаукома, епилепсия, скорошна операция или болки в кръста и коленете.",
        "Ask a doctor before you start if you are pregnant or have high blood pressure, heart disease, glaucoma, epilepsy, recent surgery, or pain in your back or knees.",
    ),
    Icons.Rounded.Vibration to tr(
        "Трептенето на краката е нормално и дори търсено. Не го насилвай и не го спирай.",
        "It is normal for your legs to tremble, and even wanted. Don’t force it and don’t stop it.",
    ),
    Icons.Rounded.PanTool to tr(
        "При болка или замайване спри и се изправи бавно. Прави упражненията до стена или стол, ако губиш равновесие.",
        "If anything hurts or you feel dizzy, stop and come up slowly. Stay near a wall or a chair if you lose your balance.",
    ),
    Icons.Rounded.Favorite to tr(
        "Упражненията могат да събудят силни чувства. Ако ти дойдат в повече, спри и си почини. Приложението не замества терапевт.",
        "The exercises can stir up strong feelings. If they get too much, stop and rest. The app does not replace a therapist.",
    ),
)
