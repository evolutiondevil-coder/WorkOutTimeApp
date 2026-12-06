package bg.evolution.ritam.ui

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import bg.evolution.ritam.AppGraph
import bg.evolution.ritam.ui.components.AuroraBackground
import bg.evolution.ritam.ui.components.GlassCard
import bg.evolution.ritam.ui.theme.FreeAccent
import bg.evolution.ritam.ui.theme.LocalRitam
import bg.evolution.ritam.ui.theme.RitamTheme

/** What Ritam does with Health Connect; opened from Health Connect's own permission screens. */
class HealthPrivacyActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val graph = AppGraph.get(this)
        setContent {
            val settings by graph.settings.flow.collectAsStateWithLifecycle()
            RitamTheme(settings.theme) {
                val c = LocalRitam.current
                Box(Modifier.fillMaxSize()) {
                    AuroraBackground(FreeAccent, intensity = 0.6f)
                    Column(
                        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).statusBarsPadding().navigationBarsPadding().padding(20.dp),
                    ) {
                        Text("Ритъм и Health Connect", style = MaterialTheme.typography.headlineMedium, color = c.text)
                        Spacer(Modifier.height(16.dp))
                        GlassCard(Modifier.fillMaxWidth()) {
                            for ((title, text) in POINTS) {
                                Text(title, style = MaterialTheme.typography.titleSmall, color = c.text)
                                Text(text, style = MaterialTheme.typography.bodyMedium, color = c.muted)
                                Spacer(Modifier.height(12.dp))
                            }
                        }
                        Spacer(Modifier.height(12.dp))
                        TextButton(onClick = { finish() }) { Text("Затвори") }
                    }
                }
            }
        }
    }

    private companion object {
        val POINTS = listOf(
            "Какво записва" to "Завършените тренировки: вид, начало и край, разстояние, крачки, пулс, калории и маршрута при бягане и ходене.",
            "Какво чете" to "Нищо. Ритъм само записва в Health Connect и не чете данни от него.",
            "Къде отиват данните" to "Остават на телефона, в Health Connect. Ритъм няма сървър и не изпраща данните никъде.",
            "Как да спрете" to "Изключете Health Connect в Настройки на Ритъм или отнемете разрешенията от Health Connect. Изтриването на тренировка в Ритъм я изтрива и от Health Connect.",
        )
    }
}
