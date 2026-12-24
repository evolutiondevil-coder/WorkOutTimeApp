package bg.evolution.ritam.workout

import android.os.Looper
import androidx.test.core.app.ApplicationProvider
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
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowAudioTrack
import org.robolectric.util.ReflectionHelpers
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
        graph.workout.discard()
        graph.voice.stop()
        ShadowAudioTrack.removeAudioDataListener(speaker)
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
        for (exercise in listOf(BreathPattern.relax(cycles = 2), BreathPattern.box(sideSec = 3, cycles = 2), BreathPattern.own(4, 2, 6, 2, cycles = 2))) {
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
            val phases = exercise.phases().map { Phrases.breath(it.kind, exercise.technique, it.round <= 1) }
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
