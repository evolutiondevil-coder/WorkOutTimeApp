package bg.evolution.ritam.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.TextButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import bg.evolution.ritam.core.I18n
import bg.evolution.ritam.core.VoicePreset
import bg.evolution.ritam.core.tr
import bg.evolution.ritam.voice.piper.DimitarModel
import bg.evolution.ritam.ui.theme.LocalRitam
import kotlin.math.PI
import kotlin.math.sin

/** The colours of a voice's avatar: warm for the women, cool for the men. */
fun voiceColors(v: VoicePreset): Pair<Color, Color> = when (v) {
    VoicePreset.MARIA -> Color(0xFFFF6A88) to Color(0xFFE8265E)
    VoicePreset.ELENA -> Color(0xFFFFB25B) to Color(0xFFFF5E3A)
    VoicePreset.PETAR -> Color(0xFF5BC8FF) to Color(0xFF3B6CFF)
    VoicePreset.GEORGI -> Color(0xFF9B8CFF) to Color(0xFF4F46E5)
    VoicePreset.DIMITAR -> Color(0xFF5BC8FF) to Color(0xFF3B6CFF)
}

/**
 * The voices of the app's language as cards, two to a row. Tapping a card picks the voice and lets
 * it speak; the card that is speaking shows a moving sound wave.
 *
 * Dimitar is downloaded the first time he is tapped (after asking); his card shows how far the
 * download is.
 */
@Composable
fun VoicePicker(
    selected: VoicePreset,
    speaking: VoicePreset?,
    onPick: (VoicePreset) -> Unit,
    modifier: Modifier = Modifier,
    dimitar: DimitarModel.State = DimitarModel.State.Ready,
    onDownloadDimitar: () -> Unit = {},
) {
    val lang = I18n.lang
    val current = selected.inLang(lang)
    var ask by remember { mutableStateOf(false) }
    BoxWithConstraints(modifier) {
        // On narrow phones the cards get smaller avatars so the descriptions still fit.
        val compact = maxWidth < 320.dp
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            VoicePreset.choices(lang).chunked(2).forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    row.forEach { v ->
                        val download = if (v == VoicePreset.DIMITAR && dimitar != DimitarModel.State.Ready) dimitar else null
                        VoiceCard(v, v == current && download == null, v == speaking?.inLang(lang), compact, download, Modifier.weight(1f)) {
                            when (download) {
                                null -> onPick(v)
                                is DimitarModel.State.Downloading -> Unit
                                is DimitarModel.State.Failed -> if (download.reason != DimitarModel.Reason.LOAD) onDownloadDimitar()
                                else -> ask = true
                            }
                        }
                    }
                }
            }
        }
    }
    if (ask) {
        AlertDialog(
            onDismissRequest = { ask = false },
            title = { Text(tr("Гласът Димитър", "The Dimitar voice")) },
            text = {
                Text(tr(
                    "Истински мъжки глас, който работи на телефона, и без интернет. Изтегля се веднъж: ${DimitarModel.SIZE_MB} MB, най-добре през Wi-Fi.",
                    "A real man’s voice that runs on the phone, even offline. It is downloaded once: ${DimitarModel.SIZE_MB} MB, best over Wi-Fi.",
                ))
            },
            confirmButton = { TextButton(onClick = { ask = false; onDownloadDimitar() }) { Text(tr("Изтегли", "Download")) } },
            dismissButton = { TextButton(onClick = { ask = false }) { Text(tr("Не сега", "Not now")) } },
        )
    }
}

/** What Dimitar's card says while he isn't on the phone. */
private fun downloadLabel(state: DimitarModel.State): String = when (state) {
    is DimitarModel.State.Downloading -> tr("Изтегля се… ${(state.progress * 100).toInt()}%", "Downloading… ${(state.progress * 100).toInt()}%")
    is DimitarModel.State.Failed -> when (state.reason) {
        DimitarModel.Reason.SPACE -> tr("Няма място. Нужни са 80 MB", "No room. 80 MB needed")
        DimitarModel.Reason.LOAD -> tr("Не върви на този телефон", "Doesn’t run on this phone")
        else -> tr("Не се изтегли. Опитай пак", "Download failed. Try again")
    }
    else -> tr("Изтегли · ${DimitarModel.SIZE_MB} MB", "Download · ${DimitarModel.SIZE_MB} MB")
}

