package bg.evolution.ritam.workout

import android.location.Location
import android.os.SystemClock
import bg.evolution.ritam.AppGraph
import bg.evolution.ritam.core.ActivityType
import bg.evolution.ritam.core.BioGuide
import bg.evolution.ritam.core.BioSession
import bg.evolution.ritam.core.BreathCue
import bg.evolution.ritam.core.BreathPattern
import bg.evolution.ritam.core.BreathTechnique
import bg.evolution.ritam.core.Calories
import bg.evolution.ritam.core.IntervalProgram
import bg.evolution.ritam.core.PaceCoach
import bg.evolution.ritam.core.PaceZone
import bg.evolution.ritam.core.Phase
import bg.evolution.ritam.core.PhaseKind
import bg.evolution.ritam.core.Phrases
import bg.evolution.ritam.core.PoseTalk
import bg.evolution.ritam.core.SpeechStats
import bg.evolution.ritam.core.Split
import bg.evolution.ritam.core.SplitKind
import bg.evolution.ritam.core.tr
import bg.evolution.ritam.data.AppSettings
import bg.evolution.ritam.data.RideMode
import bg.evolution.ritam.data.WorkoutEntity
import bg.evolution.ritam.sensors.Barometer
import bg.evolution.ritam.sensors.BikeData
import bg.evolution.ritam.sensors.BikeState
import bg.evolution.ritam.sensors.BikeTrip
import bg.evolution.ritam.sensors.DistanceTracker
import bg.evolution.ritam.sensors.GeoFix
import bg.evolution.ritam.sensors.HeartRateState
import bg.evolution.ritam.sensors.JumpSensor
import bg.evolution.ritam.sensors.RoutePoint
import bg.evolution.ritam.sensors.RouteSketch
import bg.evolution.ritam.sensors.StepTracker
import bg.evolution.ritam.voice.Haptics
import bg.evolution.ritam.voice.Sound
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.roundToInt

/** Everything the screens and the notification show about the running workout. */
data class LiveWorkout(
    val workoutId: Long = 0,
    val activity: ActivityType = ActivityType.FREE,
    val status: WorkoutStatus = WorkoutStatus.IDLE,
    val countdownEndsAt: Long = 0,
    val accumulatedMs: Long = 0,
    val runningSince: Long? = null,
    val program: IntervalProgram? = null,
    /** The breathing exercise, for [ActivityType.BREATH]. */
    val breath: BreathPattern? = null,
    /** The bioenergetic exercises, for [ActivityType.BIO]. */
    val bio: BioSession? = null,
    val phases: List<Phase> = emptyList(),
    val phaseIndex: Int = -1,
    val programComplete: Boolean = false,
    val timeEveryMs: Long = 0,
    val distanceEveryM: Int = 0,
    val usesGps: Boolean = false,
    val distanceM: Double = 0.0,
    val paceNow: Double? = null,
    val paceAvg: Double? = null,
    /** Target pace in s/km (0 = none) and where the current pace is against it. */
    val targetPace: Int = 0,
    val paceZone: PaceZone? = null,
    val steps: Int = 0,
    /** Steps, or turns of the pedals, per minute. */
    val cadence: Int? = null,
    /** On a bike, in km/h: from the bike itself when it is connected, otherwise from the GPS. */
    val speedNow: Double? = null,
    val speedMax: Double? = null,
    /** The link with the e-bike, and what it says: the rider's power in watts, the battery in percent. */
    val bikeLink: BikeState.Link = BikeState.Link.IDLE,
    val power: Int? = null,
    val battery: Int? = null,
    /** From bikes that tell it: the motor's power in watts, the rider's share of the work in percent, the mode and how far it went in each. */
    val motorPower: Int? = null,
    val riderShare: Int? = null,
    val mode: String? = null,
    val modes: List<RideMode> = emptyList(),
    /** All that the bike has ever ridden, in metres; and how many kilometres more the battery will do. */
    val odometerM: Long? = null,
    val rangeKm: Int? = null,
    /** How much of the way and the time was taken over from the bike: ridden before the app was started. */
    val takenM: Double = 0.0,
    val takenMs: Long = 0,
    /** The ride as the bike counts it itself: metres, milliseconds in motion, km/h. */
    val bikeM: Long? = null,
    val bikeMs: Long? = null,
    val bikeAvg: Double? = null,
    /** So many metres the bike has ridden that are in no workout yet; null when it is hardly any. */
    val bikeAheadM: Double? = null,
    /** Metres climbed, metres above the sea, and how steep it is in percent. */
    val ascentM: Int? = null,
    val altitudeM: Int? = null,
    val gradient: Int? = null,
    val jumps: Int = 0,
    val jumpRate: Int? = null,
    val jumpCounter: Boolean = false,
    val heartRate: Int? = null,
    val hrConnection: HeartRateState.Connection = HeartRateState.Connection.IDLE,
    val maxHeartRate: Int = 190,
    val kcal: Int? = null,
    val laps: List<Split> = emptyList(),
    val kilometres: List<Split> = emptyList(),
    val autoPaused: Boolean = false,
    /** Reset to nothing done and waiting for "Start"; the status is [WorkoutStatus.PAUSED] meanwhile. */
    val ready: Boolean = false,
    /** What the stopwatch had counted each time it was set back to zero; the clock shows only what came after. */
    val earlier: List<Long> = emptyList(),
    val startedAtWall: Long = 0,
    /** Set when the workout is over and saved: the summary screen opens it. */
    val savedId: Long? = null,
    /** The route so far, thinned out for the live map. */
    val route: List<RoutePoint> = emptyList(),
) {
    fun activeMs(now: Long): Long = accumulatedMs + (runningSince?.let { (now - it).coerceAtLeast(0) } ?: 0)
    val earlierMs: Long get() = earlier.sum()
    /** With what was counted before the resets. */
    fun wholeMs(now: Long): Long = earlierMs + activeMs(now)
    val currentPhase: Phase? get() = phases.getOrNull(phaseIndex)
    val speedAvg: Double? get() = paceAvg?.let { 3600 / it }
    /** The time so far is told every so many seconds, 0 for never; null where it is never told. */
    val tellsEverySec: Int? get() = if (breath != null) null else bio?.everySec ?: (timeEveryMs / 1000).toInt()
    /** Rounds of the interval program, cycles (or breaths) of the breathing exercise or poses of the series; 0 without any. */
    val rounds: Int get() = breath?.rounds ?: bio?.steps?.size ?: program?.rounds ?: 0
    /** The whole program, exercise or series from beginning to end; 0 for a plain stopwatch. */
    val totalMs: Long get() = phases.lastOrNull()?.endMs ?: 0
    val isLive: Boolean get() = status == WorkoutStatus.COUNTDOWN || status == WorkoutStatus.RUNNING || status == WorkoutStatus.PAUSED

    /** 0..1 through the current interval phase, or towards the next time announcement. */
    fun ringProgress(now: Long): Float {
        val active = activeMs(now)
        currentPhase?.takeIf { !programComplete }?.let { p -> return ((active - p.startMs).toFloat() / p.durationMs).coerceIn(0f, 1f) }
        val every = if (timeEveryMs > 0) timeEveryMs else 60_000
        return (active % every).toFloat() / every
    }
}

