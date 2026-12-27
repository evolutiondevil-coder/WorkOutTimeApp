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
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.ElectricBike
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
import androidx.compose.foundation.border
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import bg.evolution.ritam.AppGraph
import bg.evolution.ritam.BuildConfig
import bg.evolution.ritam.core.ActivityType
import bg.evolution.ritam.core.BioGuide
import bg.evolution.ritam.core.BreathCue
import bg.evolution.ritam.core.I18n
import bg.evolution.ritam.core.Phrases
import bg.evolution.ritam.core.ThemeMode
import bg.evolution.ritam.core.AppLanguage
import bg.evolution.ritam.core.IntroStyle
import bg.evolution.ritam.core.Fmt
import bg.evolution.ritam.core.VoicePreset
import bg.evolution.ritam.core.isEnglish
import bg.evolution.ritam.ui.components.ChoiceFlow
import bg.evolution.ritam.ui.components.ChoiceRow
import bg.evolution.ritam.ui.components.FitText
import bg.evolution.ritam.ui.components.VoicePicker
import bg.evolution.ritam.data.AppSettings
import bg.evolution.ritam.sensors.HeartRateState
import bg.evolution.ritam.ui.NavPillSpace
import bg.evolution.ritam.ui.components.AuroraBackground
import bg.evolution.ritam.ui.components.GlassCard
import bg.evolution.ritam.ui.components.SectionTitle
import bg.evolution.ritam.ui.components.Segmented
import bg.evolution.ritam.ui.theme.FreeAccent
import bg.evolution.ritam.ui.theme.BikeAccent
import bg.evolution.ritam.ui.theme.LocalRitam
import bg.evolution.ritam.ui.theme.NumberStyle
import bg.evolution.ritam.ui.theme.RunAccent
import bg.evolution.ritam.update.UpdateState
import bg.evolution.ritam.voice.Melody
import bg.evolution.ritam.voice.VoiceState
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlin.math.roundToInt
import bg.evolution.ritam.core.tr

