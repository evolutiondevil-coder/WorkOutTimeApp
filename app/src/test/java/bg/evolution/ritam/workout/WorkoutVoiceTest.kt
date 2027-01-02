package bg.evolution.ritam.workout

import android.Manifest
import android.app.AlarmManager
import android.app.Application
import android.content.Intent
import android.hardware.Sensor
import android.hardware.SensorManager
import android.location.Location
import android.location.LocationManager
import android.media.AudioTrack
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import androidx.test.core.app.ApplicationProvider
import bg.evolution.ritam.settle
import bg.evolution.ritam.AppGraph
import bg.evolution.ritam.core.ActivityType
import bg.evolution.ritam.core.BioGuide
import bg.evolution.ritam.core.BioSeries
import bg.evolution.ritam.core.BreathCue
import bg.evolution.ritam.core.BreathPattern
import bg.evolution.ritam.core.BreathTechnique
import bg.evolution.ritam.core.I18n
import bg.evolution.ritam.core.Lang
import bg.evolution.ritam.core.PhaseKind
import bg.evolution.ritam.core.Phrases
import bg.evolution.ritam.core.Pose
import bg.evolution.ritam.core.VoicePreset
import bg.evolution.ritam.data.AppSettings
import bg.evolution.ritam.sensors.GpsState
import bg.evolution.ritam.sensors.GpsTracker
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowAudioTrack
import org.robolectric.shadows.ShadowSensor
import org.robolectric.shadows.ShadowSensorManager
import org.robolectric.shadows.ShadowSystemClock
import org.robolectric.util.ReflectionHelpers
import java.time.Duration
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