/**
 * Runs a workout: the clock, the sensors, the voice and the saving. Lives as long as the app
 * process; [WorkoutService] keeps the process alive and in the foreground while a workout runs.
 */
class WorkoutController(private val graph: AppGraph) {
    private val context = graph.context
    private val scope = graph.scope
    private val settingsFlow = graph.settings.flow
    private val settings: AppSettings get() = settingsFlow.value

    private val _state = MutableStateFlow(LiveWorkout())
    val state: StateFlow<LiveWorkout> = _state.asStateFlow()

    val inProgress: Boolean get() = _state.value.isLive

    private var engine: WorkoutEngine? = null
    private var tracker: DistanceTracker? = null
    private var paceCoach: PaceCoach? = null
    private var ride: RideMeter? = null
    private val steps = StepTracker(context)
    private val jumpSensor = JumpSensor(context)
    private val barometer = Barometer(context)
    /** The height of a position that the ride hasn't seen yet. */
    private var gpsHeight: Double? = null
    /** What the battery lost per kilometre on earlier rides. */
    private var usualUse: Double? = null
    private val haptics by lazy { Haptics(context) }
    private val awake = Awake(context, scope)
    /** The alarm went off: the clock looks at the time at once. */
    private val alarm = Channel<Unit>(Channel.CONFLATED)
    private var loop: Job? = null
    private var hrJob: Job? = null
    private var bikeJob: Job? = null

    private var stepsExcluded = 0
    private var stepsAtPause = 0
    private var lastJumpMark = 0
    private var slowSince = 0L
    private var fastFixes = 0
    /** Heart rate every 5 s as the journal keeps it, and what its average and maximum need. */
    private val hrSeries = StringBuilder()
    private var hrSum = 0L
    private var hrCount = 0
    private var hrMax = 0
    private var sketch = RouteSketch()
    private var lastHrSampleSec = -5
    private val pendingPoints = ArrayList<RoutePoint>()
    private var lastSaveAt = 0L
    private var lapStartMs = 0L
    private var lapStartM = 0.0
    /** Interval rounds from before the resets of the stopwatch: done, and out of how many. */
    private var earlierDone = 0
    private var earlierRounds = 0
    /** What goes into the journal while the workout runs is written in the order it happened. */
    private val journal = Mutex()
    /** What the bike says right now, null while it isn't connected. */
    private var bike: BikeData? = null
    private var bikeLostAt = 0L
    private var bikeSince = 0L
    /** Whether the voice has said that the bike is connected; no longer after it said that it isn't. */
    private var bikeGreeted = false
    /** The bike's own ride was looked at, and what came before this workout taken over or not. */
    private var bikeAsked = false
    /** Whether to take it over, when the rider has said so; otherwise only if it is of today. */
    private val _fromBike = MutableStateFlow<Boolean?>(null)
    val fromBike: StateFlow<Boolean?> = _fromBike.asStateFlow()
    private var takeOver: Boolean? = null
    /** Where this workout stood when the bike was last heard, to close the gap when it is back. */
    private class Anchor(val at: BikeMark, val activeMs: Long, val metres: Double)
    private var anchor: Anchor? = null
    private var bikeWasAway = false
    /** Up to where the bike's ride is in the journal, with this workout and without it. */
    private var mark: BikeMark? = null
    private var markBefore: BikeMark? = null
    private var markWrites = 0
    /** A ride that hasn't begun to move isn't paused for standing still. */
    private var rolled = false
    private var gpsSpeed = 0.0
    private var gpsSpeedAt = 0L
    private var watchHr: Int? = null
    private var watchHrAt = 0L

    private fun now() = SystemClock.elapsedRealtime()

    /** Starts a workout of [type] with the current settings. */
    fun start(type: ActivityType) {
        if (inProgress) return
        val s = settings
        val announce = s.announceFor(type)
        val breath = if (type == ActivityType.BREATH) s.breath else null
        val bio = if (type == ActivityType.BIO) s.bio else null
        val guided = breath != null || bio != null
        val program = if (guided) null else s.programFor(type)
        val gps = type.usesGps && graph.gps.hasPermission()
        _state.value = LiveWorkout(
            activity = type,
            program = program,
            breath = breath,
            bio = bio,
            timeEveryMs = if (guided) 0 else announce.timeEverySec * 1000L,
            distanceEveryM = if (type.usesGps) announce.distanceEveryM else 0,
            usesGps = gps,
            // A pace target applies to free runs and walks; interval phases have their own paces.
            targetPace = if (type.byPace && program == null) announce.targetPaceSec else 0,
            jumpCounter = type.countsJumps && s.jumpCounter && jumpSensor.available,
            maxHeartRate = s.maxHeartRate,
        )
        forget()
        countFromZero()
        graph.voice.warmUp(type)
        begin()
        graph.log.note("— ${type.title} · " + if (graph.batteryFree()) tr("батерия без ограничение", "battery unrestricted") else tr("батерията е ограничена от телефона", "battery restricted by the phone"))
        awake.hold(quiet = true)
        WorkoutService.start(context)

        if (gps) graph.gps.start(this, ::onLocation)
        if (type.countsSteps) steps.start { }
        if (_state.value.jumpCounter) {
            jumpSensor.start(s.jumpSensitivity, active = ::jumpsCount, onJump = ::onJump)
        }
        s.hrAddress?.let { graph.heartRate.connect(it, s.hrName) }
        watchHr = null
        hrJob = scope.launch { graph.heartRate.state.collect { mergeHeartRate() } }
        bike = null; bikeLostAt = 0; bikeGreeted = false; gpsSpeedAt = 0
        bikeAsked = false; bikeWasAway = false
        takeOver = _fromBike.value
        _fromBike.value = null
        markBefore = markNow()
        if (type == ActivityType.BIKE && s.bikeAddress != null) {
            graph.bike.hold(this)
            bikeJob = scope.launch { graph.bike.state.collect(::onBike) }
            scope.launch {
                usualUse = RangeMeter.usual(graph.repository.all())
                ride?.range?.usual = usualUse
            }
        }
        if (type == ActivityType.BIKE && gps) barometer.start()

        scope.launch {
            val id = graph.repository.insert(entity(now()))
            _state.update { it.copy(workoutId = id) }
        }
        loop = scope.launch {
            var due = now()
            var upDue = SystemClock.uptimeMillis()
            var checkedAt = due
            while (isActive) {
                val t = now()
                val eng = engine ?: break
                if (t - due > LATE_MS && eng.status != WorkoutStatus.PAUSED) overslept(t - due, SystemClock.uptimeMillis() - upDue)
                handle(eng.tick(t))
                if (eng.status == WorkoutStatus.FINISHED) break
                refresh(t)
                val live = _state.value
                awake.hold(quiet = eng.status != WorkoutStatus.PAUSED || live.autoPaused)
                // A little after the clock should have come to it by itself.
                val event = eng.nextEventIn(t)
                if (event == Long.MAX_VALUE) awake.cancelAlarm() else awake.wakeIn(event + 300) { alarm.trySend(Unit) }
                if (t - checkedAt > 30_000) {
                    checkedAt = t
                    WorkoutService.ensureForeground(context)
                }
                // Exactly on time for the next event, otherwise once a second for the numbers.
                val wait = eng.nextWakeIn(now())
                due = now() + wait
                upDue = SystemClock.uptimeMillis() + wait
                withTimeoutOrNull(wait) { alarm.receive() }
            }
        }
    }

