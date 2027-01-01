package bg.evolution.ritam.ui.settings

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import bg.evolution.ritam.AppGraph
import bg.evolution.ritam.core.tr
import bg.evolution.ritam.ui.components.GlassCard
import bg.evolution.ritam.ui.components.SectionTitle
import bg.evolution.ritam.ui.theme.Accent
import bg.evolution.ritam.ui.theme.LocalRitam

/** Whether the phone lets the app work without battery limits, asked again after a visit to its settings. */
@Composable
fun rememberBatteryFree(graph: AppGraph): Boolean {
    var free by remember { mutableStateOf(graph.batteryFree()) }
    LifecycleResumeEffect(graph) {
        free = graph.batteryFree()
        onPauseOrDispose { }
    }
    return free
}

/** Android's own question whether the app may work without battery limits. */
@SuppressLint("BatteryLife") // The voice has to tell the time with the screen locked.
fun askBatteryFree(context: Context) {
    runCatching { context.startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:${context.packageName}"))) }
}

/** What the phone has to allow for the voice to be on time with the screen locked, and what went wrong so far. */
@Composable
internal fun BatterySection(free: Boolean, notes: List<String>, accent: Accent) {
    val c = LocalRitam.current
    val context = LocalContext.current
    SectionTitle(tr("Глас при заключен екран", "Voice with the screen locked"))
    GlassCard(Modifier.fillMaxWidth()) {
        Text(
            if (free) tr(
                "Телефонът не ограничава батерията на приложението. Ако гласът пак закъснява, провери дали телефонът не го е сложил сред „спящите“ приложения.",
                "The phone doesn’t limit the app’s battery use. If the voice is still late, check that the phone hasn’t put the app among the “sleeping” ones.",
            )
            else tr(
                "Някои телефони спират приложенията при заключен екран. Разреши работа без ограничение, за да не изпускаш съобщения.",
                "Some phones stop apps while the screen is locked. Allow unrestricted battery use so you don’t miss announcements.",
            ),
            style = MaterialTheme.typography.bodySmall, color = c.muted,
        )
        Spacer(Modifier.height(10.dp))
        if (free) PillButton(tr("Настройки на телефона", "Phone settings"), null) {
            runCatching { context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}"))) }
        }
        else PillButton(tr("Без ограничение", "Unrestricted"), accent) { askBatteryFree(context) }
    }
    if (notes.isNotEmpty()) {
        Spacer(Modifier.height(10.dp))
        Details(notes)
    }
}
