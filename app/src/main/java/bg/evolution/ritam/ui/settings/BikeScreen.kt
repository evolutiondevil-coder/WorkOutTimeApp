package bg.evolution.ritam.ui.settings

import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Bluetooth
import androidx.compose.material.icons.rounded.ElectricBike
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.app.ActivityCompat
import androidx.core.net.toUri
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import bg.evolution.ritam.AppGraph
import bg.evolution.ritam.BuildConfig
import bg.evolution.ritam.core.Fmt
import bg.evolution.ritam.core.tr
import bg.evolution.ritam.sensors.BikeState
import bg.evolution.ritam.sensors.BikeState.Link
import bg.evolution.ritam.sensors.PairedDevice
import bg.evolution.ritam.ui.components.AuroraBackground
import bg.evolution.ritam.ui.components.FitText
import bg.evolution.ritam.ui.components.GlassCard
import bg.evolution.ritam.ui.components.SectionTitle
import bg.evolution.ritam.ui.components.StatTile
import bg.evolution.ritam.ui.components.modeTitle
import bg.evolution.ritam.ui.theme.BikeAccent
import bg.evolution.ritam.ui.theme.LocalRitam
import bg.evolution.ritam.ui.theme.NumberStyle
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** What can be done on the screen of the bike. */
class BikeActions(
    val allow: () -> Unit = {},
    val bluetooth: () -> Unit = {},
    val again: () -> Unit = {},
    val choose: (PairedDevice) -> Unit = {},
    val forget: () -> Unit = {},
    /** The bike may be asked over the channel of eBike Flow, too. */
    val askMore: () -> Unit = {},
)

/** Finds the Bosch bike the phone is paired with, shows its numbers live and remembers it. */
@Composable
fun BikeScreen(graph: AppGraph, onClose: () -> Unit) {
    val link = graph.bike
    val context = LocalContext.current
    val state by link.state.collectAsStateWithLifecycle()
    val notes by link.notes.collectAsStateWithLifecycle()
    val s by graph.settings.flow.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val activity = LocalActivity.current
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        val asksAgain = link.permission?.let { p -> activity?.let { ActivityCompat.shouldShowRequestPermissionRationale(it, p) } } ?: true
        if (granted) link.restart()
        // Refused for good: only the system's own screen can change that.
        else if (!asksAgain) runCatching { context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, "package:${context.packageName}".toUri())) }
    }
    LifecycleStartEffect(Unit) {
        val owner = Any()
        link.hold(owner)
        // Back from eBike Flow or from the phone's settings, things may be different.
        if (state.link in setOf(Link.NO_PERMISSION, Link.BLUETOOTH_OFF, Link.NOT_PAIRED)) link.restart()
        onStopOrDispose { link.release(owner) }
    }
    BikeContent(
        state, s.bikeAddress, remember(state.link) { link.paired() }, onClose,
        BikeActions(
            allow = { link.permission?.let(permission::launch) },
            bluetooth = { runCatching { context.startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS)) } },
            again = link::restart,
            choose = { d ->
                scope.launch {
                    graph.settings.setBike(d.address, d.name)
                    graph.settings.flow.first { it.bikeAddress == d.address }
                    link.restart()
                }
            },
            forget = { scope.launch { graph.settings.setBike(null, null); onClose() } },
            // The link looks at the setting each time it is about to ask.
            askMore = { scope.launch { graph.settings.setBikeMayAsk(true) } },
        ),
        notes, s.bikeMayAsk,
    )
}