    /** The clock came [lateMs] too late, although the phone was only awake for [upMs] of them. */
    private fun overslept(lateMs: Long, upMs: Long) {
        graph.log.note(
            if (upMs < lateMs / 2) tr("Телефонът заспа за ${lateMs / 1000} с по време на тренировка.", "The phone slept for ${lateMs / 1000} s during a workout.")
            else tr("Телефонът спря приложението за ${lateMs / 1000} с.", "The phone held the app up for ${lateMs / 1000} s."),
        )
        awake.renew()
        // Only the phone's own setting can help, so the home screen offers it again.
        if (!graph.batteryFree()) scope.launch { graph.settings.showBatteryTip() }
    }

    /** A clock and counters that have seen nothing yet, for the workout as it was set up. */
    private fun countFromZero() {
        val s = settings
        val live = _state.value
        val e = when {
            live.breath != null -> WorkoutEngine(0, live.breath.phases(), live.breath.rounds, s.countdownSec)
            live.bio != null -> WorkoutEngine(0, live.bio.phases(), live.bio.steps.size, s.countdownSec, live.bio::cues)
            else -> WorkoutEngine(live.timeEveryMs, live.program, s.countdownSec)
        }
        engine = e
        tracker = when {
            live.activity == ActivityType.BIKE -> DistanceTracker(live.distanceEveryM, maxSpeedMps = DistanceTracker.MAX_RIDE_MPS)
            live.activity.usesGps -> DistanceTracker(live.distanceEveryM)
            else -> null
        }
        ride = if (live.activity == ActivityType.BIKE) RideMeter(usualUse) else null
        rolled = false
        anchor = null
        gpsHeight = null
        paceCoach = if (live.targetPace > 0) PaceCoach(live.targetPace, s.paceToleranceSec) else null
        stepsExcluded = 0; stepsAtPause = 0; lastJumpMark = 0; slowSince = 0; fastFixes = 0
        sketch = RouteSketch(); pendingPoints.clear(); lapStartMs = 0; lapStartM = 0.0
        _state.update { it.copy(phases = e.phases) }
    }

    /** What is added up over the whole workout. */
    private fun forget() {
        hrSeries.clear(); hrSum = 0; hrCount = 0; hrMax = 0; lastHrSampleSec = -5
        earlierDone = 0; earlierRounds = 0
    }

    /** Sets the clock going, after the countdown if there is one. */
    private fun begin() {
        val e = engine ?: return
        if (_state.value.earlier.isEmpty()) _state.update { it.copy(startedAtWall = System.currentTimeMillis()) }
        handle(e.start(now()))
        publish()
    }

    /**
     * Takes back everything the workout has counted, from a pause only: it stands at 0:00, set up
     * as it was, and [resume] starts it from its beginning. Nothing of it stays in the journal.
     *
     * Only with the stopwatch all of it is kept: the clock begins again, and the time so far, the
     * laps, the heart rate and the calories go on into the total.
     */
    fun reset() {
        val e = engine?.takeIf { it.status == WorkoutStatus.PAUSED } ?: return
        graph.voice.stop()
        val was = _state.value
        val counted = e.accumulatedMs
        val adds = was.activity == ActivityType.FREE && counted >= MIN_COUNT_MS
        val keeps = adds || was.earlier.isNotEmpty()
        if (keeps) {
            earlierDone += roundsDone(was, counted)
            earlierRounds += rounds(was)
        } else {
            forget()
        }
        _state.update {
            LiveWorkout(
                workoutId = it.workoutId, activity = it.activity, program = it.program, breath = it.breath, bio = it.bio,
                timeEveryMs = it.timeEveryMs, distanceEveryM = it.distanceEveryM, usesGps = it.usesGps, targetPace = it.targetPace,
                jumpCounter = it.jumpCounter, heartRate = it.heartRate, hrConnection = it.hrConnection, maxHeartRate = it.maxHeartRate,
                bikeLink = it.bikeLink, battery = it.battery, startedAtWall = it.startedAtWall,
                earlier = if (adds) it.earlier + counted else it.earlier,
                laps = if (keeps) it.laps else emptyList(), kcal = if (keeps) it.kcal else null,
            )
        }
        countFromZero()
        // From zero means from zero: what was ridden before comes back only when asked for.
        bikeAsked = true
        putMark(markBefore)
        // These sensors go on counting; from here on is what counts.
        stepsExcluded = steps.steps
        stepsAtPause = steps.steps
        jumpSensor.reset()
        publish()
        if (chimes(_state.value, settings)) signal(Sound.MARK)
        if (settings.vibrate) haptics.phase()
        val kept = _state.value.earlier
        val id = was.workoutId
        if (id > 0) write {
            if (adds) graph.repository.addSplit(id, Split(SplitKind.COUNT, kept.size, kept.sum(), counted, 0.0, 0.0))
            if (!keeps) graph.repository.clear(id)
            graph.repository.update(entity(now()).copy(id = id))
        }
    }

    private fun write(what: suspend () -> Unit) { scope.launch { journal.withLock { what() } } }

    private fun jumpsCount(): Boolean {
        val s = _state.value
        return s.status == WorkoutStatus.RUNNING && s.currentPhase?.kind != PhaseKind.REST
    }

    /** Says [text] in the voice chosen for this activity. */
    private fun say(text: String, flush: Boolean = false) =
        graph.voice.speak(text, settings.voiceFor(_state.value.activity), flush)

    /** What a workout ends with is still true a minute later. */
    private fun sayLast(text: String) =
        graph.voice.speak(text, settings.voiceFor(_state.value.activity), flush = true, goodForMs = 60_000)

    /** Plays [sound] in the melody and as loud as set for the signals. */
    private fun signal(sound: Sound) = graph.chime.play(sound, settings.melody, settings.chimeVolume)

    /** Whether the voice speaks in this workout: always, unless the exercise is guided without words. */
    private fun talks(live: LiveWorkout = _state.value): Boolean =
        settings.voiceEnabled && (live.breath == null || settings.breathCue == BreathCue.VOICE) && live.bio?.guide != BioGuide.TONES

