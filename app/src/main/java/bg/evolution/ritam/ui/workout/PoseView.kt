package bg.evolution.ritam.ui.workout

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import bg.evolution.ritam.core.ActivityType
import bg.evolution.ritam.core.Fmt
import bg.evolution.ritam.core.Phase
import bg.evolution.ritam.core.PhaseKind
import bg.evolution.ritam.core.Side
import bg.evolution.ritam.core.tr
import bg.evolution.ritam.ui.components.Feet
import bg.evolution.ritam.ui.components.FeetPicture
import bg.evolution.ritam.ui.components.FitText
import bg.evolution.ritam.ui.components.LimitedLetters
import bg.evolution.ritam.ui.components.LivePoseFigure
import bg.evolution.ritam.ui.components.RollingClock
import bg.evolution.ritam.ui.components.WaveRing
import bg.evolution.ritam.ui.components.fixedSize
import bg.evolution.ritam.ui.theme.Accent
import bg.evolution.ritam.ui.theme.LocalRitam
import bg.evolution.ritam.ui.theme.NumberStyle
import bg.evolution.ritam.ui.theme.accentOf
import bg.evolution.ritam.workout.LiveWorkout
import bg.evolution.ritam.workout.WorkoutStatus

/** "Упражнение 2 от 4 · остават 3:12", under the figure. */
fun poseProgress(live: LiveWorkout, active: Long): String {
    val left = Fmt.countdown((live.totalMs - active).coerceAtLeast(0))
    val phase = live.currentPhase
    return when {
        phase == null -> posesText(live.rounds) + tr(" · общо $left", " · $left in all")
        phase.kind == PhaseKind.POSE_REST -> tr("Последно · остават $left", "Last one · $left left")
        else -> tr("Упражнение ${phase.round} от ${live.rounds} · остават $left", "Exercise ${phase.round} of ${live.rounds} · $left left")
    }
}

/** "1 упражнение", "4 упражнения". */
fun posesText(n: Int): String = if (n == 1) tr("1 упражнение", "1 exercise") else tr("$n упражнения", "$n exercises")

/** What is on: the pose and which leg, or the moment after the last one. */
internal fun poseTitle(phase: Phase): String = when {
    phase.kind == PhaseKind.POSE_REST -> tr("Усети тялото", "Feel your body")
    phase.side == Side.LEFT -> phase.pose?.title + tr(" · ляв", " · left")
    phase.side == Side.RIGHT -> phase.pose?.title + tr(" · десен", " · right")
    else -> phase.pose?.title.orEmpty()
}

/**
 * The bioenergetic exercises: a figure that does what the voice says, in a ring that fills with
 * the time, with the time left, how the feet stand and what to do under it.
 *
 * The figure, the ring and the digits read the clock only while drawing.
 */
