package bg.evolution.ritam.ui.update

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.heightIn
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import bg.evolution.ritam.core.isEnglish
import bg.evolution.ritam.core.tr
import bg.evolution.ritam.core.typeset
import bg.evolution.ritam.ui.onboarding.BeatingLogo
import bg.evolution.ritam.ui.theme.Accent
import bg.evolution.ritam.ui.theme.FreeAccent
import bg.evolution.ritam.ui.theme.LocalRitam
import bg.evolution.ritam.update.ReleaseInfo
import bg.evolution.ritam.update.UpdateManager
import bg.evolution.ritam.update.UpdateState

/** The release an update state is about, if any. */
fun UpdateState.release(): ReleaseInfo? = when (this) {
    is UpdateState.Downloading -> release
    is UpdateState.ReadyToInstall -> release
    is UpdateState.Installing -> release
    is UpdateState.Failed -> release
    else -> null
}

/**
 * Shown over the app when a new version has been downloaded: what is new and one button that
 * installs it. It stays open through the install, so it can say what Android is waiting for.
 */
@Composable
fun UpdateSheet(
    state: UpdateState,
    currentVersion: String,
    onUpdate: () -> Unit,
    onLater: () -> Unit,
    onAllowInstalls: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val release = state.release() ?: return
    val c = LocalRitam.current
    val haptic = LocalHapticFeedback.current
    val accent = FreeAccent
    // The notes are written in Bulgarian; in English the screen only names the version.
    val points = remember(release.notes) { if (isEnglish) emptyList() else UpdateManager.highlights(release.notes) }
    BackHandler(onBack = onLater)

    Box(
        modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.6f))
            .clickable(remember { MutableInteractionSource() }, indication = null, onClick = onLater),
        contentAlignment = Alignment.BottomCenter,
    ) {
        Column(
            Modifier
                .widthIn(max = 520.dp)
                .fillMaxWidth()
                .padding(10.dp)
                .navigationBarsPadding()
                .clip(RoundedCornerShape(30.dp))
                .background(if (c.dark) Color(0xFF14161C) else Color.White)
                .border(1.dp, c.cardBorder, RoundedCornerShape(30.dp))
                // Taps on the sheet itself stay on it.
                .clickable(remember { MutableInteractionSource() }, indication = null) {}
                .padding(horizontal = 22.dp, vertical = 22.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(64.dp), contentAlignment = Alignment.Center) { BeatingLogo(50.dp) }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(tr("Нова версия ${release.version}", "New version ${release.version}"), style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold), color = c.text)
                    Text(tr("Имаш $currentVersion", "You have $currentVersion"), style = MaterialTheme.typography.bodyMedium, color = c.muted)
                }
            }

            if (points.isNotEmpty()) {
                Spacer(Modifier.height(18.dp))
                Text(tr("Какво ново", "What’s new"), style = MaterialTheme.typography.labelLarge, color = c.muted)
                Spacer(Modifier.height(10.dp))
                // On a small screen or with large letters the news scrolls, and the buttons stay in sight.
                Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    points.forEach { (title, text) ->
                        Row {
                            Box(Modifier.padding(top = 7.dp).size(7.dp).clip(CircleShape).background(Brush.linearGradient(listOf(accent.main, accent.deep))))
                            Spacer(Modifier.width(10.dp))
                            Column {
                                if (title != null) Text(typeset(title), style = MaterialTheme.typography.titleSmall, color = c.text)
                                if (text.isNotBlank()) Text(typeset(text), style = MaterialTheme.typography.bodySmall, color = c.muted)
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(20.dp))
            AnimatedContent(
                targetState = state,
                contentKey = { it::class },
                transitionSpec = { fadeIn() togetherWith fadeOut() },
                label = "updateAction",
            ) { s ->
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
                    when (s) {
                        is UpdateState.Downloading -> {
                            LinearProgressIndicator(
                                progress = { s.progress },
                                color = accent.main,
                                trackColor = c.faint.copy(alpha = 0.25f),
                                modifier = Modifier.fillMaxWidth().height(6.dp).clip(CircleShape),
                            )
                            Spacer(Modifier.height(10.dp))
                            Note(tr("Изтегля се… ${(s.progress * 100).toInt()}%", "Downloading… ${(s.progress * 100).toInt()}%"))
                        }
                        is UpdateState.Installing -> {
                            BusyButton(tr("Инсталира се…", "Installing…"), accent)
                            Spacer(Modifier.height(10.dp))
                            Note(tr("Потвърди в прозореца на Android. Приложението ще се затвори и ще се обнови.", "Confirm in Android’s window. The app will close and update."))
                        }
                        is UpdateState.Failed -> if (s.reason == UpdateState.Reason.PERMISSION) {
                            Note(tr(
                                "Първия път Android иска разрешение: включи „Разрешаване от този източник“ за Ритъм и се върни тук. Обновяването продължава само.",
                                "The first time, Android asks for permission: turn on “Allow from this source” for Ritam and come back. The update carries on by itself.",
                            ))
                            Spacer(Modifier.height(12.dp))
                            MainButton(tr("Отвори настройката", "Open the setting"), accent) { haptic.performHapticFeedback(HapticFeedbackType.VirtualKey); onAllowInstalls() }
                        } else {
                            Note(tr("Инсталирането не успя.", "The install didn’t work."))
                            Spacer(Modifier.height(12.dp))
                            MainButton(tr("Опитай пак", "Try again"), accent) { haptic.performHapticFeedback(HapticFeedbackType.VirtualKey); onUpdate() }
                        }
                        else -> {
                            MainButton(tr("Обнови сега", "Update now"), accent) { haptic.performHapticFeedback(HapticFeedbackType.VirtualKey); onUpdate() }
                            Spacer(Modifier.height(10.dp))
                            Note(tr("Тренировките и настройките остават.", "Your workouts and settings stay."))
                        }
                    }
                }
            }
            Spacer(Modifier.height(6.dp))
            Text(
                tr("По-късно", "Later"),
                style = MaterialTheme.typography.labelLarge,
                color = c.muted,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(50)).clickable(onClick = onLater).padding(vertical = 12.dp),
            )
        }
    }
}

@Composable
private fun Note(text: String) {
    Text(text, style = MaterialTheme.typography.bodySmall, color = LocalRitam.current.muted, textAlign = TextAlign.Center)
}

@Composable
private fun MainButton(label: String, accent: Accent, onClick: () -> Unit) {
    ButtonShape(accent, Modifier.clickable(onClick = onClick)) {
        Text(label, style = MaterialTheme.typography.titleSmall, color = Color.White)
    }
}

/** The button while Android installs: no action, a spinner and what is happening. */
@Composable
private fun BusyButton(label: String, accent: Accent) {
    ButtonShape(accent, Modifier) {
        CircularProgressIndicator(color = Color.White, strokeWidth = 2.5.dp, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(10.dp))
        Text(label, style = MaterialTheme.typography.titleSmall, color = Color.White)
    }
}

@Composable
private fun ButtonShape(accent: Accent, modifier: Modifier, content: @Composable () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 54.dp)
            .clip(RoundedCornerShape(50))
            .background(Brush.horizontalGradient(listOf(accent.main, accent.deep)))
            .then(modifier),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) { content() }
}