    /** How breathing is guided: with the voice turned off in Settings, tones stand in for it. */
    private fun breathGuide(s: AppSettings): BreathCue =
        if (s.breathCue == BreathCue.VOICE && !s.voiceEnabled) BreathCue.TONES else s.breathCue

    /** Whether a chime sounds: as set for workouts, and for breathing only if it isn't silent. */
    private fun chimes(live: LiveWorkout, s: AppSettings): Boolean = when {
        live.bio != null -> s.chimes || !talks(live)
        live.breath == null -> s.chimes
        else -> when (breathGuide(s)) {
            BreathCue.TONES -> true
            BreathCue.VOICE -> s.chimes
            BreathCue.SILENT -> false
        }
    }

    fun skipCountdown() { engine?.let { handle(it.skipCountdown(now())); publish() } }

    fun pause() {
        val e = engine ?: return
        if (!e.pause(now())) return
        onPaused()
        if (talks()) say(Phrases.PAUSE)
        publish()
    }

    private fun onPaused(stood: Boolean = false) {
        if (_state.value.activity == ActivityType.BIKE) keepMark()
        tracker?.newSegment(stood)
        if (!stood) {
            ride?.climb?.moved()
            anchor = null
        }
        stepsAtPause = steps.steps
    }

    fun resume() {
        val e = engine ?: return
        if (e.status == WorkoutStatus.IDLE) {
            // Reset before: from the beginning.
            stepsExcluded = steps.steps
            begin()
            return
        }
        if (!e.resume(now())) return
        stepsExcluded += steps.steps - stepsAtPause
        _state.update { it.copy(autoPaused = false) }
        slowSince = 0
        if (talks()) say(Phrases.RESUME)
        countOdometer(now())
        followBike(now())
        publish()
    }

    /** On to the next phase: into the pose at once, or out of it. */
    fun next() {
        val e = engine ?: return
        if (e.status != WorkoutStatus.RUNNING || _state.value.bio == null) return
        val events = e.skipPhase(now())
        _state.update { it.copy(phases = e.phases) }
        handle(events)
        publish()
    }

    /** Holds the pose [ms] longer. */
    fun extend(ms: Long = 30_000) {
        val e = engine ?: return
        if (_state.value.bio == null || e.currentPhase?.kind != PhaseKind.POSE_HOLD) return
        e.extendPhase(ms)
        if (settings.vibrate) haptics.tick()
        publish()
    }

    /** Tells the time so far every [sec] seconds from now on (0 = never), in this workout and in the next ones like it. */
    fun tellTimeEvery(sec: Int) {
        val e = engine ?: return
        val live = _state.value
        if (!inProgress || live.tellsEverySec.let { it == null || it == sec }) return
        val bio = live.bio?.copy(everySec = sec)
        if (bio != null) e.retell(bio::cues) else e.tellTimeEvery(sec * 1000L, now())
        _state.update { if (bio != null) it.copy(bio = bio) else it.copy(timeEveryMs = sec * 1000L) }
        scope.launch {
            graph.settings.setAnnounce(live.activity, settings.announceFor(live.activity).copy(timeEverySec = sec))
            // Asking to be told turns the voice on.
            if (sec > 0 && !settings.voiceEnabled && bio?.guide != BioGuide.TONES) graph.settings.setVoiceEnabled(true)
        }
    }

    fun togglePause() = if (_state.value.status == WorkoutStatus.RUNNING) pause() else resume()

    /** A manual lap ("Обиколка"). */
    fun lap() {
        val e = engine ?: return
        if (e.status != WorkoutStatus.RUNNING) return
        val t = e.activeMs(now())
        val dist = tracker?.distanceM ?: 0.0
        val s = _state.value
        val split = Split(SplitKind.LAP, s.laps.size + 1, s.earlierMs + t, t - lapStartMs, dist, dist - lapStartM)
        lapStartMs = t
        lapStartM = dist
        _state.update { it.copy(laps = it.laps + split) }
        if (settings.chimes) signal(Sound.MARK)
        say(Phrases.lap(split.index, split.durationMs, split.segmentM, s.activity.usesGps), flush = true)
        val id = s.workoutId
        if (id > 0) write { graph.repository.addSplit(id, split) }
    }

    /** Ends the workout and saves it. */
    fun finish(programDone: Boolean = false) {
        val e = engine ?: return
        if (!inProgress) return
        // Nothing done since it was reset: nothing to save or to sum up.
        val before = _state.value.earlierMs
        if (e.status == WorkoutStatus.IDLE && before == 0L) return discard()
        val t = now()
        val wasRunning = e.status != WorkoutStatus.COUNTDOWN || before > 0
        if (ride != null && e.status == WorkoutStatus.RUNNING) keepMark()
        e.finish(t)
        refresh(t, publishNow = false)
        stopSensors()
        val s = _state.value
        val breath = s.breath
        if (wasRunning && breath != null) {
            if (chimes(s, settings)) signal(Sound.FINISH)
            if (settings.vibrate) haptics.finish()
            if (breathGuide(settings) == BreathCue.VOICE) {
                val cycles = cyclesDone(s, e.accumulatedMs).takeIf { breath.technique != BreathTechnique.DRAIN }
                sayLast(Phrases.breathFinished(e.accumulatedMs, cycles, programDone))
            }
            else graph.voice.stop()
        } else if (wasRunning && s.bio != null) {
            if (chimes(s, settings)) signal(Sound.FINISH)
            if (settings.vibrate) haptics.finish()
            if (talks(s)) sayLast(PoseTalk.finished(e.accumulatedMs, programDone)) else graph.voice.stop()
        } else if (wasRunning) {
            if (settings.chimes) signal(Sound.FINISH)
            if (settings.vibrate) haptics.finish()
            sayLast(Phrases.finished(speechStats(before + e.accumulatedMs), s.activity, programDone))
        } else {
            graph.voice.stop()
        }
        _state.update { it.copy(status = WorkoutStatus.FINISHED, runningSince = null, accumulatedMs = e.accumulatedMs) }
        scope.launch {
            val id = awaitId()
            val final = _state.value
            if (final.earlierMs + final.accumulatedMs < 3_000) {
                if (id > 0) journal.withLock { graph.repository.delete(id) }
                putMark(markBefore)
                _state.value = LiveWorkout()
            } else {
                journal.withLock {
                    flushPoints(id)
                    graph.repository.update(entity(t, finished = true).copy(id = id))
                }
                _state.update { it.copy(savedId = id) }
                if (settings.healthConnect) graph.healthConnect.export(id)
            }
            if (!inProgress) awake.release()
        }
    }

    /** Stops the countdown: back to where it was started from. */
    fun cancelStart() {
        if (engine?.status != WorkoutStatus.COUNTDOWN) return
        if (_state.value.earlier.isEmpty()) return discard()
        graph.voice.stop()
        countFromZero()
        publish()
    }