@Composable
internal fun BikeContent(state: BikeState, chosen: String?, paired: List<PairedDevice>, onClose: () -> Unit, actions: BikeActions = BikeActions(), notes: List<String> = emptyList(), mayAsk: Boolean = false) {
    val c = LocalRitam.current
    val looking = state.link == Link.SEARCHING || state.link == Link.CONNECTING || state.link == Link.QUIET
    Box(Modifier.fillMaxSize()) {
        AuroraBackground(BikeAccent, intensity = 0.7f)
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).statusBarsPadding().navigationBarsPadding().padding(horizontal = 20.dp)) {
            Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(44.dp).clip(CircleShape).background(c.text.copy(alpha = 0.08f)).clickable(onClick = onClose), contentAlignment = Alignment.Center) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, tr("Назад", "Back"), tint = c.text)
                }
            }
            Spacer(Modifier.height(12.dp))
            Text(tr("Bosch велосипед", "Bosch bike"), style = MaterialTheme.typography.headlineMedium, color = c.text)
            Spacer(Modifier.height(6.dp))
            Text(
                tr(
                    "Скоростта, мощността, каденсът, батерията и пробегът идват на живо от велосипеда. Подходящи са велосипедите с Bosch smart system, например с Purion\u00A0200.",
                    "Speed, power, cadence, battery and mileage come live from the bike. Bikes with the Bosch smart system work, for example with a Purion\u00A0200.",
                ),
                style = MaterialTheme.typography.bodyMedium, color = c.muted,
            )
            Spacer(Modifier.height(18.dp))
            if (state.live) {
                Live(state)
            } else {
                Radar(looking, Icons.Rounded.ElectricBike, BikeAccent.ink(c.dark))
                Spacer(Modifier.height(12.dp))
                Problem(state, actions)
            }
            if (state.offersMore) {
                Spacer(Modifier.height(18.dp))
                OtherWay(actions.askMore)
            }
            if (!state.live) {
                Spacer(Modifier.height(18.dp))
                if (state.link == Link.QUIET) {
                    SectionTitle(tr("Ако не тръгне само", "If it doesn’t start by itself"))
                    Steps(quietSteps(state.software))
                } else if (state.link == Link.NO_LIVE_DATA) {
                    SectionTitle(tr("Как се обновява", "How to update"))
                    Steps(updateSteps())
                } else {
                    SectionTitle(tr("Как се свързва", "How to connect"))
                    Steps(connectSteps(), tr("Не добавяй телефона като „аксесоар“ във Flow. Не е нужно, а велосипедът може после да не се свързва с него.", "Don’t add the phone as an “accessory” in Flow. There is no need, and the bike may fail to connect to it afterwards."))
                }
                if (paired.isNotEmpty()) {
                    Spacer(Modifier.height(18.dp))
                    SectionTitle(tr("Сдвоени с телефона", "Paired with this phone"))
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) { paired.forEach { Paired(it, it.address == chosen) { actions.choose(it) } } }
                }
            }
            if (chosen != null || mayAsk) {
                Spacer(Modifier.height(18.dp))
                PillButton(tr("Забрави велосипеда", "Forget this bike"), null, actions.forget)
            }
            if (notes.isNotEmpty()) {
                Spacer(Modifier.height(18.dp))
                Details(notes)
            }
            Spacer(Modifier.height(30.dp))
        }
    }
}

