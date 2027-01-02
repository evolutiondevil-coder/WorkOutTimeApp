package bg.evolution.ritam.ui.history

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.LocalFireDepartment
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import bg.evolution.ritam.AppGraph
import bg.evolution.ritam.core.ActivityType
import bg.evolution.ritam.core.Body
import bg.evolution.ritam.core.Fmt
import bg.evolution.ritam.core.tr
import bg.evolution.ritam.data.Burned
import bg.evolution.ritam.data.WorkoutEntity
import bg.evolution.ritam.ui.components.ActivityBadge
import bg.evolution.ritam.ui.components.AuroraBackground
import bg.evolution.ritam.ui.components.FitText
import bg.evolution.ritam.ui.components.GlassCard
import bg.evolution.ritam.ui.components.LimitedLetters
import bg.evolution.ritam.ui.components.ModesList
import bg.evolution.ritam.ui.components.NumberWithUnit
import bg.evolution.ritam.ui.components.SectionTitle
import bg.evolution.ritam.ui.components.Segmented
import bg.evolution.ritam.ui.components.ShareBar
import bg.evolution.ritam.ui.settings.ProfileRows
import bg.evolution.ritam.ui.theme.Accent
import bg.evolution.ritam.ui.theme.BikeAccent
import bg.evolution.ritam.ui.theme.LocalRitam
import bg.evolution.ritam.ui.theme.NumberStyle
import bg.evolution.ritam.ui.theme.accentOf
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.TemporalAdjusters
import kotlinx.coroutines.launch

/** The energy of a day or a week: how much, from what, and how much of it the bike's motor has taken over. */
@Composable
fun CaloriesScreen(graph: AppGraph, onClose: () -> Unit) {
    val journal by graph.repository.journal.collectAsStateWithLifecycle()
    val s by graph.settings.flow.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    CaloriesContent(journal?.workouts.orEmpty(), s.body, onClose, { scope.launch { graph.settings.setBody(it) } })
}

internal val kcalUnit: String get() = tr("ккал", "kcal")

private fun mondayOf(d: LocalDate): LocalDate = d.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))

