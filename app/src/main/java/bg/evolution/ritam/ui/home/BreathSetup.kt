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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import bg.evolution.ritam.AppGraph
import bg.evolution.ritam.core.ActivityType
import bg.evolution.ritam.core.BreathCue
import bg.evolution.ritam.core.BreathPattern
import bg.evolution.ritam.core.BreathTechnique
import bg.evolution.ritam.core.DrainPart
import bg.evolution.ritam.core.Fmt
import bg.evolution.ritam.core.I18n
import bg.evolution.ritam.core.PhaseKind
import bg.evolution.ritam.core.Phrases
import bg.evolution.ritam.core.breathTitle
import bg.evolution.ritam.core.tr
import bg.evolution.ritam.data.AppSettings
import bg.evolution.ritam.ui.components.FitText
import bg.evolution.ritam.ui.components.Segmented
import bg.evolution.ritam.ui.theme.Accent
import bg.evolution.ritam.ui.theme.LocalRitam
import bg.evolution.ritam.ui.workout.breathColor
import bg.evolution.ritam.ui.workout.breathsText
import kotlinx.coroutines.launch

/** Which breathing exercise, and its seconds and cycles. */
@Composable
internal fun ExerciseSheet(s: AppSettings, accent: Accent, graph: AppGraph) {
    val scope = rememberCoroutineScope()
    val techniques = BreathTechnique.entries
    Segmented(techniques.map { it.title }, techniques.indexOf(s.breathTechnique), { scope.launch { graph.settings.setBreathTechnique(techniques[it]) } }, accent)
    Spacer(Modifier.height(16.dp))
    BreathCard(s.breath) { scope.launch { graph.settings.setBreath(it) } }
}