    /** Ends without saving. */
    fun discard() {
        engine?.finish(now())
        stopSensors()
        awake.release()
        graph.voice.stop()
        val id = _state.value.workoutId
        if (_state.value.activity == ActivityType.BIKE) putMark(markBefore)
        _state.value = LiveWorkout()
        scope.launch {
            if (id > 0) journal.withLock { graph.repository.delete(id) } else awaitId().takeIf { it > 0 }?.let { graph.repository.delete(it) }
        }
    }

    /** Called when the summary screen has been shown. */
    fun clearFinished() {
        if (_state.value.status == WorkoutStatus.FINISHED) _state.value = LiveWorkout()
    }

    private suspend fun awaitId(): Long {
        repeat(50) {
            val id = _state.value.workoutId
            if (id > 0) return id
            delay(20)
        }
        return _state.value.workoutId
    }

    private fun stopSensors() {
        loop?.cancel(); loop = null
        awake.cancelAlarm()
        awake.hold(quiet = false)
        hrJob?.cancel(); hrJob = null
        bikeJob?.cancel(); bikeJob = null
        graph.bike.release(this)
        graph.gps.stop(this)
        steps.stop()
        jumpSensor.stop()
        barometer.stop()
        graph.heartRate.disconnect()
    }

    /** Heart rate sent by the Ritam app on a Wear OS watch. */
    fun onWatchHeartRate(bpm: Int) {
        watchHr = bpm
        watchHrAt = now()
        if (inProgress) mergeHeartRate()
    }

    /** A chest strap or watch over Bluetooth wins; otherwise the Wear OS watch, while it is fresh. */
    private fun mergeHeartRate() {
        val ble = graph.heartRate.state.value
        val watch = watchHr?.takeIf { now() - watchHrAt < 15_000 }
        _state.update {
            when {
                ble.connection == HeartRateState.Connection.CONNECTED && ble.bpm != null -> it.copy(heartRate = ble.bpm, hrConnection = ble.connection)
                watch != null -> it.copy(heartRate = watch, hrConnection = HeartRateState.Connection.CONNECTED)
                else -> it.copy(heartRate = ble.bpm, hrConnection = ble.connection)
            }
        }
    }

    // ---- events -----------------------------------------------------------------------------

    private fun handle(events: List<EngineEvent>) {
        if (events.isEmpty()) return
        val s = settings
        val live = _state.value
        val hasPhase = events.any { it is EngineEvent.PhaseStarted }
        val hasMark = events.any { it is EngineEvent.TimeMark }
        for (ev in events) when (ev) {
            is EngineEvent.CountdownTick -> {
                if (talks(live)) say(Phrases.countdown(ev.secondsLeft), flush = true)
                else if (chimes(live, s)) signal(Sound.TICK)
                if (s.vibrate) haptics.tick()
            }
            EngineEvent.Started -> {
                // A breathing exercise starts with its first breath's own cue, a series with its first pose.
                if (s.chimes && live.breath == null && live.bio == null) signal(Sound.GO)
                if (!hasPhase) say(Phrases.START, flush = true)
                countOdometer(now())
                followBike(now())
            }
            is EngineEvent.PhaseStarted -> if (ev.phase.kind.breath) {
                breathCue(ev.phase, live.breath ?: continue, s)
                _state.update { it.copy(phaseIndex = ev.index) }
            } else if (ev.phase.kind.pose) {
                val hold = ev.phase.kind == PhaseKind.POSE_HOLD
                // The words come as cues of the phase.
                if (chimes(live, s) && ev.index > 0) signal(if (hold) Sound.POSE_ON else Sound.POSE_OFF)
                if (s.vibrate && ev.index > 0) if (hold) haptics.tick() else haptics.phase()
                _state.update { it.copy(phaseIndex = ev.index) }
            } else {
                val p = ev.phase
                val type = live.activity
                val text = when (p.kind) {
                    PhaseKind.WORK -> Phrases.workStart(p.round, ev.rounds, type)
                    PhaseKind.REST -> Phrases.restStart(p.durationMs, type)
                    PhaseKind.WARMUP -> Phrases.warmupStart(p.durationMs)
                    PhaseKind.COOLDOWN -> Phrases.cooldownStart(p.durationMs)
                    else -> ""
                }
                if (s.chimes && ev.index > 0) signal(if (p.kind == PhaseKind.WORK) Sound.GO else Sound.REST)
                if (s.vibrate) haptics.phase()
                if (text.isNotEmpty()) say(text, flush = true)
                _state.update { it.copy(phaseIndex = ev.index) }
            }
            is EngineEvent.PhaseEnding -> {
                if (s.chimes) signal(Sound.TICK)
                if (s.vibrate) haptics.tick()
            }
            is EngineEvent.CueDue -> if (talks(live)) say(ev.cue.text, flush = ev.cue.now)
            else if (ev.cue.tone && chimes(live, s)) signal(Sound.MARK)
            EngineEvent.Halfway -> if (!hasMark) say(Phrases.HALFWAY)
            is EngineEvent.TimeMark -> {
                say(Phrases.timeMark(speechStats(ev.activeMs), live.activity, s.speech))
            }
            EngineEvent.ProgramComplete -> {
                _state.update { it.copy(programComplete = true) }
                scope.launch { finish(programDone = true) }
            }
        }
    }

    /** Says, sounds or buzzes the start of a breath, as chosen for breathing. */
    private fun breathCue(p: Phase, b: BreathPattern, s: AppSettings) {
        val cue = breathGuide(s)
        when (cue) {
            BreathCue.VOICE -> say(Phrases.breath(p.kind, b.technique, p.part), flush = true)
            BreathCue.TONES -> signal(
                when (p.kind) {
                    PhaseKind.INHALE -> Sound.BREATH_IN
                    PhaseKind.HOLD_IN, PhaseKind.HOLD_OUT -> Sound.BREATH_HOLD
                    else -> Sound.BREATH_OUT
                },
            )
            BreathCue.SILENT -> Unit
        }
        if (s.vibrate) when (p.kind) {
            PhaseKind.INHALE -> haptics.breathIn()
            PhaseKind.HOLD_IN, PhaseKind.HOLD_OUT -> haptics.breathHold()
            else -> haptics.breathOut()
        }
    }

    /** Breathing cycles, or poses, whose last phase is over by [activeMs]. A pose cut short isn't done. */
    private fun cyclesDone(s: LiveWorkout, activeMs: Long): Int {
        if (s.programComplete && s.breath != null) return s.rounds
        return s.phases.filter { it.round > 0 }.groupBy { it.round }.count { (_, ps) ->
            activeMs >= ps.last().endMs && ps.none { it.cut && it.kind == PhaseKind.POSE_HOLD }
        }
    }

    private fun speechStats(activeMs: Long): SpeechStats {
        val s = _state.value
        return SpeechStats(
            activeMs = activeMs,
            distanceM = tracker?.distanceM ?: 0.0,
            avgPaceSecPerKm = tracker?.averagePace(activeMs),
            heartRate = s.heartRate,
            steps = s.steps,
            cadence = s.cadence,
            jumps = s.jumps,
            avgPower = ride?.avgPower,
        )
    }