@Composable
internal fun CaloriesContent(workouts: List<WorkoutEntity>, body: Body, onClose: () -> Unit, onBody: (Body) -> Unit, today: LocalDate = LocalDate.now(), wholeWeek: Boolean = false) {
    val c = LocalRitam.current
    var epochDay by rememberSaveable { mutableLongStateOf(today.toEpochDay()) }
    var week by rememberSaveable { mutableStateOf(wholeWeek) }
    val day = LocalDate.ofEpochDay(epochDay)
    val monday = mondayOf(day)
    val days = remember(workouts, body, monday) { Burned.days(workouts, monday, 7, body) }
    val b = remember(workouts, body, day, week) { if (week) Burned.between(workouts, monday, 7, body) else days[day.dayOfWeek.value - 1] }
    fun go(by: Long) { epochDay = minOf(today, day.plusDays(if (week) by * 7 else by)).toEpochDay() }
    Box(Modifier.fillMaxSize()) {
        AuroraBackground(BikeAccent, intensity = 0.7f)
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).statusBarsPadding().navigationBarsPadding().padding(horizontal = 20.dp)) {
            Row(Modifier.padding(top = 8.dp)) { RoundIcon(Icons.AutoMirrored.Rounded.ArrowBack, tr("Назад", "Back"), onClick = onClose) }
            Spacer(Modifier.height(12.dp))
            Text(tr("Калории", "Calories"), style = MaterialTheme.typography.headlineMedium, color = c.text)
            Spacer(Modifier.height(14.dp))
            Segmented(listOf(tr("Ден", "Day"), tr("Седмица", "Week")), if (week) 1 else 0, { week = it == 1 }, BikeAccent)
            Spacer(Modifier.height(10.dp))
            GlassCard(Modifier.fillMaxWidth()) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    RoundIcon(Icons.AutoMirrored.Rounded.KeyboardArrowLeft, tr("Назад във времето", "Earlier")) { go(-1) }
                    FitText(if (week) Fmt.week(monday, today) else Fmt.day(day, today), MaterialTheme.typography.titleMedium, c.text, Modifier.weight(1f).padding(horizontal = 8.dp), textAlign = TextAlign.Center)
                    val last = if (week) monday == mondayOf(today) else day == today
                    RoundIcon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, tr("Напред във времето", "Later"), enabled = !last) { go(1) }
                }
                Spacer(Modifier.height(10.dp))
                LimitedLetters(1.2f) {
                    NumberWithUnit(if (b.byActivity.isEmpty() && b.unknown > 0) "–" else Fmt.int(b.kcal), kcalUnit, NumberStyle.copy(fontSize = 64.sp, lineHeight = 66.sp), c.text, MaterialTheme.typography.titleMedium, c.muted)
                }
                Text(summary(b, week), style = MaterialTheme.typography.bodyMedium, color = c.muted)
                Spacer(Modifier.height(16.dp))
                WeekBars(days, day.takeIf { !week }, monday, today) { epochDay = it.toEpochDay(); week = false }
            }
            if (b.unknown > 0) {
                Spacer(Modifier.height(10.dp))
                GlassCard(Modifier.fillMaxWidth()) {
                    Text(
                        if (b.unknown == 1) tr("Една тренировка не е в сметката: нужно е теглото ти. Въведи го най-долу на екрана.", "One workout isn’t in the sum: it needs your weight. Enter it at the bottom of the screen.")
                        else tr("${b.unknown} тренировки не са в сметката: нужно е теглото ти. Въведи го най-долу на екрана.", "${b.unknown} workouts aren’t in the sum: they need your weight. Enter it at the bottom of the screen."),
                        style = MaterialTheme.typography.bodyMedium, color = c.text,
                    )
                }
            }
            if (b.byActivity.size > 1) {
                Spacer(Modifier.height(20.dp))
                SectionTitle(tr("По дейности", "By activity"))
                GlassCard(Modifier.fillMaxWidth()) { b.byActivity.forEach { (t, k) -> ActivityRow(t, k) } }
            }
            b.riderShare?.let { share ->
                Spacer(Modifier.height(20.dp))
                SectionTitle(tr("Ти и моторът", "You and the motor"))
                GlassCard(Modifier.fillMaxWidth()) {
                    LimitedLetters(1.2f) { ShareBar(share) }
                    b.spared?.let {
                        Spacer(Modifier.height(8.dp))
                        Text(
                            tr("В калориите влизат само твоите $share%. Работата на мотора щеше да ти струва още около ${Fmt.int(it)} ккал.", "Only your $share% counts for the calories. The motor’s work would have cost you about ${Fmt.int(it)} kcal more."),
                            style = MaterialTheme.typography.bodySmall, color = c.muted,
                        )
                    }
                }
            }
            if (b.modes.isNotEmpty()) {
                Spacer(Modifier.height(20.dp))
                SectionTitle(tr("По режими", "By mode"))
                GlassCard(Modifier.fillMaxWidth()) { ModesList(b.modes.map { it.first }, b.modes.map { it.second }) }
            }
            Spacer(Modifier.height(20.dp))
            SectionTitle(tr("За теб", "About you"))
            GlassCard(Modifier.fillMaxWidth()) {
                Text(
                    if (body.weightKg == 0) tr("С теглото и годините ти сметката е много по-точна.", "With your weight and age the numbers are much closer.")
                    else if (body.age == 0) tr("С годините ти сметката е по-точна.", "With your age the numbers are closer.")
                    else if (body.heightCm == 0 || body.sex == null) tr("Ръстът и полът правят сметката още малко по-точна.", "Height and sex make the numbers a little closer still.")
                    else tr("По тези данни се смятат калориите.", "The calories go by these."),
                    style = MaterialTheme.typography.bodySmall, color = c.muted,
                )
                Spacer(Modifier.height(6.dp))
                ProfileRows(body, BikeAccent, onBody)
            }
            Spacer(Modifier.height(14.dp))
            Text(
                tr(
                    "При каране велосипедът мери колко силно натискаш педалите и се брои само това, без мотора. Към него се добавя енергията за движението на краката и за самото тяло през това време, според данните ти. Когато велосипедът не казва мощността, се смята по скоростта и теглото. Числата са приблизителни.",
                    "On a ride the bike measures how hard you push the pedals, and only that counts, not the motor. Added to it is the energy for moving the legs and for the body itself meanwhile, by what you told here. Where the bike doesn’t tell the power, speed and weight are used. The numbers are estimates.",
                ),
                style = MaterialTheme.typography.bodySmall, color = c.muted,
            )
            Spacer(Modifier.height(28.dp))
        }
    }
}

private fun summary(b: Burned, week: Boolean): String {
    if (b.workouts == 0) return if (week) tr("Няма тренировки през тази седмица", "No workouts in this week") else tr("Няма тренировки през този ден", "No workouts on this day")
    val n = b.workouts
    val count =
        if (b.onlyRides) if (n == 1) tr("1 каране", "1 ride") else tr("$n карания", "$n rides")
        else if (n == 1) tr("1 тренировка", "1 workout") else tr("$n тренировки", "$n workouts")
    return listOfNotNull(count, if (b.distanceM >= 10) Fmt.km(b.distanceM, 1) + " " + Fmt.unitKm else null, Fmt.clock(b.activeMs)).joinToString(" · ")
}

