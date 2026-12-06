package bg.evolution.ritam.ui.settings

import android.content.Intent
import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.LaunchedEffect
import androidx.core.content.ContextCompat
import bg.evolution.ritam.export.HealthConnect
import android.net.Uri
import android.os.PowerManager
import android.provider.Settings
import androidx.compose.animation.animateContentSize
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.Watch
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import bg.evolution.ritam.AppGraph
import bg.evolution.ritam.BuildConfig
import bg.evolution.ritam.core.Phrases
import bg.evolution.ritam.core.ThemeMode
import bg.evolution.ritam.core.VoiceGender
import bg.evolution.ritam.sensors.HeartRateState
import bg.evolution.ritam.ui.NavPillSpace
import bg.evolution.ritam.ui.components.AuroraBackground
import bg.evolution.ritam.ui.components.ChoiceRow
import bg.evolution.ritam.ui.components.GlassCard
import bg.evolution.ritam.ui.components.SectionTitle
import bg.evolution.ritam.ui.components.Segmented
import bg.evolution.ritam.ui.theme.FreeAccent
import bg.evolution.ritam.ui.theme.LocalRitam
import bg.evolution.ritam.ui.theme.NumberStyle
import bg.evolution.ritam.ui.theme.RunAccent
import bg.evolution.ritam.update.UpdateState
import bg.evolution.ritam.voice.VoiceState
import kotlinx.coroutines.launch

