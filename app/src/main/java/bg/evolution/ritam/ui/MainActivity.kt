package bg.evolution.ritam.ui

import android.Manifest
import android.content.Intent
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import kotlinx.coroutines.delay
import bg.evolution.ritam.update.UpdateState
import bg.evolution.ritam.ui.update.release
import bg.evolution.ritam.ui.update.UpdateSheet
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.PredictiveBackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.LocalContext
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import bg.evolution.ritam.AppGraph
import bg.evolution.ritam.core.ActivityType
import bg.evolution.ritam.core.I18n
import bg.evolution.ritam.core.IntroStyle
import bg.evolution.ritam.ui.brand.LaunchIntro
import bg.evolution.ritam.ui.components.LocalShared
import bg.evolution.ritam.ui.components.SharedScopes
import bg.evolution.ritam.ui.onboarding.LocalTour
import bg.evolution.ritam.ui.onboarding.TourOverlay
import bg.evolution.ritam.ui.onboarding.TourState
import bg.evolution.ritam.ui.onboarding.WelcomeScreen
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import bg.evolution.ritam.sensors.GpsState
import bg.evolution.ritam.ui.history.CaloriesScreen
import bg.evolution.ritam.ui.history.HistoryScreen
import bg.evolution.ritam.ui.history.WorkoutDetailScreen
import bg.evolution.ritam.ui.home.BioSafetySheet
import bg.evolution.ritam.ui.home.HomeScreen
import bg.evolution.ritam.ui.settings.BikeScreen
import bg.evolution.ritam.ui.settings.HeartRatePairingScreen
import bg.evolution.ritam.ui.settings.SettingsScreen
import bg.evolution.ritam.ui.theme.LocalRitam
import bg.evolution.ritam.ui.theme.RitamTheme
import bg.evolution.ritam.ui.theme.isDarkTheme
import bg.evolution.ritam.ui.workout.WorkoutScreen
import bg.evolution.ritam.watch.WatchApp
import bg.evolution.ritam.workout.WorkoutStatus

class MainActivity : ComponentActivity() {
    /** A workout to start, asked for from the watch (see WearBridge). */
    private val startRequest = mutableStateOf<ActivityType?>(null)

    private fun readStart(intent: Intent?) {
        val name = intent?.getStringExtra(EXTRA_START) ?: return
        intent.removeExtra(EXTRA_START)
        startRequest.value = runCatching { ActivityType.valueOf(name) }.getOrNull()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        readStart(intent)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        if (WatchApp.isWatch(this)) {
            // Opened from a watch's launcher: the watch has its own screen.
            super.onCreate(savedInstanceState)
            WatchApp.openFromLauncher(this)
            return
        }
        installSplashScreen()
        super.onCreate(savedInstanceState)
        val graph = AppGraph.get(this)
        // The phone's language may have changed while the app was away (when set to automatic).
        I18n.lang = I18n.resolve(graph.settings.current.language)
        if (savedInstanceState == null) readStart(intent)
        // The launch animation plays when the app is opened, not after a rotation or from the watch.
        val playIntro = savedInstanceState == null && startRequest.value == null && !graph.workout.inProgress
        setContent {
            val settings by graph.settings.flow.collectAsStateWithLifecycle()
            var introDone by rememberSaveable { mutableStateOf(!playIntro || settings.intro == IntroStyle.NONE) }
            val dark = isDarkTheme(settings.theme) || !introDone
            LaunchedEffect(dark) {
                val style = if (dark) SystemBarStyle.dark(Color.TRANSPARENT) else SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
                enableEdgeToEdge(style, style)
            }
            RitamTheme(settings.theme) {
                Box(Modifier.fillMaxSize()) {
                    RitamRoot(graph, startRequest.value, onStartHandled = { startRequest.value = null }, introPlaying = !introDone)
                    if (!introDone) LaunchIntro(settings.intro, onFinished = { introDone = true })
                }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        if (WatchApp.isWatch(this)) return
        val updates = AppGraph.get(this).updates
        // Every time the app comes to the screen (not only when it starts): look for a new version,
        // and finish an install that was waiting for the permission to install updates.
        updates.resumeAfterPermission()
        updates.checkIfDue()
    }

    companion object {
        const val EXTRA_START = "start"
    }
}

enum class Tab { HOME, HISTORY, SETTINGS }

/** "Later" on the update screen: offer that version again the next day. */
private const val LATER_MS = 24 * 3600_000L

private const val TIP_BIO = "bio"

/** Screens opened on top of the tabs. */
sealed interface Overlay {
    data class Detail(val id: Long) : Overlay
    data object Pairing : Overlay
    data object Bike : Overlay
    data object Calories : Overlay
}

@Composable
fun RitamRoot(graph: AppGraph, startRequest: ActivityType? = null, onStartHandled: () -> Unit = {}, introPlaying: Boolean = false) {
    val context = LocalContext.current
    val live by graph.workout.state.collectAsStateWithLifecycle()
    val settings by graph.settings.flow.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    var tab by rememberSaveable { mutableStateOf(Tab.HOME) }
    /** Where the journal and the settings were scrolled to, for when one comes back to them. */
    val kept = rememberSaveableStateHolder()
    val tour = remember { TourState() }
    // First run: the welcome pages, then the tour of the home screen.
    var welcomeSeen by rememberSaveable { mutableStateOf(false) }
    val stack = remember { mutableStateListOf<Overlay>() }
    var lastOverlay by remember { mutableStateOf<Overlay?>(null) }
    LaunchedEffect(stack.lastOrNull()) { stack.lastOrNull()?.let { lastOverlay = it } }
    var pendingStart by remember { mutableStateOf<ActivityType?>(null) }

    val permissions = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        val type = pendingStart ?: return@rememberLauncherForActivityResult
        pendingStart = null
        if (type.usesGps && graph.gps.hasPermission() && !graph.gps.isEnabled()) {
            // GPS is switched off on the phone: open the switch, the workout starts anyway.
            runCatching { context.startActivity(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS)) }
        }
        graph.workout.start(type)
    }

