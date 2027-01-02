package bg.evolution.ritam.ui.home

import android.content.Intent
import android.provider.Settings
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.rounded.BatteryAlert
import androidx.compose.material.icons.rounded.Campaign
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.ElectricBike
import androidx.compose.material.icons.rounded.GpsFixed
import androidx.compose.material.icons.rounded.GpsNotFixed
import androidx.compose.material.icons.rounded.GpsOff
import androidx.compose.material.icons.rounded.LocalFireDepartment
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.SelfImprovement
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import bg.evolution.ritam.AppGraph
import bg.evolution.ritam.core.ActivityType
import bg.evolution.ritam.core.BreathCue
import bg.evolution.ritam.core.BreathTechnique
import bg.evolution.ritam.core.BioGuide
import bg.evolution.ritam.core.Fmt
import bg.evolution.ritam.core.I18n
import bg.evolution.ritam.core.tr
import bg.evolution.ritam.data.AppSettings
import bg.evolution.ritam.data.Stats
import bg.evolution.ritam.sensors.BikeState
import bg.evolution.ritam.sensors.GpsState
import bg.evolution.ritam.sensors.HeartRateState
import bg.evolution.ritam.ui.NavPillSpace
import bg.evolution.ritam.ui.components.AuroraBackground
import bg.evolution.ritam.ui.components.FillColumn
import bg.evolution.ritam.ui.components.FillPart
import bg.evolution.ritam.ui.components.FitText
import bg.evolution.ritam.ui.components.GlassCard
import bg.evolution.ritam.ui.components.LimitedLetters
import bg.evolution.ritam.ui.components.rememberLivingClock
import bg.evolution.ritam.ui.components.wakes
import bg.evolution.ritam.ui.onboarding.TourSpot
import bg.evolution.ritam.ui.onboarding.tourSpot
import bg.evolution.ritam.ui.settings.askBatteryFree
import bg.evolution.ritam.ui.settings.rememberBatteryFree
import bg.evolution.ritam.ui.theme.Accent
import bg.evolution.ritam.ui.theme.BikeAccent
import bg.evolution.ritam.ui.theme.FreeAccent
import bg.evolution.ritam.ui.theme.LocalRitam
import bg.evolution.ritam.ui.theme.accentOf
import bg.evolution.ritam.ui.workout.breathsText
import bg.evolution.ritam.ui.workout.posesText
import bg.evolution.ritam.update.UpdateState
import bg.evolution.ritam.voice.VoiceState
import bg.evolution.ritam.workout.RideMeter
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.LocalTime

/** The shape gets no smaller than this: with less room the screen scrolls instead of squeezing. */
private val MIN_SHAPE = 64.dp

/**
 * Everything on one screen: swipe to the activity, glance at how it is set up, press Start. The
 * settings of a workout open from its tiles in a panel.
 */
