package bg.evolution.ritam.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import bg.evolution.ritam.core.Fmt
import bg.evolution.ritam.core.tr
import bg.evolution.ritam.data.RideMode
import bg.evolution.ritam.ui.theme.BikeAccent
import bg.evolution.ritam.ui.theme.LocalRitam
import bg.evolution.ritam.ui.theme.NumberStyle

/** A bike's mode the way the bike calls it (see [bg.evolution.ritam.sensors.BikeData.modeName]). */
fun modeTitle(name: String): String = when {
    name.isEmpty() -> tr("Изключен", "Off")
    name.startsWith("#") -> tr("Режим ", "Mode ") + name.drop(1)
    else -> name
}

/** The colours the bike's own display uses for the modes. */
@Composable
fun modeColor(name: String): Color {
    val n = name.uppercase()
    return when {
        n.isEmpty() -> LocalRitam.current.faint
        "ECO" in n -> Color(0xFF78BE20)
        "TOUR" in n -> Color(0xFF00A5D8)
        "MTB" in n -> Color(0xFF9E5BEF)
        "TURBO" in n || "RACE" in n -> Color(0xFFF0364B)
        "SPORT" in n -> Color(0xFFF5A623)
        "AUTO" in n -> Color(0xFF14B8A6)
        else -> listOf(0xFF78BE20, 0xFF00A5D8, 0xFF9E5BEF, 0xFFF0364B, 0xFFF5A623)[(n.last().code - '1'.code).mod(5)].let(::Color)
    }
}

private val MotorColor = Color(0xFF38BDF8)

/** One bar in parts as wide as their share. */
@Composable
private fun Parts(parts: List<Pair<Float, Color>>, height: Dp) {
    Row(Modifier.fillMaxWidth().height(height).clip(RoundedCornerShape(50)), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
        parts.forEach { (share, color) -> if (share > 0f) Box(Modifier.weight(share).fillMaxHeight().background(color)) }
    }
}

/** How much of the work is the rider's, with the watts of both when they are given. */
@Composable
fun ShareBar(rider: Int, modifier: Modifier = Modifier, riderW: Int? = null, motorW: Int? = null) {
    val c = LocalRitam.current
    val mine = BikeAccent.ink(c.dark)
    Column(modifier) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Share(tr("Ти", "You"), rider, riderW, mine, Alignment.Start, Modifier.weight(1f))
            Share(tr("Моторът", "Motor"), 100 - rider, motorW, if (c.dark) MotorColor else Color(0xFF0277A8), Alignment.End, Modifier.weight(1f))
        }
        Spacer(Modifier.height(6.dp))
        Parts(listOf(rider / 100f to BikeAccent.main, 1 - rider / 100f to MotorColor), 10.dp)
    }
}

@Composable
private fun Share(who: String, percent: Int, watts: Int?, color: Color, side: Alignment.Horizontal, modifier: Modifier) {
    val c = LocalRitam.current
    Column(modifier, horizontalAlignment = side) {
        FitText(if (watts == null) who else "$who · $watts " + tr("вата", "W"), MaterialTheme.typography.labelSmall, c.muted)
        NumberWithUnit("$percent", "%", NumberStyle.copy(fontSize = 27.sp, lineHeight = 30.sp), color, MaterialTheme.typography.labelSmall, c.muted)
    }
}

/** How far it went in each mode: one bar and what its colours mean. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ModesBar(modes: List<RideMode>, modifier: Modifier = Modifier) {
    val c = LocalRitam.current
    val all = modes.sumOf { it.metres }
    if (all <= 0) return
    Column(modifier) {
        Parts(modes.map { (it.metres / all).toFloat() to modeColor(it.name) }, 8.dp)
        Spacer(Modifier.height(6.dp))
        FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            modes.forEach {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(8.dp).clip(CircleShape).background(modeColor(it.name)))
                    Spacer(Modifier.width(5.dp))
                    Text(modeTitle(it.name) + " " + Fmt.km(it.metres, 1) + " " + Fmt.unitKm, style = MaterialTheme.typography.labelSmall, color = c.muted, maxLines = 1, softWrap = false)
                }
            }
        }
    }
}

/** The same line by line, with the time, the share of the way and the calories where they are known, for the journal. */
@Composable
fun ModesList(modes: List<RideMode>, kcal: List<Int?> = emptyList()) {
    val c = LocalRitam.current
    val all = modes.sumOf { it.metres }
    if (all <= 0) return
    Parts(modes.map { (it.metres / all).toFloat() to modeColor(it.name) }, 10.dp)
    Spacer(Modifier.height(8.dp))
    modes.forEachIndexed { i, it ->
        Row(Modifier.fillMaxWidth().padding(vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(10.dp).clip(CircleShape).background(modeColor(it.name)))
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                FitText(modeTitle(it.name), MaterialTheme.typography.bodyLarge, c.text)
                Text("${Math.round(it.metres * 100 / all)}% · " + Fmt.durationShort(it.ms) + (kcal.getOrNull(i)?.let { k -> " · " + Fmt.int(k) + " " + tr("ккал", "kcal") } ?: ""), style = MaterialTheme.typography.bodySmall, color = c.muted)
            }
            Spacer(Modifier.width(8.dp))
            LimitedLetters(1.2f) { NumberWithUnit(Fmt.km(it.metres, 1), Fmt.unitKm, NumberStyle.copy(fontSize = 26.sp, lineHeight = 28.sp), c.text, MaterialTheme.typography.labelSmall, c.muted) }
        }
    }
}
