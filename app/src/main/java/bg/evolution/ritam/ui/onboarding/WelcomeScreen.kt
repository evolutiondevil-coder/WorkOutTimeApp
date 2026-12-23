package bg.evolution.ritam.ui.onboarding

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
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
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Flag
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.automirrored.rounded.DirectionsRun
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import bg.evolution.ritam.AppGraph
import bg.evolution.ritam.core.AppLanguage
import bg.evolution.ritam.core.I18n
import bg.evolution.ritam.core.Lang
import bg.evolution.ritam.core.Phrases
import bg.evolution.ritam.core.tr
import bg.evolution.ritam.ui.brand.LogoPainter
import bg.evolution.ritam.ui.brand.LogoState
import bg.evolution.ritam.ui.components.AuroraBackground
import bg.evolution.ritam.ui.components.rememberLivingClock
import bg.evolution.ritam.ui.components.wakes
import bg.evolution.ritam.ui.components.GlassCard
import bg.evolution.ritam.ui.components.Segmented
import bg.evolution.ritam.ui.components.VoicePicker
import bg.evolution.ritam.ui.components.rememberTicker
import bg.evolution.ritam.ui.theme.FreeAccent
import bg.evolution.ritam.ui.theme.LocalRitam
import bg.evolution.ritam.ui.theme.RopeAccent
import bg.evolution.ritam.ui.theme.RunAccent
import bg.evolution.ritam.ui.theme.WalkAccent
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.sin

private const val PAGES = 4

/**
 * The first thing a new user sees after the launch animation: who Ritam is (and in which
 * language), the voices, how a workout goes, and what the phone will ask for. Then the tour of
 * the home screen starts.
 */
@Composable
fun WelcomeScreen(graph: AppGraph, onDone: () -> Unit, startPage: Int = 0, startOffset: Float = 0f) {
    val pager = rememberPagerState(initialPage = startPage, initialPageOffsetFraction = startOffset) { PAGES }
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current
    val accent = when (pager.currentPage) {
        0 -> RunAccent
        1 -> RopeAccent
        2 -> WalkAccent
        else -> FreeAccent
    }
    BackHandler(pager.currentPage > 0) { scope.launch { pager.animateScrollToPage(pager.currentPage - 1) } }

    val light = rememberLivingClock(pager.currentPage)
    Box(Modifier.fillMaxSize().wakes(light)) {
        AuroraBackground(accent, intensity = 1.1f, clock = light)
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
            Row(Modifier.fillMaxWidth().height(52.dp).padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Spacer(Modifier.weight(1f))
                if (pager.currentPage < PAGES - 1) {
                    Text(
                        tr("Пропусни", "Skip"),
                        style = MaterialTheme.typography.labelLarge,
                        color = LocalRitam.current.muted,
                        modifier = Modifier.clip(RoundedCornerShape(50)).clickable(onClick = onDone).padding(horizontal = 14.dp, vertical = 8.dp),
                    )
                }
            }
            HorizontalPager(pager, Modifier.weight(1f), beyondViewportPageCount = 1) { page ->
                Box(Modifier.fillMaxSize().pageMotion(pager, page)) {
                    when (page) {
                        0 -> HelloPage(graph, pager.currentPage == 0)
                        1 -> VoicesPage(graph)
                        2 -> HowPage(pager.currentPage == 2)
                        else -> PermissionsPage(pager.currentPage == 3)
                    }
                }
            }
            Row(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.weight(1f)) {
                    repeat(PAGES) { i ->
                        val w by animateDpAsState(if (i == pager.currentPage) 26.dp else 8.dp, spring(dampingRatio = 0.7f, stiffness = Spring.StiffnessMediumLow), label = "dot")
                        Box(Modifier.height(8.dp).width(w).clip(CircleShape).background(if (i == pager.currentPage) accent.main else LocalRitam.current.faint.copy(alpha = 0.45f)))
                    }
                }
                val last = pager.currentPage == PAGES - 1
                Box(
                    Modifier
                        .clip(RoundedCornerShape(50))
                        .background(Brush.horizontalGradient(listOf(accent.main, accent.deep)))
                        .clickable {
                            haptic.performHapticFeedback(HapticFeedbackType.VirtualKey)
                            if (last) onDone() else scope.launch { pager.animateScrollToPage(pager.currentPage + 1) }
                        }
                        .padding(horizontal = 24.dp, vertical = 14.dp),
                ) {
                    AnimatedContent(last, transitionSpec = { fadeIn(tween(200)) togetherWith fadeOut(tween(150)) }, label = "welcomeCta") { l ->
                        Text(
                            if (l) tr("Да започваме", "Let’s go") else tr("Напред", "Next"),
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold, fontSize = 16.sp),
                            color = accent.on,
                        )
                    }
                }
            }
        }
    }
}