@Composable
fun HomeScreen(
    graph: AppGraph,
    onStart: (ActivityType) -> Unit,
    onUpdate: () -> Unit = { graph.updates.install() },
    onBike: () -> Unit = {},
) {
    val s by graph.settings.flow.collectAsStateWithLifecycle()
    val journal by graph.repository.journal.collectAsStateWithLifecycle()
    val types = ActivityType.entries
    val pager = rememberPagerState(types.indexOf(s.lastActivity)) { types.size }
    val type = types[pager.currentPage]
    val accent = accentOf(type)
    val light = rememberLivingClock(type)
    var sheet by rememberSaveable { mutableStateOf<HomeSheet?>(null) }

    // The activity is remembered once the pages come to rest on it.
    LaunchedEffect(pager) { snapshotFlow { pager.settledPage }.drop(1).collect { graph.settings.setLastActivity(types[it]) } }
    WarmUp(graph, s.lastActivity, s)

    Box(Modifier.fillMaxSize().wakes(light)) {
        AuroraBackground(accent, clock = light)
        BoxWithConstraints(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding(), contentAlignment = Alignment.TopCenter) {
            FillColumn(
                height = maxHeight - 12.dp - NavPillSpace,
                least = MIN_SHAPE + titleHeight(),
                Modifier
                    .verticalScroll(rememberScrollState())
                    .widthIn(max = 560.dp)
                    .padding(top = 12.dp, bottom = NavPillSpace),
            ) {
                Header(journal?.stats, Modifier.padding(horizontal = 20.dp))
                Notices(graph, s, type, accent, onUpdate, Modifier.padding(horizontal = 20.dp))
                Hero(pager, journal?.best, light, FillPart)
                Sensors(graph, type, s, onBike)
                Spacer(Modifier.height(12.dp))
                ActivityDock(pager, Modifier.padding(horizontal = 20.dp).tourSpot(TourSpot.ACTIVITIES))
                Spacer(Modifier.height(10.dp))
                Tiles(s, type, accent, Modifier.padding(horizontal = 20.dp)) { sheet = it }
                Spacer(Modifier.height(12.dp))
                StartButton(accent, summary(s, type), Modifier.padding(horizontal = 20.dp).tourSpot(TourSpot.START)) { onStart(type) }
            }
        }
    }
    HomeSheetHost(sheet, type, accent, graph) { sheet = null }
}

/**
 * Warms up the GPS while an activity that needs it is chosen, so it is ready when "Start" is
 * pressed, and the voice, so the countdown is on time.
 */
@Composable
private fun WarmUp(graph: AppGraph, type: ActivityType, s: AppSettings) {
    if (LocalInspectionMode.current) return
    LaunchedEffect(type, s.voiceFor(type), s.breathCue, s.bioSeries, s.bioGuide) {
        kotlinx.coroutines.delay(1_500)
        graph.voice.warmUp(type)
    }
    DisposableEffect(type.usesGps) {
        val owner = Any()
        if (type.usesGps && graph.gps.hasPermission()) graph.gps.start(owner)
        onDispose { graph.gps.stop(owner) }
    }
    // The bike, too, is looked for ahead of time, but only while the app is on the screen.
    val bike = type == ActivityType.BIKE && s.bikeAddress != null
    LifecycleStartEffect(bike) {
        val owner = Any()
        if (bike) graph.bike.hold(owner)
        onStopOrDispose { graph.bike.release(owner) }
    }
}

private fun greeting(): String {
    val h = LocalTime.now().hour
    return when (h) {
        in 5..10 -> tr("Добро утро", "Good morning")
        in 11..17 -> tr("Добър ден", "Good afternoon")
        else -> tr("Добър вечер", "Good evening")
    }
}

@Composable
private fun Header(stats: Stats?, modifier: Modifier) {
    val c = LocalRitam.current
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            FitText(greeting(), MaterialTheme.typography.titleLarge.copy(fontSize = 25.sp), c.text)
            FitText(weekLine(stats), MaterialTheme.typography.bodyMedium, c.muted)
        }
        Spacer(Modifier.width(12.dp))
        WeekDots(stats)
    }
}

private fun weekLine(stats: Stats?): String {
    if (stats == null) return " "
    if (stats.weekCount == 0) return tr("Готов ли си?", "Ready to go?")
    val n = stats.weekCount
    val count = if (n == 1) tr("1 тренировка", "1 workout") else tr("$n тренировки", "$n workouts")
    val amount = if (stats.weekDistanceM >= 100) Fmt.km(stats.weekDistanceM, 1) + " " + Fmt.unitKm else Fmt.durationShort(stats.weekActiveMs)
    return "$count · $amount"
}