@Composable
fun SettingsScreen(graph: AppGraph, onPair: () -> Unit, onBike: () -> Unit = {}, onReplayIntro: () -> Unit = {}) {
    val s by graph.settings.flow.collectAsStateWithLifecycle()
    val voice by graph.voice.state.collectAsStateWithLifecycle()
    val hr by graph.heartRate.state.collectAsStateWithLifecycle()
    val update by graph.updates.state.collectAsStateWithLifecycle()
    val lastChecked by graph.updates.lastChecked.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val c = LocalRitam.current
    val accent = RunAccent
    val repo = graph.settings
    var pickEngine by remember { mutableStateOf(false) }
    /** Whose voice the voice cards are about: an activity's, or everyone's. */
    var voiceOf by rememberSaveable { mutableStateOf<ActivityType?>(null) }
    var heard by remember { mutableStateOf<Job?>(null) }
    /** Plays the signals as they will sound; a new choice stops the one before. */
    fun hear(melody: Melody, volume: Float) {
        heard?.cancel()
        heard = scope.launch { graph.chime.preview(melody, volume) }
    }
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
            Text(tr("Настройки", "Settings"), style = MaterialTheme.typography.headlineLarge, color = c.text)
            Spacer(Modifier.height(16.dp))

            SectionTitle(tr("Глас", "Voice"))
            GlassCard(Modifier.fillMaxWidth().animateContentSize()) {
                SwitchRow(tr("Гласови съобщения", "Voice announcements"), tr("Време, разстояние, темпо и интервали", "Time, distance, pace and intervals"), s.voiceEnabled) { v -> scope.launch { repo.setVoiceEnabled(v) } }
                Spacer(Modifier.height(12.dp))
                // One voice for everything, or one for each activity.
                Text(tr("Кой говори", "Who speaks"), style = MaterialTheme.typography.bodyLarge, color = c.text)
                Spacer(Modifier.height(8.dp))
                ChoiceRow(listOf(null) + ActivityType.entries, voiceOf, { it?.title ?: tr("Навсякъде", "Everywhere") }, { voiceOf = it }, accent)
                Spacer(Modifier.height(12.dp))
                val chosen = shownVoice(s, voiceOf)
                VoicePicker(
                    selected = chosen,
                    speaking = voice.speakingVoice,
                    onPick = { v ->
                        scope.launch { voiceOf?.let { repo.setVoice(it, v) } ?: repo.setVoice(v) }
                        graph.voice.preview(Phrases.TEST, v)
                    },
                )
                voiceNote(s, voiceOf)?.let {
                    Text(it, style = MaterialTheme.typography.bodySmall, color = c.muted, modifier = Modifier.padding(top = 10.dp))
                }
                Spacer(Modifier.height(12.dp))
                // Letting go of a slider says a sentence with the new setting, so the change is heard.
                SliderRow(tr("Скорост на говора", "Speaking rate"), s.speechRate, 0.6f..1.6f, { "%.1f×".format(bg.evolution.ritam.core.I18n.locale, it) }) { v ->
                    scope.launch {
                        repo.setSpeechRate(v)
                        repo.flow.first { it.speechRate == v }
                        graph.voice.preview(Phrases.TEST, chosen ?: s.voiceFor(voiceOf ?: s.lastActivity))
                    }
                }
                SliderRow(tr("Височина на гласа", "Pitch"), s.pitchAdjust, 0.7f..1.3f, { if (it < 0.97f) tr("по-ниска", "lower") else if (it > 1.03f) tr("по-висока", "higher") else tr("обичайна", "normal") }) { v ->
                    scope.launch {
                        repo.setPitchAdjust(v)
                        repo.flow.first { it.pitchAdjust == v }
                        graph.voice.preview(Phrases.TEST, chosen ?: s.voiceFor(voiceOf ?: s.lastActivity))
                    }
                }
                Spacer(Modifier.height(4.dp))
                if (isEnglish) {
                    VoiceStatusLine(voice) { runCatching { context.startActivity(graph.voice.installDataIntent()) } }
                    LinkRow("Speech engine", voice.engines.firstOrNull { it.packageName == voice.engine }?.label ?: if (s.ttsEngine == null) "Automatic" else s.ttsEngine!!) {
                        graph.voice.warmUp(); pickEngine = true
                    }
                } else {
                    Text(
                        "Гласовете са в приложението и говорят и без интернет.",
                        style = MaterialTheme.typography.bodySmall, color = c.muted, modifier = Modifier.padding(vertical = 6.dp),
                    )
                }
            }

            Spacer(Modifier.height(18.dp))
            SectionTitle(tr("Какво да казва", "What the voice says"))
            GlassCard(Modifier.fillMaxWidth()) {
                val sp = s.speech
                fun save(n: bg.evolution.ritam.core.SpeechContent) = scope.launch { repo.setSpeech(n) }
                SwitchRow(tr("Общо време", "Total time"), tr("„Време от старта:\u00A0…“", "“Time:\u00A0…”"), sp.total) { save(sp.copy(total = it)) }
                SwitchRow(tr("Време на отсечката", "Split time"), tr("„Последните 500 метра:\u00A0…“", "“Last 500 metres in\u00A0…”"), sp.split) { save(sp.copy(split = it)) }
                SwitchRow(tr("Средно темпо или скорост", "Avg pace or speed"), tr("минути на километър, а с велосипед километри в час", "minutes per kilometre, on the bike kilometres per hour"), sp.pace) { save(sp.copy(pace = it)) }
                SwitchRow(tr("Разстояние", "Distance"), tr("при съобщенията за време", "with the time announcements"), sp.distance) { save(sp.copy(distance = it)) }
                SwitchRow(tr("Пулс", "Heart rate"), tr("когато има свързан пулсомер или часовник", "when a heart rate sensor or watch is connected"), sp.heartRate) { save(sp.copy(heartRate = it)) }
                SwitchRow(tr("Крачки и каденс", "Steps and cadence"), tr("при бягане и ходене", "when running and walking"), sp.steps) { save(sp.copy(steps = it)) }
                SwitchRow(tr("Скокове", "Jumps"), tr("при въже", "with the jump rope"), sp.jumps) { save(sp.copy(jumps = it)) }
            }

            Spacer(Modifier.height(18.dp))
            SectionTitle(tr("Тренировка", "Workout"))
            GlassCard(Modifier.fillMaxWidth()) {
                Text(tr("Обратно броене преди старт", "Countdown before the start"), style = MaterialTheme.typography.bodyLarge, color = c.text)
                Spacer(Modifier.height(8.dp))
                ChoiceRow(listOf(0, 3, 5, 10), s.countdownSec, { if (it == 0) tr("Без", "None") else tr("$it с", "$it s") }, { v -> scope.launch { repo.setCountdown(v) } }, accent)
                Spacer(Modifier.height(10.dp))
                SwitchRow(tr("Звукови сигнали", "Sound signals"), tr("Мелодия при старт, смяна на интервал и 3-2-1", "A tune at the start, at interval changes and 3-2-1"), s.chimes) { v -> scope.launch { repo.setChimes(v) } }
                // Shown with the switch off too: exercises guided by tones use them. Every change is heard.
                Text(tr("Мелодия", "Melody"), style = MaterialTheme.typography.bodyLarge, color = c.text, modifier = Modifier.padding(top = 4.dp, bottom = 8.dp))
                ChoiceFlow(Melody.entries, s.melody, { it.title }, { v ->
                    scope.launch { repo.setMelody(v) }
                    hear(v, s.chimeVolume)
                }, accent)
                Spacer(Modifier.height(12.dp))
                SliderRow(tr("Сила на сигналите", "Signal volume"), s.chimeVolume, 0.1f..1f, { "${(it * 100).roundToInt()}%" }) { v ->
                    scope.launch { repo.setChimeVolume(v) }
                    hear(s.melody, v)
                }
                Text(
                    tr("Мелодията и силата важат и за тоновете при дишане и биоенергетика.", "The melody and volume are also used for the tones in breathing and bioenergetics."),
                    style = MaterialTheme.typography.bodySmall, color = c.muted, modifier = Modifier.padding(bottom = 8.dp),
                )
                SwitchRow(tr("Вибрация", "Vibration"), tr("При смяна на интервал и обратно броене", "At interval changes and in the countdown"), s.vibrate) { v -> scope.launch { repo.setVibrate(v) } }
                SwitchRow(tr("Автоматична пауза", "Auto pause"), tr("При бягане и ходене: спира часовника, когато спреш (светофар)", "When running and walking: stops the clock while you stand still (traffic lights)"), s.autoPause) { v -> scope.launch { repo.setAutoPause(v) } }
                SwitchRow(tr("Автоматична пауза с велосипед", "Auto pause on the bike"), tr("Спира часовника, докато велосипедът стои на място", "Stops the clock while the bike stands still"), s.autoPauseBike) { v -> scope.launch { repo.setAutoPauseBike(v) } }
                SwitchRow(tr("Екранът да не изгасва", "Keep the screen on"), tr("По време на тренировка (харчи повече батерия)", "During a workout (uses more battery)"), s.keepScreenOn) { v -> scope.launch { repo.setKeepScreenOn(v) } }
                Spacer(Modifier.height(10.dp))
                Text(tr("Допуск на целевото темпо", "Pace target tolerance"), style = MaterialTheme.typography.bodyLarge, color = c.text)
                Text(tr("Докъде темпото се смята за добро, преди гласът да каже „по-бързо“ или „по-бавно“", "How far off the pace may be before the voice says “speed up” or “slow down”"), style = MaterialTheme.typography.bodySmall, color = c.muted)
                Spacer(Modifier.height(8.dp))
                ChoiceRow(listOf(5, 10, 15, 20), s.paceToleranceSec, { tr("±$it с", "±$it s") }, { v -> scope.launch { repo.setPaceTolerance(v) } }, accent)
            }

            Spacer(Modifier.height(18.dp))
            SectionTitle(tr("Въже", "Jump rope"))
            GlassCard(Modifier.fillMaxWidth()) {
                SwitchRow(tr("Брояч на скокове", "Jump counter"), tr("Телефонът в джоба или на лента на ръката", "Phone in a pocket or on an armband"), s.jumpCounter) { v -> scope.launch { repo.setJumpCounter(v) } }
                Spacer(Modifier.height(8.dp))
                Text(tr("Чувствителност", "Sensitivity"), style = MaterialTheme.typography.bodyLarge, color = c.text)
                Spacer(Modifier.height(8.dp))
                Segmented(listOf(tr("Ниска", "Low"), tr("Средна", "Medium"), tr("Висока", "High")), s.jumpSensitivity, { v -> scope.launch { repo.setJumpSensitivity(v) } }, accent)
            }

            Spacer(Modifier.height(18.dp))
            SectionTitle(tr("Часовник и пулсомер", "Watch and heart rate sensor"))
            GlassCard(Modifier.fillMaxWidth()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(44.dp).clip(RoundedCornerShape(14.dp)).background(Color(0xFFFF4D6D).copy(alpha = 0.15f)), contentAlignment = Alignment.Center) {
                        Icon(Icons.Rounded.Watch, null, tint = Color(0xFFFF4D6D))
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(s.hrName ?: tr("Няма свързано устройство", "No device connected"), style = MaterialTheme.typography.titleSmall, color = c.text)
                        Text(
                            when {
                                s.hrAddress == null -> tr("Пулс на живо от часовник или колан по Bluetooth", "Live heart rate from a watch or chest strap over Bluetooth")
                                hr.connection == HeartRateState.Connection.CONNECTED -> tr("Свързан", "Connected") + " · ${hr.bpm ?: "–"} " + tr("уд/мин", "bpm")
                                else -> tr("Свързва се сам при старт на тренировка", "Connects by itself when a workout starts")
                            },
                            style = MaterialTheme.typography.bodySmall, color = c.muted,
                        )
                    }
                }
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    PillButton(if (s.hrAddress == null) tr("Свържи", "Connect") else tr("Смени", "Change"), accent, onPair)
                    if (s.hrAddress != null) PillButton(tr("Забрави", "Forget"), null) {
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
                        Text(if (watch.connected) watch.name ?: tr("Wear OS часовник", "Wear OS watch") else tr("Wear OS часовник", "Wear OS watch"), style = MaterialTheme.typography.titleSmall, color = c.text)
                        Text(
                            when {
                                !preview && !graph.wear.available -> tr("Нужни са услугите на Google Play", "Google Play services are needed")
                                watch.connected && watch.heartRate != null -> tr("Свързан · пулс ${watch.heartRate} уд/мин", "Connected · heart rate ${watch.heartRate} bpm")
                                watch.connected -> tr("Свързан · Ритъм е на часовника", "Connected · Ritam is on the watch")
                                else -> tr("Galaxy Watch, Pixel Watch и др. с инсталиран Ритъм", "Galaxy Watch, Pixel Watch and others with Ritam installed")
                            },
                            style = MaterialTheme.typography.bodySmall, color = c.muted,
                        )
                    }
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    tr("Часовникът показва тренировката, управлява я (старт, пауза, обиколка, край) и изпраща пулса си към телефона.", "The watch shows the workout, controls it (start, pause, lap, finish) and sends its heart rate to the phone."),
                    style = MaterialTheme.typography.bodySmall, color = c.muted,
                )
                if (!preview && Build.VERSION.SDK_INT >= 29 && graph.gps.hasPermission() &&
                    ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_BACKGROUND_LOCATION) != PackageManager.PERMISSION_GRANTED
                ) {
                    Spacer(Modifier.height(10.dp))
                    Text(
                        tr("За да пускаш бягане от часовника при заключен телефон, избери за местоположението „Разрешаване през цялото време“.", "To start a run from the watch while the phone is locked, set location access to “Allow all the time”."),
                        style = MaterialTheme.typography.bodySmall, color = c.muted,
                    )
                    Spacer(Modifier.height(8.dp))
                    PillButton(tr("Разреши", "Allow"), accent) { askBackgroundLocation.launch(Manifest.permission.ACCESS_BACKGROUND_LOCATION) }
                }
            }

            Spacer(Modifier.height(18.dp))
            SectionTitle(tr("Електрически велосипед", "E-bike"))
            GlassCard(Modifier.fillMaxWidth()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(44.dp).clip(RoundedCornerShape(14.dp)).background(BikeAccent.main.copy(alpha = 0.15f)), contentAlignment = Alignment.Center) {
                        Icon(Icons.Rounded.ElectricBike, null, tint = BikeAccent.ink(c.dark))
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(s.bikeName ?: tr("Няма свързан велосипед", "No bike connected"), style = MaterialTheme.typography.titleSmall, color = c.text)
                        Text(
                            if (s.bikeAddress == null) tr("Скорост, мощност, каденс и батерия на живо от Bosch smart system", "Live speed, power, cadence and battery from the Bosch smart system")
                            else tr("Свързва се сам, щом избереш „Велосипед“", "Connects by itself once you choose “Bike”"),
                            style = MaterialTheme.typography.bodySmall, color = c.muted,
                        )
                    }
                }
                Spacer(Modifier.height(12.dp))
                PillButton(if (s.bikeAddress == null) tr("Свържи", "Connect") else tr("Отвори", "Open"), accent, onBike)
            }

            Spacer(Modifier.height(18.dp))
            SectionTitle("Health Connect")
            GlassCard(Modifier.fillMaxWidth()) {
                when (hcAvailability) {
                    HealthConnect.Availability.AVAILABLE -> {
                        SwitchRow(tr("Записвай тренировките", "Save workouts"), tr("Google Fit, Samsung Health и други приложения ще ги виждат", "Google Fit, Samsung Health and other apps will see them"), s.healthConnect && hcGranted) { v ->
                            if (v) askHc.launch(hc.permissions) else scope.launch { repo.setHealthConnect(false) }
                        }
                        if (s.healthConnect && hcGranted) {
                            Spacer(Modifier.height(6.dp))
                            PillButton(tr("Изпрати всички досегашни", "Send all past workouts"), accent) {
                                scope.launch {
                                    val n = hc.exportAll()
                                    Toast.makeText(context, tr("Изпратени тренировки: $n", "Workouts sent: $n"), Toast.LENGTH_SHORT).show()
                                }
                            }
                        } else if (s.healthConnect) {
                            Text(tr("Няма разрешение. Включи отново, за да го дадеш.", "No permission. Turn it on again to grant it."), style = MaterialTheme.typography.bodySmall, color = c.muted)
                        }
                    }
                    HealthConnect.Availability.NEEDS_INSTALL -> {
                        Text(tr("Записвай тренировките в Google Fit, Samsung Health и други. На този телефон е нужно приложението Health Connect.", "Save your workouts to Google Fit, Samsung Health and more. This phone needs the Health Connect app."), style = MaterialTheme.typography.bodySmall, color = c.muted)
                        Spacer(Modifier.height(10.dp))
                        PillButton(tr("Инсталирай Health Connect", "Install Health Connect"), accent) { runCatching { context.startActivity(hc.installIntent()) } }
                    }
                    HealthConnect.Availability.UNSUPPORTED -> {
                        Text(tr("Този телефон не поддържа Health Connect (нужен е Android 9 или по-нов). Маршрута можеш да изнесеш като GPX от тренировката.", "This phone doesn’t support Health Connect (it needs Android 9 or newer). You can still export routes as GPX from a workout."), style = MaterialTheme.typography.bodySmall, color = c.muted)
                    }
                }
            }

            Spacer(Modifier.height(18.dp))
            SectionTitle(tr("Профил", "Profile"))
            GlassCard(Modifier.fillMaxWidth()) {
                Text(tr("За калориите и пулсовите зони. Не е задължително.", "For calories and heart rate zones. Optional."), style = MaterialTheme.typography.bodySmall, color = c.muted)
                Spacer(Modifier.height(6.dp))
                NumberRow(tr("Тегло", "Weight"), if (s.weightKg > 0) tr("${s.weightKg} кг", "${s.weightKg} kg") else "—", { scope.launch { repo.setProfile((if (s.weightKg == 0) 70 else s.weightKg - 1).coerceAtLeast(0), s.age) } }) {
                    scope.launch { repo.setProfile(if (s.weightKg == 0) 70 else (s.weightKg + 1).coerceAtMost(250), s.age) }
                }
                NumberRow(tr("Години", "Age"), if (s.age > 0) "${s.age}" else "—", { scope.launch { repo.setProfile(s.weightKg, (if (s.age == 0) 30 else s.age - 1).coerceAtLeast(0)) } }) {
                    scope.launch { repo.setProfile(s.weightKg, if (s.age == 0) 30 else (s.age + 1).coerceAtMost(100)) }
                }
                if (s.age > 0) Text(tr("Максимален пулс ≈ ${s.maxHeartRate} уд/мин", "Maximum heart rate ≈ ${s.maxHeartRate} bpm"), style = MaterialTheme.typography.bodySmall, color = c.muted)
            }

            Spacer(Modifier.height(18.dp))
            SectionTitle(tr("Език", "Language"))
            GlassCard(Modifier.fillMaxWidth()) {
                Segmented(
                    listOf(tr("Система", "System"), "Български", "English"),
                    s.language.ordinal,
                    { scope.launch { repo.setLanguage(AppLanguage.entries[it]) } },
                    accent,
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    tr("За екраните и за гласа. „Система“ следва езика на телефона.", "For the screens and the voice. “System” follows your phone’s language."),
                    style = MaterialTheme.typography.bodySmall, color = c.muted,
                )
            }

            Spacer(Modifier.height(18.dp))
            SectionTitle(tr("Външен вид", "Appearance"))
            GlassCard(Modifier.fillMaxWidth()) {
                Segmented(listOf(tr("Система", "System"), tr("Светла", "Light"), tr("Тъмна", "Dark"), tr("Черна", "Black")), s.theme.ordinal, { scope.launch { repo.setTheme(ThemeMode.entries[it]) } }, accent)
                Spacer(Modifier.height(18.dp))
                Text(tr("Анимация при отваряне", "Opening animation"), style = MaterialTheme.typography.labelLarge, color = c.muted)
                Spacer(Modifier.height(10.dp))
                IntroPreview(s.intro, Modifier.fillMaxWidth().height(230.dp))
                Spacer(Modifier.height(12.dp))
                ChoiceRow(IntroStyle.entries, s.intro, { it.title }, { scope.launch { repo.setIntro(it) } }, accent)
            }

            Spacer(Modifier.height(18.dp))
            SectionTitle(tr("Въведение", "Introduction"))
            GlassCard(Modifier.fillMaxWidth()) {
                Text(
                    tr("Първите стъпки: какво може приложението и обиколка на основния екран.", "The first steps: what the app can do and a tour of the main screen."),
                    style = MaterialTheme.typography.bodySmall, color = c.muted,
                )
                Spacer(Modifier.height(10.dp))
                PillButton(tr("Покажи въведението отново", "Show the introduction again"), accent, onReplayIntro)
            }

            if (!preview) {
                val pm = context.getSystemService(PowerManager::class.java)
                if (pm != null && !pm.isIgnoringBatteryOptimizations(context.packageName)) {
                    Spacer(Modifier.height(18.dp))
                    SectionTitle(tr("Батерия", "Battery"))
                    GlassCard(Modifier.fillMaxWidth()) {
                        Text(tr("Някои телефони спират приложенията при заключен екран. Разреши работа без ограничение, за да не изпускаш съобщения.", "Some phones stop apps while the screen is locked. Allow unrestricted battery use so you don’t miss announcements."), style = MaterialTheme.typography.bodySmall, color = c.muted)
                        Spacer(Modifier.height(10.dp))
                        PillButton(tr("Без ограничение", "Unrestricted"), accent) {
                            runCatching { context.startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:${context.packageName}"))) }
                        }
                    }
                }
            }

            Spacer(Modifier.height(18.dp))
            SectionTitle(tr("Приложение", "App"))
            GlassCard(Modifier.fillMaxWidth()) {
                Text(tr("Ритъм ${BuildConfig.VERSION_NAME}", "Ritam ${BuildConfig.VERSION_NAME}"), style = MaterialTheme.typography.titleSmall, color = c.text)
                Text(
                    when (update) {
                        UpdateState.Checking -> tr("Проверка за нова версия…", "Checking for a new version…")
                        UpdateState.UpToDate -> tr("Имаш последната версия.", "You have the latest version.") +
                            (lastChecked?.let { tr(" Проверено: ", " Checked: ") + Fmt.day(it).lowercase(bg.evolution.ritam.core.I18n.locale) + ", " + Fmt.time(it) + "." } ?: "")
                        is UpdateState.Downloading -> tr("Изтегля се нова версия…", "Downloading a new version…")
                        is UpdateState.ReadyToInstall -> tr("Нова версия е готова за инсталиране.", "A new version is ready to install.")
                        is UpdateState.Failed -> tr("Няма връзка с GitHub или още няма публикувана версия.", "Can’t reach GitHub, or no version has been published yet.")
                        else -> tr("Новите версии идват от GitHub и се инсталират с едно докосване.", "New versions come from GitHub and install with one tap.")
                    },
                    style = MaterialTheme.typography.bodySmall, color = c.muted,
                )
                Spacer(Modifier.height(10.dp))
                SwitchRow(
                    tr("Автоматично обновяване", "Automatic updates"),
                    tr("Проверява в GitHub при всяко отваряне и показва новата версия", "Checks GitHub every time the app opens and shows the new version"),
                    s.autoUpdate,
                ) { v -> scope.launch { repo.setAutoUpdate(v) } }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (update is UpdateState.ReadyToInstall) PillButton(tr("Инсталирай", "Install"), accent) { graph.updates.install() }
                    else PillButton(tr("Провери сега", "Check now"), accent) { graph.updates.checkNow() }
                }
                Spacer(Modifier.height(10.dp))
                Text(tr("Български гласове: Глас БГ на BRAIN++ (MIT). Шрифт: Sofia Sans (SIL Open Font License).", "Bulgarian voices: Glas BG by BRAIN++ (MIT). Font: Sofia Sans (SIL Open Font License)."), style = MaterialTheme.typography.bodySmall, color = c.faint)
            }
        }
    }

    if (pickEngine) {
        ChoiceDialog(
            title = "Speech engine",
            options = listOf<Pair<String?, String>>(null to "Automatic") + voice.engines.map { it.packageName to it.label },
            selected = s.ttsEngine,
            onPick = { scope.launch { repo.setTtsEngine(it) } },
            onDismiss = { pickEngine = false },
        )
    }
}