@Composable
fun SettingsScreen(graph: AppGraph, onPair: () -> Unit) {
    val s by graph.settings.flow.collectAsStateWithLifecycle()
    val voice by graph.voice.state.collectAsStateWithLifecycle()
    val hr by graph.heartRate.state.collectAsStateWithLifecycle()
    val update by graph.updates.state.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val c = LocalRitam.current
    val accent = RunAccent
    val repo = graph.settings
    var pickEngine by remember { mutableStateOf(false) }
    var pickVoice by remember { mutableStateOf(false) }
    val preview = LocalInspectionMode.current
    val watch by graph.wear.watch.collectAsStateWithLifecycle()
    val hc = graph.healthConnect
    val hcAvailability = remember { if (preview) HealthConnect.Availability.UNSUPPORTED else hc.availability() }
    var hcGranted by remember { mutableStateOf(true) }
    LaunchedEffect(s.healthConnect, hcAvailability) {
        if (s.healthConnect && hcAvailability == HealthConnect.Availability.AVAILABLE) hcGranted = hc.canWrite()
    }
    val askHc = rememberLauncherForActivityResult(hc.permissionContract()) { granted ->
        hcGranted = granted.isNotEmpty()
        if (granted.isNotEmpty()) scope.launch { repo.setHealthConnect(true) }
    }
    val askBackgroundLocation = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    LaunchedEffect(Unit) { if (!preview) graph.wear.check() }

    Box(Modifier.fillMaxSize()) {
        AuroraBackground(FreeAccent, intensity = 0.55f)
        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .statusBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(top = 12.dp, bottom = NavPillSpace + 40.dp),
        ) {
            Text("Настройки", style = MaterialTheme.typography.headlineLarge, color = c.text)
            Spacer(Modifier.height(16.dp))

            SectionTitle("Глас")
            GlassCard(Modifier.fillMaxWidth().animateContentSize()) {
                SwitchRow("Гласови съобщения", "Време, разстояние, темпо и интервали на глас", s.voiceEnabled) { v -> scope.launch { repo.setVoiceEnabled(v) } }
                Spacer(Modifier.height(12.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Segmented(
                        listOf("Женски", "Мъжки"),
                        if (s.voiceGender == VoiceGender.MALE) 1 else 0,
                        { scope.launch { repo.setVoiceGender(if (it == 1) VoiceGender.MALE else VoiceGender.FEMALE) } },
                        accent,
                        Modifier.weight(1f),
                    )
                    Spacer(Modifier.width(10.dp))
                    Box(
                        Modifier.size(46.dp).clip(CircleShape).background(Brush.linearGradient(listOf(accent.main, accent.deep)))
                            .clickable { graph.voice.preview(Phrases.TEST) },
                        contentAlignment = Alignment.Center,
                    ) { Icon(Icons.AutoMirrored.Rounded.VolumeUp, "Изпробвай", tint = Color.White) }
                }
                if (s.voiceGender == VoiceGender.MALE && voice.status == VoiceState.Status.READY && !voice.realMaleVoice) {
                    Spacer(Modifier.height(6.dp))
                    Text("Българският глас на телефона е женски; мъжкият звучи по-ниско. Ако инсталирате друг двигател с мъжки български глас, той ще се избере сам.", style = MaterialTheme.typography.bodySmall, color = c.muted)
                }
                Spacer(Modifier.height(12.dp))
                SliderRow("Скорост на говора", s.speechRate, 0.6f..1.6f, "%.1f×".format(s.speechRate)) { v -> scope.launch { repo.setSpeechRate(v) } }
                SliderRow("Тембър", s.pitchAdjust, 0.7f..1.3f, if (s.pitchAdjust < 0.97f) "по-нисък" else if (s.pitchAdjust > 1.03f) "по-висок" else "обичаен") { v -> scope.launch { repo.setPitchAdjust(v) } }
                Spacer(Modifier.height(4.dp))
                VoiceStatusLine(voice) { runCatching { context.startActivity(graph.voice.installDataIntent()) } }
                LinkRow("Говорен двигател", voice.engines.firstOrNull { it.packageName == voice.engine }?.label ?: if (s.ttsEngine == null) "Автоматично" else s.ttsEngine!!) {
                    graph.voice.warmUp(); pickEngine = true
                }
                if (voice.voices.size > 1) {
                    LinkRow("Глас", voice.voices.firstOrNull { it.name == (s.ttsVoice ?: voice.voice) }?.label ?: "Автоматично") { pickVoice = true }
                }
            }

            Spacer(Modifier.height(18.dp))
            SectionTitle("Какво да казва")
            GlassCard(Modifier.fillMaxWidth()) {
                val sp = s.speech
                fun save(n: bg.evolution.ritam.core.SpeechContent) = scope.launch { repo.setSpeech(n) }
                SwitchRow("Общо време", "„Време от старта: …“", sp.total) { save(sp.copy(total = it)) }
                SwitchRow("Време на отсечката", "„Последните 500 метра за …“", sp.split) { save(sp.copy(split = it)) }
                SwitchRow("Средно темпо", "минути на километър", sp.pace) { save(sp.copy(pace = it)) }
                SwitchRow("Разстояние", "при съобщенията за време", sp.distance) { save(sp.copy(distance = it)) }
                SwitchRow("Пулс", "когато има свързан пулсомер или часовник", sp.heartRate) { save(sp.copy(heartRate = it)) }
                SwitchRow("Крачки и каденс", "при бягане и ходене", sp.steps) { save(sp.copy(steps = it)) }
                SwitchRow("Скокове", "при въже", sp.jumps) { save(sp.copy(jumps = it)) }
            }

            Spacer(Modifier.height(18.dp))
            SectionTitle("Тренировка")
            GlassCard(Modifier.fillMaxWidth()) {
                Text("Обратно броене преди старт", style = MaterialTheme.typography.bodyLarge, color = c.text)
                Spacer(Modifier.height(8.dp))
                ChoiceRow(listOf(0, 3, 5, 10), s.countdownSec, { if (it == 0) "Без" else "$it с" }, { v -> scope.launch { repo.setCountdown(v) } }, accent)
                Spacer(Modifier.height(10.dp))
                SwitchRow("Звукови сигнали", "Мелодия при старт, смяна на интервал и 3-2-1", s.chimes) { v -> scope.launch { repo.setChimes(v) } }
                SwitchRow("Вибрация", "При смяна на интервал и обратно броене", s.vibrate) { v -> scope.launch { repo.setVibrate(v) } }
                SwitchRow("Автоматична пауза", "При бягане: спира часовника, когато спрете (светофар)", s.autoPause) { v -> scope.launch { repo.setAutoPause(v) } }
                SwitchRow("Екранът да не изгасва", "По време на тренировка (харчи повече батерия)", s.keepScreenOn) { v -> scope.launch { repo.setKeepScreenOn(v) } }
                Spacer(Modifier.height(10.dp))
                Text("Допуск за цел на темпото", style = MaterialTheme.typography.bodyLarge, color = c.text)
                Text("Докъде темпото се смята за добро, преди гласът да каже „по-бързо“ или „по-бавно“", style = MaterialTheme.typography.bodySmall, color = c.muted)
                Spacer(Modifier.height(8.dp))
                ChoiceRow(listOf(5, 10, 15, 20), s.paceToleranceSec, { "±$it с" }, { v -> scope.launch { repo.setPaceTolerance(v) } }, accent)
            }

            Spacer(Modifier.height(18.dp))
            SectionTitle("Въже")
            GlassCard(Modifier.fillMaxWidth()) {
                SwitchRow("Брояч на скокове", "Телефонът в джоба или на лента на ръката", s.jumpCounter) { v -> scope.launch { repo.setJumpCounter(v) } }
                Spacer(Modifier.height(8.dp))
                Text("Чувствителност", style = MaterialTheme.typography.bodyLarge, color = c.text)
                Spacer(Modifier.height(8.dp))
                Segmented(listOf("Ниска", "Средна", "Висока"), s.jumpSensitivity, { v -> scope.launch { repo.setJumpSensitivity(v) } }, accent)
            }

            Spacer(Modifier.height(18.dp))
            SectionTitle("Часовник и пулсомер")
            GlassCard(Modifier.fillMaxWidth()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(44.dp).clip(RoundedCornerShape(14.dp)).background(Color(0xFFFF4D6D).copy(alpha = 0.15f)), contentAlignment = Alignment.Center) {
                        Icon(Icons.Rounded.Watch, null, tint = Color(0xFFFF4D6D))
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(s.hrName ?: "Няма свързано устройство", style = MaterialTheme.typography.titleSmall, color = c.text)
                        Text(
                            when {
                                s.hrAddress == null -> "Пулс на живо от часовник или колан по Bluetooth"
                                hr.connection == HeartRateState.Connection.CONNECTED -> "Свързан · ${hr.bpm ?: "–"} уд/мин"
                                else -> "Свързва се сам при старт на тренировка"
                            },
                            style = MaterialTheme.typography.bodySmall, color = c.muted,
                        )
                    }
                }
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    PillButton(if (s.hrAddress == null) "Свържи" else "Смени", accent, onPair)
                    if (s.hrAddress != null) PillButton("Забрави", null) {
                        graph.heartRate.disconnect()
                        scope.launch { repo.setHrDevice(null, null) }
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
            GlassCard(Modifier.fillMaxWidth()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(44.dp).clip(RoundedCornerShape(14.dp)).background(Color(0xFF22D3B6).copy(alpha = 0.15f)), contentAlignment = Alignment.Center) {
                        Icon(Icons.Rounded.Watch, null, tint = Color(0xFF22D3B6))
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(if (watch.connected) watch.name ?: "Wear OS часовник" else "Wear OS часовник", style = MaterialTheme.typography.titleSmall, color = c.text)
                        Text(
                            when {
                                !preview && !graph.wear.available -> "Нужни са услугите на Google Play"
                                watch.connected && watch.heartRate != null -> "Свързан · пулс ${watch.heartRate} уд/мин"
                                watch.connected -> "Свързан · Ритъм е на часовника"
                                else -> "Galaxy Watch, Pixel Watch и др. с инсталиран Ритъм"
                            },
                            style = MaterialTheme.typography.bodySmall, color = c.muted,
                        )
                    }
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    "Часовникът показва тренировката, управлява я (старт, пауза, обиколка, край) и изпраща пулса си към телефона.",
                    style = MaterialTheme.typography.bodySmall, color = c.muted,
                )
                if (!preview && Build.VERSION.SDK_INT >= 29 && graph.gps.hasPermission() &&
                    ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_BACKGROUND_LOCATION) != PackageManager.PERMISSION_GRANTED
                ) {
                    Spacer(Modifier.height(10.dp))
                    Text(
                        "За старт на бягане от часовника при заключен телефон изберете за местоположение „Разрешаване през цялото време“.",
                        style = MaterialTheme.typography.bodySmall, color = c.muted,
                    )
                    Spacer(Modifier.height(8.dp))
                    PillButton("Разреши", accent) { askBackgroundLocation.launch(Manifest.permission.ACCESS_BACKGROUND_LOCATION) }
                }
            }

            Spacer(Modifier.height(18.dp))
            SectionTitle("Health Connect")
            GlassCard(Modifier.fillMaxWidth()) {
                when (hcAvailability) {
                    HealthConnect.Availability.AVAILABLE -> {
                        SwitchRow("Записвай тренировките", "Google Fit, Samsung Health и други приложения ще ги виждат", s.healthConnect && hcGranted) { v ->
                            if (v) askHc.launch(hc.permissions) else scope.launch { repo.setHealthConnect(false) }
                        }
                        if (s.healthConnect && hcGranted) {
                            Spacer(Modifier.height(6.dp))
                            PillButton("Изпрати всички досегашни", accent) {
                                scope.launch {
                                    val n = hc.exportAll()
                                    Toast.makeText(context, "Изпратени тренировки: $n", Toast.LENGTH_SHORT).show()
                                }
                            }
                        } else if (s.healthConnect) {
                            Text("Няма разрешение. Включете отново, за да го дадете.", style = MaterialTheme.typography.bodySmall, color = c.muted)
                        }
                    }
                    HealthConnect.Availability.NEEDS_INSTALL -> {
                        Text("Записвайте тренировките в Google Fit, Samsung Health и други. На този телефон е нужно приложението Health Connect.", style = MaterialTheme.typography.bodySmall, color = c.muted)
                        Spacer(Modifier.height(10.dp))
                        PillButton("Инсталирай Health Connect", accent) { runCatching { context.startActivity(hc.installIntent()) } }
                    }
                    HealthConnect.Availability.UNSUPPORTED -> {
                        Text("Този телефон не поддържа Health Connect (нужен е Android 9 или по-нов). Маршрутите може да изнасяте като GPX от тренировката.", style = MaterialTheme.typography.bodySmall, color = c.muted)
                    }
                }
            }

            Spacer(Modifier.height(18.dp))
            SectionTitle("Профил")
            GlassCard(Modifier.fillMaxWidth()) {
                Text("За калориите и пулсовите зони. Не е задължително.", style = MaterialTheme.typography.bodySmall, color = c.muted)
                Spacer(Modifier.height(6.dp))
                NumberRow("Тегло", if (s.weightKg > 0) "${s.weightKg} кг" else "—", { scope.launch { repo.setProfile((if (s.weightKg == 0) 70 else s.weightKg - 1).coerceAtLeast(0), s.age) } }) {
                    scope.launch { repo.setProfile(if (s.weightKg == 0) 70 else (s.weightKg + 1).coerceAtMost(250), s.age) }
                }
                NumberRow("Години", if (s.age > 0) "${s.age}" else "—", { scope.launch { repo.setProfile(s.weightKg, (if (s.age == 0) 30 else s.age - 1).coerceAtLeast(0)) } }) {
                    scope.launch { repo.setProfile(s.weightKg, if (s.age == 0) 30 else (s.age + 1).coerceAtMost(100)) }
                }
                if (s.age > 0) Text("Максимален пулс ≈ ${s.maxHeartRate} уд/мин", style = MaterialTheme.typography.bodySmall, color = c.muted)
            }

            Spacer(Modifier.height(18.dp))
            SectionTitle("Външен вид")
            GlassCard(Modifier.fillMaxWidth()) {
                Segmented(listOf("Система", "Светла", "Тъмна", "Черна"), s.theme.ordinal, { scope.launch { repo.setTheme(ThemeMode.entries[it]) } }, accent)
            }

            if (!preview) {
                val pm = context.getSystemService(PowerManager::class.java)
                if (pm != null && !pm.isIgnoringBatteryOptimizations(context.packageName)) {
                    Spacer(Modifier.height(18.dp))
                    SectionTitle("Батерия")
                    GlassCard(Modifier.fillMaxWidth()) {
                        Text("Някои телефони спират приложенията при заключен екран. Разрешете работа без ограничение, за да не изпускате съобщения.", style = MaterialTheme.typography.bodySmall, color = c.muted)
                        Spacer(Modifier.height(10.dp))
                        PillButton("Без ограничение", accent) {
                            runCatching { context.startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:${context.packageName}"))) }
                        }
                    }
                }
            }

            Spacer(Modifier.height(18.dp))
            SectionTitle("Приложение")
            GlassCard(Modifier.fillMaxWidth()) {
                Text("Ритъм ${BuildConfig.VERSION_NAME}", style = MaterialTheme.typography.titleSmall, color = c.text)
                Text(
                    when (update) {
                        UpdateState.Checking -> "Проверка за нова версия…"
                        UpdateState.UpToDate -> "Имате последната версия."
                        is UpdateState.Downloading -> "Изтегля се нова версия…"
                        is UpdateState.ReadyToInstall -> "Нова версия е готова за инсталиране."
                        is UpdateState.Failed -> "Няма връзка с GitHub или още няма публикувана версия."
                        else -> "Новите версии идват от GitHub и се инсталират с едно докосване."
                    },
                    style = MaterialTheme.typography.bodySmall, color = c.muted,
                )
                Spacer(Modifier.height(10.dp))
                SwitchRow("Автоматично обновяване", "Проверка при отваряне", s.autoUpdate) { v -> scope.launch { repo.setAutoUpdate(v) } }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (update is UpdateState.ReadyToInstall) PillButton("Инсталирай", accent) { graph.updates.install() }
                    else PillButton("Провери сега", accent) { graph.updates.checkNow() }
                }
                Spacer(Modifier.height(10.dp))
                Text("Шрифт: Sofia Sans (SIL Open Font License).", style = MaterialTheme.typography.bodySmall, color = c.faint)
            }
        }
    }

    if (pickEngine) {
        ChoiceDialog(
            title = "Говорен двигател",
            options = listOf<Pair<String?, String>>(null to "Автоматично (с български)") + voice.engines.map { it.packageName to it.label },
            selected = s.ttsEngine,
            onPick = { scope.launch { repo.setTtsEngine(it) } },
            onDismiss = { pickEngine = false },
        )
    }
    if (pickVoice) {
        ChoiceDialog(
            title = "Глас",
            options = listOf<Pair<String?, String>>(null to "Автоматично") + voice.voices.map { it.name to it.label },
            selected = s.ttsVoice,
            onPick = { scope.launch { repo.setTtsVoice(it) }; graph.voice.preview(Phrases.TEST) },
            onDismiss = { pickVoice = false },
        )
    }
}

