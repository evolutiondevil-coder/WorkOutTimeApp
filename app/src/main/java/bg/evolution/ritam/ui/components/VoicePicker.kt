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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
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
import bg.evolution.ritam.ui.theme.LocalRitam
import kotlin.math.PI
import kotlin.math.sin

/** The colours of a voice's avatar: warm for the women, cool for the men. */
fun voiceColors(v: VoicePreset): Pair<Color, Color> = when (v) {
    VoicePreset.IVA, VoicePreset.MARIA -> Color(0xFFFF6A88) to Color(0xFFE8265E)
    VoicePreset.RAYA, VoicePreset.ELENA -> Color(0xFFFFB25B) to Color(0xFFFF5E3A)
    VoicePreset.VIKTORIA -> Color(0xFFF58BE0) to Color(0xFFB832C8)
    VoicePreset.KALOYAN, VoicePreset.PETAR -> Color(0xFF5BC8FF) to Color(0xFF3B6CFF)
    VoicePreset.BORIS, VoicePreset.GEORGI -> Color(0xFF9B8CFF) to Color(0xFF4F46E5)
    VoicePreset.MARTIN -> Color(0xFF4ADEC4) to Color(0xFF0E8F8A)
}

/**
 * The voices of the app's language as cards, a woman and a man to a row. Tapping a card picks the
 * voice and lets it speak; the card that is speaking shows a moving sound wave. Without a
 * [selected] voice no card is lit.
 */
@Composable
fun VoicePicker(
    selected: VoicePreset?,
    speaking: VoicePreset?,
    onPick: (VoicePreset) -> Unit,
    modifier: Modifier = Modifier,
) {
    val lang = I18n.lang
    val current = selected?.inLang(lang)
    BoxWithConstraints(modifier) {
        // On narrow phones the cards get smaller avatars so the descriptions still fit.
        val compact = maxWidth < 320.dp
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            VoicePreset.choices(lang).chunked(2).forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    row.forEach { v ->
                        VoiceCard(v, v == current, v == speaking?.inLang(lang), compact, Modifier.weight(1f)) { onPick(v) }
                    }
                }
            }
        }
    }
}

@Composable
private fun VoiceCard(voice: VoicePreset, selected: Boolean, speaking: Boolean, compact: Boolean, modifier: Modifier, onClick: () -> Unit) {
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
                voice.description,
                style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp),
                color = c.muted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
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