/** Whole workouts, from "Start" to what comes out of the speaker. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "bg")
class WorkoutVoiceTest {
    private val graph by lazy { AppGraph.get(ApplicationProvider.getApplicationContext()) }

    /** Every sentence that was really played, and by whom. */
    private val heard = ArrayList<Pair<String, VoicePreset>>()
    private val speaker = ShadowAudioTrack.OnAudioDataWrittenListener { _, bytes, _ ->
        val now = graph.voice.state.value
        val said = (now.speaking ?: return@OnAudioDataWrittenListener) to (now.speakingVoice ?: return@OnAudioDataWrittenListener)
        if (bytes.any { it != 0.toByte() }) synchronized(heard) { if (heard.lastOrNull() != said) heard += said }
    }

    @Before fun start() {
        I18n.lang = Lang.BG
        runBlocking { graph.settings.resetAll() }
        ShadowAudioTrack.addAudioDataListener(speaker)
    }

    @After fun end() {
        graph.workout.leaveForGood()
        graph.voice.stop()
        // A sentence still on its way would wait for a clock that the next test sets back.
        until { waiting.get() == 0 }
        ShadowAudioTrack.removeAudioDataListener(speaker)
        graph.settle()
    }

    /** Sentences on their way to the speaker, which takes real time while the workout's clock is moved by hand. */
    private val waiting by lazy { ReflectionHelpers.getField<AtomicInteger>(graph.voice, "recordedWaiting") }

    /** Lets time pass on the workout's clock until [check] holds, but not while the voice still has something to say. */
    private fun until(check: () -> Boolean): Boolean {
        repeat(8_000) {
            if (check()) return true
            shadowOf(Looper.getMainLooper()).idleFor(if (waiting.get() > 0) 1 else 50, TimeUnit.MILLISECONDS)
            Thread.sleep(2)
        }
        return check()
    }

    private fun set(done: (AppSettings) -> Boolean, change: suspend () -> Unit) {
        runBlocking { change() }
        assertThat(until { done(graph.settings.current) }).isTrue()
    }

    private fun heardNow() = synchronized(heard) { heard.toList() }

    @Test fun everyBreathIsSpokenInTheVoiceChosenForBreathing() {
        for (exercise in listOf(BreathPattern.relax(cycles = 2), BreathPattern.box(sideSec = 3, cycles = 2), BreathPattern.own(4, 2, 6, 2, cycles = 2), BreathPattern.drain())) {
            set({ it.breath == exercise && it.breathCue == BreathCue.VOICE && it.voiceFor(ActivityType.BREATH) == VoicePreset.RAYA }) {
                graph.settings.setBreathCue(BreathCue.SILENT)
                graph.settings.setBreath(exercise)
                graph.settings.setBreathTechnique(exercise.technique)
                graph.settings.setVoice(ActivityType.BREATH, VoicePreset.RAYA)
            }
            synchronized(heard) { heard.clear() }
            graph.workout.start(ActivityType.BREATH)
            assertThat(until { graph.workout.state.value.status == WorkoutStatus.FINISHED }).isTrue()
            assertThat(until { heardNow().any { "Дишането приключи" in it.first } }).isTrue()
            assertThat(heardNow().map { it.second }.toSet()).containsExactly(VoicePreset.RAYA)
            val phases = exercise.phases().map { Phrases.breath(it.kind, exercise.technique, it.part) }
            val spoken = heardNow().map { it.first }
            assertThat(spoken.take(3)).containsExactly("Три", "Две", "Едно").inOrder()
            assertThat(spoken.drop(3).dropLast(1)).isEqualTo(phases)
            until { graph.voice.state.value.speaking == null }
            graph.workout.clearFinished()
        }
    }

    /** Every sentence of a series is heard, in order and in its own voice. */
    @Test fun aBioenergeticSeriesIsGuidedFromStartToEnd() {
        for (guide in listOf(BioGuide.FULL, BioGuide.BRIEF)) {
            set({ it.bioGuide == guide && it.bioSeries == BioSeries.BOW && it.bio.poses.all { p -> p.holdSec == 45 } && it.voiceFor(ActivityType.BIO) == VoicePreset.KALOYAN }) {
                graph.settings.setVoice(ActivityType.BIO, VoicePreset.KALOYAN)
                graph.settings.setBioGuide(guide)
                graph.settings.setBioSeries(BioSeries.BOW)
                for (p in BioSeries.BOW.poses) graph.settings.setBioHold(p, 45)
            }
            synchronized(heard) { heard.clear() }
            val session = graph.settings.current.bio
            graph.workout.start(ActivityType.BIO)
            assertThat(until { graph.workout.state.value.status == WorkoutStatus.FINISHED }).isTrue()
            assertThat(until { heardNow().any { "Упражненията приключиха" in it.first } }).isTrue()
            assertThat(heardNow().map { it.second }.toSet()).containsExactly(VoicePreset.KALOYAN)
            val spoken = heardNow().map { it.first }
            assertThat(spoken.take(3)).containsExactly("Три", "Две", "Едно").inOrder()
            assertThat(spoken.drop(3).dropLast(1)).isEqualTo(session.phases().flatMap(session::cues).map { it.text })
            until { graph.voice.state.value.speaking == null }
            until { graph.workout.state.value.savedId != null }
            graph.workout.clearFinished()
        }
    }

    /** "Next" cuts a hold short and the voice goes on with the next pose. */
    @Test fun nextGoesOnToTheNextPose() {
        set({ it.bioSeries == BioSeries.BOW && it.bioGuide == BioGuide.BRIEF }) {
            graph.settings.setBioGuide(BioGuide.BRIEF)
            graph.settings.setBioSeries(BioSeries.BOW)
        }
        graph.workout.start(ActivityType.BIO)
        assertThat(until { graph.workout.state.value.let { it.phases.getOrNull(it.phaseIndex) }?.kind == PhaseKind.POSE_HOLD }).isTrue()
        assertThat(until { heardNow().any { "Остани така" in it.first } }).isTrue()
        graph.workout.next()
        assertThat(until { graph.workout.state.value.let { it.phases.getOrNull(it.phaseIndex) }?.let { it.kind == PhaseKind.POSE_READY && it.pose == Pose.BEND } == true }).isTrue()
        assertThat(until { heardNow().any { it.first == "Наклон напред." } }).isTrue()
    }

    @Test fun silentBreathingSaysNothing() {
        set({ it.breathCue == BreathCue.SILENT && it.breathTechnique == BreathTechnique.BOX && it.box.cycles == 1 }) {
            graph.settings.setBreath(BreathPattern.box(sideSec = 2, cycles = 1))
            graph.settings.setBreathTechnique(BreathTechnique.BOX)
            graph.settings.setBreathCue(BreathCue.SILENT)
        }
        graph.workout.start(ActivityType.BREATH)
        assertThat(until { graph.workout.state.value.status == WorkoutStatus.FINISHED }).isTrue()
        until { graph.workout.state.value.savedId != null }
        assertThat(heardNow()).isEmpty()
    }

    private val live get() = graph.workout.state.value

    /** Reset from a pause, a workout is at 0:00 with nothing in the journal, and starts again from its beginning. */
    @Test fun aResetWorkoutBeginsAgain() {
        graph.workout.start(ActivityType.FREE)
        assertThat(until { live.status == WorkoutStatus.RUNNING && live.workoutId > 0 && live.activeMs(SystemClock.elapsedRealtime()) > 20_000 }).isTrue()
        graph.workout.lap()
        assertThat(until { runBlocking { graph.repository.detail(live.workoutId)!!.laps.size } == 1 }).isTrue()
        // Only from a pause.
        graph.workout.reset()
        assertThat(live.laps).hasSize(1)
        graph.workout.pause()
        graph.workout.reset()
        assertThat(live.status).isEqualTo(WorkoutStatus.PAUSED)
        assertThat(live.ready).isTrue()
        assertThat(live.accumulatedMs).isEqualTo(0)
        val first = live.earlierMs
        assertThat(first).isAtLeast(20_000)
        // The laps belong to all of it.
        assertThat(live.laps).hasSize(1)
        val id = live.workoutId
        // If the phone went off now, it would be there.
        assertThat(until { runBlocking { graph.repository.detail(id)!! }.let { it.laps.size == 1 && it.workout.activeMs == first && it.counts.map { c -> c.durationMs } == listOf(first) } }).isTrue()
        // It waits for as long as it takes.
        shadowOf(Looper.getMainLooper()).idleFor(30, TimeUnit.SECONDS)
        assertThat(live.activeMs(SystemClock.elapsedRealtime())).isEqualTo(0)

        synchronized(heard) { heard.clear() }
        graph.workout.resume()
        assertThat(live.status).isEqualTo(WorkoutStatus.COUNTDOWN)
        assertThat(live.ready).isFalse()
        assertThat(until { live.status == WorkoutStatus.RUNNING && live.activeMs(SystemClock.elapsedRealtime()) > 8_000 }).isTrue()
        assertThat(until { "Старт" in heardNow().lastOrNull()?.first.orEmpty() }).isTrue()
        assertThat(heardNow().map { it.first }.take(3)).containsExactly("Три", "Две", "Едно").inOrder()
        graph.workout.finish()
        assertThat(until { live.savedId != null }).isTrue()
        val saved = runBlocking { graph.repository.detail(id)!! }
        val second = live.accumulatedMs
        assertThat(second).isIn(8_000L..19_000L)
        assertThat(saved.workout.activeMs).isEqualTo(first + second)
        assertThat(saved.counts.map { it.durationMs }).containsExactly(first, second).inOrder()
        assertThat(saved.laps).hasSize(1)
        assertThat(until { "Общо време: " + Phrases.duration(first + second) in heardNow().last().first }).isTrue()
        graph.workout.clearFinished()
    }

    /** Ended while it runs, without a pause before, the voice tells all of the time. */
    @Test fun theEndTellsTheWholeTime() {
        graph.workout.start(ActivityType.FREE)
        assertThat(until { live.status == WorkoutStatus.RUNNING && live.activeMs(SystemClock.elapsedRealtime()) > 12_000 }).isTrue()
        synchronized(heard) { heard.clear() }
        graph.workout.finish()
        assertThat(until { live.savedId != null && "приключи" in heardNow().lastOrNull()?.first.orEmpty() }).isTrue()
        val saved = runBlocking { graph.repository.detail(live.savedId!!)!! }.workout.activeMs
        assertThat(heardNow().last().first).contains("Общо време: " + Phrases.duration(saved))
        graph.workout.clearFinished()
    }

    /** What the stopwatch had counted before a reset isn't lost by ending or calling off the next count. */
    @Test fun theTotalOutlivesTheNextCount() {
        graph.workout.start(ActivityType.FREE)
        assertThat(until { live.workoutId > 0 && live.activeMs(SystemClock.elapsedRealtime()) > 15_000 }).isTrue()
        val id = live.workoutId
        val began = live.startedAtWall
        graph.workout.pause()
        graph.workout.reset()
        val first = live.earlierMs
        // Called off in the countdown: it waits again.
        graph.workout.resume()
        assertThat(live.status).isEqualTo(WorkoutStatus.COUNTDOWN)
        graph.workout.cancelStart()
        assertThat(live.ready).isTrue()
        assertThat(live.earlierMs).isEqualTo(first)
        // Begun and reset at once: nothing to add.
        graph.workout.resume()
        graph.workout.skipCountdown()
        graph.workout.pause()
        graph.workout.reset()
        assertThat(live.earlier).containsExactly(first)

        synchronized(heard) { heard.clear() }
        graph.workout.finish()
        assertThat(until { live.savedId != null }).isTrue()
        val saved = runBlocking { graph.repository.detail(id)!! }
        assertThat(saved.workout.finished).isTrue()
        assertThat(saved.workout.startedAt).isEqualTo(began)
        assertThat(saved.workout.activeMs).isEqualTo(first)
        assertThat(saved.counts.map { it.durationMs }).containsExactly(first)
        assertThat(until { heardNow().any { "Общо време: " + Phrases.duration(first) in it.first } }).isTrue()
        graph.workout.clearFinished()
        // The next workout has nothing of it.
        graph.workout.start(ActivityType.FREE)
        assertThat(live.earlier).isEmpty()
        graph.workout.cancelStart()
        assertThat(until { !graph.workout.inProgress }).isTrue()
    }

    /** Leaving after a reset saves nothing, from the notification or the watch too. */
    @Test fun nothingIsSavedAfterAReset() {
        for (leave in listOf<() -> Unit>({ graph.workout.discard() }, { graph.workout.finish() })) {
            graph.workout.start(ActivityType.WALK)
            assertThat(until { live.workoutId > 0 && live.activeMs(SystemClock.elapsedRealtime()) > 15_000 }).isTrue()
            val id = live.workoutId
            graph.workout.pause()
            graph.workout.reset()
            leave()
            assertThat(until { !graph.workout.inProgress && runBlocking { graph.repository.detail(id) } == null }).isTrue()
            assertThat(live.status).isEqualTo(WorkoutStatus.IDLE)
        }
    }

    /** An exercise that was shortened, held longer and reset is whole again. */
    @Test fun aResetSeriesHasItsPhasesBack() {
        set({ it.bioSeries == BioSeries.BOW }) { graph.settings.setBioSeries(BioSeries.BOW) }
        graph.workout.start(ActivityType.BIO)
        val whole = live.phases
        graph.workout.skipCountdown()
        graph.workout.next()
        graph.workout.extend()
        assertThat(live.phases).isNotEqualTo(whole)
        graph.workout.pause()
        graph.workout.reset()
        assertThat(live.phases).isEqualTo(whole)
        assertThat(live.currentPhase).isNull()
        graph.workout.resume()
        graph.workout.skipCountdown()
        assertThat(live.phaseIndex).isEqualTo(0)
    }

    /** Steps walked in a pause, or while a reset workout waits, are not counted. */
    @Test fun stepsBeginAgainAfterAReset() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        shadowOf(app).grantPermissions(Manifest.permission.ACTIVITY_RECOGNITION)
        val sensors = shadowOf(app.getSystemService(SensorManager::class.java))
        sensors.addSensor(ShadowSensor.newInstance(Sensor.TYPE_STEP_COUNTER))
        val w = WorkoutController(graph)
        fun walk(total: Int) {
            sensors.sendSensorEventToListeners(ShadowSensorManager.createSensorEvent(1, Sensor.TYPE_STEP_COUNTER).also { it.values[0] = total.toFloat() })
            shadowOf(Looper.getMainLooper()).idleFor(1_100, TimeUnit.MILLISECONDS)
        }
        try {
            w.start(ActivityType.WALK)
            w.skipCountdown()
            walk(5_000); walk(5_100)
            assertThat(w.state.value.steps).isEqualTo(100)
            w.pause()
            walk(5_110)
            assertThat(w.state.value.steps).isEqualTo(100)
            w.reset()
            walk(5_130)
            assertThat(w.state.value.steps).isEqualTo(0)
            w.resume()
            w.skipCountdown()
            walk(5_137)
            assertThat(w.state.value.steps).isEqualTo(7)
            // Ended from a pause: what was walked in it isn't counted either.
            w.pause()
            walk(5_200)
            w.finish()
            assertThat(w.state.value.steps).isEqualTo(7)
        } finally {
            w.leaveForGood()
        }
    }

    /** Changed on the way, the time is told at the new marks, and the choice is kept for the next workout. */
    @Test fun howOftenTheTimeIsToldChangesOnTheWay() {
        set({ it.announceFor(ActivityType.FREE).timeEverySec == 300 }) {
            graph.settings.setAnnounce(ActivityType.FREE, graph.settings.current.announceFor(ActivityType.FREE).copy(timeEverySec = 300))
        }
        graph.workout.start(ActivityType.FREE)
        assertThat(until { live.activeMs(SystemClock.elapsedRealtime()) > 70_000 }).isTrue()
        graph.workout.pause()
        assertThat(until { waiting.get() == 0 && graph.voice.state.value.speaking == null }).isTrue()
        graph.workout.tellTimeEvery(30)
        assertThat(live.tellsEverySec).isEqualTo(30)
        synchronized(heard) { heard.clear() }
        graph.workout.resume()
        assertThat(until { live.activeMs(SystemClock.elapsedRealtime()) > 100_000 }).isTrue()
        assertThat(until { heardNow().any { "Минута и половина" in it.first || "минута и тридесет" in it.first } }).isTrue()
        assertThat(heardNow().map { it.first }.first()).isEqualTo(Phrases.RESUME)
        assertThat(heardNow()).hasSize(2)
        assertThat(until { graph.settings.current.announceFor(ActivityType.FREE).timeEverySec == 30 }).isTrue()
        graph.workout.pause()
        graph.workout.reset()
        assertThat(live.tellsEverySec).isEqualTo(30)
    }

    private val app get() = ApplicationProvider.getApplicationContext<Application>()
    private val alarms get() = shadowOf(graph.context.getSystemService(AlarmManager::class.java)).scheduledAlarms

    private fun stopwatchEvery30s() {
        set({ it.announceFor(ActivityType.FREE).timeEverySec == 30 && it.batteryTipDismissed }) {
            graph.settings.setAnnounce(ActivityType.FREE, graph.settings.current.announceFor(ActivityType.FREE).copy(timeEverySec = 30))
            graph.settings.dismissBatteryTip()
        }
        graph.workout.start(ActivityType.FREE)
        assertThat(until { live.activeMs(SystemClock.elapsedRealtime()) > 32_000 && waiting.get() == 0 }).isTrue()
    }

    /** The phone fell asleep for minutes: awake again, the voice tells the time it is, once. */
    @Test fun aPhoneThatSleptIsToldTheTimeItIs() {
        stopwatchEvery30s()
        synchronized(heard) { heard.clear() }
        ShadowSystemClock.advanceBy(Duration.ofMillis(190_000))
        assertThat(until { heardNow().isNotEmpty() && waiting.get() == 0 }).isTrue()
        val active = live.activeMs(SystemClock.elapsedRealtime())
        assertThat(active).isIn(222_000L..229_000L)
        assertThat(heardNow()).hasSize(1)
        assertThat(heardNow().single().first).contains("три минути и четиридесет и ")
        // The next one is on time, and the home screen offers the phone's setting again.
        assertThat(until { heardNow().size == 2 && waiting.get() == 0 }).isTrue()
        assertThat(heardNow().last().first).isEqualTo(Phrases.elapsed(240_000))
        assertThat(until { !graph.settings.current.batteryTipDismissed }).isTrue()
        assertThat(until { graph.log.notes.any { Regex("за.(189|190).с").containsMatchIn(it) } }).isTrue()
    }

    /** The alarm wakes the clock without its own timer having run out. */
    @Test fun theAlarmTellsTheTimeWhenTheTimerSleeps() {
        stopwatchEvery30s()
        synchronized(heard) { heard.clear() }
        val alarm = alarms.single { it.onAlarmListener != null }
        val now = SystemClock.elapsedRealtime()
        assertThat(alarm.type).isEqualTo(AlarmManager.ELAPSED_REALTIME_WAKEUP)
        assertThat(alarm.triggerAtMs - now).isIn(0L..30_300L)
        ShadowSystemClock.advanceBy(Duration.ofMillis(alarm.triggerAtMs - now))
        assertThat(until { heardNow().size == 1 && waiting.get() == 0 }).isTrue()
        assertThat(heardNow().single().first).isEqualTo(Phrases.elapsed(60_000))
    }

    /** The phone is kept awake for as long as the workout goes on and no longer. */
    @Test fun thePhoneIsKeptAwakeOnlyDuringAWorkout() {
        val awake = ReflectionHelpers.getField<Any>(graph.workout, "awake")
        val lock = ReflectionHelpers.getField<PowerManager.WakeLock>(awake, "lock")
        fun silence() = ReflectionHelpers.getField<AudioTrack?>(awake, "track")
        assertThat(lock.isHeld).isFalse()
        stopwatchEvery30s()
        assertThat(lock.isHeld).isTrue()
        assertThat(until { silence()?.playState == AudioTrack.PLAYSTATE_PLAYING }).isTrue()
        graph.workout.pause()
        assertThat(until { silence() == null && alarms.none { it.onAlarmListener != null } }).isTrue()
        assertThat(lock.isHeld).isTrue()
        graph.workout.resume()
        assertThat(until { silence() != null && alarms.any { it.onAlarmListener != null } }).isTrue()
        graph.workout.finish()
        assertThat(until { live.savedId != null && silence() == null && !lock.isHeld }).isTrue()
        assertThat(alarms.none { it.onAlarmListener != null }).isTrue()
        graph.workout.clearFinished()
    }

    /** The service stays until the last sentence is over, and a workout begun at once isn't left without it. */
    @Test fun theServiceStaysForTheLastWords() {
        stopwatchEvery30s()
        val service = Robolectric.buildService(WorkoutService::class.java, Intent()).create().startCommand(0, 1)
        val s = shadowOf(service.get())
        assertThat(s.isForegroundStopped).isFalse()
        assertThat(s.lastForegroundNotification).isNotNull()
        var early = false
        graph.workout.finish()
        assertThat(until { if (s.isStoppedBySelf && graph.voice.busy) early = true; s.isStoppedBySelf }).isTrue()
        assertThat(early).isFalse()
        assertThat(heardNow().last().first).contains("приключи")
        assertThat(s.isForegroundStopped).isTrue()
        graph.workout.clearFinished()
        // The next workout on the same service is in the foreground again.
        graph.workout.start(ActivityType.FREE)
        service.startCommand(0, 2)
        assertThat(s.isForegroundStopped).isFalse()
        graph.workout.discard()
        assertThat(until { s.isForegroundStopped }).isTrue()
        service.destroy()
    }

    /** Turned on only after the start, the GPS is used from then on. */
    @Test fun gpsTurnedOnLaterIsUsed() {
        shadowOf(app).grantPermissions(Manifest.permission.ACCESS_FINE_LOCATION)
        val lm = shadowOf(app.getSystemService(LocationManager::class.java))
        lm.setProviderEnabled(LocationManager.GPS_PROVIDER, false)
        val gps = GpsTracker(app)
        var fixes = 0
        gps.start(this) { fixes++ }
        assertThat(gps.status.value.state).isEqualTo(GpsState.DISABLED)
        lm.setProviderEnabled(LocationManager.GPS_PROVIDER, true)
        until { gps.status.value.state == GpsState.SEARCHING }
        lm.simulateLocation(Location(LocationManager.GPS_PROVIDER).apply {
            latitude = 42.7; longitude = 23.3; accuracy = 5f; time = System.currentTimeMillis(); elapsedRealtimeNanos = SystemClock.elapsedRealtimeNanos()
        })
        assertThat(until { fixes == 1 }).isTrue()
        assertThat(gps.status.value.state).isEqualTo(GpsState.GOOD)
        gps.stop(this)
    }

    @Test fun eachActivityStartsInItsOwnVoice() {
        set({ it.voiceFor(ActivityType.FREE) == VoicePreset.BORIS && it.voiceFor(ActivityType.WALK) == VoicePreset.MARTIN }) {
            graph.settings.setVoice(ActivityType.WALK, VoicePreset.MARTIN)
            graph.settings.setVoice(ActivityType.FREE, VoicePreset.BORIS)
        }
        for ((type, voice) in listOf(ActivityType.FREE to VoicePreset.BORIS, ActivityType.WALK to VoicePreset.MARTIN, ActivityType.ROPE to VoicePreset.IVA)) {
            synchronized(heard) { heard.clear() }
            graph.workout.start(type)
            assertThat(until { "Старт" in heardNow().lastOrNull()?.first.orEmpty() }).isTrue()
            assertThat(heardNow().map { it.second }.toSet()).containsExactly(voice)
            graph.workout.discard()
            until { !graph.workout.inProgress }
        }
    }
}
