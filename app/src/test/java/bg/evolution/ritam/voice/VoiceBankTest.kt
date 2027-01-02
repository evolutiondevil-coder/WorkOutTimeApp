package bg.evolution.ritam.voice

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import bg.evolution.ritam.core.ActivityType
import bg.evolution.ritam.core.BgNumbers
import bg.evolution.ritam.core.BgPhrases
import bg.evolution.ritam.core.BgPosePhrases
import bg.evolution.ritam.core.BreathPattern
import bg.evolution.ritam.core.BreathTechnique
import bg.evolution.ritam.core.DrainPart
import bg.evolution.ritam.core.I18n
import bg.evolution.ritam.core.Lang
import bg.evolution.ritam.core.Noun
import bg.evolution.ritam.core.PaceZone
import bg.evolution.ritam.core.PhaseKind
import bg.evolution.ritam.core.Pose
import bg.evolution.ritam.core.Side
import bg.evolution.ritam.core.SpeechContent
import bg.evolution.ritam.core.SpeechStats
import bg.evolution.ritam.core.VoicePreset
import bg.evolution.ritam.core.capitalizeFirst
import com.google.common.collect.Range
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.sqrt

/** The recorded voices can say everything the coach says, word for word. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class VoiceBankTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val units by lazy { VoiceBank.readUnits(context) }

    @Before fun bulgarian() { I18n.lang = Lang.BG }

    /** What the phrases of [text] say, with the endings they were recorded with. */
    private fun said(text: String) = SpeechPlan.of(text, units::containsKey).joinToString(" ") { it.trimEnd(',', '~') }.replace(",", "")

    private fun wanted(text: String) = text.lowercase().filterNot { it in ",„“" }.let { if (it.last() in ".!") it else "$it." }

    @Test fun everySentenceIsSaidWordForWord() {
        val wrong = everything().filter { said(it) != wanted(it) }.take(20).toList()
        assertWithMessage("sentences without a recording").that(wrong).isEmpty()
    }

    @Test fun rareNumbersKeepTheirWords() {
        // Not recorded as they are; the words come from other phrases.
        for (text in listOf(
            "Сто двадесет и три километра.",
            "Разстояние: сто седемдесет и пет километра и двеста метра.",
            "Общо време: четиридесет часа.",
        )) assertThat(said(text).filter { it.isLetter() || it == ' ' }).isEqualTo(wanted(text).filter { it.isLetter() || it == ' ' })
    }

    @Test fun wordsNobodyRecordedAreLeftOut() {
        assertThat(SpeechPlan.of("Пауза. Продължаваме, приятелю.", units::containsKey).first()).isEqualTo("пауза.")
        assertThat(SpeechPlan.of("Hello there", units::containsKey)).isEmpty()
        assertThat(SpeechPlan.of("", units::containsKey)).isEmpty()
    }

    @Test fun usesTheLongestPhrases() {
        assertThat(SpeechPlan.of("Пет километра. Време от старта: двадесет и осем минути и пет секунди.", units::containsKey))
            .containsExactly("пет километра.", "време от старта:", "двадесет и осем минути,", "и пет секунди.").inOrder()
        assertThat(SpeechPlan.of("Три", units::containsKey)).containsExactly("три.")
    }

    @Test fun everyVoiceSpeaks() {
        val sentence = "Един километър. Време от старта: пет минути и дванадесет секунди."
        for (v in VoicePreset.choices(Lang.BG)) {
            val bank = VoiceBank.of(context, v)!!
            val pcm = bank.say(sentence)
            assertWithMessage("$v").that(pcm.durationMs).isIn(Range.closed(3_000L, 9_000L))
            assertWithMessage("$v").that(level(pcm.samples)).isIn(Range.closed(0.03, 0.35))
            assertThat(bank.say(sentence, rate = 1.5f).durationMs).isIn(Range.closed(pcm.durationMs * 100 / 155, pcm.durationMs * 100 / 145))
            assertThat(bank.say(sentence, pitch = 1.2f).durationMs).isIn(Range.closed(pcm.durationMs - 5, pcm.durationMs + 5))
            // Phrases from all over the file: there is a voice in each, and it starts and ends quietly.
            for (unit in units.keys.sorted().filterIndexed { i, _ -> i % 25 == v.ordinal }) {
                val clip = bank.clip(unit)
                assertWithMessage("$v $unit").that(clip.size).isIn(Range.closed(VoiceBank.RATE / 8, VoiceBank.RATE * 5))
                assertWithMessage("$v $unit").that(level(clip)).isGreaterThan(0.02)
                assertWithMessage("$v $unit").that(abs(clip.first().toInt()) + abs(clip.last().toInt())).isLessThan(1_500)
            }
        }
    }

    /** Even at the slowest speaking rate a breath's instruction is over before the breath is. */
    @Test fun breathingInstructionsFitTheirPhase() {
        val phases = (BreathPattern.relax().phases() + BreathPattern.drain().phases()).distinctBy { it.kind to it.part }
        assertThat(phases).hasSize(4 + 13)
        for (v in VoicePreset.choices(Lang.BG)) for (p in phases) {
            val text = BgPhrases.breath(p.kind, if (p.part == null) BreathTechnique.RELAX else BreathTechnique.DRAIN, p.part)
            assertWithMessage("$v $text").that(VoiceBank.of(context, v)!!.say(text, rate = 0.6f).durationMs).isIn(Range.closed(if (p.kind == PhaseKind.HOLD_IN) 700L else 1_500L, p.durationMs - 300))
        }
    }

    @Test fun onlyTheVoiceInUseStaysOpen() {
        val iva = VoiceBank.of(context, VoicePreset.IVA)
        assertThat(VoiceBank.of(context, VoicePreset.IVA)).isSameInstanceAs(iva)
        assertThat(VoiceBank.of(context, VoicePreset.BORIS)).isNotSameInstanceAs(iva)
        assertThat(VoiceBank.of(context, VoicePreset.MARIA)).isNull()
    }

    /** Sentences as the app plays them, for listening and measuring. Runs only when RITAM_VOICES names a folder. */
    @Test fun writeSentences() {
        val dir = System.getenv("RITAM_VOICES")
        assumeTrue(dir != null)
        for (v in VoicePreset.choices(Lang.BG)) File(dir!!, "sentences.txt").readLines().forEachIndexed { i, text ->
            val x = VoiceBank.of(context, v)!!.say(text).samples
            val bytes = ByteBuffer.allocate(x.size * 2).order(ByteOrder.LITTLE_ENDIAN).apply { x.forEach(::putShort) }.array()
            File(dir, "${v.recordings}_%02d.raw".format(i)).writeBytes(bytes)
        }
    }

    private fun level(x: ShortArray): Double = sqrt(x.sumOf { (it / 32768.0) * (it / 32768.0) } / x.size)

    companion object {
        /** Every sentence of the coach, with the numbers each can carry. */
        fun everything(): Sequence<String> = sequence {
            val p = BgPhrases
            for (s in (0..3 * 3600) + (3 * 3600..24 * 3600 step 611)) {
                val ms = s * 1000L
                yield(p.elapsed(ms))
                yield("Време от старта: " + p.duration(ms) + ".")
            }
            for (s in 0..1800) {
                yield(p.restStart(s * 1000L, ActivityType.RUN))
                yield(p.restStart(s * 1000L, ActivityType.ROPE))
                yield(p.warmupStart(s * 1000L))
                yield(p.cooldownStart(s * 1000L))
            }
            for (m in 0..60_990 step 10) yield("Разстояние: " + p.distanceRounded(m.toDouble()) + ".")
            for (pace in 60..3600) yield("Средно темпо: " + p.pace(pace.toDouble()) + ".")
            for (pace in 60..1800 step 5) for (zone in PaceZone.entries) yield(p.paceAdvice(zone, pace.toDouble()))
            for (step in listOf(250, 500, 1000, 2000, 5000)) for (k in 1..60_000 / step) {
                val mark = step * k
                yield(p.distanceMark(mark, step, mark * 330L, step * 330L, SpeechStats(mark * 330L, avgPaceSecPerKm = 330.0, heartRate = 150), SpeechContent()))
            }
            for (n in 1..250) {
                val stats = SpeechStats(300_000L, heartRate = n, steps = 1500 + n, cadence = n, jumps = n * 7)
                yield(p.timeMark(stats, ActivityType.RUN, SpeechContent(steps = true)))
                yield(p.jumpMark(n * 50, stats, SpeechContent()))
            }
            for (n in (1..3000) + (3000..99_999 step 37)) yield(BgNumbers.count(n, Noun.STEP).capitalizeFirst() + ".")
            for (n in (1..3000) + (3000..20_000 step 37)) yield(BgNumbers.count(n, Noun.JUMP).capitalizeFirst() + ".")
            for (rounds in 1..99) for (round in 1..rounds) for (type in listOf(ActivityType.RUN, ActivityType.ROPE)) yield(p.workStart(round, rounds, type))
            for (i in 1..200) {
                yield(p.lap(i, 65_000L + i * 1000L, 1000.0 + i * 10, withDistance = true))
                yield(p.lap(i, 65_000L, 0.0, withDistance = false))
                for (done in listOf(true, false)) yield(p.breathFinished(4_000L + i * 19_000L, i, done))
            }
            for (type in ActivityType.entries) for (done in listOf(true, false)) {
                yield(p.finished(SpeechStats(1_865_000L, distanceM = 5230.0, avgPaceSecPerKm = 356.0, jumps = 320), type, done))
                yield(p.timeMark(SpeechStats(605_000L, distanceM = 1830.0, avgPaceSecPerKm = 331.0, heartRate = 151, steps = 1500, cadence = 170, jumps = 900), type, SpeechContent(steps = true)))
            }
            // On the bike.
            for (step in ActivityType.BIKE.distanceSteps.filter { it > 0 }) for (m in step..200_000 step step) {
                val ms = m * 150L + 7_000
                yield(p.distanceMark(m, step, ms, step * 149L, SpeechStats(ms, avgPaceSecPerKm = ms / (m / 1000.0) / 1000, heartRate = 131), SpeechContent(), ActivityType.BIKE))
            }
            for (kmh in 1..60) for (watts in listOf(3, 4, 118, 400, 460, kmh * 6 + 5)) {
                yield(p.finished(SpeechStats(5_465_000L, distanceM = 31_230.0, avgPaceSecPerKm = 3600.0 / kmh, avgPower = watts), ActivityType.BIKE, true))
            }
            for (percent in 0..100) yieldAll(listOf(p.bikeConnected(percent), p.battery(percent)))
            yieldAll(listOf(p.bikeConnected(null), p.BIKE_LOST))
            for (min in 1..720 step 7) yield(p.tookOver(min * 61_000L, min * 273.0))
            for (km in 1..199) yield(p.finished(SpeechStats(km * 151_000L, distanceM = km * 1_003.0, avgPaceSecPerKm = 151.0), ActivityType.BIKE, false))
            for (n in 0..20) yield(p.countdown(n))
            yieldAll(listOf(p.START, p.PAUSE, p.AUTO_PAUSE, p.RESUME, p.GPS_LOST, p.HR_LOST, p.TEST, p.HALFWAY, p.breathFinished(4_000L, 0, false)))
            val b = BgPosePhrases
            for (pose in Pose.entries) {
                yieldAll(listOf(b.name(pose), b.leave(pose), b.half(pose)) + b.steps(pose, null) + b.steps(pose, Side.RIGHT) + b.reminders(pose))
                for (sec in Pose.MIN_SEC..Pose.MAX_SEC + 60) yield(b.hold(pose, sec * 1000L))
            }
            yieldAll(listOf(b.turnOver, b.otherLeg, b.tenLeft, b.rest, b.feel))
            for (sec in 1..3 * 3600) for (done in listOf(true, false)) yield(b.finished(sec * 1000L, done))
            for (t in BreathTechnique.entries) for (k in PhaseKind.entries.filter { it.breath }) yield(p.breath(k, t))
            for (part in DrainPart.entries) for (k in listOf(PhaseKind.INHALE, PhaseKind.HOLD_IN, PhaseKind.EXHALE)) yield(p.breath(k, BreathTechnique.DRAIN, part))
            for (s in 0..900) yield(p.breathFinished(s * 1000L, null, complete = s % 2 == 0))
        }
    }
}
