package bg.evolution.ritam.ui.history

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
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
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.IosShare
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import bg.evolution.ritam.AppGraph
import bg.evolution.ritam.core.ActivityType
import bg.evolution.ritam.core.BreathPattern
import bg.evolution.ritam.core.Body
import bg.evolution.ritam.core.Fmt
import bg.evolution.ritam.data.burned
import bg.evolution.ritam.data.burnedInModes
import bg.evolution.ritam.core.Split
import bg.evolution.ritam.data.WorkoutDetail
import bg.evolution.ritam.export.Gpx
import bg.evolution.ritam.export.GpxFiles
import bg.evolution.ritam.export.HealthConnect
import bg.evolution.ritam.ui.components.ActivityBadge
import bg.evolution.ritam.ui.components.AuroraBackground
import bg.evolution.ritam.ui.components.FitText
import bg.evolution.ritam.ui.components.GlassCard
import bg.evolution.ritam.ui.components.LimitedLetters
import bg.evolution.ritam.ui.components.NumberWithUnit
import bg.evolution.ritam.ui.components.RouteCanvas
import bg.evolution.ritam.ui.components.opensInto
import bg.evolution.ritam.ui.components.rememberLivingClock
import bg.evolution.ritam.ui.components.wakes
import bg.evolution.ritam.ui.components.PosePicture
import bg.evolution.ritam.ui.components.RoundButton
import bg.evolution.ritam.ui.components.SectionTitle
import bg.evolution.ritam.ui.components.StatTile
import bg.evolution.ritam.ui.components.ModesList
import bg.evolution.ritam.ui.components.ShareBar
import bg.evolution.ritam.ui.theme.Accent
import bg.evolution.ritam.ui.theme.FreeAccent
import bg.evolution.ritam.ui.theme.LocalRitam
import bg.evolution.ritam.ui.theme.NumberStyle
import bg.evolution.ritam.ui.theme.RopeAccent
import bg.evolution.ritam.ui.theme.RunAccent
import bg.evolution.ritam.ui.theme.WalkAccent
import bg.evolution.ritam.ui.theme.accentOf
import kotlinx.coroutines.launch
import kotlin.math.roundToInt
import kotlin.random.Random
import bg.evolution.ritam.core.BioSession
import bg.evolution.ritam.core.tr

/** What can be done with a saved workout besides looking at it; null actions are not offered. */
class ExportActions(
    val shareGpx: (() -> Unit)? = null,
    val saveGpx: (() -> Unit)? = null,
    val healthConnect: (() -> Unit)? = null,
) {
    val any: Boolean get() = shareGpx != null || saveGpx != null || healthConnect != null
}