    private fun onJump(count: Int) {
        _state.update { it.copy(jumps = count) }
        val every = settings.announceFor(_state.value.activity).jumpsEvery
        if (every > 0 && count / every > lastJumpMark) {
            lastJumpMark = count / every
            val active = engine?.activeMs(now()) ?: 0
            say(Phrases.jumpMark(lastJumpMark * every, speechStats(active), settings.speech))
        }
    }

    private fun onLocation(loc: Location) {
        val e = engine ?: return
        val t = tracker ?: return
        val live = _state.value.activity
        val nowT = now()
        if (live == ActivityType.BIKE && loc.hasSpeed() && loc.accuracy <= 30f && (!loc.hasSpeedAccuracy() || loc.speedAccuracyMetersPerSecond <= 2f)) {
            gpsSpeed = if (loc.speed < 0.5f) 0.0 else loc.speed * 3.6
            gpsSpeedAt = nowT
        }
        // A connected bike knows better than the GPS whether it stands.
        if (settings.autoPauseFor(live) && bike?.speedKmh == null) autoPause(loc, e, nowT)
        if (e.status != WorkoutStatus.RUNNING) return
        val altitude = graph.gps.altitude(loc)
        if (altitude != null && (!loc.hasVerticalAccuracy() || loc.verticalAccuracyMeters <= 25f)) gpsHeight = altitude
        val fixTime = (loc.elapsedRealtimeNanos / 1_000_000).takeIf { it in (nowT - 10_000)..nowT } ?: nowT
        val activeAtFix = e.activeMs(fixTime)
        val r = t.onFix(
            GeoFix(
                activeMs = activeAtFix,
                lat = loc.latitude,
                lon = loc.longitude,
                accuracyM = if (loc.hasAccuracy()) loc.accuracy else 50f,
                altitude = altitude,
                speedMps = if (loc.hasSpeed()) loc.speed else null,
                // On the same clock as the workout's start and end, which exports need.
                wallMs = System.currentTimeMillis() - (nowT - fixTime),
            ),
        )
        if (!r.accepted) return
        val here = t.route.last()
        pendingPoints += here
        sketch.add(here)
        passed(r)
        _state.update { it.copy(distanceM = t.distanceM, route = sketch.points()) }
        val id = _state.value.workoutId
        if (pendingPoints.size >= 20 && id > 0) write { flushPoints(id) }
    }

    /** Keeps the kilometres and says the distances that were passed. */
    private fun passed(r: DistanceTracker.Result) {
        for (k in r.kilometres) {
            val s = _state.value
            // The rest of it was ridden before the app was started.
            if (!k.whole) continue
            val split = Split(SplitKind.KILOMETER, k.markM / 1000, k.atMs, k.splitMs, k.markM.toDouble(), k.stepM.toDouble())
            _state.update { it.copy(kilometres = it.kilometres + split) }
            if (s.workoutId > 0) write { graph.repository.addSplit(s.workoutId, split) }
        }
        for (m in r.marks) {
            if (settings.chimes) signal(Sound.MARK)
            say(Phrases.distanceMark(m.markM, m.stepM, m.atMs, m.splitMs, speechStats(m.atMs), settings.speech.let { if (m.whole) it else it.copy(split = false) }, _state.value.activity))
        }
    }

    // ---- the bike ---------------------------------------------------------------------------

    private fun onBike(b: BikeState) {
        val e = engine ?: return
        val t = now()
        if (b.live) {
            if (bike == null) bikeSince = t
            bike = b.data
            bikeLostAt = 0
            countOdometer(t)
            followBike(t)
        } else if (bike != null) {
            bike = null
            bikeWasAway = true
            bikeLostAt = t
            slowSince = 0
            tracker?.odometerLost(e.activeMs(t))?.let(::passed)
        }
        showRide(t)
        _state.update { it.copy(bikeLink = b.link, distanceM = tracker?.distanceM ?: it.distanceM) }
        autoPauseByBike(e, t)
    }

    private fun countOdometer(t: Long) {
        val e = engine?.takeIf { it.status == WorkoutStatus.RUNNING } ?: return
        val b = bike ?: return
        tracker?.onOdometer(e.activeMs(t), b.odometerM ?: return, standing = b.stands)?.let(::passed)
    }

    /**
     * Keeps this workout in step with the ride the bike counts by itself. What was ridden before the
     * app was started is taken over as soon as the bike has told it; and when the bike was out of
     * reach for a while, whatever the phone has missed meanwhile.
     */
    private fun followBike(t: Long) {
        val e = engine?.takeIf { it.status == WorkoutStatus.RUNNING && it.phases.isEmpty() } ?: return
        val b = bike ?: return
        val at = BikeMark.of(b) ?: return
        val way = tracker ?: return
        val before = anchor
        if (!bikeAsked) {
            // Its answers come one by one, and a ride of last week is only known by when it began.
            if (b.trip.startedAt == null && t - bikeSince < ANSWER_MS) return
            bikeAsked = true
            BikeMark.ridden(b, markBefore, System.currentTimeMillis())?.takeIf { it.much && (takeOver ?: it.fresh) }?.let { takeOver(it, e, t) }
        } else if (bikeWasAway && before != null && BikeMark.same(before.at, at) && at.odometer >= before.at.odometer && at.sec >= before.at.sec) {
            val metres = before.metres + (at.odometer - before.at.odometer) - way.distanceM
            val ms = before.activeMs + (at.sec - before.at.sec) * 1000 - e.activeMs(t)
            // A little is only how the two count; the clock never goes back.
            add(if (metres > GAP_M) metres else 0.0, if (ms > GAP_MS) ms else 0, e, t, null)
        }
        bikeWasAway = false
        anchor = Anchor(at, e.activeMs(t), way.distanceM)
    }

    /** Puts what the bike has ridden so far in front of this workout. */
    private fun takeOver(r: Ridden, e: WorkoutEngine, t: Long): Boolean {
        val metres = r.metres - (tracker?.distanceM ?: 0.0)
        if (metres < Ridden.LEAST_M) return false
        val ms = (r.ms - e.activeMs(t)).coerceAtLeast(0)
        add(metres, ms, e, t, bike?.trip?.takeIf { r.whole })
        _state.update {
            it.copy(takenM = it.takenM + metres, takenMs = it.takenMs + ms, bikeAheadM = null, startedAtWall = it.startedAtWall - ms)
        }
        say(Phrases.tookOver(e.activeMs(t), tracker?.distanceM ?: 0.0))
        graph.log.note(tr("Поети от велосипеда: ${metres.roundToInt()} м, ${ms / 1000} с.", "Taken over from the bike: ${metres.roundToInt()} m, ${ms / 1000} s."))
        return true
    }

