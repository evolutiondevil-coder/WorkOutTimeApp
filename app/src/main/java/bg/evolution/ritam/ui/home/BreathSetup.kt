package bg.evolution.ritam.ui.home

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import bg.evolution.ritam.AppGraph
import bg.evolution.ritam.core.BreathCue
import bg.evolution.ritam.core.BreathPattern
import bg.evolution.ritam.core.BreathTechnique
import bg.evolution.ritam.core.Fmt
import bg.evolution.ritam.core.PhaseKind
import bg.evolution.ritam.core.Phrases
import bg.evolution.ritam.core.breathTitle
import bg.evolution.ritam.core.tr
import bg.evolution.ritam.data.AppSettings
import bg.evolution.ritam.ui.components.GlassCard
import bg.evolution.ritam.ui.components.SectionTitle
import bg.evolution.ritam.ui.components.Segmented
import bg.evolution.ritam.ui.components.VoicePicker
import bg.evolution.ritam.ui.theme.Accent
import bg.evolution.ritam.ui.theme.LocalRitam
import bg.evolution.ritam.ui.workout.breathColor
import bg.evolution.ritam.ui.workout.cyclesText
import kotlinx.coroutines.launch

/**
 * The home screen with breathing chosen: which exercise and its seconds and cycles, then how the
 * app tells you when to breathe (a voice, tones or nothing but the screen).
 */
@Composable
internal fun BreathSetup(s: AppSettings, accent: Accent, graph: AppGraph, exerciseModifier: Modifier = Modifier, cueModifier: Modifier = Modifier) {
    val scope = rememberCoroutineScope()
    val techniques = BreathTechnique.entries
    SectionTitle(tr("Упражнение", "Exercise"))
    Segmented(
        techniques.map { it.title },
        techniques.indexOf(s.breathTechnique),
        { scope.launch { graph.settings.setBreathTechnique(techniques[it]) } },
        accent,
        exerciseModifier,
    )
    Spacer(Modifier.height(12.dp))
    BreathCard(s.breath) { scope.launch { graph.settings.setBreath(it) } }

    Spacer(Modifier.height(20.dp))
    SectionTitle(tr("Подсказки", "Cues"))
    BreathCueCard(s, accent, graph, cueModifier)
}