@Composable
private fun BreathCard(p: BreathPattern, save: (BreathPattern) -> Unit) {
    val c = LocalRitam.current
    Column(Modifier.fillMaxWidth().animateContentSize()) {
        Text(breathHeading(p.technique), style = MaterialTheme.typography.titleMedium, color = c.text)
        Spacer(Modifier.height(4.dp))
        Text(breathAbout(p.technique), style = MaterialTheme.typography.bodyMedium, color = c.muted)
        Spacer(Modifier.height(14.dp))
        if (p.technique == BreathTechnique.DRAIN) DrainParts(p) else PhaseStrip(p)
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
            BreathTechnique.DRAIN -> {
                fun drain(i: Int = p.inhaleSec, h: Int = p.holdInSec, o: Int = p.exhaleSec, n: Int = p.cycles) = save(BreathPattern.drain(i, h, o, n))
                Stepper(tr("Вдишване", "Breathe in"), seconds(p.inhaleSec), { drain(i = p.inhaleSec - 1) }, { drain(i = p.inhaleSec + 1) })
                Stepper(tr("Задържане", "Hold"), seconds(p.holdInSec), { drain(h = p.holdInSec - 1) }, { drain(h = p.holdInSec + 1) })
                Stepper(tr("Издишване", "Breathe out"), seconds(p.exhaleSec), { drain(o = p.exhaleSec - 1) }, { drain(o = p.exhaleSec + 1) })
                Stepper(tr("Серии", "Sets"), "${p.cycles}", { drain(n = p.cycles - 1) }, { drain(n = p.cycles + 1) })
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
            breathsText(p) + tr(" · общо ", " · ") + Fmt.countdown(p.totalSec * 1000L) + tr("", " in all"),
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
        if (p.technique == BreathTechnique.DRAIN) {
            Spacer(Modifier.height(10.dp))
            Text(
                tr(
                    "Дълбокото дишане и HUFF траят с 1 секунда повече. Ако ти се закашля, натисни „Пауза“ и продължи после. При болест на белите дробове питай лекаря си дали и как да го правиш.",
                    "The deep breath and the HUFF last 1 second longer. If you need to cough, tap “Pause” and go on afterwards. With a lung condition, ask your doctor whether and how to do it.",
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
                FitText(kind.breathTitle, MaterialTheme.typography.labelSmall, c.muted, maxLines = 2, textAlign = TextAlign.Center)
            }
        }
    }
}

/** The parts of autogenic drainage, each with how many times and what to do. */
@Composable
private fun DrainParts(p: BreathPattern) {
    val c = LocalRitam.current
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        DrainPart.entries.forEach { part ->
            Row {
                Box(
                    Modifier.width(40.dp).clip(RoundedCornerShape(10.dp)).background(breathColor(PhaseKind.INHALE)).padding(vertical = 5.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    FitText("${part.breaths} ×", MaterialTheme.typography.titleSmall, Color(0xFF0B1220))
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(part.title, style = MaterialTheme.typography.titleSmall, color = c.text)
                    val cues = listOfNotNull(PhaseKind.INHALE, PhaseKind.HOLD_IN.takeIf { part.holds }, PhaseKind.EXHALE)
                    Text(cues.joinToString(" ") { Phrases.breath(it, p.technique, part) }, style = MaterialTheme.typography.bodySmall, color = c.muted)
                }
            }
        }
    }
}

/** How the app tells you when to breathe: a voice, tones or nothing but the screen. */
@Composable
internal fun BreathVoiceSheet(s: AppSettings, accent: Accent, graph: AppGraph) {
    val c = LocalRitam.current
    val scope = rememberCoroutineScope()
    val cues = BreathCue.entries
    val spoken = s.breathCue == BreathCue.VOICE
    Column(Modifier.fillMaxWidth().animateContentSize()) {
        Segmented(
            cues.map { cueTitle(it) },
            cues.indexOf(s.breathCue),
            { scope.launch { graph.settings.setBreathCue(cues[it]) } },
            accent,
        )
        Spacer(Modifier.height(12.dp))
        Text(cueAbout(s.breathCue, s.vibrate), style = MaterialTheme.typography.bodyMedium, color = c.muted)
        Spacer(Modifier.height(16.dp))
        // The voices stay in sight without the voice too: a tap on one turns it on.
        Text(
            if (spoken) tr("Кой говори", "Who speaks") else tr("Докосни глас, за да ти говори", "Tap a voice to have it guide you"),
            style = MaterialTheme.typography.labelLarge, color = if (spoken) c.muted else accent.ink(c.dark),
        )
        Spacer(Modifier.height(8.dp))
        ActivityVoice(
            s, ActivityType.BREATH, s.voiceFor(ActivityType.BREATH).takeIf { spoken },
            Phrases.breath(PhaseKind.INHALE, s.breathTechnique, DrainPart.CANDLE.takeIf { s.breathTechnique == BreathTechnique.DRAIN }), graph,
        )
    }
}

/** What the home screen says about the voice of the breathing exercise. */
internal fun breathVoice(s: AppSettings): String = when {
    s.breathCue == BreathCue.SILENT -> tr("Без звук", "Silent")
    s.breathCue == BreathCue.TONES || !s.voiceEnabled -> tr("Тонове", "Tones")
    else -> s.voiceFor(ActivityType.BREATH).inLang(I18n.lang).title
}

private fun seconds(sec: Int, zero: String? = null): String =
    if (sec == 0 && zero != null) zero else "$sec " + tr("с", "s")

private fun breathHeading(t: BreathTechnique): String = when (t) {
    BreathTechnique.RELAX -> tr("Д-р Андрю Уайл: 4-7-8", "Dr. Andrew Weil: 4-7-8")
    BreathTechnique.BOX -> tr("Квадратно дишане", "Box breathing")
    BreathTechnique.DRAIN -> tr("Автогенен дренаж", "Autogenic drainage")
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
    BreathTechnique.DRAIN -> tr(
        "Пет части една след друга, от леко към пълно вдишване. Помагат секретът да се отдели и да излезе от дихателните пътища.",
        "Five parts one after another, from a light breath to a full one. They help loosen mucus and move it out of the airways.",
    )
    BreathTechnique.OWN -> tr(
        "Ти избираш колко секунди трае всяка част. Задържане „без“ значи, че продължаваш направо.",
        "You choose how many seconds each part lasts. A hold of “none” means you go straight on.",
    )
}

private fun cueTitle(cue: BreathCue): String = when (cue) {
    BreathCue.VOICE -> tr("Глас", "Voice")
    BreathCue.TONES -> tr("Тонове", "Tones")
    BreathCue.SILENT -> tr("Без звук", "Silent")
}

private fun cueAbout(cue: BreathCue, vibrate: Boolean): String {
    val buzz = if (vibrate) tr(" Телефонът също вибрира при всяка смяна.", " The phone also buzzes at each change.") else ""
    return when (cue) {
        BreathCue.VOICE -> tr(
            "Гласът чете указанията от екрана в началото на всяка част.",
            "The voice reads what the screen says as each part begins.",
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
