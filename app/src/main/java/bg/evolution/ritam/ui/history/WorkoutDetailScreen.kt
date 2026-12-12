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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import bg.evolution.ritam.AppGraph
import bg.evolution.ritam.core.ActivityType
import bg.evolution.ritam.core.Fmt
import bg.evolution.ritam.core.Split
import bg.evolution.ritam.data.WorkoutDetail
import bg.evolution.ritam.export.Gpx
import bg.evolution.ritam.export.GpxFiles
import bg.evolution.ritam.export.HealthConnect
import bg.evolution.ritam.sensors.RoutePoint
import bg.evolution.ritam.ui.components.ActivityBadge
import bg.evolution.ritam.ui.components.AuroraBackground
import bg.evolution.ritam.ui.components.GlassCard
import bg.evolution.ritam.ui.components.RoundButton
import bg.evolution.ritam.ui.components.SectionTitle
import bg.evolution.ritam.ui.components.StatTile
import bg.evolution.ritam.ui.theme.Accent
import bg.evolution.ritam.ui.theme.FreeAccent
import bg.evolution.ritam.ui.theme.LocalRitam
import bg.evolution.ritam.ui.theme.NumberStyle
import bg.evolution.ritam.ui.theme.RopeAccent
import bg.evolution.ritam.ui.theme.RunAccent
import bg.evolution.ritam.ui.theme.WalkAccent
import bg.evolution.ritam.ui.theme.accentOf
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.random.Random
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
    BackHandler(onBack = onClose)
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

    val d = detail
    if (d == null) {
        AuroraBackground(RunAccent, intensity = 0.5f)
        return
    }
    val hasRoute = d.route.size >= 2
    val hcAvailable = remember { hc.availability() == HealthConnect.Availability.AVAILABLE }
    WorkoutDetailContent(
        d, fresh, onClose,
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

@Composable
fun WorkoutDetailContent(d: WorkoutDetail, fresh: Boolean, onClose: () -> Unit, onDelete: () -> Unit, exports: ExportActions = ExportActions()) {
    val c = LocalRitam.current
    val w = d.workout
    val accent = accentOf(w.activity)
    var confirmDelete by remember { mutableStateOf(false) }
    Box(Modifier.fillMaxSize()) {
        AuroraBackground(accent)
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
            Tiles(d)
            if (d.route.size >= 2) {
                Spacer(Modifier.height(22.dp))
                SectionTitle(tr("Маршрут", "Route"))
                GlassCard(Modifier.fillMaxWidth(), padding = androidx.compose.foundation.layout.PaddingValues(10.dp)) {
                    RouteCanvas(d.route, accent, Modifier.fillMaxWidth().aspectRatio(1.3f))
                }
            }
            if (d.kilometres.isNotEmpty()) {
                Spacer(Modifier.height(22.dp))
                SectionTitle(tr("По километри", "Kilometre splits"))
                SplitsCard(d.kilometres, accent, perKm = true)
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
                    HeartChart(d.heartRate, Modifier.fillMaxWidth().height(150.dp))
                }
            }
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
                ) { Text(tr("Готово", "Done"), style = MaterialTheme.typography.titleMedium, color = Color.White) }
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
    type == ActivityType.ROPE -> tr("Въжето е отметнато за днес.", "Rope done for today.")
    type == ActivityType.BREATH -> tr("Добре издишано. До следващия път.", "Nicely breathed. Until next time.")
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
private fun Hero(d: WorkoutDetail, accent: Accent) {
    val c = LocalRitam.current
    val w = d.workout
    val time = countUp(w.activeMs.toFloat())
    Row(verticalAlignment = Alignment.Bottom) {
        Column(Modifier.weight(1f)) {
            Text(tr("ВРЕМЕ", "TIME"), style = MaterialTheme.typography.labelSmall, color = c.muted)
            Text(Fmt.clock(time.toLong()), style = NumberStyle.copy(fontSize = 64.sp, lineHeight = 64.sp), color = c.text)
        }
        val (label, value, unit) = when {
            w.activity.usesGps -> Triple(tr("РАЗСТОЯНИЕ", "DISTANCE"), Fmt.km(countUp(w.distanceM.toFloat()).toDouble()), tr("км", "km"))
            w.jumps > 0 -> Triple(tr("СКОКОВЕ", "JUMPS"), Fmt.int(countUp(w.jumps.toFloat()).roundToInt()), "")
            w.rounds > 0 && w.activity == ActivityType.BREATH -> Triple(tr("ЦИКЛИ", "CYCLES"), "${w.roundsDone}/${w.rounds}", "")
            w.rounds > 0 -> Triple(tr("КРЪГОВЕ", "ROUNDS"), "${w.roundsDone}/${w.rounds}", "")
            else -> Triple("", "", "")
        }
        if (label.isNotEmpty()) {
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.End) {
                Text(label, style = MaterialTheme.typography.labelSmall, color = c.muted)
                Row(verticalAlignment = Alignment.Bottom) {
                    Text(value, style = NumberStyle.copy(fontSize = 64.sp, lineHeight = 64.sp), color = accent.main)
                    if (unit.isNotEmpty()) Text(" $unit", style = MaterialTheme.typography.titleMedium, color = c.muted, modifier = Modifier.padding(bottom = 10.dp))
                }
            }
        }
    }
}