@Composable
fun WorkoutDetailScreen(graph: AppGraph, id: Long, fresh: Boolean, onClose: () -> Unit) {
    val detail by produceState<WorkoutDetail?>(null, id) { value = graph.repository.detail(id) }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    // Opened from the journal, the app's root handles going back, with its preview.
    BackHandler(enabled = fresh, onBack = onClose)
    fun toast(text: String) = Toast.makeText(context, text, Toast.LENGTH_SHORT).show()

    val saver = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(Gpx.MIME)) { uri ->
        val d = detail
        if (uri != null && d != null) scope.launch { toast(if (GpxFiles.save(context, uri, d)) tr("GPX файлът е запазен", "GPX file saved") else tr("Файлът не беше запазен", "The file was not saved")) }
    }
    val hc = graph.healthConnect
    suspend fun sendToHealthConnect() {
        toast(
            when (hc.export(id)) {
                HealthConnect.Outcome.SAVED -> tr("Записано в Health Connect", "Saved to Health Connect")
                HealthConnect.Outcome.NO_PERMISSION -> tr("Разреши Health Connect в Настройки", "Allow Health Connect in Settings")
                HealthConnect.Outcome.UNAVAILABLE -> tr("Health Connect не е наличен", "Health Connect is not available")
                HealthConnect.Outcome.FAILED -> tr("Записът в Health Connect не успя", "Couldn’t save to Health Connect")
            },
        )
    }
    val askHc = rememberLauncherForActivityResult(hc.permissionContract()) { granted ->
        if (granted.isNotEmpty()) scope.launch { graph.settings.setHealthConnect(true); sendToHealthConnect() }
    }

    // The screen a journal card grows into.
    Box(Modifier.fillMaxSize().then(if (fresh) Modifier else Modifier.opensInto("workout-$id", 28.dp)).background(LocalRitam.current.background)) {
    val d = detail
    if (d == null) return@Box
    val hasRoute = d.route.size >= 2
    val hcAvailable = remember { hc.availability() == HealthConnect.Availability.AVAILABLE }
    val settings by graph.settings.flow.collectAsStateWithLifecycle()
    WorkoutDetailContent(
        d, fresh, onClose, body = settings.body,
        onDelete = {
            scope.launch {
                graph.repository.delete(id)
                if (graph.settings.current.healthConnect) hc.delete(id)
                onClose()
            }
        },
        exports = ExportActions(
            shareGpx = if (hasRoute) ({ scope.launch { runCatching { context.startActivity(GpxFiles.shareIntent(context, d)) } } }) else null,
            saveGpx = if (hasRoute) ({ saver.launch(Gpx.fileName(d.workout)) }) else null,
            healthConnect = if (hcAvailable) ({ scope.launch { if (hc.canWrite()) sendToHealthConnect() else askHc.launch(hc.permissions) } }) else null,
        ),
    )
    }
}

