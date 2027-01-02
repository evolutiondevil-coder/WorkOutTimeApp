package bg.evolution.ritam.ui.history

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.EmojiEvents
import androidx.compose.material.icons.rounded.LocalFireDepartment
import androidx.compose.material.icons.rounded.Route
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import bg.evolution.ritam.AppGraph
import bg.evolution.ritam.core.ActivityType
import bg.evolution.ritam.core.Body
import bg.evolution.ritam.core.BreathPattern
import bg.evolution.ritam.core.Fmt
import bg.evolution.ritam.data.DayTotal
import bg.evolution.ritam.data.Journal
import bg.evolution.ritam.data.SplitEntity
import bg.evolution.ritam.data.Stats
import bg.evolution.ritam.data.WorkoutEntity
import bg.evolution.ritam.ui.NavPillSpace
import bg.evolution.ritam.ui.components.ActivityBadge
import bg.evolution.ritam.ui.components.AuroraBackground
import bg.evolution.ritam.ui.components.ChoiceRow
import bg.evolution.ritam.ui.components.FitText
import bg.evolution.ritam.ui.components.GlassCard
import bg.evolution.ritam.ui.components.LimitedLetters
import bg.evolution.ritam.ui.components.opensInto
import bg.evolution.ritam.ui.components.rememberLivingClock
import bg.evolution.ritam.ui.components.wakes
import bg.evolution.ritam.ui.components.SectionTitle
import bg.evolution.ritam.ui.theme.LocalRitam
import bg.evolution.ritam.ui.theme.NumberStyle
import bg.evolution.ritam.ui.theme.RopeAccent
import bg.evolution.ritam.ui.theme.RunAccent
import bg.evolution.ritam.ui.theme.accentOf
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.TemporalAdjusters
import bg.evolution.ritam.core.tr

@Composable
fun HistoryScreen(graph: AppGraph, onCalories: () -> Unit = {}, onOpen: (Long) -> Unit) {
    val settings by graph.settings.flow.collectAsStateWithLifecycle()
    val journal by graph.repository.journal.collectAsStateWithLifecycle()
    val fastest by graph.repository.observeFastestKm().collectAsStateWithLifecycle(null)
    HistoryContent(journal, fastest, settings.body, onCalories, onOpen)
}

@Composable
fun HistoryContent(journal: Journal?, fastestKm: SplitEntity?, body: Body = Body(), onCalories: () -> Unit = {}, onOpen: (Long) -> Unit) {
    val c = LocalRitam.current
    val workouts = journal?.workouts.orEmpty()
    val stats = (journal ?: Journal.EMPTY).stats
    val light = rememberLivingClock()
    var only by rememberSaveable { mutableStateOf<ActivityType?>(null) }
    val kinds = remember(workouts) { ActivityType.entries.filter { t -> workouts.any { it.activity == t } } }
    val filter = only?.takeIf { it in kinds }
    val grouped = remember(workouts, filter) { workouts.filter { filter == null || it.activity == filter }.groupBy { Fmt.month(it.startedAt) } }
    Box(Modifier.fillMaxSize().wakes(light)) {
        AuroraBackground(RopeAccent, intensity = 0.7f, clock = light)
        LazyColumn(
            Modifier.fillMaxSize().statusBarsPadding(),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 12.dp, bottom = NavPillSpace + 40.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item(key = "title") { Text(tr("Дневник", "Journal"), style = MaterialTheme.typography.headlineLarge, color = c.text, modifier = Modifier.padding(bottom = 6.dp)) }
            item(key = "week") { WeekCard(stats) }
            if (workouts.isNotEmpty()) {
                item(key = "calories") { CaloriesCard(workouts, body, RopeAccent, onCalories) }
                item(key = "calendar") { CalendarCard(journal!!.days) }
                item(key = "records") { Records(stats, fastestKm) }
            }
            if (journal != null && workouts.isEmpty()) item(key = "empty") { Empty() }
            if (kinds.size > 1) item(key = "filter") {
                ChoiceRow(
                    listOf<ActivityType?>(null) + kinds, filter, { it?.title ?: tr("Всички", "All") }, { only = it },
                    accent = filter?.let(::accentOf) ?: RopeAccent, modifier = Modifier.padding(top = 14.dp),
                )
            }
            grouped.forEach { (month, list) ->
                item(key = "m$month") { SectionTitle(month, Modifier.padding(top = 8.dp).animateItem()) }
                items(list, key = { it.id }, contentType = { "workout" }) { w -> WorkoutRow(w, Modifier.animateItem()) { onOpen(w.id) } }
            }
        }
    }
}