@Composable
private fun Live(state: BikeState) {
    val c = LocalRitam.current
    val d = state.data
    GlassCard(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(10.dp).clip(CircleShape).background(Color(0xFF34D399)))
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                FitText(state.name ?: tr("Велосипед", "Bike"), MaterialTheme.typography.titleSmall, c.text)
                Text(tr("Свързан. Данните идват на живо.", "Connected. The numbers are live."), style = MaterialTheme.typography.bodySmall, color = c.muted)
            }
        }
    }
    Spacer(Modifier.height(10.dp))
    val tiles = listOfNotNull(
        Triple(tr("Батерия", "Battery"), d.battery?.toString(), "%"),
        Triple(tr("Скорост", "Speed"), d.speedKmh?.let { Fmt.decimal(it) }, Fmt.unitKmh),
        Triple(if (d.motorPower == null) tr("Мощност", "Power") else tr("Твоята мощност", "Your power"), d.riderPower?.toString(), tr("вата", "W")),
        Triple(tr("Каденс", "Cadence"), d.cadence?.toString(), tr("об/мин", "rpm")),
        // Not every bike tells these.
        d.motorPower?.let { Triple(tr("Мотор", "Motor"), "$it", tr("вата", "W")) },
        d.modeName?.let { Triple(tr("Режим", "Mode"), modeTitle(it), null) },
        d.odometerM?.let { Triple(tr("Общ пробег", "Odometer"), Fmt.int((it / 1000).toInt()), Fmt.unitKm) },
    )
    // The ride as the bike's own display has it.
    val trip = listOfNotNull(
        d.tripM?.let { Triple(tr("Разстояние", "Distance"), Fmt.km(it.toDouble()), Fmt.unitKm) },
        d.trip.movingSec?.let { Triple(tr("В движение", "Moving"), Fmt.clock(it * 1000), null) },
        d.trip.avgKmh?.let { Triple(tr("Средна скорост", "Avg speed"), Fmt.decimal(it), Fmt.unitKmh) },
        d.trip.maxKmh?.let { Triple(tr("Най-висока", "Top speed"), Fmt.decimal(it), Fmt.unitKmh) },
    )
    Numbers(tiles)
    if (trip.isNotEmpty()) {
        Spacer(Modifier.height(18.dp))
        SectionTitle(tr("Текущото каране", "This ride so far"))
        Numbers(trip)
        Spacer(Modifier.height(8.dp))
        Text(
            tr("Така го брои самият велосипед. Ако пуснеш тренировка по пътя, тя продължава от тези числа.", "This is the bike’s own count. A workout started on the way goes on from these numbers."),
            style = MaterialTheme.typography.bodySmall, color = c.muted,
        )
    }
    Spacer(Modifier.height(14.dp))
    Text(
        tr("Готово: избери „Велосипед“ на началния екран и натисни „Старт“.", "All set: choose “Bike” on the home screen and press “Start”."),
        style = MaterialTheme.typography.bodyMedium, color = c.muted,
    )
}

@Composable
private fun Numbers(tiles: List<Triple<String, String?, String?>>) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        tiles.chunked(2).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) { row.forEach { (l, v, u) -> StatTile(l, v ?: "–", Modifier.weight(1f), u) } }
        }
    }
}

/** What stands between the phone and the bike, and what to do about it. */
@Composable
private fun Problem(state: BikeState, actions: BikeActions) {
    val c = LocalRitam.current
    val (title, text) = when (state.link) {
        Link.UNSUPPORTED -> tr("Няма Bluetooth LE", "No Bluetooth LE") to tr("Този телефон не може да се свърже с велосипед.", "This phone can’t connect to a bike.")
        Link.NO_PERMISSION -> tr("Нужно е разрешение", "Permission needed") to tr("Телефонът ще попита за „Устройства наблизо“. Това е връзката по Bluetooth.", "Your phone will ask about “Nearby devices”. That is the Bluetooth connection.")
        Link.BLUETOOTH_OFF -> tr("Bluetooth е изключен", "Bluetooth is off") to tr("Включи го, за да се свърже велосипедът.", "Turn it on so that the bike can connect.")
        Link.NOT_PAIRED -> tr("Няма сдвоен велосипед", "No bike paired") to tr("Сдвои го първо в приложението eBike Flow на този телефон.", "Pair it first in the eBike Flow app on this phone.")
        Link.CONNECTING -> tr("Намерен е", "Found it") to tr("Чета данните…", "Reading the numbers…")
        Link.QUIET -> tr("Свързан, но още без данни", "Connected, but no numbers yet") to (state.software?.let { tr("Велосипедът отговаря (софтуер $it), но не подава числа. ", "The bike answers (software $it) but gives no numbers. ") } ?: tr("Велосипедът отговаря, но не подава числа. ", "The bike answers but gives no numbers. ")) +
            tr("Ритъм го пита отново на всеки две секунди.", "Ritam asks it again every two seconds.")
        Link.NO_LIVE_DATA -> tr("Нужно е обновяване", "Update needed") to (state.software?.let { tr("Софтуерът на велосипеда е версия $it. ", "The bike’s software is version $it. ") } ?: tr("Велосипедът отговаря, но софтуерът му е стар. ", "The bike answers, but its software is old. ")) +
            tr("Скоростта и батерията се дават на други приложения от версия 19 нагоре.", "Speed and battery are shared with other apps from version 19 on.")
        else -> tr("Търся велосипеда…", "Looking for the bike…") to tr("Включи го и застани до него. Първият път може да отнеме до половин минута.", "Turn it on and stand next to it. The first time can take up to half a minute.")
    }
    GlassCard(Modifier.fillMaxWidth()) {
        Text(title, style = MaterialTheme.typography.titleSmall, color = c.text)
        Text(text, style = MaterialTheme.typography.bodyMedium, color = c.muted)
        val action = when (state.link) {
            Link.NO_PERMISSION -> tr("Разреши", "Allow") to actions.allow
            Link.BLUETOOTH_OFF -> tr("Включи Bluetooth", "Turn on Bluetooth") to actions.bluetooth
            Link.NOT_PAIRED, Link.NO_LIVE_DATA -> tr("Провери пак", "Check again") to actions.again
            else -> null
        }
        if (action != null) {
            Spacer(Modifier.height(12.dp))
            PillButton(action.first, BikeAccent, action.second)
        }
    }
}

