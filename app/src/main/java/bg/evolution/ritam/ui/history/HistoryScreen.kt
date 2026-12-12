package bg.evolution.ritam.ui.history

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import bg.evolution.ritam.AppGraph
import bg.evolution.ritam.core.ActivityType
import bg.evolution.ritam.core.Fmt
import bg.evolution.ritam.data.SplitEntity
import bg.evolution.ritam.data.Stats
import bg.evolution.ritam.data.WorkoutEntity
import bg.evolution.ritam.data.WorkoutRepository
import bg.evolution.ritam.ui.NavPillSpace
import bg.evolution.ritam.ui.components.ActivityBadge
import bg.evolution.ritam.ui.components.AuroraBackground
import bg.evolution.ritam.ui.components.GlassCard
import bg.evolution.ritam.ui.components.SectionTitle
import bg.evolution.ritam.ui.components.appear
import bg.evolution.ritam.ui.theme.LocalRitam
import bg.evolution.ritam.ui.theme.NumberStyle
import bg.evolution.ritam.ui.theme.RopeAccent
import bg.evolution.ritam.ui.theme.RunAccent
import bg.evolution.ritam.ui.theme.accentOf
import java.time.LocalDate
import bg.evolution.ritam.core.tr

@Composable
fun HistoryScreen(graph: AppGraph, onOpen: (Long) -> Unit) {
    val workouts by graph.repository.observeAll().collectAsStateWithLifecycle(emptyList())
    val fastest by graph.repository.observeFastestKm().collectAsStateWithLifecycle(null)
    HistoryContent(workouts, fastest, onOpen)
}

@Composable
fun HistoryContent(workouts: List<WorkoutEntity>, fastestKm: SplitEntity?, onOpen: (Long) -> Unit) {
    val c = LocalRitam.current
    val stats = remember(workouts) { WorkoutRepository.stats(workouts) }
    val grouped = remember(workouts) { workouts.groupBy { Fmt.month(it.startedAt) } }
    Box(Modifier.fillMaxSize()) {
        AuroraBackground(RopeAccent, intensity = 0.7f)
        LazyColumn(
            Modifier.fillMaxSize().statusBarsPadding(),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 12.dp, bottom = NavPillSpace + 40.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item { Text(tr("Дневник", "Journal"), style = MaterialTheme.typography.headlineLarge, color = c.text, modifier = Modifier.padding(bottom = 6.dp)) }
            item { WeekCard(stats) }
            if (workouts.isNotEmpty()) item { Records(stats, fastestKm) }
            if (workouts.isEmpty()) item { Empty() }
            grouped.forEach { (month, list) ->
                item(key = "m$month") { SectionTitle(month, Modifier.padding(top = 12.dp)) }
                items(list, key = { it.id }) { w -> WorkoutRow(w) { onOpen(w.id) } }
            }
        }
    }
}

private val DayLetters: List<String> get() = if (bg.evolution.ritam.core.isEnglish) listOf("M", "T", "W", "T", "F", "S", "S") else listOf("П", "В", "С", "Ч", "П", "С", "Н")