/** The voice of [type], or the one of all activities; null when they differ or there is none. */
private fun shownVoice(s: AppSettings, type: ActivityType?): VoicePreset? = when {
    type == ActivityType.BREATH && s.breathCue != BreathCue.VOICE -> null
    type == ActivityType.BIO && s.bioGuide == BioGuide.TONES -> null
    type != null -> s.voiceFor(type)
    else -> ActivityType.entries.map { s.voiceFor(it).inLang(I18n.lang) }.distinct().singleOrNull()
}

/** Said under the voice cards when none of them is lit. */
private fun voiceNote(s: AppSettings, type: ActivityType?): String? = when {
    shownVoice(s, type) != null -> null
    type == null -> ActivityType.entries.joinToString(" · ") { it.title + ":\u00A0" + s.voiceFor(it).inLang(I18n.lang).title }
    type == ActivityType.BIO -> tr("Сега биоенергетиката е само с тонове. Докосни някой, за да го включиш.", "Bioenergetics has only tones now. Tap one to turn it on.")
    else -> tr("Сега дишането е без глас. Докосни някой, за да го включиш.", "Breathing has no voice now. Tap one to turn it on.")
}

/** How the phone's speech engine is doing; only the English voices need it. */
@Composable
private fun VoiceStatusLine(voice: VoiceState, onInstall: () -> Unit) {
    val c = LocalRitam.current
    val (text, color) = when (voice.status) {
        VoiceState.Status.READY -> "The voice is ready" to Color(0xFF34D399)
        VoiceState.Status.LOADING -> "Loading the voice…" to c.muted
        VoiceState.Status.NO_LANGUAGE -> "No English voice is downloaded — tap to download one" to Color(0xFFFBBF24)
        VoiceState.Status.NO_ENGINE -> "No speech engine — install “Speech Services by Google”" to Color(0xFFF87171)
        VoiceState.Status.IDLE -> "The voice loads with the first announcement" to c.muted
    }
    Text(
        text,
        style = MaterialTheme.typography.bodySmall,
        color = color,
        modifier = Modifier.padding(vertical = 6.dp).then(
            if (voice.status == VoiceState.Status.NO_LANGUAGE || voice.status == VoiceState.Status.NO_ENGINE) Modifier.clickable(onClick = onInstall) else Modifier,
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
private fun SliderRow(title: String, value: Float, range: ClosedFloatingPointRange<Float>, label: (Float) -> String, onChange: (Float) -> Unit) {
    val c = LocalRitam.current
    var local by remember(value) { mutableStateOf(value) }
    Column(Modifier.padding(vertical = 2.dp)) {
        Row {
            Text(title, style = MaterialTheme.typography.bodyLarge, color = c.text, modifier = Modifier.weight(1f))
            // Follows the finger, not only the saved value.
            Text(label(local), style = MaterialTheme.typography.labelLarge, color = c.muted)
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
        FitText(value, NumberStyle.copy(fontSize = 24.sp), c.text, Modifier.width(84.dp), textAlign = TextAlign.Center)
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
        confirmButton = { TextButton(onDismiss) { Text(tr("Затвори", "Close")) } },
    )
}

/** The chosen opening animation, playing over and over in a small phone-shaped window. */
@Composable
private fun IntroPreview(style: IntroStyle, modifier: Modifier) {
    val context = LocalContext.current
    val painter = remember { bg.evolution.ritam.ui.brand.IntroPainter(context) }
    painter.wordmark = bg.evolution.ritam.core.trPlain("Ритъм", "Ritam")
    // Its own clock, from the frames, starting over when the style changes.
    var elapsed by remember(style) { androidx.compose.runtime.mutableLongStateOf(0L) }
    LaunchedEffect(style) {
        val start = androidx.compose.runtime.withFrameMillis { it }
        while (true) androidx.compose.runtime.withFrameMillis { elapsed = it - start }
    }
    val shape = RoundedCornerShape(22.dp)
    Box(modifier.clip(shape).background(Color(0xFF0B0C10)).border(1.dp, Color.White.copy(alpha = 0.08f), shape), contentAlignment = Alignment.Center) {
        if (style == IntroStyle.NONE) {
            bg.evolution.ritam.ui.onboarding.BeatingLogo(90.dp, active = false)
        } else {
            androidx.compose.foundation.Canvas(Modifier.fillMaxSize()) {
                val ms = (elapsed % (style.durationMs + 700)).coerceAtMost(style.exitAtMs + 150)
                drawIntoCanvas { painter.draw(it.nativeCanvas, size.width, size.height, style, ms, logoSize = size.height * 0.36f) }
            }
        }
    }
}