/**
 * The swipe between pages: the page being left shrinks a little and drifts more slowly than the
 * finger, while the next one comes in the same way. A page is seen only while it is moving:
 * when the pager rests, the pages beside the current one are fully hidden.
 */
private fun Modifier.pageMotion(pager: PagerState, page: Int): Modifier = graphicsLayer {
    val offset = (pager.currentPage - page) + pager.currentPageOffsetFraction
    val a = abs(offset).coerceIn(0f, 1f)
    alpha = 1f - a
    val s = 1f - 0.08f * a
    scaleX = s
    scaleY = s
    translationX = offset * size.width * 0.25f
}

@Composable
private fun PageColumn(content: @Composable () -> Unit) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) { content() }
}

@Composable
private fun Headline(title: String, text: String) {
    val c = LocalRitam.current
    Text(title, style = MaterialTheme.typography.displaySmall.copy(fontSize = 34.sp, lineHeight = 40.sp), color = c.text, textAlign = TextAlign.Center)
    Spacer(Modifier.height(12.dp))
    Text(text, style = MaterialTheme.typography.bodyLarge, color = c.muted, textAlign = TextAlign.Center)
}

@Composable
private fun HelloPage(graph: AppGraph, active: Boolean) {
    val s by graph.settings.flow.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    PageColumn {
        Spacer(Modifier.height(12.dp))
        BeatingLogo(170.dp, active)
        Spacer(Modifier.height(28.dp))
        Headline(
            tr("Здравей!", "Hi there!"),
            tr(
                "Ритъм е твоят гласов треньор за бягане, ходене, въже и интервали. Следи времето и ти казва всичко на глас, без да гледаш телефона.",
                "Ritam is your voice coach for running, walking, jump rope and intervals. It keeps the time and tells you everything out loud, so you never have to look at your phone.",
            ),
        )
        Spacer(Modifier.height(28.dp))
        Text(tr("Език", "Language"), style = MaterialTheme.typography.labelMedium, color = LocalRitam.current.muted)
        Spacer(Modifier.height(8.dp))
        val selected = if (I18n.lang == Lang.EN) 1 else 0
        Segmented(
            listOf("Български", "English"),
            selected,
            { i -> scope.launch { graph.settings.setLanguage(if (i == 1) AppLanguage.EN else AppLanguage.BG) } },
            RunAccent,
            Modifier.width(280.dp),
        )
        if (s.language == AppLanguage.AUTO) {
            Spacer(Modifier.height(6.dp))
            Text(tr("Избран е езикът на телефона.", "Chosen from your phone’s language."), style = MaterialTheme.typography.bodySmall, color = LocalRitam.current.faint)
        }
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun VoicesPage(graph: AppGraph) {
    val s by graph.settings.flow.collectAsStateWithLifecycle()
    val voice by graph.voice.state.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    PageColumn {
        Spacer(Modifier.height(12.dp))
        VoiceOrb(voice.speakingVoice != null, Modifier.size(150.dp))
        Spacer(Modifier.height(24.dp))
        Headline(
            tr("Избери глас", "Choose a voice"),
            tr("Две жени и един мъж. Докосни глас, за да го чуеш. Можеш да го смениш по всяко време.", "Two women and two men. Tap a voice to hear it. You can change it any time."),
        )
        Spacer(Modifier.height(22.dp))
        val dimitarState by graph.dimitar.state.collectAsStateWithLifecycle()
        VoicePicker(
            selected = s.voice,
            speaking = voice.speakingVoice,
            onPick = { v ->
                scope.launch { graph.settings.setVoice(v) }
                graph.voice.preview(Phrases.TEST, v)
            },
            dimitar = dimitarState,
            onDownloadDimitar = { graph.downloadDimitar() },
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(24.dp))
    }
}

private class Step(val icon: ImageVector, val color: Color, val title: String, val text: String)

@Composable
private fun HowPage(active: Boolean) {
    val steps = listOf(
        Step(Icons.Rounded.Bolt, RunAccent.main, tr("Избираш тренировка", "Pick a workout"), tr("Бягане, ходене, въже или хронометър; свободно или на интервали.", "Run, walk, jump rope or stopwatch; free or in intervals.")),
        Step(Icons.Rounded.Timer, WalkAccent.main, tr("Натискаш „Старт“", "Tap “Start”"), tr("След 3, 2, 1 часовникът тръгва.", "After 3, 2, 1 the clock is running.")),
        Step(Icons.AutoMirrored.Rounded.VolumeUp, RopeAccent.main, tr("Слушаш", "Listen"), tr("Гласът казва времето, разстоянието, темпото и кога да смениш интервала.", "The voice tells you the time, distance, pace and when the interval changes.")),
        Step(Icons.Rounded.Lock, FreeAccent.main, tr("Заключваш телефона", "Lock the phone"), tr("Всичко продължава; паузата и обиколката са и в известието.", "Everything keeps going; pause and lap are in the notification too.")),
        Step(Icons.Rounded.Flag, Color(0xFFFF4D6D), tr("Задържаш бутона за край", "Hold to finish"), tr("Тренировката се запазва в Дневника с карта и отсечки.", "The workout is saved in the Journal with a map and splits.")),
    )
    PageColumn {
        Spacer(Modifier.height(12.dp))
        Headline(tr("Как работи", "How it works"), tr("Пет стъпки от джоба до дневника.", "Five steps from your pocket to your journal."))
        Spacer(Modifier.height(22.dp))
        steps.forEachIndexed { i, step -> StepRow(step, i, active) }
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun StepRow(step: Step, index: Int, active: Boolean) {
    val c = LocalRitam.current
    val appear = remember { Animatable(0f) }
    LaunchedEffect(active) {
        if (active) appear.animateTo(1f, tween(480, delayMillis = 90 * index, easing = FastOutSlowInEasing))
    }
    Row(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp)
            .graphicsLayer { alpha = appear.value; translationY = (1f - appear.value) * 40f },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(48.dp).clip(RoundedCornerShape(16.dp)).background(step.color.copy(alpha = 0.16f)), contentAlignment = Alignment.Center) {
            Icon(step.icon, null, tint = step.color, modifier = Modifier.size(26.dp))
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(step.title, style = MaterialTheme.typography.titleSmall, color = c.text)
            Text(step.text, style = MaterialTheme.typography.bodySmall, color = c.muted)
        }
    }
}

@Composable
private fun PermissionsPage(active: Boolean) {
    val c = LocalRitam.current
    val items = listOf(
        Step(Icons.Rounded.LocationOn, RunAccent.main, tr("Местоположение", "Location"), tr("За разстоянието и маршрута при бягане и ходене.", "For distance and the route when you run or walk.")),
        Step(Icons.Rounded.Notifications, WalkAccent.main, tr("Известия", "Notifications"), tr("За часовника и бутоните при заключен екран.", "For the clock and buttons on the lock screen.")),
        Step(Icons.AutoMirrored.Rounded.DirectionsRun, RopeAccent.main, tr("Физическа активност", "Physical activity"), tr("За крачките и каденса.", "For steps and cadence.")),
        Step(Icons.Rounded.Favorite, Color(0xFFFF4D6D), tr("Bluetooth (по избор)", "Bluetooth (optional)"), tr("За пулсомер или часовник.", "For a heart rate strap or a watch.")),
    )
    PageColumn {
        Spacer(Modifier.height(12.dp))
        ShieldBadge(active)
        Spacer(Modifier.height(22.dp))
        Headline(
            tr("Какво ще попита телефонът", "What your phone will ask"),
            tr("Само при първия старт и само каквото е нужно за избраната тренировка.", "Only at your first start, and only what the chosen workout needs."),
        )
        Spacer(Modifier.height(20.dp))
        GlassCard(Modifier.fillMaxWidth()) {
            items.forEachIndexed { i, step -> StepRow(step, i, active) }
        }
        Spacer(Modifier.height(14.dp))
        Text(
            tr("Всичко остава на телефона ти. Ритъм няма сървър и не събира данни.", "Everything stays on your phone. Ritam has no server and collects no data."),
            style = MaterialTheme.typography.bodySmall, color = c.muted, textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(24.dp))
    }
}

/** The app's logo, beating gently, with light sweeping over the glass now and then. */
@Composable
fun BeatingLogo(size: Dp, active: Boolean = true) {
    val time by rememberTicker(active)
    Canvas(Modifier.size(size * 1.25f)) {
        val t = (time % 2_400L) / 2_400f
        // Lub-dub: two quick beats, then a rest.
        fun beat(at: Float) = exp(-((t - at) * 22f).let { it * it })
        val beat = beat(0.10f) + 0.6f * beat(0.22f)
        val shine = ((time % 4_800L) / 4_800f * 2f).coerceIn(0f, 1f)
        val side = size.toPx()
        val scale = 1f + 0.035f * beat
        val s = side * scale
        val rect = android.graphics.RectF(this.size.width / 2 - s / 2, this.size.height / 2 - s / 2, this.size.width / 2 + s / 2, this.size.height / 2 + s / 2)
        drawIntoCanvas { LogoPainter.drawTile(it.nativeCanvas, rect, LogoState(glow = 1f + 0.6f * beat, shine = if (shine < 1f) shine else 0f)) }
    }
}

/** A glowing orb that ripples while a voice is speaking. */
@Composable
private fun VoiceOrb(speaking: Boolean, modifier: Modifier) {
    val time by rememberTicker()
    val level = remember { Animatable(0f) }
    LaunchedEffect(speaking) { level.animateTo(if (speaking) 1f else 0f, tween(400)) }
    Canvas(modifier) {
        val t = time / 1000f
        val cx = size.width / 2
        val cy = size.height / 2
        val r = size.minDimension * 0.28f
        for (i in 0 until 3) {
            val p = ((t * 0.6f + i / 3f) % 1f)
            drawCircle(RopeAccent.main.copy(alpha = (0.35f + 0.35f * level.value) * (1f - p)), r * (1f + 0.75f * p), androidx.compose.ui.geometry.Offset(cx, cy), style = androidx.compose.ui.graphics.drawscope.Stroke(2.dp.toPx()))
        }
        drawCircle(Brush.radialGradient(listOf(RopeAccent.glow, RopeAccent.main, RopeAccent.deep), androidx.compose.ui.geometry.Offset(cx - r * 0.3f, cy - r * 0.3f), r * 1.6f), r, androidx.compose.ui.geometry.Offset(cx, cy))
        // A sound wave across the orb.
        val bars = 7
        val bw = r * 0.12f
        for (i in 0 until bars) {
            val x = cx + (i - bars / 2) * bw * 1.8f
            val wave = 0.25f + 0.75f * level.value * (0.5f + 0.5f * sin(t * 9f + i * 0.9f))
            val h = r * (0.25f + 0.75f * wave) * (1f - abs(i - bars / 2) * 0.12f)
            drawRoundRect(Color.White, androidx.compose.ui.geometry.Offset(x - bw / 2, cy - h / 2), androidx.compose.ui.geometry.Size(bw, h), androidx.compose.ui.geometry.CornerRadius(bw / 2))
        }
    }
}

@Composable
private fun ShieldBadge(active: Boolean) {
    val time by rememberTicker(active)
    Box(Modifier.size(120.dp), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val p = (time % 2_000L) / 2_000f
            drawCircle(FreeAccent.main.copy(alpha = 0.35f * (1f - p)), size.minDimension / 2 * (0.6f + 0.4f * p))
            drawCircle(Brush.linearGradient(listOf(FreeAccent.glow, FreeAccent.main, FreeAccent.deep)), size.minDimension * 0.3f)
        }
        Icon(Icons.Rounded.Shield, null, tint = Color.White, modifier = Modifier.size(40.dp))
    }
}
