package bg.evolution.ritam.core

import bg.evolution.ritam.data.AppSettings
import bg.evolution.ritam.ui.workout.breathProgress
import bg.evolution.ritam.ui.workout.lungs
import bg.evolution.ritam.workout.LiveWorkout
import bg.evolution.ritam.workout.WorkoutStatus
import com.google.common.truth.Truth.assertThat
import org.junit.After
import org.junit.Before
import org.junit.Test

class BreathPatternTest {
    @Before fun bulgarian() { I18n.lang = Lang.BG }
    @After fun back() { I18n.lang = Lang.BG }

    /** Titles keep a number with the word after it on one line; compared here with plain spaces. */
    private fun title(saved: String) = programTitle(ActivityType.BREATH, saved).replace('\u00A0', ' ')

    private fun List<Phase>.shape() = map { it.kind to (it.durationMs / 1000).toInt() }

    @Test fun drWeilsFourSevenEight() {
        val p = BreathPattern.relax()
        assertThat(p.counts).isEqualTo("4-7-8")
        assertThat(p.saved).isEqualTo("478:4-7-8")
        // Breathe out fully once, then four cycles of 4 in, 7 hold, 8 out, with no hold when empty.
        val phases = p.phases()
        assertThat(phases.first().kind).isEqualTo(PhaseKind.CLEANSE)
        assertThat(phases.first().round).isEqualTo(0)
        assertThat(phases.drop(1).shape()).isEqualTo(
            List(4) { listOf(PhaseKind.INHALE to 4, PhaseKind.HOLD_IN to 7, PhaseKind.EXHALE to 8) }.flatten(),
        )
        assertThat(phases.last().round).isEqualTo(4)
        assertThat(p.totalSec).isEqualTo(4 + 4 * 19)
        // Each phase starts where the one before it ends.
        phases.zipWithNext().forEach { (a, b) -> assertThat(b.startMs).isEqualTo(a.startMs + a.durationMs) }
    }

    @Test fun fourSevenEightStaysWithinWhatDrWeilAdvises() {
        assertThat(BreathPattern.relax(cycles = 20).cycles).isEqualTo(BreathPattern.RELAX_MAX_CYCLES)
        assertThat(BreathPattern.relax(cycles = 0).cycles).isEqualTo(1)
        assertThat(BreathPattern.relax(cleanseSec = 30).cleanseSec).isEqualTo(10)
        // Without the first breath out the exercise starts with breathing in.
        val plain = BreathPattern.relax(cycles = 2, cleanseSec = 0)
        assertThat(plain.phases().first().kind).isEqualTo(PhaseKind.INHALE)
        assertThat(plain.totalSec).isEqualTo(38)
    }

    @Test fun boxBreathingHasFourEqualSides() {
        val p = BreathPattern.box(sideSec = 6, cycles = 5)
        assertThat(p.counts).isEqualTo("6-6-6-6")
        assertThat(p.saved).isEqualTo("box:6-6-6-6")
        assertThat(p.phases()).hasSize(20)
        assertThat(p.phases().take(4).shape()).containsExactly(
            PhaseKind.INHALE to 6, PhaseKind.HOLD_IN to 6, PhaseKind.EXHALE to 6, PhaseKind.HOLD_OUT to 6,
        ).inOrder()
        assertThat(p.totalSec).isEqualTo(120)
        assertThat(BreathPattern.box(sideSec = 1).inhaleSec).isEqualTo(2)
        assertThat(BreathPattern.box(sideSec = 60).inhaleSec).isEqualTo(BreathPattern.MAX_PHASE_SEC)
        assertThat(BreathPattern.box(cycles = 500).cycles).isEqualTo(BreathPattern.MAX_CYCLES)
    }

