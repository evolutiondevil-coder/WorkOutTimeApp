package bg.evolution.ritam.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.dp
import bg.evolution.ritam.ui.onboarding.TourSpot
import bg.evolution.ritam.ui.onboarding.tourSpot
import bg.evolution.ritam.ui.theme.LocalRitam
import bg.evolution.ritam.ui.theme.RunAccent
import bg.evolution.ritam.core.tr

private data class TabItem(val tab: Tab, val label: String, val icon: androidx.compose.ui.graphics.vector.ImageVector)

private val TabItems: List<TabItem> get() = listOf(
    TabItem(Tab.HOME, tr("Тренировка", "Workout"), Icons.Rounded.Bolt),
    TabItem(Tab.HISTORY, tr("Дневник", "Journal"), Icons.Rounded.CalendarMonth),
    TabItem(Tab.SETTINGS, tr("Настройки", "Settings"), Icons.Rounded.Tune),
)

/** The three main screens with a floating pill-shaped navigation bar. */
@Composable
fun Tabs(
    tab: Tab,
    onTab: (Tab) -> Unit,
    home: @Composable () -> Unit,
    history: @Composable () -> Unit,
    settings: @Composable () -> Unit,
) {
    Box(Modifier.fillMaxSize()) {
        AnimatedContent(tab, transitionSpec = { fadeIn(tween(260)) togetherWith fadeOut(tween(180)) }, label = "tabs") { t ->
            when (t) {
                Tab.HOME -> home()
                Tab.HISTORY -> history()
                Tab.SETTINGS -> settings()
            }
        }
        NavPill(tab, onTab, Modifier.align(Alignment.BottomCenter))
    }
}

@Composable
private fun NavPill(tab: Tab, onTab: (Tab) -> Unit, modifier: Modifier = Modifier) {
    val c = LocalRitam.current
    val haptic = LocalHapticFeedback.current
    val shape = RoundedCornerShape(50)
    Box(
        modifier
            .navigationBarsPadding()
            .padding(start = 20.dp, end = 20.dp, bottom = 12.dp)
            .fillMaxWidth()
            .height(64.dp)
            .shadow(18.dp, shape, ambientColor = Color.Black, spotColor = Color.Black)
            .clip(shape)
            .background(if (c.dark) Color(0xFF181B22).copy(alpha = 0.96f) else Color.White.copy(alpha = 0.97f))
            .border(1.dp, c.cardBorder, shape)
            .padding(6.dp),
    ) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val w = maxWidth / TabItems.size
            val index = TabItems.indexOfFirst { it.tab == tab }
            val x by animateDpAsState(w * index, spring(dampingRatio = 0.72f, stiffness = Spring.StiffnessMediumLow), label = "navX")
            Box(
                Modifier
                    .offset(x = x)
                    .width(w)
                    .fillMaxHeight()
                    .clip(shape)
                    .background(RunAccent.main.copy(alpha = if (c.dark) 0.18f else 0.12f)),
            )
            Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.SpaceEvenly) {
                TabItems.forEach { item ->
                    val on = item.tab == tab
                    val fg by animateColorAsState(if (on) RunAccent.main else c.muted, tween(250), label = "navFg")
                    Column(
                        Modifier
                            .weight(1f)
                            .then(
                                when (item.tab) {
                                    Tab.HISTORY -> Modifier.tourSpot(TourSpot.JOURNAL)
                                    Tab.SETTINGS -> Modifier.tourSpot(TourSpot.SETTINGS)
                                    Tab.HOME -> Modifier
                                },
                            )
                            .fillMaxHeight()
                            .clip(shape)
                            .clickable(remember { MutableInteractionSource() }, indication = null) {
                                if (!on) haptic.performHapticFeedback(HapticFeedbackType.SegmentTick)
                                onTab(item.tab)
                            },
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        Icon(item.icon, null, tint = fg, modifier = Modifier.size(22.dp))
                        Text(item.label, color = fg, style = MaterialTheme.typography.labelSmall, maxLines = 1)
                    }
                }
            }
        }
    }
}

/** Bottom space screens leave free so the navigation pill doesn't cover their last item. */
val NavPillSpace = 96.dp