/** The days of this week, lit when there was a workout, and the days in a row. */
@Composable
private fun WeekDots(stats: Stats?) {
    val c = LocalRitam.current
    val fire = Color(0xFFFF8A2A)
    val streak = stats?.streakDays ?: 0
    val today = remember { LocalDate.now().dayOfWeek.value - 1 }
    Column(horizontalAlignment = Alignment.End) {
        if (streak > 0) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.LocalFireDepartment, null, tint = fire, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(2.dp))
                Text(if (streak == 1) tr("1 ден", "1 day") else tr("$streak дни", "$streak days"), style = MaterialTheme.typography.labelLarge, color = fire)
            }
            Spacer(Modifier.height(6.dp))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            repeat(7) { d ->
                val on = (stats?.weekDays?.getOrNull(d)) == true
                val color by animateColorAsState(if (on) fire else c.text.copy(alpha = 0.13f), tween(500, d * 60), label = "weekDot")
                Box(Modifier.size(9.dp).then(if (d == today) Modifier.border(1.5.dp, if (on) fire else c.muted, CircleShape) else Modifier).padding(if (d == today && !on) 1.5.dp else 0.dp).clip(CircleShape).background(color))
            }
        }
    }
}

/** What the app needs from you, one thing at a time, the most important first. */
@Composable
private fun Notices(graph: AppGraph, s: AppSettings, type: ActivityType, accent: Accent, onUpdate: () -> Unit, modifier: Modifier) {
    val update by graph.updates.state.collectAsStateWithLifecycle()
    val voice by graph.voice.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val preview = LocalInspectionMode.current
    val u = update
    val batteryFree = rememberBatteryFree(graph)
    val noVoice = voice.status == VoiceState.Status.NO_LANGUAGE || voice.status == VoiceState.Status.NO_ENGINE
    val bike = graph.bike.state.collectAsStateWithLifecycle()
    // Its numbers come every second, but whether there is something to go on from changes once.
    val goesOn by remember(type, s) { derivedStateOf { type == ActivityType.BIKE && s.programFor(type) == null && bike.value.live && graph.workout.waiting(bike.value.data) != null } }
    when {
        goesOn -> BikeNotice(graph, bike, accent, modifier)
        u is UpdateState.ReadyToInstall -> Notice(
            Icons.Rounded.SystemUpdate, tr("Версия ${u.release.version} е готова", "Version ${u.release.version} is ready"),
            tr("Изтеглена е. Остава само да я инсталираш.", "It’s downloaded. All that’s left is to install it."),
            tr("Инсталирай", "Install"), FreeAccent, modifier, onAction = onUpdate,
        )
        u is UpdateState.Downloading -> Notice(
            Icons.Rounded.SystemUpdate, tr("Нова версия ${u.release.version}", "New version ${u.release.version}"),
            tr("Изтегля се… ${(u.progress * 100).toInt()}%", "Downloading… ${(u.progress * 100).toInt()}%"), null, FreeAccent, modifier,
        )
        noVoice -> Notice(
            Icons.Rounded.RecordVoiceOver, "No English voice", "Download it for “Speech Services by Google”.", "Download", accent, modifier,
        ) { runCatching { context.startActivity(graph.voice.installDataIntent()) } }
        !preview && !s.batteryTipDismissed && !batteryFree -> Notice(
            Icons.Rounded.BatteryAlert, tr("За точен глас при заключен екран", "For a voice on time with the screen locked"),
            tr("Разреши работа без ограничение на батерията.", "Allow Ritam to run without battery limits."),
            tr("Разреши", "Allow"), accent, modifier, onDismiss = { scope.launch { graph.settings.dismissBatteryTip() } },
        ) {
            askBatteryFree(context)
        }
    }
}

/** The bike was ridden before the app was opened: the workout goes on from there, unless the rider wants it from zero. */
@Composable
private fun BikeNotice(graph: AppGraph, bike: State<BikeState>, accent: Accent, modifier: Modifier) {
    val ridden = graph.workout.waiting(bike.value.data) ?: return
    val chosen by graph.workout.fromBike.collectAsStateWithLifecycle()
    val on = chosen ?: ridden.fresh
    val km = Fmt.km(ridden.metres, 1)
    Notice(
        Icons.Rounded.ElectricBike,
        tr("Вече са изминати $km км", "You have ridden $km km"),
        if (on) tr("${Fmt.clock(ridden.ms)} в движение. Тренировката ще продължи оттам.", "${Fmt.clock(ridden.ms)} moving. The workout will go on from there.")
        else tr("Тренировката ще започне от нулата.", "The workout will start from zero."),
        if (on) tr("От нулата", "From zero") else tr("Продължи оттам", "Go on from there"), accent, modifier,
    ) { graph.workout.goOnFromBike(!on) }
}