@Composable
private fun VoiceStatusLine(voice: VoiceState, onInstall: () -> Unit) {
    val c = LocalRitam.current
    val (text, color) = when (voice.status) {
        VoiceState.Status.READY -> "Българският глас е готов" to Color(0xFF34D399)
        VoiceState.Status.LOADING -> "Зареждане на гласа…" to c.muted
        VoiceState.Status.NO_BULGARIAN -> "Няма изтеглен български глас — докоснете, за да го изтеглите" to Color(0xFFFBBF24)
        VoiceState.Status.NO_ENGINE -> "Няма говорен двигател — инсталирайте „Говорни услуги на Google“" to Color(0xFFF87171)
        VoiceState.Status.IDLE -> "Гласът се зарежда при първото съобщение" to c.muted
    }
    Text(
        text,
        style = MaterialTheme.typography.bodySmall,
        color = color,
        modifier = Modifier.padding(vertical = 6.dp).then(
            if (voice.status == VoiceState.Status.NO_BULGARIAN || voice.status == VoiceState.Status.NO_ENGINE) Modifier.clickable(onClick = onInstall) else Modifier,
        ),
    )
}

@Composable
fun SwitchRow(title: String, subtitle: String?, checked: Boolean, onChange: (Boolean) -> Unit) {
    val c = LocalRitam.current
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable { onChange(!checked) }.padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, color = c.text)
            if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.bodySmall, color = c.muted)
        }
        Spacer(Modifier.width(12.dp))
        Switch(
            checked, onChange,
            colors = SwitchDefaults.colors(checkedTrackColor = RunAccent.main, checkedThumbColor = Color.White, uncheckedBorderColor = c.faint),
        )
    }
}