@Composable
private fun BreathCard(p: BreathPattern, save: (BreathPattern) -> Unit) {
    val c = LocalRitam.current
    GlassCard(Modifier.fillMaxWidth().animateContentSize()) {
        Text(breathHeading(p.technique), style = MaterialTheme.typography.titleMedium, color = c.text)
        Spacer(Modifier.height(4.dp))
        Text(breathAbout(p.technique), style = MaterialTheme.typography.bodyMedium, color = c.muted)
        Spacer(Modifier.height(14.dp))
        PhaseStrip(p)
        Spacer(Modifier.height(8.dp))
        when (p.technique) {
            BreathTechnique.RELAX -> {
                Stepper(tr("Цикли", "Cycles"), "${p.cycles}",
                    { save(BreathPattern.relax(p.cycles - 1, p.cleanseSec)) }, { save(BreathPattern.relax(p.cycles + 1, p.cleanseSec)) })
                Stepper(tr("Първо издишване", "First breath out"), seconds(p.cleanseSec, zero = tr("без", "none")),
                    { save(BreathPattern.relax(p.cycles, p.cleanseSec - 1)) }, { save(BreathPattern.relax(p.cycles, p.cleanseSec + 1)) })
            }
            BreathTechnique.BOX -> {
                Stepper(tr("Всяка страна", "Each side"), seconds(p.inhaleSec),
                    { save(BreathPattern.box(p.inhaleSec - 1, p.cycles)) }, { save(BreathPattern.box(p.inhaleSec + 1, p.cycles)) })
                Stepper(tr("Цикли", "Cycles"), "${p.cycles}",
                    { save(BreathPattern.box(p.inhaleSec, p.cycles - 1)) }, { save(BreathPattern.box(p.inhaleSec, p.cycles + 1)) })
            }
            BreathTechnique.OWN -> {
                fun own(i: Int = p.inhaleSec, hi: Int = p.holdInSec, o: Int = p.exhaleSec, ho: Int = p.holdOutSec, n: Int = p.cycles) =
                    save(BreathPattern.own(i, hi, o, ho, n))
                val none = tr("без", "none")
                Stepper(tr("Вдишване", "Breathe in"), seconds(p.inhaleSec), { own(i = p.inhaleSec - 1) }, { own(i = p.inhaleSec + 1) })
                Stepper(tr("Задържане", "Hold"), seconds(p.holdInSec, none), { own(hi = p.holdInSec - 1) }, { own(hi = p.holdInSec + 1) })
                Stepper(tr("Издишване", "Breathe out"), seconds(p.exhaleSec), { own(o = p.exhaleSec - 1) }, { own(o = p.exhaleSec + 1) })
                Stepper(tr("Задържане", "Hold"), seconds(p.holdOutSec, none), { own(ho = p.holdOutSec - 1) }, { own(ho = p.holdOutSec + 1) })
                Stepper(tr("Цикли", "Cycles"), "${p.cycles}", { own(n = p.cycles - 1) }, { own(n = p.cycles + 1) })
            }
        }
        Spacer(Modifier.height(10.dp))
        Text(
            cyclesText(p.cycles) + tr(" · общо ", " · ") + Fmt.countdown(p.totalSec * 1000L) + tr("", " in all"),
            style = MaterialTheme.typography.bodyMedium, color = c.text, fontWeight = FontWeight.SemiBold,
        )
        if (p.technique == BreathTechnique.RELAX) {
            Spacer(Modifier.height(10.dp))
            Text(
                tr(
                    "Прави го 2 пъти на ден. Започни с 4 цикъла; след седмица можеш да ги увеличиш, до 8.",
                    "Do it twice a day. Start with 4 cycles; after a week you can add more, up to 8.",
                ),
                style = MaterialTheme.typography.bodySmall, color = c.muted,
            )
        }
        Spacer(Modifier.height(6.dp))
        Text(
            tr("Ако ти се завие свят, спри и дишай нормално.", "If you feel dizzy, stop and breathe normally."),
            style = MaterialTheme.typography.bodySmall, color = c.faint,
        )
    }
}

