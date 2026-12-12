package bg.evolution.ritam.voice

import bg.evolution.ritam.core.ActivityType
import bg.evolution.ritam.core.BgNumbers
import bg.evolution.ritam.core.BgPhrases
import bg.evolution.ritam.core.BreathTechnique
import bg.evolution.ritam.core.Gender
import bg.evolution.ritam.core.I18n
import bg.evolution.ritam.core.Lang
import bg.evolution.ritam.core.Noun
import bg.evolution.ritam.core.PaceZone
import bg.evolution.ritam.core.PhaseKind
import bg.evolution.ritam.core.SpeechContent
import bg.evolution.ritam.core.SpeechStats
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

/**
 * Everything the coach can say in Bulgarian, one utterance per line, for building the Dimitar
 * pronunciation table (tools/voice). Runs only when RITAM_CORPUS names the output file.
 */
class VoiceCorpusTest {
    @Test fun writeCorpus() {
        val path = System.getenv("RITAM_CORPUS")
        assumeTrue(path != null)
        I18n.lang = Lang.BG
        val out = linkedSetOf<String>()
        out += corpus()
        File(path!!).writeText(out.joinToString("\n") + "\n")
    }

    companion object {
        /** Every utterance shape, with the numbers each can carry. */
        fun corpus(): List<String> = buildList {
            val p = BgPhrases
            val seconds = (0..3 * 3600) + (1..10).map { it * 3600 + 61 } + listOf(5 * 3600 + 59 * 60 + 59)
            for (s in seconds) {
                add(p.elapsed(s * 1000L))
                add(p.restStart(s * 1000L, ActivityType.RUN))
                add(p.restStart(s * 1000L, ActivityType.ROPE))
                add(p.warmupStart(s * 1000L))
                add(p.cooldownStart(s * 1000L))
                // "за" joins the number after it, so every duration follows it once.
                add(p.jumpMark(100, SpeechStats(s * 1000L), SpeechContent(heartRate = false)))
            }
            for (m in 0..60_000 step 10) add(BgPhrases.distanceRounded(m.toDouble()).replaceFirstChar { it.uppercase() } + ".")
            for (pace in 60..3600) add("Средно темпо: " + p.pace(pace.toDouble()) + ".")
            for (pace in 60..1800 step 5) {
                add(p.paceAdvice(PaceZone.SLOW, pace.toDouble()))
                add(p.paceAdvice(PaceZone.FAST, pace.toDouble()))
            }
            add(p.paceAdvice(PaceZone.ON_TARGET, 300.0))
            val steps = listOf(100, 250, 500, 1000, 2000, 5000)
            for (step in steps) for (k in 1..50) {
                val mark = step * k
                add(p.distanceMark(mark, step, mark * 330L, step * 330L, SpeechStats(mark * 330L, avgPaceSecPerKm = 330.0, heartRate = 150), SpeechContent()))
            }
            for (n in 1..250) {
                add("Пулс " + BgNumbers.words(n, Gender.MASCULINE) + ".")
                add("Каденс " + BgNumbers.words(n, Gender.MASCULINE) + ".")
            }
            for (n in (1..3000) + (3000..100_000 step 7)) {
                add(BgNumbers.count(n, Noun.STEP).replaceFirstChar { it.uppercase() } + ".")
                add(BgNumbers.count(n, Noun.JUMP).replaceFirstChar { it.uppercase() } + ".")
            }
            for (j in listOf(50, 100, 150, 200, 500, 1000)) {
                add(p.jumpMark(j, SpeechStats(j * 600L, heartRate = 140), SpeechContent()))
            }
            for (rounds in 1..60) for (round in 1..rounds) {
                add(p.workStart(round, rounds, ActivityType.RUN))
                add(p.workStart(round, rounds, ActivityType.ROPE))
            }
            for (i in 1..200) {
                add(p.lap(i, 65_000L + i * 1000L, 1000.0 + i * 10, withDistance = true))
                add(p.lap(i, 65_000L, 0.0, withDistance = false))
            }
            for (type in ActivityType.entries) for (done in listOf(true, false)) {
                add(p.finished(SpeechStats(1_865_000L, distanceM = 5230.0, avgPaceSecPerKm = 356.0, jumps = 320), type, done))
                add(p.timeMark(SpeechStats(605_000L, distanceM = 1830.0, avgPaceSecPerKm = 331.0, heartRate = 151, steps = 1500, cadence = 170, jumps = 900), type, SpeechContent(steps = true)))
            }
            for (n in 0..20) add(p.countdown(n))
            add(p.START); add(p.PAUSE); add(p.AUTO_PAUSE); add(p.RESUME); add(p.GPS_LOST); add(p.HR_LOST); add(p.TEST); add(p.HALFWAY)
            // Breathing: the cues, and the summary after any number of cycles.
            for (t in BreathTechnique.entries) for (k in PhaseKind.entries.filter { it.breath }) for (first in listOf(true, false)) {
                add(p.breath(k, t, first))
            }
            for (n in 0..99) for (done in listOf(true, false)) add(p.breathFinished(4_000L + n * 19_000L, n, done))
            for (s in 1..3600) add(p.breathFinished(s * 1000L, 4, true))
            for (n in 1..200) {
                add(BgNumbers.ordinal(n).replaceFirstChar { it.uppercase() } + " кръг от десет.")
                add(BgNumbers.ordinal(n, Gender.FEMININE).replaceFirstChar { it.uppercase() } + " обиколка.")
            }
        }
    }
}