@Composable
private fun SliderRow(title: String, value: Float, range: ClosedFloatingPointRange<Float>, label: String, onChange: (Float) -> Unit) {
    val c = LocalRitam.current
    var local by remember(value) { mutableStateOf(value) }
    Column(Modifier.padding(vertical = 2.dp)) {
        Row {
            Text(title, style = MaterialTheme.typography.bodyLarge, color = c.text, modifier = Modifier.weight(1f))
            Text(label, style = MaterialTheme.typography.labelLarge, color = c.muted)
        }
        Slider(
            local, { local = it }, valueRange = range, onValueChangeFinished = { onChange(local) },
            colors = SliderDefaults.colors(thumbColor = RunAccent.main, activeTrackColor = RunAccent.main, inactiveTrackColor = c.text.copy(alpha = 0.12f)),
        )
    }
}

@Composable
private fun LinkRow(title: String, value: String, onClick: () -> Unit) {
    val c = LocalRitam.current
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable(onClick = onClick).padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(title, style = MaterialTheme.typography.bodyLarge, color = c.text, modifier = Modifier.weight(1f))
        Text(value, style = MaterialTheme.typography.bodyMedium, color = c.muted, maxLines = 1, modifier = Modifier.weight(1f, fill = false), textAlign = TextAlign.End)
        Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = c.faint)
    }
}