@Composable
fun WorkoutDetailContent(d: WorkoutDetail, fresh: Boolean, onClose: () -> Unit, onDelete: () -> Unit, exports: ExportActions = ExportActions(), body: Body = Body()) {
    val c = LocalRitam.current
    val w = d.workout
    val accent = accentOf(w.activity)
    var confirmDelete by remember { mutableStateOf(false) }
    val light = rememberLivingClock()
    Box(Modifier.fillMaxSize().wakes(light)) {
        AuroraBackground(accent, clock = light)
        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = if (fresh) 120.dp else 24.dp),
        ) {
            Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                IconCircle(Icons.AutoMirrored.Rounded.ArrowBack, tr("Назад", "Back"), onClose)
                Spacer(Modifier.weight(1f))
                if (exports.any) {
                    ExportMenu(exports)
                    Spacer(Modifier.width(10.dp))
                }
                IconCircle(Icons.Rounded.DeleteOutline, tr("Изтрий", "Delete")) { confirmDelete = true }
            }
            Spacer(Modifier.height(10.dp))
            if (fresh) {
                Text(tr("Браво!", "Well done!"), style = MaterialTheme.typography.displaySmall, color = c.text)
                Text(cheer(w.activity, w.activeMs), style = MaterialTheme.typography.bodyLarge, color = c.muted)
                Spacer(Modifier.height(18.dp))
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                ActivityBadge(w.activity, accent, size = 48.dp)
                Spacer(Modifier.width(12.dp))
                Column {
                    Text(w.program?.let { bg.evolution.ritam.core.programTitle(w.activity, it) } ?: w.activity.title, style = MaterialTheme.typography.titleLarge, color = c.text)
                    Text("${Fmt.day(w.startedAt)} · ${Fmt.time(w.startedAt)}", style = MaterialTheme.typography.bodyMedium, color = c.muted)
                }
            }
            Spacer(Modifier.height(18.dp))
            Hero(d, accent)
            Spacer(Modifier.height(14.dp))
            Tiles(d, body)
            w.takenM?.takeIf { it >= 1 }?.let { taken ->
                Spacer(Modifier.height(10.dp))
                GlassCard(Modifier.fillMaxWidth()) {
                    val time = Fmt.clock(w.takenMs ?: 0)
                    Text(
                        tr(
                            "${Fmt.km(taken, 1)} км и $time от тях са взети от велосипеда: изминати са, преди да пуснеш тренировката. За тях няма маршрут и графики.",
                            "${Fmt.km(taken, 1)} km and $time of it come from the bike: you rode them before starting the workout. There is no route and no chart for them.",
                        ),
                        style = MaterialTheme.typography.bodySmall, color = c.muted,
                    )
                }
            }
            w.program?.takeIf { w.activity == ActivityType.BIO }?.let(BioSession::parse)?.let {
                Spacer(Modifier.height(22.dp))
                SectionTitle(tr("В серията", "In the series"))
                SeriesCard(it, accent)
            }
            w.riderShare?.let { share ->
                Spacer(Modifier.height(22.dp))
                SectionTitle(tr("Ти и моторът", "You and the motor"))
                GlassCard(Modifier.fillMaxWidth()) {
                    LimitedLetters(1.2f) { ShareBar(share) }
                    if (w.avgPower != null && w.avgMotor != null) {
                        Spacer(Modifier.height(8.dp))
                        Text(tr("Средно ти даваше ${w.avgPower} вата, а моторът ${w.avgMotor}.", "On average you gave ${w.avgPower} W and the motor ${w.avgMotor} W."), style = MaterialTheme.typography.bodySmall, color = c.muted)
                    }
                }
            }
            if (d.modes.isNotEmpty()) {
                Spacer(Modifier.height(22.dp))
                SectionTitle(tr("По режими", "By mode"))
                GlassCard(Modifier.fillMaxWidth()) { ModesList(d.modes, w.burnedInModes(body, d.modes)) }
            }
            if (d.route.size >= 2) {
                Spacer(Modifier.height(22.dp))
                SectionTitle(tr("Маршрут", "Route"))
                GlassCard(Modifier.fillMaxWidth(), padding = androidx.compose.foundation.layout.PaddingValues(10.dp)) {
                    RouteCanvas(d.route, accent, Modifier.fillMaxWidth().aspectRatio(1.3f))
                }
            }
            if (d.kilometres.isNotEmpty()) {
                Spacer(Modifier.height(22.dp))
                // A long ride would make a list without an end.
                val step = if (w.activity.bySpeed && d.kilometres.size > 15) 5 else 1
                SectionTitle(if (step > 1) tr("По $step километра", "Every $step kilometres") else tr("По километри", "Kilometre splits"))
                SplitsCard(d.kilometres.inSteps(step), accent, perKm = true, speed = w.activity.bySpeed)
            }
            if (d.counts.isNotEmpty()) {
                Spacer(Modifier.height(22.dp))
                SectionTitle(tr("Засичания", "Counts"))
                SplitsCard(d.counts, accent, perKm = false, race = false)
            }
            if (d.laps.isNotEmpty()) {
                Spacer(Modifier.height(22.dp))
                SectionTitle(tr("Обиколки", "Laps"))
                SplitsCard(d.laps, accent, perKm = false)
            }
            if (d.heartRate.size >= 3) {
                Spacer(Modifier.height(22.dp))
                SectionTitle(tr("Пулс", "Heart rate"))
                GlassCard(Modifier.fillMaxWidth()) {
                    SeriesChart(d.heartRate, HeartRed, Modifier.fillMaxWidth().height(150.dp))
                }
            }
            RideChart(tr("Скорост", "Speed"), d.ride.mapNotNull { s -> s.speedKmh?.let { s.sec to it.roundToInt() } }, accent.ink(c.dark), w.maxSpeed?.let { Fmt.decimal(it) + " " + Fmt.unitKmh })
            RideChart(tr("Мощност", "Power"), d.ride.mapNotNull { s -> s.power?.let { s.sec to it } }, PowerYellow, w.maxPower?.let { "$it " + tr("вата", "W") })
            if (w.ascent != null) HillChart(d.route.mapNotNull { p -> p.altitude?.let { (p.activeMs / 1000).toInt() to it.roundToInt() } }, Color(0xFF34D399))
        }
        if (fresh) {
            Confetti(Modifier.fillMaxSize())
            Box(
                Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .background(Brush.verticalGradient(listOf(Color.Transparent, c.background)))
                    .navigationBarsPadding()
                    .padding(20.dp),
            ) {
                RoundButton(
                    onClose,
                    modifier = Modifier.fillMaxWidth().height(60.dp).clip(RoundedCornerShape(50)),
                    size = 60.dp,
                    background = Brush.horizontalGradient(listOf(accent.main, accent.deep)),
                ) { Text(tr("Готово", "Done"), style = MaterialTheme.typography.titleMedium, color = accent.on) }
            }
        }
    }
    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text(tr("Да изтрия ли тренировката?", "Delete this workout?")) },
            text = { Text(tr("Изтритата тренировка не може да бъде върната.", "A deleted workout can’t be restored.")) },
            confirmButton = { TextButton({ confirmDelete = false; onDelete() }) { Text(tr("Изтрий", "Delete")) } },
            dismissButton = { TextButton({ confirmDelete = false }) { Text(tr("Отказ", "Cancel")) } },
        )
    }
}