/** The numbers can also be had where eBike Flow gets them. That isn't published by Bosch, so the rider decides. */
@Composable
private fun OtherWay(onClick: () -> Unit) {
    val c = LocalRitam.current
    SectionTitle(tr("Има и друг начин", "There is another way"))
    GlassCard(Modifier.fillMaxWidth()) {
        Text(
            tr(
                "Ритъм може да пита велосипеда и по канала, който ползва eBike Flow. Пита само за скорост, батерия, пробег, каданс, режим, мощност и текущото каране, отговаря му като Flow, че телефонът е готов, и не променя настройките му.",
                "Ritam can also ask the bike over the channel eBike Flow uses. It only asks for speed, battery, mileage, cadence, mode, power and the current ride, tells it like Flow that the phone is ready, and changes none of its settings.",
            ),
            style = MaterialTheme.typography.bodyMedium, color = c.text,
        )
        Spacer(Modifier.height(8.dp))
        Text(
            tr(
                "Този канал не е описан от Bosch и може да спре да работи след обновяване. Ако после Flow не показва данни, изключи и включи велосипеда. „Забрави велосипеда“ спира този начин.",
                "This channel isn’t documented by Bosch and may stop working after an update. If Flow shows no data afterwards, turn the bike off and on. “Forget this bike” ends it.",
            ),
            style = MaterialTheme.typography.bodySmall, color = c.muted,
        )
        Spacer(Modifier.height(12.dp))
        PillButton(tr("Опитай така", "Try this way"), BikeAccent, onClick)
    }
}

private fun connectSteps() = listOf(
    tr(
        "Обнови велосипеда през eBike Flow: нужна е версия 19 или по-нова. Виж я в Настройки → Моят eBike → Компоненти.",
        "Update the bike with eBike Flow: it needs version 19 or newer. See it under Settings → My eBike → Components.",
    ),
    tr("Сдвои го с Flow на този телефон, ако още не е.", "Pair it with Flow on this phone, if it isn’t yet."),
    tr("Включи велосипеда и застани до него. Ритъм го намира сам и само чете данните.", "Turn on the bike and stand next to it. Ritam finds it by itself and only reads its numbers."),
)

private fun updateSteps() = listOf(
    tr("Включи велосипеда и отвори eBike Flow до него.", "Turn on the bike and open eBike Flow next to it."),
    tr("В настройките на велосипеда във Flow потърси обновяване и го инсталирай.", "In Flow, look for an update in the settings of the bike and install it."),
    tr("Върни се на този екран. Ритъм проверява отново сам.", "Come back to this screen. Ritam checks again by itself."),
)