@Composable
private fun NumberRow(title: String, value: String, onMinus: () -> Unit, onPlus: () -> Unit) {
    val c = LocalRitam.current
    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title, style = MaterialTheme.typography.bodyLarge, color = c.text, modifier = Modifier.weight(1f))
        RoundIcon(Icons.Rounded.Remove, onMinus)
        Text(value, style = NumberStyle.copy(fontSize = 24.sp), color = c.text, modifier = Modifier.width(84.dp), textAlign = TextAlign.Center)
        RoundIcon(Icons.Rounded.Add, onPlus)
    }
}

@Composable
private fun RoundIcon(icon: androidx.compose.ui.graphics.vector.ImageVector, onClick: () -> Unit) {
    val c = LocalRitam.current
    Box(Modifier.size(38.dp).clip(CircleShape).background(c.text.copy(alpha = 0.08f)).clickable(onClick = onClick), contentAlignment = Alignment.Center) {
        Icon(icon, null, tint = c.text, modifier = Modifier.size(20.dp))
    }
}

@Composable
fun PillButton(text: String, accent: bg.evolution.ritam.ui.theme.Accent?, onClick: () -> Unit) {
    val c = LocalRitam.current
    Text(
        text,
        style = MaterialTheme.typography.labelLarge,
        color = if (accent != null) Color.White else c.text,
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(if (accent != null) Brush.horizontalGradient(listOf(accent.main, accent.deep)) else Brush.horizontalGradient(listOf(c.text.copy(alpha = 0.1f), c.text.copy(alpha = 0.1f))))
            .clickable(onClick = onClick)
            .padding(horizontal = 18.dp, vertical = 10.dp),
    )
}

@Composable
private fun ChoiceDialog(title: String, options: List<Pair<String?, String>>, selected: String?, onPick: (String?) -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                options.forEach { (key, label) ->
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable { onPick(key); onDismiss() }.padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(key == selected, { onPick(key); onDismiss() })
                        Text(label, style = MaterialTheme.typography.bodyLarge)
                    }
                }
            }
        },
        confirmButton = { TextButton(onDismiss) { Text("Затвори") } },
    )
}