private fun cheer(type: ActivityType, ms: Long): String = when {
    ms >= 45 * 60_000 -> tr("Страхотна дълга тренировка.", "A great long workout.")
    type == ActivityType.RUN -> tr("Още едно бягане в дневника.", "One more run in the journal.")
    type == ActivityType.BIKE -> tr("Още едно каране в дневника.", "One more ride in the journal.")
    type == ActivityType.ROPE -> tr("Въжето е отметнато за днес.", "Rope done for today.")
    type == ActivityType.BREATH -> tr("Добре издишано. До следващия път.", "Nicely breathed. Until next time.")
    type == ActivityType.BIO -> tr("Постой още миг и усети краката си.", "Stay a moment longer and feel your legs.")
    else -> tr("Тренировката е запазена.", "Workout saved.")
}

@Composable
private fun ExportMenu(exports: ExportActions) {
    var open by remember { mutableStateOf(false) }
    Box {
        IconCircle(Icons.Rounded.IosShare, tr("Износ", "Export")) { open = true }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            exports.shareGpx?.let { action ->
                DropdownMenuItem(
                    text = { Text(tr("Сподели маршрута (GPX)", "Share the route (GPX)")) },
                    leadingIcon = { Icon(Icons.Rounded.Share, null) },
                    onClick = { open = false; action() },
                )
            }
            exports.saveGpx?.let { action ->
                DropdownMenuItem(
                    text = { Text(tr("Запази GPX файл (за Strava)", "Save a GPX file (for Strava)")) },
                    leadingIcon = { Icon(Icons.Rounded.Download, null) },
                    onClick = { open = false; action() },
                )
            }
            exports.healthConnect?.let { action ->
                DropdownMenuItem(
                    text = { Text(tr("Изпрати в Health Connect", "Send to Health Connect")) },
                    leadingIcon = { Icon(Icons.Rounded.Favorite, null) },
                    onClick = { open = false; action() },
                )
            }
        }
    }
}

@Composable
private fun IconCircle(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, onClick: () -> Unit) {
    val c = LocalRitam.current
    Box(Modifier.size(44.dp).clip(CircleShape).background(c.text.copy(alpha = 0.08f)).clickable(onClick = onClick), contentAlignment = Alignment.Center) {
        Icon(icon, label, tint = c.text)
    }
}

/** A number that counts up from zero when the screen opens. */
@Composable
private fun countUp(target: Float): Float {
    if (LocalInspectionMode.current) return target
    val a = remember { Animatable(0f) }
    LaunchedEffect(target) { a.animateTo(target, tween(1300, easing = FastOutSlowInEasing)) }
    return a.value
}