    // What to know before the first series of poses.
    var askFirst by rememberSaveable { mutableStateOf(false) }

    fun start(type: ActivityType, warned: Boolean = false) {
        if (type == ActivityType.BIO && !warned && TIP_BIO !in graph.settings.current.tipsSeen) {
            askFirst = true
            return
        }
        val needed = buildList {
            if (Build.VERSION.SDK_INT >= 33) add(Manifest.permission.POST_NOTIFICATIONS)
            if (type.usesGps) { add(Manifest.permission.ACCESS_FINE_LOCATION); add(Manifest.permission.ACCESS_COARSE_LOCATION) }
            if (type.countsSteps && Build.VERSION.SDK_INT >= 29) add(Manifest.permission.ACTIVITY_RECOGNITION)
            val bluetooth = graph.settings.current.hrAddress != null || (type == ActivityType.BIKE && graph.settings.current.bikeAddress != null)
            if (bluetooth && Build.VERSION.SDK_INT >= 31) add(Manifest.permission.BLUETOOTH_CONNECT)
        }.filter { androidx.core.content.ContextCompat.checkSelfPermission(context, it) != android.content.pm.PackageManager.PERMISSION_GRANTED }
        if (needed.isEmpty()) {
            if (type.usesGps && graph.gps.status.value.state == GpsState.DISABLED) {
                runCatching { context.startActivity(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS)) }
            }
            graph.workout.start(type)
        } else {
            pendingStart = type
            permissions.launch(needed.toTypedArray())
        }
    }

    LaunchedEffect(startRequest) {
        val type = startRequest ?: return@LaunchedEffect
        onStartHandled()
        if (!graph.workout.inProgress) {
            graph.settings.setLastActivity(type)
            start(type)
        }
    }

    val route: String = when {
        live.isLive -> "workout"
        live.status == WorkoutStatus.FINISHED && live.savedId != null -> "summary"
        stack.isNotEmpty() -> "overlay:${stack.size}"
        else -> "tabs"
    }

    // Going back from an opened screen: it shrinks under the finger, and closes when let go.
    var backing by remember { mutableFloatStateOf(0f) }
    PredictiveBackHandler(enabled = stack.isNotEmpty() && !live.isLive) { events ->
        try {
            events.collect { backing = it.progress }
            stack.removeAt(stack.lastIndex)
            scope.launch { delay(450); backing = 0f }
        } catch (e: CancellationException) {
            scope.launch { animate(backing, 0f) { v, _ -> backing = v } }
            throw e
        }
    }

    val onboarding = !settings.onboardingDone && route == "tabs"
    val showWelcome = onboarding && !welcomeSeen
    val showTour = onboarding && welcomeSeen && !introPlaying
    LaunchedEffect(showTour) { if (showTour) tab = Tab.HOME }

    // A new version downloaded in the background: offer it once the app is idle on its tabs
    // (not during a workout, the opening animation or the first-run guide).
    val update by graph.updates.state.collectAsStateWithLifecycle()
    var updateSheet by rememberSaveable { mutableStateOf(false) }
    val canOfferUpdate = route == "tabs" && !onboarding && !introPlaying
    LaunchedEffect(update, canOfferUpdate) {
        val ready = update as? UpdateState.ReadyToInstall ?: return@LaunchedEffect
        val s = graph.settings.current
        val later = s.updateLater == ready.release.version && System.currentTimeMillis() < s.updateLaterUntil
        if (canOfferUpdate && !later && !updateSheet) {
            delay(700)
            updateSheet = true
        }
    }
    LaunchedEffect(update.release() == null) { if (update.release() == null) updateSheet = false }
    val showUpdate = updateSheet && route == "tabs"

    if (askFirst) {
        BioSafetySheet(
            onStart = {
                askFirst = false
                scope.launch { graph.settings.markTipSeen(TIP_BIO) }
                start(ActivityType.BIO, warned = true)
            },
            onLater = { askFirst = false },
        )
    }

    CompositionLocalProvider(LocalTour provides tour) {
    // The theme's own background, or the dark window would show through when screens change.
    Box(Modifier.fillMaxSize().background(LocalRitam.current.background)) {
    SharedTransitionLayout {
    AnimatedContent(
        targetState = route,
        transitionSpec = {
            when {
                targetState == "workout" -> (fadeIn(tween(450)) + scaleIn(tween(450), initialScale = 0.92f)) togetherWith fadeOut(tween(250))
                targetState == "summary" -> (fadeIn(tween(400)) + slideInVertically(tween(450)) { it / 6 }) togetherWith fadeOut(tween(300)) + scaleOut(tween(300), targetScale = 1.05f)
                // A workout grows out of its card in the journal and back into it; only the rest fades.
                stack.lastOrNull() is Overlay.Detail || (initialState.startsWith("overlay") && lastOverlay is Overlay.Detail) ->
                    fadeIn(tween(320)) togetherWith fadeOut(tween(320))
                targetState.startsWith("overlay") && initialState == "tabs" ->
                    (slideInHorizontally(tween(380)) { it / 3 } + fadeIn(tween(300))) togetherWith (fadeOut(tween(250)) + slideOutHorizontally(tween(380)) { -it / 8 })
                initialState.startsWith("overlay") && !targetState.startsWith("overlay") ->
                    (fadeIn(tween(300)) + slideInHorizontally(tween(380)) { -it / 8 }) togetherWith (slideOutHorizontally(tween(380)) { it / 3 } + fadeOut(tween(250)))
                else -> fadeIn(tween(300)) togetherWith fadeOut(tween(250))
            }
        },
        label = "root",
        modifier = Modifier.fillMaxSize(),
    ) { r ->
        val scopes = remember(this) { SharedScopes(this@SharedTransitionLayout, this) }
        CompositionLocalProvider(LocalShared provides scopes) {
        Box(
            Modifier.fillMaxSize().then(
                if (r.startsWith("overlay")) Modifier.graphicsLayer {
                    val p = backing
                    scaleX = 1f - 0.1f * p; scaleY = scaleX
                    if (p > 0f) { shape = RoundedCornerShape(28.dp); clip = true }
                } else Modifier,
            ),
        ) {
            when {
                r == "workout" -> WorkoutScreen(graph)
                r == "summary" -> live.savedId?.let { id ->
                    WorkoutDetailScreen(graph, id, fresh = true, onClose = { graph.workout.clearFinished() })
                }
                // While it closes, the screen that was open is still drawn.
                r.startsWith("overlay") -> when (val o = stack.lastOrNull() ?: lastOverlay) {
                    is Overlay.Detail -> WorkoutDetailScreen(graph, o.id, fresh = false, onClose = { stack.removeAt(stack.lastIndex) })
                    Overlay.Pairing -> HeartRatePairingScreen(graph, onClose = { stack.removeAt(stack.lastIndex) })
                    Overlay.Bike -> BikeScreen(graph, onClose = { stack.removeAt(stack.lastIndex) })
                    Overlay.Calories -> CaloriesScreen(graph, onClose = { stack.removeAt(stack.lastIndex) })
                    null -> Unit
                }
                else -> Tabs(
                    tab = tab,
                    onTab = { tab = it },
                    home = {
                        HomeScreen(graph, onStart = ::start, onUpdate = {
                            updateSheet = true
                            graph.updates.install()
                        }, onBike = { stack += Overlay.Bike })
                    },
                    history = {
                        kept.SaveableStateProvider("history") { HistoryScreen(graph, onOpen = { stack += Overlay.Detail(it) }, onCalories = { stack += Overlay.Calories }) }
                    },
                    settings = {
                        kept.SaveableStateProvider("settings") {
                            SettingsScreen(graph, onPair = { stack += Overlay.Pairing }, onBike = { stack += Overlay.Bike }, onCalories = { stack += Overlay.Calories }, onReplayIntro = {
                                welcomeSeen = false
                                tab = Tab.HOME
                                scope.launch { graph.settings.setOnboardingDone(false) }
                            })
                        }
                    },
                )
            }
        }
        }
    }
    }

    AnimatedVisibility(showWelcome, enter = fadeIn(tween(400)), exit = fadeOut(tween(450)) + scaleOut(tween(450), targetScale = 1.04f)) {
        WelcomeScreen(graph, onDone = { welcomeSeen = true })
    }
    if (showTour) {
        TourOverlay(tour, onFinish = { scope.launch { graph.settings.setOnboardingDone(true) } }, type = settings.lastActivity)
    }
    AnimatedVisibility(
        showUpdate,
        enter = fadeIn(tween(300)) + slideInVertically(tween(420)) { it / 3 },
        exit = fadeOut(tween(250)) + slideOutVertically(tween(300)) { it / 4 },
    ) {
        UpdateSheet(
            state = update,
            currentVersion = graph.updates.currentVersion,
            onUpdate = { graph.updates.install() },
            onLater = {
                updateSheet = false
                update.release()?.let { r -> scope.launch { graph.settings.setUpdateLater(r.version, System.currentTimeMillis() + LATER_MS) } }
            },
            onAllowInstalls = { runCatching { context.startActivity(graph.updates.installPermissionIntent()) } },
        )
    }
    }
    }
}
