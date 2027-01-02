package bg.evolution.ritam.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import bg.evolution.ritam.core.Body
import bg.evolution.ritam.core.Sex
import bg.evolution.ritam.core.tr
import bg.evolution.ritam.ui.components.FitText
import bg.evolution.ritam.ui.components.Segmented
import bg.evolution.ritam.ui.theme.Accent
import bg.evolution.ritam.ui.theme.LocalRitam
import bg.evolution.ritam.ui.theme.NumberStyle
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** What the calories and the heart rate zones go by: weight, age, height and sex, each of them optional. */
@Composable
fun ProfileRows(b: Body, accent: Accent, onChange: (Body) -> Unit) {
    NumberRow(tr("Тегло", "Weight"), if (b.weightKg > 0) tr("${b.weightKg} кг", "${b.weightKg} kg") else "—") { onChange(b.copy(weightKg = step(b.weightKg, it, 70, 30..250))) }
    NumberRow(tr("Години", "Age"), if (b.age > 0) "${b.age}" else "—") { onChange(b.copy(age = step(b.age, it, 30, 10..100))) }
    NumberRow(tr("Ръст", "Height"), if (b.heightCm > 0) tr("${b.heightCm} см", "${b.heightCm} cm") else "—") { onChange(b.copy(heightCm = step(b.heightCm, it, 170, 120..220))) }
    Spacer(Modifier.height(8.dp))
    Segmented(listOf(tr("Не е казано", "Not told"), tr("Мъж", "Man"), tr("Жена", "Woman")), b.sex?.let { it.ordinal + 1 } ?: 0, { onChange(b.copy(sex = Sex.entries.getOrNull(it - 1))) }, accent)
}

/** One more or less, from [first] when nothing was told yet; under the least it is untold again. */
internal fun step(value: Int, by: Int, first: Int, range: IntRange): Int = when {
    value == 0 -> first
    value + by < range.first -> 0
    else -> (value + by).coerceAtMost(range.last)
}

@Composable
private fun NumberRow(title: String, value: String, onStep: (Int) -> Unit) {
    val c = LocalRitam.current
    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title, style = MaterialTheme.typography.bodyLarge, color = c.text, modifier = Modifier.weight(1f))
        StepButton(Icons.Rounded.Remove, title + tr(": по-малко", ": less")) { onStep(-1) }
        FitText(value, NumberStyle.copy(fontSize = 24.sp), c.text, Modifier.width(84.dp), textAlign = TextAlign.Center)
        StepButton(Icons.Rounded.Add, title + tr(": повече", ": more")) { onStep(1) }
    }
}

/** A step at a tap, and one after the other while it is held. */
@Composable
private fun StepButton(icon: ImageVector, label: String, onStep: () -> Unit) {
    val c = LocalRitam.current
    val now by rememberUpdatedState(onStep)
    val scope = rememberCoroutineScope()
    Box(
        Modifier
            .size(44.dp)
            .clip(CircleShape)
            .background(c.text.copy(alpha = 0.08f))
            .semantics {
                role = Role.Button
                contentDescription = label
                onClick { now(); true }
            }
            .pointerInput(Unit) {
                awaitEachGesture {
                    awaitFirstDown()
                    var held = false
                    val job = scope.launch {
                        delay(450)
                        held = true
                        while (true) { now(); delay(90) }
                    }
                    val up = waitForUpOrCancellation()
                    job.cancel()
                    if (up != null && !held) { up.consume(); now() }
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, null, tint = c.text, modifier = Modifier.size(20.dp))
    }
}