@Composable
private fun Hero(d: WorkoutDetail, accent: Accent) = LimitedLetters(1.15f) {
    val c = LocalRitam.current
    val w = d.workout
    val time = countUp(w.activeMs.toFloat())
    val big = NumberStyle.copy(fontSize = 64.sp, lineHeight = 64.sp)
    Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        Column(Modifier.weight(1f)) {
            Text(if (d.counts.isEmpty()) tr("ВРЕМЕ", "TIME") else tr("ОБЩО ВРЕМЕ", "TOTAL TIME"), style = MaterialTheme.typography.labelSmall, color = c.muted)
            FitText(Fmt.clock(time.toLong()), big, c.text, widest = Fmt.clock(w.activeMs))
        }
        val (label, value, unit) = when {
            w.activity.usesGps -> Triple(tr("РАЗСТОЯНИЕ", "DISTANCE"), Fmt.km(countUp(w.distanceM.toFloat()).toDouble()), tr("км", "km"))
            w.jumps > 0 -> Triple(tr("СКОКОВЕ", "JUMPS"), Fmt.int(countUp(w.jumps.toFloat()).roundToInt()), "")
            w.rounds > 0 && w.activity == ActivityType.BREATH -> Triple(if (BreathPattern.countsBreaths(w.program)) tr("ДИШАНИЯ", "BREATHS") else tr("ЦИКЛИ", "CYCLES"), "${w.roundsDone}/${w.rounds}", "")
            w.rounds > 0 && w.activity == ActivityType.BIO -> Triple(tr("УПРАЖНЕНИЯ", "EXERCISES"), "${w.roundsDone}/${w.rounds}", "")
            w.rounds > 0 -> Triple(tr("КРЪГОВЕ", "ROUNDS"), "${w.roundsDone}/${w.rounds}", "")
            else -> Triple("", "", "")
        }
        if (label.isNotEmpty()) {
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.End) {
                Text(label, style = MaterialTheme.typography.labelSmall, color = c.muted)
                // The letters are chosen for the final number, so they don't change while it counts up.
                val whole = if (w.activity.usesGps) Fmt.km(w.distanceM) else if (w.jumps > 0) Fmt.int(w.jumps) else value
                NumberWithUnit(value, unit.ifEmpty { null }, big, accent.ink(c.dark), MaterialTheme.typography.titleMedium, c.muted, widest = whole)
            }
        }
    }
}