@Composable
private fun RoundIcon(icon: ImageVector, label: String, enabled: Boolean = true, onClick: () -> Unit) {
    val c = LocalRitam.current
    Box(Modifier.size(44.dp).clip(CircleShape).background(c.text.copy(alpha = if (enabled) 0.08f else 0.03f)).clickable(enabled, onClick = onClick), contentAlignment = Alignment.Center) {
        Icon(icon, label, tint = if (enabled) c.text else c.faint)
    }
}

/** The seven days of the week, each of them opens when tapped. */
@Composable
private fun WeekBars(days: List<Burned>, chosen: LocalDate?, monday: LocalDate, today: LocalDate, onDay: (LocalDate) -> Unit) {
    val c = LocalRitam.current
    val max = days.maxOf { it.kcal }.coerceAtLeast(200)
    Row(Modifier.fillMaxWidth().height(130.dp * LocalDensity.current.fontScale.coerceAtLeast(1f)), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        days.forEachIndexed { i, b ->
            val date = monday.plusDays(i.toLong())
            val on = chosen == null || chosen == date
            Column(
                Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(10.dp))
                    .clickable(!date.isAfter(today)) { onDay(date) }
                    .semantics { contentDescription = Fmt.day(date, today) + ": ${b.kcal} " + kcalUnit },
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                val part = (b.kcal.toFloat() / max).coerceIn(0.05f, 0.999f)
                Spacer(Modifier.weight(1f - part))
                if (b.kcal > 0) FitText(Fmt.int(b.kcal), MaterialTheme.typography.labelSmall.copy(letterSpacing = 0.sp), if (on) c.text else c.muted)
                Box(Modifier.fillMaxWidth().weight(part).clip(RoundedCornerShape(8.dp)).background(barBrush(b.kcal > 0, on, c.text)))
                Spacer(Modifier.height(6.dp))
                Text(DayLetters[i], style = MaterialTheme.typography.labelMedium, color = if (date == chosen) BikeAccent.ink(c.dark) else c.muted)
            }
        }
    }
}

private fun barBrush(any: Boolean, on: Boolean, empty: Color): Brush {
    if (!any) return Brush.verticalGradient(listOf(empty.copy(alpha = 0.08f), empty.copy(alpha = 0.08f)))
    val a = if (on) 1f else 0.4f
    return Brush.verticalGradient(listOf(BikeAccent.glow.copy(alpha = a), BikeAccent.main.copy(alpha = a), BikeAccent.deep.copy(alpha = a)))
}

@Composable
private fun ActivityRow(t: ActivityType, kcal: Int) {
    val c = LocalRitam.current
    Row(Modifier.fillMaxWidth().padding(vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
        ActivityBadge(t, accentOf(t), size = 38.dp)
        Spacer(Modifier.width(12.dp))
        FitText(t.title, MaterialTheme.typography.bodyLarge, c.text, Modifier.weight(1f))
        Spacer(Modifier.width(8.dp))
        LimitedLetters(1.2f) { NumberWithUnit(Fmt.int(kcal), kcalUnit, NumberStyle.copy(fontSize = 26.sp, lineHeight = 28.sp), c.text, MaterialTheme.typography.labelSmall, c.muted) }
    }
}

/** Today and this week at a glance, for the journal and the settings. */
@Composable
internal fun CaloriesCard(workouts: List<WorkoutEntity>, body: Body, accent: Accent, onOpen: () -> Unit) {
    val c = LocalRitam.current
    val today = LocalDate.now()
    val (day, week) = remember(workouts, body, today) { Burned.between(workouts, today, 1, body) to Burned.between(workouts, mondayOf(today), 7, body) }
    GlassCard(Modifier.fillMaxWidth(), onClick = onOpen) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.LocalFireDepartment, null, tint = accent.main, modifier = Modifier.size(22.dp))
            Spacer(Modifier.width(8.dp))
            Text(tr("Изгорени калории", "Calories burned"), style = MaterialTheme.typography.titleMedium, color = c.text, modifier = Modifier.weight(1f))
            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, tr("Отвори", "Open"), tint = c.muted)
        }
        Spacer(Modifier.height(6.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            listOf(tr("Днес", "Today") to day, tr("Тази седмица", "This week") to week).forEach { (label, b) ->
                Column(Modifier.weight(1f)) {
                    FitText(label, MaterialTheme.typography.labelSmall, c.muted)
                    LimitedLetters(1.2f) { NumberWithUnit(if (b.byActivity.isEmpty() && b.unknown > 0) "–" else Fmt.int(b.kcal), kcalUnit, NumberStyle.copy(fontSize = 34.sp, lineHeight = 36.sp), c.text, MaterialTheme.typography.labelMedium, c.muted) }
                }
            }
        }
    }
}