private const val WEEKS = 17

/**
 * The last four months as a wall of days, a column for each week: the more minutes, the brighter
 * the day, in the colour of what most of it was.
 */
@Composable
private fun CalendarCard(days: Map<LocalDate, DayTotal>) {
    val c = LocalRitam.current
    val today = remember { LocalDate.now() }
    val first = remember(today) { today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)).minusWeeks(WEEKS - 1L) }
    val active = remember(days, first) { days.keys.count { !it.isBefore(first) } }
    val measurer = rememberTextMeasurer()
    val label = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp, letterSpacing = 0.sp, color = c.muted)
    val months = remember(first) {
        // The name of a month over the first full week of it; not in the last column, where it has no room.
        (0 until WEEKS - 1).mapNotNull { w ->
            val monday = first.plusWeeks(w.toLong())
            if (w == 0 || monday.minusWeeks(1).month != monday.month) w to Fmt.monthShort(monday) else null
        }.let { all -> if (all.size > 1 && all[1].first - all[0].first < 3) all.drop(1) else all }
    }
    GlassCard(Modifier.fillMaxWidth()) {
        FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, itemVerticalAlignment = Alignment.CenterVertically) {
            Text(tr("Последните 4 месеца", "The last 4 months"), style = MaterialTheme.typography.titleMedium, color = c.text)
            Text(if (active == 1) tr("1 активен ден", "1 active day") else tr("$active активни дни", "$active active days"), style = MaterialTheme.typography.labelMedium, color = c.muted)
        }
        Spacer(Modifier.height(12.dp))
        Spacer(
            Modifier.fillMaxWidth().aspectRatio(WEEKS / 8.1f).drawWithCache {
                val step = size.width / WEEKS
                val gap = 3.5.dp.toPx()
                val cell = Size(step - gap, step - gap)
                val top = size.height - step * 7
                val round = CornerRadius(cell.width * 0.32f)
                val names = months.map { (w, name) -> w to measurer.measure(name, label) }
                onDrawBehind {
                    names.forEach { (w, text) -> drawText(text, topLeft = Offset(w * step, 0f)) }
                    for (w in 0 until WEEKS) for (d in 0 until 7) {
                        val date = first.plusDays(w * 7L + d)
                        if (date.isAfter(today)) continue
                        val at = Offset(w * step, top + d * step)
                        val day = days[date]
                        if (day == null) {
                            drawRoundRect(c.text.copy(alpha = if (c.dark) 0.07f else 0.06f), at, cell, round)
                        } else {
                            val minutes = day.activeMs / 60_000f
                            drawRoundRect(accentOf(day.activity).main.copy(alpha = 0.38f + 0.62f * (minutes / 45f).coerceIn(0f, 1f)), at, cell, round)
                        }
                        if (date == today) drawRoundRect(c.text.copy(alpha = 0.55f), at, cell, round, style = Stroke(1.5.dp.toPx()))
                    }
                }
            },
        )
    }
}

internal val DayLetters: List<String> get() = if (bg.evolution.ritam.core.isEnglish) listOf("M", "T", "W", "T", "F", "S", "S") else listOf("П", "В", "С", "Ч", "П", "С", "Н")