@Composable
private fun Tiles(d: WorkoutDetail, body: Body) {
    val w = d.workout
    val minutes = w.activeMs / 60_000.0
    val tiles = buildList {
        if (w.activity.usesGps && w.distanceM >= 50) {
            val pace = (w.activeMs / 1000.0) / w.distanceM * 1000
            if (w.activity.byPace) add(Triple(tr("Средно темпо", "Avg pace"), Fmt.pace(pace), tr("/км", "/km")))
            add(Triple(if (w.activity.byPace) tr("Скорост", "Speed") else tr("Средна скорост", "Avg speed"), Fmt.speedKmh(pace), Fmt.unitKmh))
        }
        w.maxSpeed?.let { add(Triple(tr("Най-висока", "Top speed"), Fmt.decimal(it), Fmt.unitKmh)) }
        w.avgPower?.let { add(Triple(tr("Средна мощност", "Avg power"), "$it", tr("вата", "W"))) }
        w.maxPower?.let { add(Triple(tr("Макс. мощност", "Max power"), "$it", tr("вата", "W"))) }
        w.avgCadence?.let { add(Triple(tr("Каденс", "Cadence"), "$it", tr("об/мин", "rpm"))) }
        w.ascent?.let { add(Triple(tr("Изкачване", "Climbed"), Fmt.int(it), Fmt.unitM)) }
        w.batteryEnd?.let { end -> add(Triple(tr("Батерия", "Battery"), w.batteryStart?.takeIf { it != end }?.let { "$it → $end" } ?: "$end", "%")) }
        if (w.steps > 0) {
            add(Triple(tr("Крачки", "Steps"), Fmt.int(w.steps), null))
            if (minutes > 1) add(Triple(tr("Каденс", "Cadence"), "${(w.steps / minutes).roundToInt()}", tr("кр/мин", "spm")))
        }
        if (w.jumps > 0 && minutes > 0.5) add(Triple(tr("Скокове/мин", "Jumps/min"), "${(w.jumps / minutes).roundToInt()}", null))
        if (w.activity == ActivityType.BREATH) {
            w.program?.substringAfter(':', "")?.takeIf { it.isNotEmpty() }?.let { add(Triple(tr("Ритъм", "Pattern"), it, tr("с", "s"))) }
            if (minutes > 0.2 && w.roundsDone > 0) add(Triple(tr("Дишания", "Breaths"), Fmt.decimal(w.roundsDone / minutes), tr("/мин", "/min")))
        }
        if (w.rounds > 0 && w.activity.usesGps) add(Triple(tr("Кръгове", "Rounds"), "${w.roundsDone}/${w.rounds}", null))
        w.avgHr?.let { add(Triple(tr("Среден пулс", "Avg heart rate"), "$it", tr("уд/мин", "bpm"))) }
        w.maxHr?.let { add(Triple(tr("Макс. пулс", "Max heart rate"), "$it", tr("уд/мин", "bpm"))) }
        w.burned(body)?.let { add(Triple(tr("Калории", "Calories"), "$it", tr("ккал", "kcal"))) }
        w.odometerM?.let { add(Triple(tr("Общ пробег", "Odometer"), Fmt.int((it / 1000).toInt()), Fmt.unitKm)) }
        if (d.laps.isNotEmpty()) add(Triple(tr("Обиколки", "Laps"), "${d.laps.size}", null))
    }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        tiles.chunked(2).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                row.forEach { (l, v, u) -> StatTile(l, v, Modifier.weight(1f), u) }
                if (row.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}

/** The poses of a series with the time each was meant to be held. */
@Composable
private fun SeriesCard(s: BioSession, accent: Accent) {
    val c = LocalRitam.current
    GlassCard(Modifier.fillMaxWidth()) {
        s.poses.forEach { (pose, sec) ->
            Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                PosePicture(pose, accent, Modifier.size(44.dp))
                Spacer(Modifier.width(12.dp))
                FitText(pose.title, MaterialTheme.typography.bodyLarge, c.text, Modifier.weight(1f), maxLines = 2)
                Spacer(Modifier.width(8.dp))
                LimitedLetters(1.3f) {
                    Text((if (pose.sides) "2 × " else "") + Fmt.clock(sec * 1000L), style = NumberStyle.copy(fontSize = 22.sp), color = c.muted, maxLines = 1)
                }
            }
        }
        if (s.rounds > 1) Text(tr("${s.rounds} пъти подред", "${s.rounds} times in a row"), style = MaterialTheme.typography.bodySmall, color = c.muted, modifier = Modifier.padding(top = 6.dp))
    }
}

/** Every [n] kilometres as one split; the last may be shorter. */
internal fun List<Split>.inSteps(n: Int): List<Split> =
    if (n <= 1) this else chunked(n).map { g -> g.last().copy(durationMs = g.sumOf { it.durationMs }, segmentM = g.sumOf { it.segmentM }) }

private val Split.secPerKm: Double get() = durationMs / 1000.0 / (segmentM.coerceAtLeast(1.0) / 1000.0)