@Composable
private fun Notice(
    icon: ImageVector, title: String, text: String, action: String?, accent: Accent, modifier: Modifier,
    onDismiss: (() -> Unit)? = null, onAction: () -> Unit = {},
) {
    val c = LocalRitam.current
    GlassCard(modifier.padding(top = 12.dp, bottom = 6.dp).fillMaxWidth(), padding = PaddingValues(start = 14.dp, end = 10.dp, top = 10.dp, bottom = 10.dp), shape = RoundedCornerShape(22.dp)) {
        val button = @Composable { m: Modifier ->
            if (action != null) {
                Text(
                    action, style = MaterialTheme.typography.labelLarge, color = accent.on, maxLines = 1,
                    modifier = m.clip(RoundedCornerShape(50)).background(Brush.horizontalGradient(listOf(accent.main, accent.deep))).clickable(onClick = onAction).padding(horizontal = 14.dp, vertical = 9.dp),
                )
            }
        }
        BoxWithConstraints {
            // Narrow phones and large letters: the button goes under the text, not beside it.
            val narrow = maxWidth < 290.dp * LocalDensity.current.fontScale
            Column {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(icon, null, tint = accent.main, modifier = Modifier.size(24.dp))
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(title, style = MaterialTheme.typography.titleSmall, color = c.text)
                        Text(text, style = MaterialTheme.typography.bodySmall, color = c.muted)
                    }
                    if (!narrow) button(Modifier.padding(start = 10.dp))
                    if (onDismiss != null) {
                        Icon(Icons.Rounded.Close, tr("Скрий", "Hide"), tint = c.muted, modifier = Modifier.padding(start = 4.dp).size(32.dp).clip(CircleShape).clickable(onClick = onDismiss).padding(6.dp))
                    }
                }
                if (narrow) button(Modifier.padding(start = 36.dp, top = 8.dp))
            }
        }
    }
}

/** GPS and heart-rate state; on its own, because the signal changes every second. */
@Composable
private fun Sensors(graph: AppGraph, type: ActivityType, s: AppSettings, onBike: () -> Unit) {
    val context = LocalContext.current
    // The same height with and without them, so the shape above doesn't jump between activities.
    // Two of them go on two lines when they are too long for one.
    FlowRow(
        Modifier.fillMaxWidth().heightIn(min = 32.dp).padding(horizontal = 20.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally), verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (type.usesGps) {
            val gps by graph.gps.status.collectAsStateWithLifecycle()
            GpsPill(gps.state, gps.accuracyM) {
                if (gps.state == GpsState.DISABLED) runCatching { context.startActivity(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS)) }
            }
        }
        if (type == ActivityType.BIKE) {
            val bike by graph.bike.state.collectAsStateWithLifecycle()
            BikePill(bike, known = s.bikeAddress != null, onBike)
        }
        if (s.hrAddress != null) {
            val hr by graph.heartRate.state.collectAsStateWithLifecycle()
            HrPill(s.hrName ?: tr("Пулсомер", "Heart rate sensor"), hr)
        }
    }
}