@Composable
private fun Tiles(d: WorkoutDetail) {
    val w = d.workout
    val minutes = w.activeMs / 60_000.0
    val tiles = buildList {
        if (w.activity.usesGps && w.distanceM >= 50) {
            val pace = (w.activeMs / 1000.0) / w.distanceM * 1000
            add(Triple(tr("Средно темпо", "Avg pace"), Fmt.pace(pace), tr("/км", "/km")))
            add(Triple(tr("Скорост", "Speed"), Fmt.speedKmh(pace), tr("км/ч", "km/h")))
        }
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
        w.kcal?.let { add(Triple(tr("Калории", "Calories"), "$it", tr("ккал", "kcal"))) }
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

/** The route, drawn as it was run (animated), from the green start dot to the end. */
@Composable
fun RouteCanvas(route: List<RoutePoint>, accent: Accent, modifier: Modifier = Modifier) {
    val c = LocalRitam.current
    val inspection = LocalInspectionMode.current
    val progress = remember { Animatable(if (inspection) 1f else 0f) }
    LaunchedEffect(route) { progress.animateTo(1f, tween(1800, easing = LinearEasing)) }
    val projected = remember(route) {
        val meanLat = route.map { it.lat }.average()
        val k = cos(meanLat * PI / 180)
        route.map { Triple(it.lon * k, -it.lat, it.segment) }
    }
    Canvas(modifier) {
        val minX = projected.minOf { it.first }
        val maxX = projected.maxOf { it.first }
        val minY = projected.minOf { it.second }
        val maxY = projected.maxOf { it.second }
        val pad = 22.dp.toPx()
        val spanX = (maxX - minX).coerceAtLeast(1e-9)
        val spanY = (maxY - minY).coerceAtLeast(1e-9)
        val scale = minOf((size.width - pad * 2) / spanX, (size.height - pad * 2) / spanY)
        val ox = (size.width - spanX * scale) / 2
        val oy = (size.height - spanY * scale) / 2
        fun pt(i: Int) = Offset((ox + (projected[i].first - minX) * scale).toFloat(), (oy + (projected[i].second - minY) * scale).toFloat())

        // Faint grid like a map.
        val grid = c.text.copy(alpha = 0.05f)
        val step = 28.dp.toPx()
        var gx = 0f
        while (gx < size.width) { drawLine(grid, Offset(gx, 0f), Offset(gx, size.height)); gx += step }
        var gy = 0f
        while (gy < size.height) { drawLine(grid, Offset(0f, gy), Offset(size.width, gy)); gy += step }

        val n = projected.size
        val shown = (n * progress.value).toInt().coerceIn(1, n)
        val path = Path()
        var seg = -1
        for (i in 0 until shown) {
            val p = pt(i)
            if (projected[i].third != seg) { path.moveTo(p.x, p.y); seg = projected[i].third } else path.lineTo(p.x, p.y)
        }
        val brush = Brush.linearGradient(listOf(accent.deep, accent.main, accent.glow), pt(0), pt(n - 1))
        drawPath(path, accent.main.copy(alpha = 0.18f), style = Stroke(14.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
        drawPath(path, brush, style = Stroke(5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
        drawCircle(Color(0xFF34D399), 7.dp.toPx(), pt(0))
        drawCircle(Color.White, 3.dp.toPx(), pt(0))
        val end = pt(shown - 1)
        drawCircle(accent.main, 8.dp.toPx(), end)
        drawCircle(Color.White, 3.5.dp.toPx(), end)
    }
}

@Composable
private fun SplitsCard(splits: List<Split>, accent: Accent, perKm: Boolean) {
    val c = LocalRitam.current
    val fastest = splits.filter { !perKm || it.segmentM >= 990 }.minByOrNull { it.durationMs }
    val slowest = splits.maxOf { it.durationMs }.coerceAtLeast(1)
    GlassCard(Modifier.fillMaxWidth()) {
        splits.forEachIndexed { i, s ->
            val best = s == fastest && splits.size > 1
            Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(if (perKm) tr("${s.index} км", "km ${s.index}") else "${s.index}.", style = MaterialTheme.typography.labelLarge, color = c.muted, modifier = Modifier.width(50.dp))
                val f by animateFloatAsState(s.durationMs.toFloat() / slowest, tween(800 + i * 60), label = "split")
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
                Text(
                    if (perKm) Fmt.pace(s.durationMs / 1000.0 / (s.segmentM.coerceAtLeast(1.0) / 1000.0)) else Fmt.clock(s.durationMs),
                    style = NumberStyle.copy(fontSize = 22.sp),
                    color = c.text,
                    modifier = Modifier.width(58.dp),
                    textAlign = androidx.compose.ui.text.style.TextAlign.End,
                )
            }
        }
        if (perKm) Text(tr("темпо за всеки километър (мин/км)", "pace for each kilometre (min/km)"), style = MaterialTheme.typography.labelSmall, color = c.faint)
    }
}

@Composable
private fun HeartChart(samples: List<Pair<Int, Int>>, modifier: Modifier) {
    val c = LocalRitam.current
    val red = Color(0xFFFF4D6D)
    Canvas(modifier) {
        val lo = (samples.minOf { it.second } - 10).coerceAtLeast(40)
        val hi = samples.maxOf { it.second } + 10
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
        drawPath(fill, Brush.verticalGradient(listOf(red.copy(alpha = 0.35f), red.copy(alpha = 0f))))
        drawPath(line, red, style = Stroke(2.5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
        listOf(lo + 10, hi - 10).forEach { v ->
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