@Composable
private fun WeekCard(stats: Stats) {
    val c = LocalRitam.current
    val max = (stats.weekMinutes.maxOrNull() ?: 0).coerceAtLeast(30)
    val today = LocalDate.now().dayOfWeek.value - 1
    GlassCard(Modifier.fillMaxWidth()) {
        Text(tr("Тази седмица", "This week"), style = MaterialTheme.typography.titleMedium, color = c.text)
        Spacer(Modifier.height(4.dp))
        Row {
            Summary("${stats.weekCount}", if (stats.weekCount == 1) tr("тренировка", "workout") else tr("тренировки", "workouts"), Modifier.weight(1f))
            Summary(Fmt.km(stats.weekDistanceM, 1), tr("км", "km"), Modifier.weight(1f))
            Summary("${stats.weekActiveMs / 60_000}", tr("минути", "minutes"), Modifier.weight(1f))
        }
        Spacer(Modifier.height(14.dp))
        // The numbers over the bars and the letters under them take more of it when they are large.
        val height = 120.dp * LocalDensity.current.fontScale.coerceAtLeast(1f)
        Row(Modifier.fillMaxWidth().height(height), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            stats.weekMinutes.forEachIndexed { i, m ->
                val target = m.toFloat() / max
                val h by animateFloatAsState(target, tween(700 + i * 70, easing = FastOutSlowInEasing), label = "bar$i")
                Column(Modifier.weight(1f).fillMaxHeight(), horizontalAlignment = Alignment.CenterHorizontally) {
                    // The bar and the space over it share what the number and the letter leave.
                    val part = (if (LocalInspectionMode.current) target else h).coerceIn(0.05f, 0.999f)
                    Spacer(Modifier.weight(1f - part))
                    if (m > 0) FitText("$m", MaterialTheme.typography.labelSmall.copy(letterSpacing = 0.sp), c.muted)
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .weight(part)
                            .clip(RoundedCornerShape(8.dp))
                            .background(
                                if (m > 0) Brush.verticalGradient(listOf(RunAccent.glow, RunAccent.main, RunAccent.deep))
                                else Brush.verticalGradient(listOf(c.text.copy(alpha = 0.08f), c.text.copy(alpha = 0.08f))),
                            ),
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(DayLetters[i], style = MaterialTheme.typography.labelMedium, color = if (i == today) RunAccent.main else c.muted)
                }
            }
        }
    }
}

@Composable
private fun Summary(value: String, label: String, modifier: Modifier) {
    val c = LocalRitam.current
    Column(modifier) {
        FitText(value, NumberStyle.copy(fontSize = 34.sp, lineHeight = 36.sp), c.text)
        FitText(label, MaterialTheme.typography.labelSmall, c.muted, Modifier.padding(end = 8.dp))
    }
}

@Composable
private fun Records(stats: Stats, fastestKm: SplitEntity?) {
    val items = buildList {
        fastestKm?.let { add(Record(Icons.Rounded.Bolt, tr("Най-бърз км", "Fastest km"), Fmt.clock(it.durationMs), Color(0xFF34D399))) }
        if (stats.longestRunM > 0) add(Record(Icons.Rounded.Route, tr("Най-дълго бягане", "Longest run"), Fmt.km(stats.longestRunM) + tr(" км", " km"), RunAccent.main))
        if (stats.mostJumps > 0) add(Record(Icons.Rounded.EmojiEvents, tr("Най-много скокове", "Most jumps"), Fmt.int(stats.mostJumps), RopeAccent.main))
        add(Record(Icons.Rounded.Timer, tr("Най-дълга тренировка", "Longest workout"), Fmt.clock(stats.longestMs), Color(0xFF38BDF8)))
        add(Record(Icons.Rounded.LocalFireDepartment, tr("Поредни дни", "Day streak"), "${stats.streakDays}", Color(0xFFFF8A2A)))
    }
    Column {
        SectionTitle(tr("Лични рекорди", "Personal bests"), Modifier.padding(top = 10.dp))
        Row(Modifier.horizontalScroll(androidx.compose.foundation.rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            items.forEach { r -> RecordCard(r) }
        }
    }
}

private data class Record(val icon: ImageVector, val label: String, val value: String, val color: Color)

@Composable
private fun RecordCard(r: Record) {
    val c = LocalRitam.current
    GlassCard(Modifier.width(150.dp), padding = PaddingValues(14.dp)) {
        Box(Modifier.size(34.dp).clip(RoundedCornerShape(11.dp)).background(r.color.copy(alpha = 0.16f)), contentAlignment = Alignment.Center) {
            Icon(r.icon, null, tint = r.color, modifier = Modifier.size(20.dp))
        }
        Spacer(Modifier.height(10.dp))
        FitText(r.value, NumberStyle.copy(fontSize = 28.sp, lineHeight = 30.sp), c.text)
        FitText(r.label, MaterialTheme.typography.labelSmall, c.muted, maxLines = 2)
    }
}

@Composable
private fun WorkoutRow(w: WorkoutEntity, modifier: Modifier, onClick: () -> Unit) {
    val c = LocalRitam.current
    val accent = accentOf(w.activity)
    GlassCard(modifier.fillMaxWidth().opensInto("workout-${w.id}", 24.dp), onClick = onClick, padding = PaddingValues(14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            ActivityBadge(w.activity, accent, size = 46.dp)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    FitText(w.program?.let { bg.evolution.ritam.core.programTitle(w.activity, it) } ?: w.activity.title, MaterialTheme.typography.titleMedium, c.text, Modifier.weight(1f), maxLines = 2)
                    Spacer(Modifier.width(10.dp))
                    LimitedLetters(1.2f) { Text(mainValue(w), style = NumberStyle.copy(fontSize = 26.sp, lineHeight = 28.sp), color = c.text, maxLines = 1) }
                }
                // The day on the left and the time on the right, or one under the other when they don't fit side by side.
                FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, itemVerticalAlignment = Alignment.CenterVertically) {
                    Text("${Fmt.dayShort(w.startedAt)} · ${Fmt.time(w.startedAt)}", style = MaterialTheme.typography.bodySmall, color = c.muted, maxLines = 1, modifier = Modifier.padding(end = 10.dp))
                    Text(secondValue(w), style = MaterialTheme.typography.labelSmall, color = c.muted, maxLines = 1)
                }
            }
        }
    }
}