/** How the workout is set up, at a glance; a tap opens the panel to change it. */
@Composable
private fun Tiles(s: AppSettings, type: ActivityType, accent: Accent, modifier: Modifier, onOpen: (HomeSheet) -> Unit) {
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        if (type == ActivityType.BREATH) {
            Tile(Icons.Rounded.SelfImprovement, tr("Упражнение", "Exercise"), if (s.breathTechnique == BreathTechnique.DRAIN) s.breathTechnique.title else s.breath.counts, accent, Modifier.weight(1f).tourSpot(TourSpot.MODE)) { onOpen(HomeSheet.EXERCISE) }
            val spoken = s.voiceEnabled && s.breathCue == BreathCue.VOICE
            Tile(
                if (spoken) Icons.Rounded.RecordVoiceOver else if (s.breathCue == BreathCue.SILENT) Icons.AutoMirrored.Rounded.VolumeOff else Icons.Rounded.NotificationsActive,
                tr("Глас", "Voice"), breathVoice(s), accent, Modifier.weight(1f).tourSpot(TourSpot.VOICE),
            ) { onOpen(HomeSheet.VOICE) }
        } else if (type == ActivityType.BIO) {
            val spoken = s.bio.guide != BioGuide.TONES
            Tile(Icons.Rounded.SelfImprovement, tr("Серия", "Series"), s.bioSeries.label, accent, Modifier.weight(1f).tourSpot(TourSpot.MODE)) { onOpen(HomeSheet.EXERCISE) }
            Tile(if (spoken) Icons.Rounded.Campaign else Icons.Rounded.NotificationsActive, tr("Казва", "Says"), guideTitle(s.bio.guide), accent, Modifier.weight(1f)) { onOpen(HomeSheet.TELLS) }
            Tile(
                if (spoken) Icons.Rounded.RecordVoiceOver else Icons.AutoMirrored.Rounded.VolumeOff,
                tr("Глас", "Voice"), if (spoken) s.voiceFor(type).inLang(I18n.lang).title else tr("Без думи", "No words"),
                accent, Modifier.weight(1f).tourSpot(TourSpot.VOICE),
            ) { onOpen(HomeSheet.VOICE) }
        } else {
            val program = s.programFor(type)
            Tile(
                if (program == null) Icons.Rounded.Timer else Icons.Rounded.Repeat,
                tr("Режим", "Mode"),
                program?.let { "${it.rounds} × ${Fmt.timeStep(it.workSec)}" } ?: tr("Свободно", "Free"),
                accent, Modifier.weight(1f).tourSpot(TourSpot.MODE),
            ) { onOpen(HomeSheet.MODE) }
            Tile(Icons.Rounded.Campaign, tr("Казва", "Says"), tells(s, type), accent, Modifier.weight(1f)) { onOpen(HomeSheet.TELLS) }
            Tile(
                if (s.voiceEnabled) Icons.Rounded.RecordVoiceOver else Icons.AutoMirrored.Rounded.VolumeOff,
                tr("Глас", "Voice"), if (s.voiceEnabled) s.voiceFor(type).inLang(I18n.lang).title else tr("Изключен", "Off"),
                accent, Modifier.weight(1f).tourSpot(TourSpot.VOICE),
            ) { onOpen(HomeSheet.VOICE) }
        }
    }
}

/** "на 1 км" or "1 мин · 1 км", how often the voice speaks up. */
private fun tells(s: AppSettings, type: ActivityType): String {
    val a = s.announceFor(type)
    val parts = buildList {
        if (a.timeEverySec > 0) add(Fmt.timeStep(a.timeEverySec))
        if (type.usesGps && a.distanceEveryM > 0) add(Fmt.distanceStep(a.distanceEveryM))
        if (type.countsJumps && a.jumpsEvery > 0) add(tr("${a.jumpsEvery} ск.", "${a.jumpsEvery} jumps"))
    }
    return when (parts.size) {
        0 -> tr("Нищо", "Nothing")
        1 -> tr("на ", "every ") + parts[0]
        // Both of them have to fit in the tile.
        else -> parts.joinToString(" · ")
    }
}