    /** Two through the nose and out as at a candle, a deep one, three light, three medium held ones, and one HUFF. */
    @Test fun autogenicDrainage() {
        val p = BreathPattern.drain()
        assertThat(p.saved).isEqualTo("ad:4-3-6")
        assertThat(p.rounds).isEqualTo(10)
        val phases = p.phases()
        val calm = listOf(PhaseKind.INHALE to 4, PhaseKind.EXHALE to 6)
        val held = listOf(PhaseKind.INHALE to 4, PhaseKind.HOLD_IN to 3, PhaseKind.EXHALE to 6)
        assertThat(phases.shape()).isEqualTo(
            calm + calm + listOf(PhaseKind.INHALE to 5, PhaseKind.EXHALE to 7) + List(6) { held }.flatten() +
                listOf(PhaseKind.INHALE to 5, PhaseKind.HOLD_IN to 3, PhaseKind.EXHALE to 7),
        )
        assertThat(phases.groupBy { it.part }.mapValues { (_, ps) -> ps.map { it.round }.distinct() }).containsExactly(
            DrainPart.CANDLE, listOf(1, 2), DrainPart.DEEP, listOf(3), DrainPart.LIGHT, listOf(4, 5, 6),
            DrainPart.MEDIUM, listOf(7, 8, 9), DrainPart.HUFF, listOf(10),
        )
        assertThat(p.totalSec).isEqualTo(125)
        assertThat(phases.last().endMs).isEqualTo(125_000)
        phases.zipWithNext().forEach { (a, b) -> assertThat(b.startMs).isEqualTo(a.endMs) }

        val twice = BreathPattern.drain(inhaleSec = 3, holdSec = 2, exhaleSec = 5, cycles = 2)
        assertThat(twice.rounds).isEqualTo(20)
        assertThat(twice.phases().last().endMs).isEqualTo(twice.totalSec * 1000L)
        assertThat(twice.phases().map { it.round }.distinct()).isEqualTo((1..20).toList())
        assertThat(BreathPattern.drain(holdSec = 0, cycles = 50).let { it.holdInSec to it.cycles }).isEqualTo(1 to BreathPattern.DRAIN_MAX_CYCLES)
        assertThat(BreathPattern.countsBreaths(p.saved)).isTrue()
        assertThat(BreathPattern.countsBreaths(BreathPattern.box().saved)).isFalse()
        assertThat(BreathPattern.countsBreaths(null)).isFalse()
    }

    @Test fun autogenicDrainageOnTheScreen() {
        val b = BreathPattern.drain(cycles = 2)
        val phases = b.phases()
        fun line(round: Int, kind: PhaseKind = PhaseKind.INHALE): String {
            val i = phases.indexOfFirst { it.round == round && it.kind == kind }
            return breathProgress(LiveWorkout(activity = ActivityType.BREATH, status = WorkoutStatus.RUNNING, breath = b, phases = phases, phaseIndex = i), b, phases[i].startMs).replace('\u00A0', ' ')
        }
        assertThat(line(1)).isEqualTo("Свещ: 1 от 2 · остават 4:10")
        assertThat(line(3)).isEqualTo("Дълбоко · остават 3:50")
        assertThat(line(6)).startsWith("Малко въздух: 3 от 3 · ")
        assertThat(line(7)).startsWith("Средно въздух: 1 от 3 · ")
        assertThat(line(10, PhaseKind.EXHALE)).isEqualTo("HUFF · остават 2:12")
        assertThat(line(12)).startsWith("Свещ: 2 от 2 · ")
        // The ball fills as far as the breath goes.
        val light = phases.first { it.part == DrainPart.LIGHT && it.kind == PhaseKind.HOLD_IN }
        assertThat(lungs(light, light.startMs)).isEqualTo(DrainPart.LIGHT.fill)
    }

    @Test fun ownRhythmLeavesOutHoldsOfZero() {
        val p = BreathPattern.own(inhaleSec = 5, holdInSec = 0, exhaleSec = 7, holdOutSec = 0, cycles = 3)
        assertThat(p.counts).isEqualTo("5-0-7-0")
        assertThat(p.phases().shape()).containsExactly(
            PhaseKind.INHALE to 5, PhaseKind.EXHALE to 7, PhaseKind.INHALE to 5, PhaseKind.EXHALE to 7, PhaseKind.INHALE to 5, PhaseKind.EXHALE to 7,
        ).inOrder()
        // Breathing in and out can't be left out.
        assertThat(BreathPattern.own(inhaleSec = 0, exhaleSec = 0).inhaleSec).isEqualTo(1)
        assertThat(BreathPattern.own(inhaleSec = 0, exhaleSec = 0).exhaleSec).isEqualTo(1)
    }