private fun mainValue(w: WorkoutEntity): String = when {
    w.activity.usesGps && w.distanceM >= 10 -> Fmt.km(w.distanceM) + tr(" км", " km")
    w.jumps > 0 -> Fmt.int(w.jumps) + tr(" скока", " jumps")
    else -> Fmt.clock(w.activeMs)
}

private fun secondValue(w: WorkoutEntity): String = when {
    w.activity.bySpeed && w.distanceM >= 50 -> Fmt.clock(w.activeMs) + " · " + Fmt.speedKmh((w.activeMs / 1000.0) / w.distanceM * 1000) + " " + Fmt.unitKmh
    w.activity.usesGps && w.distanceM >= 50 -> Fmt.clock(w.activeMs) + " · " + Fmt.pace((w.activeMs / 1000.0) / w.distanceM * 1000) + tr(" /км", " /km")
    w.jumps > 0 -> Fmt.clock(w.activeMs)
    w.rounds > 0 && w.activity == ActivityType.BREATH && BreathPattern.countsBreaths(w.program) -> tr("${w.roundsDone} от ${w.rounds} дишания", "${w.roundsDone} of ${w.rounds} breaths")
    w.rounds > 0 && w.activity == ActivityType.BREATH -> tr("${w.roundsDone} от ${w.rounds} цикъла", "${w.roundsDone} of ${w.rounds} cycles")
    w.rounds > 0 && w.activity == ActivityType.BIO -> tr("${w.roundsDone} от ${w.rounds} упражнения", "${w.roundsDone} of ${w.rounds} exercises")
    w.rounds > 0 -> tr("${w.roundsDone} от ${w.rounds} кръга", "${w.roundsDone} of ${w.rounds} rounds")
    else -> w.activity.title
}

@Composable
private fun Empty() {
    val c = LocalRitam.current
    GlassCard(Modifier.fillMaxWidth().padding(top = 10.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy((-12).dp)) {
            ActivityType.entries.forEach { ActivityBadge(it, accentOf(it), size = 46.dp) }
        }
        Spacer(Modifier.height(16.dp))
        Text(tr("Още нямаш тренировки", "No workouts yet"), style = MaterialTheme.typography.titleMedium, color = c.text)
        Text(tr("Всяка завършена тренировка се запазва тук с времето, разстоянието, отсечките и маршрута.", "Every finished workout is saved here with its time, distance, splits and route."), style = MaterialTheme.typography.bodyMedium, color = c.muted)
    }
}