/** The line under "Старт": the goal or the length of what is about to begin. */
private fun summary(s: AppSettings, type: ActivityType): String? {
    if (type == ActivityType.BREATH) return breathsText(s.breath) + " · " + Fmt.countdown(s.breath.totalSec * 1000L)
    if (type == ActivityType.BIO) return s.bio.let { posesText(it.steps.size) + " · " + Fmt.countdown(it.totalSec * 1000L) }
    val p = s.programFor(type)
    if (p != null) return tr("${p.name} · общо ${Fmt.durationShort(p.totalSec * 1000L)}", "${p.name} · ${Fmt.durationShort(p.totalSec * 1000L)} in all")
    val pace = s.announceFor(type).targetPaceSec
    return if (type.byPace && pace > 0) tr("цел ${Fmt.clock(pace * 1000L)} мин/км", "target ${Fmt.clock(pace * 1000L)} min/km") else null
}

@Composable
private fun Tile(icon: ImageVector, label: String, value: String, accent: Accent, modifier: Modifier, onClick: () -> Unit) = LimitedLetters(1.2f) {
    val c = LocalRitam.current
    val haptic = LocalHapticFeedback.current
    val tint by animateColorAsState(accent.ink(LocalRitam.current.dark), tween(400), label = "tileTint")
    GlassCard(
        modifier, onClick = { haptic.performHapticFeedback(HapticFeedbackType.SegmentTick); onClick() },
        padding = PaddingValues(horizontal = 11.dp, vertical = 11.dp), shape = RoundedCornerShape(22.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, null, tint = tint, modifier = Modifier.size(17.dp))
            Spacer(Modifier.width(5.dp))
            FitText(label, MaterialTheme.typography.labelMedium, c.muted)
        }
        Spacer(Modifier.height(4.dp))
        AnimatedContent(
            value,
            transitionSpec = { fadeIn(tween(220, 60)) togetherWith fadeOut(tween(120)) using SizeTransform(clip = false) },
            label = "tileValue",
        ) {
            FitText(it, MaterialTheme.typography.titleMedium.copy(fontSize = 16.sp, lineHeight = 22.sp, letterSpacing = 0.sp), c.text, smallest = 0.42f)
        }
    }
}

/** The way into the workout: as wide as the screen, right under the thumb. */
@Composable
private fun StartButton(accent: Accent, note: String?, modifier: Modifier, onClick: () -> Unit) {
    val haptic = LocalHapticFeedback.current
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val corner by animateDpAsState(if (pressed) 22.dp else 36.dp, spring(dampingRatio = 0.5f, stiffness = 500f), label = "startCorner")
    val scale by animateFloatAsState(if (pressed) 0.97f else 1f, spring(dampingRatio = 0.5f, stiffness = 500f), label = "startScale")
    val glow by animateColorAsState(accent.glow, tween(450), label = "startGlow")
    val main by animateColorAsState(accent.main, tween(450), label = "startMain")
    val deep by animateColorAsState(accent.deep, tween(450), label = "startDeep")
    val ink by animateColorAsState(accent.on, tween(450), label = "startInk")
    Row(
        modifier
            .fillMaxWidth()
            .heightIn(min = 72.dp)
            .graphicsLayer {
                scaleX = scale; scaleY = scale
                shape = RoundedCornerShape(corner)
                clip = true
            }
            .background(Brush.linearGradient(listOf(glow, main, deep)))
            .clickable(interaction, indication = null) {
                haptic.performHapticFeedback(HapticFeedbackType.Confirm)
                onClick()
            }
            .padding(horizontal = 20.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Rounded.PlayArrow, null, tint = ink, modifier = Modifier.size(38.dp))
        Spacer(Modifier.width(8.dp))
        Column {
            FitText(tr("Старт", "Start"), MaterialTheme.typography.titleLarge.copy(fontSize = 24.sp, lineHeight = 26.sp, fontWeight = FontWeight.ExtraBold), ink)
            AnimatedVisibility(note != null) { FitText(note.orEmpty(), MaterialTheme.typography.labelMedium, ink.copy(alpha = 0.86f)) }
        }
    }
}