    private fun add(metres: Double, ms: Long, e: WorkoutEngine, t: Long, trip: BikeTrip?) {
        if (metres <= 0 && ms <= 0) return
        e.takeOver(ms, t)
        val active = e.activeMs(t)
        tracker?.takeOver(metres, active)
        ride?.takeOver(ms, metres, active, tracker?.distanceM ?: 0.0, trip)
        lapStartMs += ms
        lapStartM += metres
        _state.update { it.copy(distanceM = tracker?.distanceM ?: it.distanceM) }
        publish()
    }

    /** The rider wants all that the bike has ridden in this workout, also what was left out before. */
    fun takeFromBike() {
        val e = engine?.takeIf { inProgress && it.phases.isEmpty() && (it.status == WorkoutStatus.RUNNING || it.status == WorkoutStatus.PAUSED) } ?: return
        val r = BikeMark.ridden(bike ?: return, markBefore, System.currentTimeMillis()) ?: return
        if (!takeOver(r, e, now())) return
        if (e.status == WorkoutStatus.RUNNING) anchor = null
        if (settings.vibrate) haptics.tick()
    }

    /** What could be taken over now, for the home screen: null when there is nothing worth it. */
    fun waiting(b: BikeData): Ridden? = BikeMark.ridden(b, markNow(), System.currentTimeMillis())?.takeIf { it.much }

    /** Says before the start whether the workout goes on from the bike's own ride or begins at zero. */
    fun goOnFromBike(yes: Boolean) { _fromBike.value = yes }

    private fun markNow(): BikeMark? = if (markWrites > 0) mark else BikeMark.parse(settings.bikeMark)

    private fun putMark(m: BikeMark?) {
        if (m == markNow()) return
        mark = m
        markWrites++
        scope.launch {
            try {
                val text = m?.toString()
                graph.settings.setBikeMark(text)
                // What is written shows in the settings a moment later; until then [mark] holds.
                withTimeoutOrNull(5_000) { graph.settings.flow.first { it.bikeMark == text || mark != m } }
            } finally {
                markWrites--
            }
        }
    }

    /** All that the bike has ridden up to now belongs to this workout. */
    private fun keepMark() {
        val e = engine ?: return
        val last = anchor
        val heard = bike
        if (heard != null) BikeMark.of(heard)?.let(::putMark)
        // Out of reach: then it is where it was heard last and what the phone has measured since.
        else if (last != null) putMark(
            last.at.copy(
                odometer = last.at.odometer + ((tracker?.distanceM ?: 0.0) - last.metres).toLong().coerceAtLeast(0),
                sec = last.at.sec + ((e.activeMs(now()) - last.activeMs) / 1000).coerceAtLeast(0),
            ),
        )
    }

    private val BikeData.stands: Boolean get() = standing == true || (speedKmh ?: 1.0) < 1.0

    /** The speed from the bike, or from the GPS while its last word is fresh. */
    private fun speedAt(t: Long): Double? = bike?.speedKmh ?: gpsSpeed.takeIf { gpsSpeedAt > 0 && t - gpsSpeedAt < 5_000 }

    private fun showRide(t: Long) {
        val b = bike
        _state.update {
            it.copy(
                speedNow = speedAt(t), speedMax = ride?.maxSpeedKmh?.takeIf { v -> v > 0 }, power = b?.riderPower, cadence = b?.cadence, battery = b?.battery ?: it.battery,
                bikeM = b?.tripM, bikeMs = b?.trip?.movingSec?.times(1000), bikeAvg = b?.trip?.avgKmh,
                motorPower = b?.motorPower, mode = b?.modeName, odometerM = b?.odometerM ?: it.odometerM,
            )
        }
    }

    /** Once a second: what the ride adds up to, and what the voice has to say about the bike. */
    private fun refreshRide(e: WorkoutEngine, t: Long) {
        val meter = ride ?: return
        if (e.status == WorkoutStatus.RUNNING) {
            val way = tracker?.distanceM ?: 0.0
            meter.tick(e.activeMs(t), speedAt(t), bike, way)
            meter.climb.tick(e.activeMs(t), way, gpsHeight, barometer.height())
            gpsHeight = null
            val climb = meter.climb
            _state.update {
                it.copy(
                    rangeKm = meter.range.left(way)?.toInt(), riderShare = meter.riderShare, modes = meter.modes,
                    ascentM = if (climb.measured) climb.ascent.roundToInt() else null,
                    altitudeM = climb.altitude?.takeIf { graph.gps.overSea }?.roundToInt(), gradient = climb.gradient,
                )
            }
            val battery = bike?.battery
            // The battery may come a little after the rest.
            if (bike != null && !bikeGreeted && (battery != null || t - bikeSince > 10_000)) {
                bikeGreeted = true
                say(Phrases.bikeConnected(battery))
            }
            if (battery != null && meter.lowBattery(battery)) {
                if (settings.vibrate) haptics.phase()
                say(Phrases.battery(battery))
            }
            // It is often back in a moment; only a longer silence is worth a word.
            if (bikeGreeted && bikeLostAt > 0 && t - bikeLostAt > 15_000) {
                bikeGreeted = false
                say(Phrases.BIKE_LOST)
            }
        }
        showRide(t)
        val ahead = bike?.takeIf { e.phases.isEmpty() && bikeAsked }?.let { BikeMark.ridden(it, markBefore, System.currentTimeMillis()) }?.let { it.metres - (tracker?.distanceM ?: 0.0) }
        _state.update { it.copy(bikeAheadM = ahead?.takeIf { m -> m >= Ridden.LEAST_M }) }
        autoPauseByBike(e, t)
    }

    /** The bike tells at once that it stands, so the clock doesn't have to wait as long as with the GPS. */
    private fun autoPauseByBike(e: WorkoutEngine, t: Long) {
        val b = bike?.takeIf { it.speedKmh != null } ?: return
        if (!settings.autoPauseFor(ActivityType.BIKE)) return
        if (!b.stands) rolled = true
        when {
            e.status == WorkoutStatus.RUNNING && b.stands -> {
                if (slowSince == 0L) slowSince = t
                if (rolled && t - slowSince > 3_000) pauseByItself(e, t)
            }
            e.status == WorkoutStatus.RUNNING -> slowSince = 0
            e.status == WorkoutStatus.PAUSED && _state.value.autoPaused && !b.stands && (b.speedKmh ?: 0.0) >= 3.0 -> resume()
        }
    }

    private fun pauseByItself(e: WorkoutEngine, t: Long) {
        if (!e.pause(t)) return
        onPaused(stood = true)
        _state.update { it.copy(autoPaused = true) }
        say(Phrases.AUTO_PAUSE)
        publish()
    }

    private fun autoPause(loc: Location, e: WorkoutEngine, nowT: Long) {
        val speed = if (loc.hasSpeed()) loc.speed else return
        val s = _state.value
        if (e.status == WorkoutStatus.RUNNING) {
            if (speed < 0.6f) {
                if (slowSince == 0L) slowSince = nowT
                if (nowT - slowSince > 8_000) pauseByItself(e, nowT)
            } else {
                slowSince = 0
            }
        } else if (e.status == WorkoutStatus.PAUSED && s.autoPaused) {
            fastFixes = if (speed > 1.3f) fastFixes + 1 else 0
            if (fastFixes >= 2) {
                fastFixes = 0
                resume()
            }
        }
    }