    @Test fun namesInTheJournal() {
        assertThat(title(BreathPattern.relax().saved)).isEqualTo("Дишане 4-7-8")
        assertThat(title(BreathPattern.box().saved)).isEqualTo("Кутия 4-4-4-4")
        assertThat(title(BreathPattern.own().saved)).isEqualTo("Дишане 4-2-6-2")
        assertThat(title(BreathPattern.drain().saved)).isEqualTo("Автогенен дренаж")
        I18n.lang = Lang.EN
        assertThat(title(BreathPattern.relax().saved)).isEqualTo("4-7-8 breathing")
        assertThat(title(BreathPattern.box().saved)).isEqualTo("Box 4-4-4-4")
    }

    @Test fun theDefaultIsFourSevenEightWithAVoice() {
        val s = AppSettings()
        assertThat(s.breathTechnique).isEqualTo(BreathTechnique.RELAX)
        assertThat(s.breath).isEqualTo(BreathPattern.relax(cycles = 4, cleanseSec = 4))
        assertThat(s.breathCue).isEqualTo(BreathCue.VOICE)
        assertThat(AnnounceSettings.defaultFor(ActivityType.BREATH).timeEverySec).isEqualTo(0)
        assertThat(ActivityType.BREATH.usesGps).isFalse()
    }

    @Test fun cuesInBulgarian() {
        assertThat(BreathPattern.relax().cues()).containsExactly(
            "Издишай докрай през устата.", "Вдишай тихо, през носа.", "Задръж, без да дишаш.", "Издишай през устата, с леко свити устни.",
        ).inOrder()
        assertThat(BreathPattern.box().cues()).containsExactly("Вдишай.", "Задръж.", "Издишай.").inOrder()
    }

    /** The voice reads what is on the screen, all of it, in every cycle. */
    @Test fun saysWhatTheScreenShows() {
        fun words(s: String) = s.lowercase().split(Regex("[^\\p{L}’]+")).filter { it.isNotEmpty() }
        try {
            for ((lang, phrases) in listOf(Lang.BG to BgPhrases, Lang.EN to EnPhrases)) {
                I18n.lang = lang
                for (p in listOf(BreathPattern.relax(), BreathPattern.box(), BreathPattern.own(), BreathPattern.drain())) for ((k, part) in p.phases().map { it.kind to it.part }.distinct()) {
                    val how = k.breathHow(p.technique, part)
                    assertThat(words(phrases.breath(k, p.technique, part))).isEqualTo(words(k.breathTitle + " " + how.orEmpty()))
                    assertThat(how != null).isEqualTo(p.technique == BreathTechnique.RELAX || part != null && k != PhaseKind.HOLD_IN)
                }
            }
        } finally {
            I18n.lang = Lang.BG
        }
    }

    @Test fun summaryInBulgarian() {
        assertThat(BgPhrases.breathFinished(80_000, 4, complete = true))
            .isEqualTo("Браво! Дишането приключи. Четири цикъла. Общо време: една минута и двадесет секунди.")
        assertThat(BgPhrases.breathFinished(30_000, 1, complete = false))
            .isEqualTo("Дишането приключи. Един цикъл. Общо време: тридесет секунди.")
        assertThat(BgPhrases.breathFinished(3_000, 0, complete = false)).isEqualTo("Дишането приключи.")
        assertThat(BgPhrases.breathFinished(125_000, null, complete = true)).isEqualTo("Браво! Дишането приключи. Общо време: две минути и пет секунди.")
        assertThat(EnPhrases.breathFinished(125_000, null, complete = true)).isEqualTo("Well done! Breathing complete. Total time: 2 minutes and 5 seconds.")
    }

    @Test fun cuesAndSummaryInEnglish() {
        assertThat(EnPhrases.breath(PhaseKind.INHALE, BreathTechnique.RELAX)).isEqualTo("Breathe in quietly, through the nose.")
        assertThat(EnPhrases.breath(PhaseKind.INHALE, BreathTechnique.BOX)).isEqualTo("Breathe in.")
        assertThat(EnPhrases.breath(PhaseKind.HOLD_OUT, BreathTechnique.OWN)).isEqualTo("Hold.")
        assertThat(EnPhrases.breathFinished(80_000, 4, complete = true))
            .isEqualTo("Well done! Breathing complete. 4 cycles in 1 minute and 20 seconds.")
        assertThat(EnPhrases.breathFinished(30_000, 1, complete = false)).isEqualTo("Breathing complete. 1 cycle in 30 seconds.")
    }
}