@Composable
private fun VoiceCard(voice: VoicePreset, selected: Boolean, speaking: Boolean, compact: Boolean, download: DimitarModel.State?, modifier: Modifier, onClick: () -> Unit) {
    val c = LocalRitam.current
    val haptic = LocalHapticFeedback.current
    val (light, deep) = voiceColors(voice)
    val shape = RoundedCornerShape(20.dp)
    val border by animateColorAsState(if (selected) light else c.cardBorder, tween(250), label = "voiceBorder")
    val glow by animateFloatAsState(if (selected) 1f else 0f, tween(300), label = "voiceGlow")
    val scale by animateFloatAsState(if (selected) 1f else 0.97f, spring(dampingRatio = 0.6f, stiffness = Spring.StiffnessMediumLow), label = "voiceScale")
    Row(
        modifier
            .scale(scale)
            .clip(shape)
            .background(c.text.copy(alpha = if (c.dark) 0.05f else 0.035f))
            .background(Brush.linearGradient(listOf(light.copy(alpha = 0.22f * glow), deep.copy(alpha = 0.05f * glow))))
            .border(if (selected) 1.5.dp else 1.dp, border, shape)
            .clickable {
                haptic.performHapticFeedback(HapticFeedbackType.SegmentTick)
                onClick()
            }
            .padding(horizontal = if (compact) 10.dp else 12.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(if (compact) 32.dp else 38.dp).clip(CircleShape).background(Brush.linearGradient(listOf(light, deep))),
            contentAlignment = Alignment.Center,
        ) {
            AnimatedContent(speaking, transitionSpec = { (fadeIn() + scaleIn(initialScale = 0.6f)) togetherWith (fadeOut() + scaleOut(targetScale = 0.6f)) }, label = "voiceAvatar") { on ->
                if (on) SoundWave(Color.White, Modifier.size(20.dp))
                else Text(voice.title.take(1), color = Color.White, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold, fontSize = 18.sp))
            }
        }
        Spacer(Modifier.width(if (compact) 8.dp else 10.dp))
        Column(Modifier.weight(1f)) {
            Text(voice.title, style = MaterialTheme.typography.titleSmall, color = c.text, maxLines = 1)
            Text(
                if (download != null) downloadLabel(download) else voice.description,
                style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp),
                color = if (download is DimitarModel.State.Failed) Color(0xFFFFB25B) else c.muted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (download is DimitarModel.State.Downloading) {
                Spacer(Modifier.height(6.dp))
                LinearProgressIndicator(
                    progress = { download.progress },
                    color = light,
                    trackColor = c.text.copy(alpha = 0.1f),
                    gapSize = 0.dp,
                    drawStopIndicator = {},
                    modifier = Modifier.fillMaxWidth().height(4.dp).clip(CircleShape),
                )
            }
        }
        if (download != null && download !is DimitarModel.State.Downloading && !compact) {
            Icon(Icons.Rounded.Download, null, tint = light, modifier = Modifier.size(18.dp))
        }
        if (selected && !speaking && !compact) Icon(Icons.AutoMirrored.Rounded.VolumeUp, null, tint = light, modifier = Modifier.size(18.dp))
    }
}

/** Five bars bouncing like a voice meter. */
@Composable
fun SoundWave(color: Color, modifier: Modifier = Modifier) {
    val time by rememberTicker()
    Canvas(modifier) {
        val n = 5
        val gap = size.width / (n * 2f - 1f)
        for (i in 0 until n) {
            val phase = time / 1000.0 * 2 * PI * 1.6 + i * 1.1
            val h = size.height * (0.3f + 0.7f * (0.5f + 0.5f * sin(phase).toFloat()) * (if (i == 2) 1f else 0.8f))
            drawRoundRect(color, Offset(i * gap * 2f, (size.height - h) / 2f), Size(gap, h), CornerRadius(gap / 2f))
        }
    }
}

/** A small round "listen" button. */
@Composable
fun ListenButton(light: Color, deep: Color, description: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Box(
        modifier.size(46.dp).clip(CircleShape).background(Brush.linearGradient(listOf(light, deep))).clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Icon(Icons.AutoMirrored.Rounded.VolumeUp, description, tint = Color.White) }
}