@Composable
private fun WeekCard(stats: Stats) {
    val c = LocalRitam.current
    val max = (stats.weekMinutes.maxOrNull() ?: 0).coerceAtLeast(30)
    val today = LocalDate.now().dayOfWeek.value - 1
    GlassCard(Modifier.fillMaxWidth()) {
        Text(tr("Тази седмица", "This week"), style = MaterialTheme.typography.titleMedium, color = c.text)
        Spacer(Modifier.height(4.dp))
        Row {
            Summary("${stats.weekCount}", tr("тренировки", "workouts"), Modifier.weight(1f))
            Summary(Fmt.km(stats.weekDistanceM, 1), tr("км", "km"), Modifier.weight(1f))
            Summary("${stats.weekActiveMs / 60_000}", tr("минути", "minutes"), Modifier.weight(1f))
        }
        Spacer(Modifier.height(14.dp))
        Row(Modifier.fillMaxWidth().height(120.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.Bottom) {
            stats.weekMinutes.forEachIndexed { i, m ->
                val target = m.toFloat() / max
                val h by animateFloatAsState(target, tween(700 + i * 70, easing = FastOutSlowInEasing), label = "bar$i")
                Column(Modifier.weight(1f).fillMaxHeight(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Bottom) {
                    if (m > 0) Text("$m", style = MaterialTheme.typography.labelSmall, color = c.muted)
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .fillMaxHeight((if (LocalInspectionMode.current) target else h).coerceIn(0.04f, 0.8f))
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
        Text(value, style = NumberStyle.copy(fontSize = 34.sp, lineHeight = 36.sp), color = c.text)
        Text(label, style = MaterialTheme.typography.labelSmall, color = c.muted)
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
        Text(r.value, style = NumberStyle.copy(fontSize = 28.sp, lineHeight = 30.sp), color = c.text, maxLines = 1)
        Text(r.label, style = MaterialTheme.typography.labelSmall, color = c.muted, maxLines = 2)
    }
}

@Composable
private fun WorkoutRow(w: WorkoutEntity, onClick: () -> Unit) {
    val c = LocalRitam.current
    val accent = accentOf(w.activity)
    val inspection = LocalInspectionMode.current
    val anim = remember { Animatable(if (inspection) 1f else 0f) }
    LaunchedEffect(Unit) { anim.animateTo(1f, tween(450, easing = FastOutSlowInEasing)) }
    GlassCard(Modifier.fillMaxWidth().appear(anim.value), onClick = onClick, padding = PaddingValues(14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            ActivityBadge(w.activity, accent, size = 46.dp)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(w.program?.let { bg.evolution.ritam.core.programTitle(w.activity, it) } ?: w.activity.title, style = MaterialTheme.typography.titleMedium, color = c.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text("${Fmt.dayShort(w.startedAt)} · ${Fmt.time(w.startedAt)}", style = MaterialTheme.typography.bodySmall, color = c.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Spacer(Modifier.width(10.dp))
            Column(horizontalAlignment = Alignment.End) {
                Text(mainValue(w), style = NumberStyle.copy(fontSize = 26.sp, lineHeight = 28.sp), color = c.text, maxLines = 1)
                Text(secondValue(w), style = MaterialTheme.typography.labelSmall, color = c.muted, maxLines = 1)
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
    w.activity.usesGps && w.distanceM >= 50 -> Fmt.clock(w.activeMs) + " · " + Fmt.pace((w.activeMs / 1000.0) / w.distanceM * 1000) + tr(" /км", " /km")
    w.jumps > 0 -> Fmt.clock(w.activeMs)
    w.rounds > 0 && w.activity == ActivityType.BREATH -> tr("${w.roundsDone} от ${w.rounds} цикъла", "${w.roundsDone} of ${w.rounds} cycles")
    w.rounds > 0 -> tr("${w.roundsDone} от ${w.rounds} кръга", "${w.roundsDone} of ${w.rounds} rounds")
    else -> w.activity.title
}

@Composable
private fun Empty() {
    val c = LocalRitam.current
    GlassCard(Modifier.fillMaxWidth().padding(top = 10.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy((-10).dp)) {
            ActivityType.entries.forEach { ActivityBadge(it, accentOf(it), size = 46.dp) }
        }
        Spacer(Modifier.height(16.dp))
        Text(tr("Още нямаш тренировки", "No workouts yet"), style = MaterialTheme.typography.titleMedium, color = c.text)
        Text(tr("Всяка завършена тренировка се запазва тук с времето, разстоянието, отсечките и маршрута.", "Every finished workout is saved here with its time, distance, splits and route."), style = MaterialTheme.typography.bodyMedium, color = c.muted)
    }
}