@Composable
fun PoseView(live: LiveWorkout, ticker: State<Long>, accent: Accent, actions: WorkoutActions, modifier: Modifier = Modifier) {
    val bio = live.bio ?: return
    val c = LocalRitam.current
    val counting = live.status == WorkoutStatus.COUNTDOWN
    val phase = live.currentPhase?.takeIf { !counting && !live.programComplete }
    // Before the first pose begins, its name is already there.
    val shown = phase ?: live.phases.firstOrNull() ?: return
    val now by rememberUpdatedState(live)
    val into = { shown.let { p -> (now.activeMs(ticker.value) - p.startMs).coerceIn(0, p.durationMs) } }
    val holding = shown.kind == PhaseKind.POSE_HOLD
    val rewind = rememberRewind(live)

    BoxWithConstraints(modifier) {
        val low = maxHeight < 330.dp
        val tall = maxHeight >= 440.dp
        Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
            if (tall) Spacer(Modifier.height(12.dp))
            val state = when {
                counting -> tr("Начало", "Starting")
                live.ready -> resetLabel()
                live.status == WorkoutStatus.PAUSED -> tr("Пауза", "Paused")
                shown.kind == PhaseKind.POSE_READY -> tr("Приготви се", "Get ready")
                shown.kind == PhaseKind.POSE_REST -> tr("Край на серията", "End of the series")
                shown.pose?.moving == true -> tr("Движи се", "Keep moving")
                else -> tr("Остани така", "Stay like this")
            }
            AnimatedContent(state, transitionSpec = { fadeIn(tween(300)) togetherWith fadeOut(tween(200)) }, label = "poseState") {
                FitText(it.uppercase(), MaterialTheme.typography.labelMedium.copy(letterSpacing = 2.sp, fontWeight = FontWeight.ExtraBold), accent.ink(c.dark))
            }
            AnimatedContent(
                poseTitle(shown),
                transitionSpec = { (fadeIn(tween(350)) + slideInVertically(tween(400)) { it / 3 }) togetherWith (fadeOut(tween(200)) + slideOutVertically(tween(250)) { -it / 3 }) },
                label = "poseTitle",
            ) {
                LimitedLetters(1.2f) { FitText(it, if (low) MaterialTheme.typography.titleLarge else MaterialTheme.typography.headlineMedium, c.text, Modifier.padding(horizontal = 8.dp), textAlign = TextAlign.Center) }
            }

            BoxWithConstraints(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                val ring = minOf(maxWidth, maxHeight)
                Box(
                    Modifier.size(ring).then(
                        if (counting) Modifier.clip(CircleShape).clickable(remember { MutableInteractionSource() }, null, onClick = actions.skipCountdown) else Modifier,
                    ),
                    contentAlignment = Alignment.Center,
                ) {
                    WaveRing(
                        progress = { if (phase == null) (rewind.from?.ringProgress(0) ?: 0f) * rewind.left else (into().toFloat() / shown.durationMs).coerceIn(0f, 1f) },
                        time = { ticker.value },
                        alive = live.status == WorkoutStatus.RUNNING && holding,
                        accent = accent,
                        modifier = Modifier.fillMaxSize(),
                        stroke = if (ring < 230.dp) 8.dp else 10.dp,
                    )
                    LivePoseFigure(
                        bio, phase, accentOf(ActivityType.BIO), now = { ticker.value }, ms = into,
                        Modifier.size(ring * if (ring < 230.dp) 0.80f else 0.83f).semantics { contentDescription = poseTitle(shown) },
                    )
                }
            }

            LimitedLetters(1.15f) {
                val size = if (low) 44f else 60f
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.width(SIDE_ROOM).height(56.dp), contentAlignment = Alignment.Center) {
                        // Where the feet go, for as long as one stands on them.
                        AnimatedContent(shown.pose.takeIf { shown.kind != PhaseKind.POSE_REST } to shown.side, transitionSpec = { fadeIn(tween(400)) togetherWith fadeOut(tween(250)) }, label = "feet") { (pose, side) ->
                            val feet = pose?.let { Feet.of(it) }
                            if (pose != null && feet != null) Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                FeetPicture(pose, side, accentOf(ActivityType.BIO), Modifier.size(66.dp, 32.dp).semantics { contentDescription = tr("Стъпалата, гледани отгоре", "The feet, seen from above") })
                                FitText(tr("≈ ${feet.cm} см", "≈ ${feet.cm} cm"), MaterialTheme.typography.labelSmall, c.muted)
                            }
                        }
                    }
                    Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                        if (counting) {
                            val left by remember(live.countdownEndsAt) { derivedStateOf { ((live.countdownEndsAt - ticker.value + 999) / 1000).coerceAtLeast(1) } }
                            Text("$left", style = NumberStyle.copy(fontSize = fixedSize(size), lineHeight = fixedSize(size * 1.05f)), color = c.text)
                        } else {
                            val end by rememberUpdatedState(shown.endMs)
                            RollingClock(
                                ms = { (end - now.activeMs(ticker.value)).coerceAtLeast(0) },
                                style = NumberStyle.copy(fontSize = fixedSize(size), lineHeight = fixedSize(size * 1.05f)),
                                color = c.text, down = true, rolling = live.status != WorkoutStatus.PAUSED,
                            )
                        }
                    }
                    Box(Modifier.width(SIDE_ROOM).height(56.dp), contentAlignment = Alignment.Center) {
                        if (holding && phase != null) {
                            Box(
                                Modifier.heightIn(min = 44.dp).clip(CircleShape).background(c.text.copy(alpha = 0.09f)).clickable(onClick = actions.longer).padding(horizontal = 12.dp),
                                contentAlignment = Alignment.Center,
                            ) { FitText(tr("+30 с", "+30 s"), MaterialTheme.typography.labelLarge, c.text) }
                        }
                    }
                }
            }

            // What to do now, in words: also without the voice.
            val text by remember(live.phases, live.phaseIndex, live.status, counting) {
                derivedStateOf { if (counting) tr("Докосни фигурата, за да започнеш веднага.", "Tap the figure to start right away.") else bio.caption(shown, into()) }
            }
            // Often read from a few steps away: as large as there is room for.
            LimitedLetters(1.15f) {
                val letters = if (tall) MaterialTheme.typography.titleLarge.copy(fontSize = 20.sp, lineHeight = 26.sp) else MaterialTheme.typography.bodyLarge.copy(lineHeight = 22.sp)
                Box(Modifier.fillMaxWidth().height(if (tall) 62.dp else if (low) 40.dp else 52.dp), contentAlignment = Alignment.Center) {
                    AnimatedContent(
                        text,
                        transitionSpec = { (fadeIn(tween(300)) + slideInVertically { it / 4 }) togetherWith (fadeOut(tween(200)) + slideOutVertically { -it / 4 }) },
                        label = "poseCaption",
                    ) { FitText(it, letters.copy(fontWeight = FontWeight.Medium), c.text, Modifier.padding(horizontal = 6.dp), maxLines = 2, textAlign = TextAlign.Center) }
                }
            }
        }
    }
}

private val SIDE_ROOM = 76.dp