@Composable
private fun GpsPill(state: GpsState, accuracy: Float?, onClick: () -> Unit) {
    val (icon, text, color) = when (state) {
        GpsState.GOOD -> Triple(Icons.Rounded.GpsFixed, tr("GPS готов", "GPS ready") + (accuracy?.let { tr(" · ±${it.toInt()} м", " · ±${it.toInt()} m") } ?: ""), Color(0xFF34D399))
        GpsState.WEAK -> Triple(Icons.Rounded.GpsNotFixed, tr("Слаб GPS", "Weak GPS") + (accuracy?.let { tr(" · ±${it.toInt()} м", " · ±${it.toInt()} m") } ?: ""), Color(0xFFFBBF24))
        GpsState.SEARCHING -> Triple(Icons.Rounded.GpsNotFixed, tr("Търсене на GPS…", "Looking for GPS…"), Color(0xFFFBBF24))
        GpsState.DISABLED -> Triple(Icons.Rounded.GpsOff, tr("GPS е изключен — включи", "GPS is off — turn it on"), Color(0xFFF87171))
        GpsState.NO_PERMISSION -> Triple(Icons.Rounded.GpsOff, tr("GPS ще се включи при старт", "GPS turns on at the start"), LocalRitam.current.muted)
        GpsState.OFF -> Triple(Icons.Rounded.GpsOff, tr("GPS ще се включи при старт", "GPS turns on at the start"), LocalRitam.current.muted)
    }
    Pill(icon, text, color, onClick)
}

/** The bike's battery when it is connected; otherwise what it takes to get there. */
@Composable
internal fun BikePill(bike: BikeState, known: Boolean, onClick: () -> Unit) {
    val muted = LocalRitam.current.muted
    val battery = bike.data.battery
    val (text, color) = when {
        !known -> tr("Свържи Bosch велосипед", "Connect a Bosch bike") to BikeAccent.ink(LocalRitam.current.dark)
        bike.live && battery != null -> tr("Батерия $battery%", "Battery $battery%") to if (battery > RideMeter.LOW.first()) Color(0xFF34D399) else Color(0xFFFBBF24)
        bike.live -> tr("Свързан", "Connected") to Color(0xFF34D399)
        bike.link == BikeState.Link.QUIET -> tr("Свързан, още без данни", "Connected, no numbers yet") to Color(0xFFFBBF24)
        bike.link == BikeState.Link.NO_LIVE_DATA -> tr("Обнови софтуера му", "Update its software") to Color(0xFFFBBF24)
        bike.link == BikeState.Link.CONNECTING -> tr("Свързване…", "Connecting…") to Color(0xFFFBBF24)
        bike.link == BikeState.Link.SEARCHING -> tr("Включи велосипеда", "Turn on the bike") to Color(0xFFFBBF24)
        bike.link == BikeState.Link.IDLE -> tr("Велосипедът се търси…", "Looking for the bike…") to muted
        bike.link == BikeState.Link.BLUETOOTH_OFF -> tr("Bluetooth е изключен", "Bluetooth is off") to Color(0xFFF87171)
        else -> tr("Няма връзка с велосипеда", "No link with the bike") to Color(0xFFF87171)
    }
    Pill(Icons.Rounded.ElectricBike, text, color, onClick)
}

@Composable
private fun HrPill(name: String, hr: HeartRateState) {
    val text = when (hr.connection) {
        HeartRateState.Connection.CONNECTED -> hr.bpm?.let { tr("$it уд/мин", "$it bpm") } ?: name
        else -> tr("$name · при старт", "$name · at the start")
    }
    Pill(Icons.Rounded.Favorite, text, Color(0xFFFF4D6D)) {}
}

@Composable
private fun Pill(icon: ImageVector, text: String, color: Color, onClick: () -> Unit) {
    // Bright letters on a dark screen; on a light one they have to be darker to be read.
    val ink = if (LocalRitam.current.dark) color else lerp(color, Color.Black, 0.42f)
    Row(
        Modifier
            .clip(RoundedCornerShape(50))
            .background(color.copy(alpha = 0.14f))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, tint = ink, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(6.dp))
        FitText(text, MaterialTheme.typography.labelMedium, ink)
    }
}