@Composable
private fun SplitsCard(splits: List<Split>, accent: Accent, perKm: Boolean, speed: Boolean = false, race: Boolean = true) {
    val c = LocalRitam.current
    fun cost(s: Split) = if (perKm) s.secPerKm else s.durationMs.toDouble()
    val fastest = splits.filter { !perKm || it.segmentM >= 990 }.minByOrNull(::cost)
    val slowest = splits.maxOf { it.durationMs }.coerceAtLeast(1)
    val longest = splits.maxOf(::cost).coerceAtLeast(0.001)
    val shortest = splits.minOf(::cost).coerceAtLeast(0.001)
    // Room for the largest number in the column, with the letters chosen on the phone.
    val letters = LocalDensity.current.fontScale.coerceIn(1f, 1.3f)
    val times = (if (!perKm && slowest >= 3_600_000) 78.dp else 58.dp) * letters
    GlassCard(Modifier.fillMaxWidth()) {
        splits.forEachIndexed { i, s ->
            val best = race && s == fastest && splits.size > 1
            Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                FitText(if (perKm) tr("${s.index} км", "km ${s.index}") else "${s.index}.", MaterialTheme.typography.labelLarge, c.muted, Modifier.width(50.dp * letters).padding(end = 6.dp))
                val f by animateFloatAsState((if (speed) shortest / cost(s).coerceAtLeast(0.001) else cost(s) / longest).toFloat(), tween(800 + i * 60), label = "split")
                Box(Modifier.weight(1f).height(10.dp).clip(RoundedCornerShape(50)).background(c.text.copy(alpha = 0.06f))) {
                    Box(
                        Modifier
                            .fillMaxWidth(f.coerceIn(0.05f, 1f))
                            .height(10.dp)
                            .clip(RoundedCornerShape(50))
                            .background(Brush.horizontalGradient(if (best) listOf(Color(0xFF34D399), Color(0xFF10B981)) else listOf(accent.deep, accent.main))),
                    )
                }
                Spacer(Modifier.width(10.dp))
                if (best) Icon(Icons.Rounded.Bolt, tr("Най-бърз", "Fastest"), tint = Color(0xFF34D399), modifier = Modifier.size(16.dp))
                FitText(
                    if (speed) Fmt.speedKmh(s.secPerKm) else if (perKm) Fmt.pace(s.secPerKm) else Fmt.clock(s.durationMs),
                    NumberStyle.copy(fontSize = 22.sp), c.text, Modifier.width(times),
                    textAlign = androidx.compose.ui.text.style.TextAlign.End,
                )
            }
        }
        if (speed) Text(tr("средна скорост (км/ч)", "average speed (km/h)"), style = MaterialTheme.typography.labelSmall, color = c.faint)
        else if (!race) Text(tr("колко е отчел хронометърът до всяко нулиране и накрая", "what the stopwatch counted up to each reset and at the end"), style = MaterialTheme.typography.labelSmall, color = c.faint)
        else if (perKm) Text(tr("темпо за всеки километър (мин/км)", "pace for each kilometre (min/km)"), style = MaterialTheme.typography.labelSmall, color = c.faint)
    }
}

private val HeartRed = Color(0xFFFF4D6D)
private val PowerYellow = Color(0xFFF5A623)

/** How something of a ride went, if it was measured, with its [highest] value written out. */
@Composable
private fun RideChart(title: String, samples: List<Pair<Int, Int>>, color: Color, highest: String?) {
    if (samples.size < 3 || samples.all { it.second == 0 }) return
    val c = LocalRitam.current
    Spacer(Modifier.height(22.dp))
    SectionTitle(title)
    GlassCard(Modifier.fillMaxWidth()) {
        SeriesChart(samples, color, Modifier.fillMaxWidth().height(130.dp), fromZero = true)
        if (highest != null) {
            Spacer(Modifier.height(6.dp))
            Text(tr("най-много $highest", "$highest at most"), style = MaterialTheme.typography.labelSmall, color = c.faint)
        }
    }
}

