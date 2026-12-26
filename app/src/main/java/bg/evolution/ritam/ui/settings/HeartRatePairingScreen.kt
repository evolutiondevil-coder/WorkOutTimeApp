package bg.evolution.ritam.ui.settings

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import bg.evolution.ritam.AppGraph
import bg.evolution.ritam.sensors.FoundDevice
import bg.evolution.ritam.sensors.HeartRateState
import bg.evolution.ritam.ui.components.AuroraBackground
import bg.evolution.ritam.ui.components.GlassCard
import bg.evolution.ritam.ui.components.SectionTitle
import bg.evolution.ritam.ui.theme.LocalRitam
import bg.evolution.ritam.ui.theme.RunAccent
import kotlinx.coroutines.launch
import bg.evolution.ritam.core.tr

private val Heart = Color(0xFFFF4D6D)

/** Finds Bluetooth heart-rate sensors and watches nearby and remembers the chosen one. */
@Composable
fun HeartRatePairingScreen(graph: AppGraph, onClose: () -> Unit) {
    val c = LocalRitam.current
    val hrm = graph.heartRate
    val found by hrm.found.collectAsStateWithLifecycle()
    val scanning by hrm.scanning.collectAsStateWithLifecycle()
    val state by hrm.state.collectAsStateWithLifecycle()
    val settings by graph.settings.flow.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()

    val permissions = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { if (hrm.hasPermissions()) hrm.scan() }
    LaunchedEffect(Unit) { if (hrm.hasPermissions()) hrm.scan() else permissions.launch(hrm.permissions()) }
    DisposableEffect(Unit) {
        onDispose {
            hrm.stopScan()
            // Testing the connection here only; workouts connect by themselves.
            if (!graph.workout.inProgress) hrm.disconnect()
        }
    }

    Box(Modifier.fillMaxSize()) {
        AuroraBackground(RunAccent.copy(main = Heart, deep = Color(0xFF9D174D)), intensity = 0.7f)
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).statusBarsPadding().navigationBarsPadding().padding(horizontal = 20.dp),
        ) {
            Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(44.dp).clip(CircleShape).background(c.text.copy(alpha = 0.08f)).clickable(onClick = onClose), contentAlignment = Alignment.Center) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, tr("Назад", "Back"), tint = c.text)
                }
            }
            Spacer(Modifier.height(12.dp))
            Text(tr("Часовник и пулсомер", "Watch and heart rate sensor"), style = MaterialTheme.typography.headlineMedium, color = c.text)
            Spacer(Modifier.height(6.dp))
            Text(
                tr(
                    "Пулсът идва на живо по Bluetooth. Подходящи са гръдни колани (Polar, Garmin, Wahoo, Decathlon) и часовници, " +
                        "които излъчват пулса си: Garmin („Излъчване на пулса“), Polar, Coros, Suunto, Amazfit и Huawei („Излъчване на пулс“).",
                    "Heart rate comes live over Bluetooth. Chest straps work (Polar, Garmin, Wahoo, Decathlon), and so do watches " +
                        "that broadcast their heart rate: Garmin (“Broadcast Heart Rate”), Polar, Coros, Suunto, Amazfit and Huawei.",
                ),
                style = MaterialTheme.typography.bodyMedium, color = c.muted,
            )
            Spacer(Modifier.height(20.dp))
            Radar(scanning, Icons.Rounded.Favorite, Heart)
            Spacer(Modifier.height(16.dp))
            if (!hrm.supported) {
                Text(tr("Този телефон няма Bluetooth LE.", "This phone has no Bluetooth LE."), color = c.muted)
            } else if (!hrm.enabled) {
                Text(tr("Bluetooth е изключен. Включи го и опитай отново.", "Bluetooth is off. Turn it on and try again."), color = c.muted)
            }
            SectionTitle(if (scanning) tr("Търсене…", "Searching…") else tr("Намерени устройства", "Devices found"))
            if (found.isEmpty() && !scanning) {
                GlassCard(Modifier.fillMaxWidth()) {
                    Text(tr("Нищо не е намерено.", "Nothing found."), style = MaterialTheme.typography.titleSmall, color = c.text)
                    Text(tr("Сложи колана (той се включва при допир с кожата) или пусни излъчването на пулса в часовника.", "Put on the strap (it turns on when it touches your skin) or turn on heart rate broadcast on your watch."), style = MaterialTheme.typography.bodySmall, color = c.muted)
                    Spacer(Modifier.height(10.dp))
                    PillButton(tr("Търси отново", "Search again"), RunAccent) { hrm.scan() }
                }
            }
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                found.forEach { d ->
                    DeviceRow(d, selected = d.address == settings.hrAddress, state = state) {
                        scope.launch { graph.settings.setHrDevice(d.address, d.name) }
                        hrm.stopScan()
                        hrm.connect(d.address, d.name)
                    }
                }
            }
            Spacer(Modifier.height(30.dp))
        }
    }
}

@Composable
private fun DeviceRow(d: FoundDevice, selected: Boolean, state: HeartRateState, onClick: () -> Unit) {
    val c = LocalRitam.current
    GlassCard(Modifier.fillMaxWidth(), onClick = onClick) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.Favorite, null, tint = Heart)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(d.name, style = MaterialTheme.typography.titleSmall, color = c.text)
                val sub = when {
                    selected && state.connection == HeartRateState.Connection.CONNECTED -> tr("Свързан", "Connected") + " · ${state.bpm ?: "–"} " + tr("уд/мин", "bpm")
                    selected && state.connection == HeartRateState.Connection.CONNECTING -> tr("Свързване…", "Connecting…")
                    selected -> tr("Избран", "Selected")
                    else -> tr("Сигнал ${signal(d.rssi)}", "Signal ${signal(d.rssi)}")
                }
                Text(sub, style = MaterialTheme.typography.bodySmall, color = if (selected) Heart else c.muted)
            }
            if (selected) PillButton(tr("Избран", "Selected"), RunAccent.copy(main = Heart, deep = Color(0xFF9D174D))) {}
        }
    }
}

private fun signal(rssi: Int) = when {
    rssi > -60 -> tr("отличен", "excellent")
    rssi > -75 -> tr("добър", "good")
    else -> tr("слаб", "weak")
}

/** Expanding circles while something is looked for. */
@Composable
internal fun Radar(active: Boolean, icon: ImageVector, color: Color) {
    val t = rememberInfiniteTransition(label = "radar").animateFloat(0f, 1f, infiniteRepeatable(tween(1800, easing = LinearEasing)), label = "radarT")
    Box(Modifier.fillMaxWidth().height(140.dp), contentAlignment = Alignment.Center) {
        Canvas(Modifier.size(140.dp)) {
            val r = size.minDimension / 2
            if (active) for (k in 0..2) {
                val p = (t.value + k / 3f) % 1f
                drawCircle(color.copy(alpha = 0.35f * (1 - p)), r * (0.3f + 0.7f * p))
            }
            drawCircle(color.copy(alpha = 0.2f), r * 0.32f)
        }
        Icon(icon, null, tint = color, modifier = Modifier.size(38.dp))
    }
}