    private suspend fun flushPoints(id: Long) {
        if (id <= 0 || pendingPoints.isEmpty()) return
        val batch = pendingPoints.toList()
        pendingPoints.clear()
        graph.repository.addPoints(id, batch)
    }

    // ---- derived numbers --------------------------------------------------------------------

    private fun refresh(t: Long, publishNow: Boolean = true) {
        val e = engine ?: return
        val active = e.activeMs(t)
        val s = settings
        val live = _state.value
        graph.gps.checkStale()
        if (watchHr != null) mergeHeartRate()
        val stepCount = if (live.activity.countsSteps) (steps.steps - stepsExcluded - if (live.status == WorkoutStatus.PAUSED) steps.steps - stepsAtPause else 0).coerceAtLeast(0) else 0
        val total = live.earlierMs + active
        val sec = (total / 1000).toInt()
        live.heartRate?.let { bpm ->
            if (e.status == WorkoutStatus.RUNNING && sec - lastHrSampleSec >= 5) {
                lastHrSampleSec = sec
                if (hrCount > 0) hrSeries.append(',')
                hrSeries.append(sec).append(':').append(bpm)
                hrSum += bpm
                hrCount++
                hrMax = maxOf(hrMax, bpm)
            }
        }
        val paceNow = if (e.status == WorkoutStatus.RUNNING && live.activity.byPace) tracker?.currentPace(active) else null
        paceCoach?.let { coach ->
            if (e.status == WorkoutStatus.RUNNING) {
                coach.update(active, paceNow, tracker?.distanceM ?: 0.0)?.let { zone ->
                    if (s.vibrate && zone != PaceZone.ON_TARGET) haptics.phase()
                    say(Phrases.paceAdvice(zone, paceNow ?: coach.targetSecPerKm.toDouble()))
                }
            }
        }
        _state.update {
            it.copy(
                paceNow = paceNow,
                paceZone = if (e.status == WorkoutStatus.RUNNING) paceCoach?.zone else null,
                paceAvg = tracker?.averagePace(active),
                steps = stepCount,
                cadence = if (it.activity == ActivityType.BIKE) it.cadence else if (e.status == WorkoutStatus.RUNNING) steps.cadence() else null,
                jumpRate = if (e.status == WorkoutStatus.RUNNING) jumpSensor.rate() else null,
                kcal = ride?.let { r -> Calories.ofRide(r.joules, r.poweredMs, r.pedalMs, s.body, active, tracker?.distanceM ?: 0.0) }
                    ?: Calories.estimate(it.activity, s.weightKg, total, tracker?.distanceM ?: 0.0, it.jumps),
            )
        }
        refreshRide(e, t)
        if (publishNow) publish()
        if (t - lastSaveAt > 15_000 && live.workoutId > 0 && e.status != WorkoutStatus.FINISHED) {
            lastSaveAt = t
            if (ride != null && e.status == WorkoutStatus.RUNNING) keepMark()
            write {
                flushPoints(live.workoutId)
                graph.repository.update(entity(t).copy(id = live.workoutId))
            }
        }
    }

    /** Copies the engine's clock into the published state. */
    private fun publish() {
        val e = engine ?: return
        _state.update {
            it.copy(
                // Reset, it waits the way a paused one does.
                status = if (e.status == WorkoutStatus.IDLE) WorkoutStatus.PAUSED else e.status,
                ready = e.status == WorkoutStatus.IDLE,
                phases = e.phases,
                countdownEndsAt = e.countdownEndsAt,
                accumulatedMs = e.accumulatedMs,
                runningSince = e.runningSince,
                phaseIndex = e.phaseIndex,
                programComplete = e.programComplete,
            )
        }
    }

    private fun rounds(s: LiveWorkout): Int = if (s.breath != null || s.bio != null) s.rounds else s.phases.count { it.kind == PhaseKind.WORK }

    private fun roundsDone(s: LiveWorkout, active: Long): Int =
        if (s.breath != null || s.bio != null) cyclesDone(s, active)
        else s.phases.withIndex().count { (i, p) ->
            p.kind == PhaseKind.WORK && (i < s.phaseIndex || (i == s.phaseIndex && active >= p.endMs) || s.programComplete)
        }

    private fun entity(t: Long, finished: Boolean = false): WorkoutEntity {
        val s = _state.value
        val e = engine
        val active = e?.activeMs(t) ?: s.accumulatedMs
        // Reset and not begun again, there is nothing of the new count to miss yet.
        val begun = s.earlier.isEmpty() || active > 0
        return WorkoutEntity(
            activity = s.activity,
            startedAt = s.startedAtWall,
            endedAt = System.currentTimeMillis(),
            activeMs = s.earlierMs + active,
            distanceM = tracker?.distanceM ?: 0.0,
            steps = s.steps,
            jumps = s.jumps,
            avgHr = if (hrCount == 0) null else (hrSum.toDouble() / hrCount).roundToInt(),
            maxHr = hrMax.takeIf { hrCount > 0 },
            kcal = s.kcal,
            program = s.breath?.saved ?: s.bio?.saved ?: s.program?.name,
            roundsDone = earlierDone + if (begun) roundsDone(s, active) else 0,
            rounds = earlierRounds + if (begun) rounds(s) else 0,
            finished = finished,
            hrSeries = hrSeries.toString().ifEmpty { null },
            maxSpeed = ride?.maxSpeedKmh?.takeIf { it > 0 },
            avgPower = ride?.avgPower,
            maxPower = ride?.maxPower?.takeIf { ride?.avgPower != null },
            avgCadence = ride?.avgCadence,
            batteryStart = ride?.batteryStart,
            batteryEnd = ride?.batteryEnd,
            rideSeries = ride?.saved,
            ascent = ride?.climb?.takeIf { it.measured }?.ascent?.roundToInt(),
            avgMotor = ride?.avgMotorPower,
            riderShare = ride?.riderShare,
            rideModes = ride?.let { RideMode.write(it.modes) },
            odometerM = ride?.odometerM,
            takenM = s.takenM.takeIf { it > 0 },
            takenMs = s.takenMs.takeIf { it > 0 },
            bodyKg = settings.weightKg.takeIf { it > 0 && s.kcal != null },
            poweredMs = ride?.poweredMs?.takeIf { it > 0 },
            pedalMs = ride?.pedalMs,
        )
    }

    private companion object {
        /** Less than this on the stopwatch isn't worth keeping when it is reset. */
        const val MIN_COUNT_MS = 1_000L
        /** A clock this much behind isn't just busy. */
        const val LATE_MS = 3_000L
        /** What the phone may miss of a ride without having to be put right. */
        const val GAP_M = 50.0
        const val GAP_MS = 10_000L
        /** For so long the bike may take to tell when its ride began. */
        const val ANSWER_MS = 4_000L
    }
}