/** One cycle as coloured blocks, each as wide as its seconds, with what to do under it. */
@Composable
private fun PhaseStrip(p: BreathPattern) {
    val c = LocalRitam.current
    val parts = listOf(
        PhaseKind.INHALE to p.inhaleSec, PhaseKind.HOLD_IN to p.holdInSec,
        PhaseKind.EXHALE to p.exhaleSec, PhaseKind.HOLD_OUT to p.holdOutSec,
    ).filter { it.second > 0 }
    // Short breaths still get room for their number.
    val floor = p.cycleSec * 0.12f
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        parts.forEach { (kind, sec) ->
            Column(Modifier.weight(sec + floor), horizontalAlignment = Alignment.CenterHorizontally) {
                Box(
                    Modifier.fillMaxWidth().height(34.dp).clip(RoundedCornerShape(10.dp)).background(breathColor(kind)),
                    contentAlignment = Alignment.Center,
                ) {
                    Text("$sec", style = MaterialTheme.typography.titleMedium, color = Color(0xFF0B1220), fontWeight = FontWeight.Bold, maxLines = 1)
                }
                Spacer(Modifier.height(4.dp))
                Text(kind.breathTitle, style = MaterialTheme.typography.labelSmall, color = c.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
private fun BreathCueCard(s: AppSettings, accent: Accent, graph: AppGraph, modifier: Modifier) {
    val c = LocalRitam.current
    val scope = rememberCoroutineScope()
    val cues = BreathCue.entries
    Column(modifier) {
        Segmented(
            cues.map { cueTitle(it) },
            cues.indexOf(s.breathCue),
            { scope.launch { graph.settings.setBreathCue(cues[it]) } },
            accent,
        )
        Spacer(Modifier.height(12.dp))
        GlassCard(Modifier.fillMaxWidth().animateContentSize()) {
            Text(cueAbout(s.breathCue, s.vibrate), style = MaterialTheme.typography.bodyMedium, color = c.muted)
            if (s.breathCue == BreathCue.VOICE) {
                Spacer(Modifier.height(14.dp))
                Text(tr("Кой говори", "Who speaks"), style = MaterialTheme.typography.labelLarge, color = c.muted)
                Spacer(Modifier.height(8.dp))
                val speaking by graph.voice.state.collectAsStateWithLifecycle()
                val dimitarState by graph.dimitar.state.collectAsStateWithLifecycle()
                VoicePicker(
                    selected = s.voice,
                    speaking = speaking.speakingVoice,
                    onPick = { v ->
                        scope.launch { graph.settings.setVoice(v) }
                        graph.voice.preview(Phrases.breath(PhaseKind.INHALE, s.breathTechnique, firstCycle = true), v)
                    },
                    dimitar = dimitarState,
                    onDownloadDimitar = { graph.downloadDimitar() },
                )
                if (!s.voiceEnabled) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        tr("Гласът е изключен в Настройки — ще чуваш тонове.", "The voice is turned off in Settings — you’ll hear tones."),
                        style = MaterialTheme.typography.bodySmall, color = c.muted,
                    )
                }
            }
        }
    }
}

private fun seconds(sec: Int, zero: String? = null): String =
    if (sec == 0 && zero != null) zero else "$sec " + tr("с", "s")

private fun breathHeading(t: BreathTechnique): String = when (t) {
    BreathTechnique.RELAX -> tr("Д-р Андрю Уайл: 4-7-8", "Dr. Andrew Weil: 4-7-8")
    BreathTechnique.BOX -> tr("Квадратно дишане", "Box breathing")
    BreathTechnique.OWN -> tr("Твоят ритъм", "Your own rhythm")
}

private fun breathAbout(t: BreathTechnique): String = when (t) {
    BreathTechnique.RELAX -> tr(
        "Първо издишай докрай през устата. После: 4 секунди вдишване през носа, 7 секунди задържане и 8 секунди издишване през устата, с леко свити устни.",
        "First breathe out fully through your mouth. Then: 4 seconds in through your nose, 7 seconds holding, and 8 seconds out through your mouth, lips slightly pursed.",
    )
    BreathTechnique.BOX -> tr(
        "Вдишване, задържане, издишване, задържане — четирите по равно, като страните на квадрат. Успокоява и събира мисълта.",
        "Breathe in, hold, breathe out, hold — all four equal, like the sides of a square. It calms you and clears your head.",
    )
    BreathTechnique.OWN -> tr(
        "Ти избираш колко секунди трае всяка част. Задържане „без“ значи, че продължаваш направо.",
        "You choose how many seconds each part lasts. A hold of “none” means you go straight on.",
    )
}

private fun cueTitle(cue: BreathCue): String = when (cue) {
    BreathCue.VOICE -> tr("Глас", "Voice")
    BreathCue.TONES -> tr("Тонове", "Tones")
    BreathCue.SILENT -> tr("Тихо", "Silent")
}

private fun cueAbout(cue: BreathCue, vibrate: Boolean): String {
    val buzz = if (vibrate) tr(" Телефонът също вибрира при всяка смяна.", " The phone also buzzes at each change.") else ""
    return when (cue) {
        BreathCue.VOICE -> tr(
            "Гласът казва „Вдишай“, „Задръж“ и „Издишай“ в началото на всяка част.",
            "The voice says “Breathe in”, “Hold” and “Breathe out” as each part begins.",
        ) + buzz
        BreathCue.TONES -> tr(
            "Без думи: тон нагоре за вдишване, кратък тон за задържане и тон надолу за издишване.",
            "No words: a rising tone to breathe in, a short one to hold and a falling one to breathe out.",
        ) + buzz
        BreathCue.SILENT -> if (vibrate) {
            tr("Без звук: само вибрация при всяка смяна и кръгът на екрана.", "No sound: just a buzz at each change and the circle on the screen.")
        } else {
            tr("Без звук: следиш кръга на екрана.", "No sound: you follow the circle on the screen.")
        }
    }
}