/** Up and down the hills; on the flat there is nothing to see. */
@Composable
private fun HillChart(samples: List<Pair<Int, Int>>, color: Color) {
    if (samples.size < 3) return
    val between = samples.maxOf { it.second } - samples.minOf { it.second }
    if (between < 10) return
    Spacer(Modifier.height(22.dp))
    SectionTitle(tr("Височина", "Altitude"))
    GlassCard(Modifier.fillMaxWidth()) {
        SeriesChart(samples, color, Modifier.fillMaxWidth().height(130.dp), lowest = Int.MIN_VALUE)
        Spacer(Modifier.height(6.dp))
        Text(tr("$between м между най-ниското и най-високото", "$between m between the lowest and the highest"), style = MaterialTheme.typography.labelSmall, color = LocalRitam.current.faint)
    }
}

@Composable
private fun SeriesChart(samples: List<Pair<Int, Int>>, color: Color, modifier: Modifier, fromZero: Boolean = false, lowest: Int = 40) {
    val c = LocalRitam.current
    Canvas(modifier) {
        val lo = if (fromZero) -3 else (samples.minOf { it.second } - 10).coerceAtLeast(lowest)
        val hi = samples.maxOf { it.second }.let { if (fromZero) it + (it / 10).coerceAtLeast(1) else it + 10 }
        val t0 = samples.first().first
        val t1 = samples.last().first.coerceAtLeast(t0 + 1)
        fun pt(s: Pair<Int, Int>) = Offset(
            size.width * (s.first - t0) / (t1 - t0).toFloat(),
            size.height * (1f - (s.second - lo) / (hi - lo).toFloat()),
        )
        val line = Path()
        samples.forEachIndexed { i, s -> val p = pt(s); if (i == 0) line.moveTo(p.x, p.y) else line.lineTo(p.x, p.y) }
        val fill = Path().apply {
            addPath(line)
            lineTo(size.width, size.height)
            lineTo(0f, size.height)
            close()
        }
        drawPath(fill, Brush.verticalGradient(listOf(color.copy(alpha = 0.35f), color.copy(alpha = 0f))))
        drawPath(line, color, style = Stroke(2.5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
        (if (fromZero) listOf(0, samples.maxOf { it.second }) else listOf(lo + 10, hi - 10)).forEach { v ->
            val y = size.height * (1f - (v - lo) / (hi - lo).toFloat())
            drawLine(c.text.copy(alpha = 0.08f), Offset(0f, y), Offset(size.width, y))
        }
    }
}

/** Celebration: colourful paper pieces falling for a few seconds. */
@Composable
private fun Confetti(modifier: Modifier) {
    if (LocalInspectionMode.current) return
    val t = remember { Animatable(0f) }
    LaunchedEffect(Unit) { t.animateTo(1f, tween(3200, easing = LinearEasing)) }
    val pieces = remember {
        val r = Random(7)
        val colors = listOf(RunAccent.main, WalkAccent.main, RopeAccent.main, FreeAccent.main, Color.White, Color(0xFFFFD166))
        List(90) { Piece(r.nextFloat(), -0.1f - r.nextFloat() * 0.3f, (r.nextFloat() - 0.5f) * 0.25f, 0.55f + r.nextFloat() * 0.6f, r.nextFloat() * 360f, (r.nextFloat() - 0.5f) * 900f, colors[r.nextInt(colors.size)], 5f + r.nextFloat() * 6f) }
    }
    if (t.value >= 1f) return
    Canvas(modifier) {
        val time = t.value * 3.2f
        val fade = (1f - t.value).coerceIn(0f, 1f) * 1.4f
        pieces.forEach { p ->
            val x = (p.x + p.vx * time) * size.width
            val y = (p.y + p.vy * time * 0.55f + 0.18f * time * time) * size.height
            if (y > size.height + 20) return@forEach
            rotate(p.rot + p.spin * time, Offset(x, y)) {
                val w = p.size.dp.toPx()
                drawRoundRect(p.color.copy(alpha = fade.coerceAtMost(1f)), Offset(x - w / 2, y - w / 4), Size(w, w / 2), CornerRadius(w / 6))
            }
        }
    }
}

private class Piece(val x: Float, val y: Float, val vx: Float, val vy: Float, val rot: Float, val spin: Float, val color: Color, val size: Float)