/** For a bike that answers without telling anything; [software] is its version, when it tells that at least. */
private fun quietSteps(software: String?) = listOfNotNull(
    tr("Провери дали велосипедът е включен и дисплеят му свети.", "Check that the bike is on and its display is lit."),
    if (software != null) null else tr(
        "Виж версията на софтуера: Настройки → Моят eBike → Компоненти. Нужна е 19 или по-нова.",
        "See the software version under Settings → My eBike → Components. It has to be 19 or newer.",
    ),
    tr("Изключи го от бутона, изчакай десет секунди и го включи отново. Остави този екран отворен.", "Turn it off with its button, wait ten seconds and turn it on again. Leave this screen open."),
    tr("Завърти педалите или го бутни няколко метра.", "Turn the pedals or push it a few metres."),
)

@Composable
private fun Steps(steps: List<String>, warning: String? = null) {
    val c = LocalRitam.current
    GlassCard(Modifier.fillMaxWidth()) {
        steps.forEachIndexed { i, text ->
            if (i > 0) Spacer(Modifier.height(12.dp))
            Row {
                Text("${i + 1}", style = NumberStyle.copy(fontSize = 24.sp, lineHeight = 24.sp), color = BikeAccent.ink(c.dark), textAlign = TextAlign.Center, modifier = Modifier.width(28.dp))
                Spacer(Modifier.width(8.dp))
                Text(text, style = MaterialTheme.typography.bodyMedium, color = c.text, modifier = Modifier.weight(1f))
            }
        }
        if (warning != null) {
            Spacer(Modifier.height(12.dp))
            Text(warning, style = MaterialTheme.typography.bodySmall, color = c.muted)
        }
    }
}

/** What passed between the phone and the bike, to be sent along when something doesn't work. */
@Composable
internal fun Details(notes: List<String>, opened: Boolean = false) {
    val c = LocalRitam.current
    val context = LocalContext.current
    var open by rememberSaveable { mutableStateOf(opened) }
    if (!open) return PillButton(tr("Технически подробности", "Technical details"), null) { open = true }
    val head = "Ritam ${BuildConfig.VERSION_NAME} · Android ${Build.VERSION.RELEASE} · ${Build.MANUFACTURER} ${Build.MODEL}"
    SectionTitle(tr("Технически подробности", "Technical details"))
    GlassCard(Modifier.fillMaxWidth()) {
        Text(head, style = MaterialTheme.typography.bodySmall, color = c.text)
        Spacer(Modifier.height(8.dp))
        // As the bike says it, for whoever is going to look into it.
        Text(notes.joinToString("\n"), style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace, fontSize = 11.sp, lineHeight = 16.sp), color = c.muted)
        Spacer(Modifier.height(12.dp))
        PillButton(tr("Изпрати", "Send"), BikeAccent) {
            val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, head + "\n" + notes.joinToString("\n"))
            runCatching { context.startActivity(Intent.createChooser(send, null)) }
        }
    }
}

@Composable
private fun Paired(d: PairedDevice, chosen: Boolean, onClick: () -> Unit) {
    val c = LocalRitam.current
    GlassCard(Modifier.fillMaxWidth(), onClick = onClick) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(if (d.likely) Icons.Rounded.ElectricBike else Icons.Rounded.Bluetooth, null, tint = if (d.likely) BikeAccent.ink(c.dark) else c.muted)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                FitText(d.name, MaterialTheme.typography.titleSmall, c.text)
                Text(
                    if (chosen) tr("Избран", "Selected") else tr("Докосни, ако това е велосипедът", "Tap if this is the bike"),
                    style = MaterialTheme.typography.bodySmall, color = c.muted,
                )
            }
        }
    }
}
