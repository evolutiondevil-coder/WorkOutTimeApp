package bg.evolution.ritam.core

import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import org.junit.After
import org.junit.Test

class BioSessionTest {
    @After fun bulgarian() { I18n.lang = Lang.BG }

    private fun session(series: BioSeries, guide: BioGuide = BioGuide.FULL, rounds: Int = 1, hold: Int? = null, every: Int = 30, rate: Float = 1f) =
        BioSession(series, series.poses.map { PoseStep(it, hold ?: it.defaultSec) }, rounds, guide, everySec = every, rate = rate)

    private fun everySession(): Sequence<BioSession> = sequence {
        for (lang in Lang.entries) {
            I18n.lang = lang
            for (series in BioSeries.entries) for (guide in BioGuide.entries) for (hold in listOf(null, 15, 45, 90, 180, 900))
                for (every in listOf(0, 30, 60)) for (rate in listOf(0.7f, 1f, 1.4f)) for (rounds in listOf(1, 2))
                    yield(session(series, guide, rounds, hold, every, rate))
        }
    }

    @Test fun everyStepHasTimeToDoIt() {
        for (words in listOf(BgPosePhrases, EnPosePhrases)) for (p in Pose.entries) {
            assertWithMessage("$p").that(words.steps(p, null)).hasSize(p.doMs.size)
            assertWithMessage("$p").that(words.reminders(p).size).isAtLeast(3)
        }
    }

    @Test fun theBowIsAlwaysFollowedByTheForwardBend() {
        assertThat(BioSeries.ordered(setOf(Pose.LEGS_UP, Pose.BOW, Pose.STANCE))).containsExactly(Pose.STANCE, Pose.BOW, Pose.BEND, Pose.LEGS_UP).inOrder()
        assertThat(BioSeries.ordered(setOf(Pose.HIPS))).containsExactly(Pose.HIPS)
        assertThat(BioSeries.ordered(emptySet())).containsExactly(Pose.BOW, Pose.BEND).inOrder()
        for (s in BioSeries.entries) s.poses.forEachIndexed { i, p -> if (p == Pose.BOW) assertThat(s.poses[i + 1]).isEqualTo(Pose.BEND) }
    }

    @Test fun phasesFollowOneAnother() {
        for (s in everySession()) {
            val phases = s.phases()
            var t = 0L
            for (p in phases) {
                assertThat(p.startMs).isEqualTo(t)
                assertThat(p.durationMs).isGreaterThan(0)
                assertThat(p.durationMs % 1000).isEqualTo(0)
                t = p.endMs
            }
            assertThat(phases.first().kind).isEqualTo(PhaseKind.POSE_READY)
            assertThat(phases.last().kind).isEqualTo(PhaseKind.POSE_REST)
            assertThat(phases.maxOf { it.round }).isEqualTo(s.steps.size)
            // Each pose is held as long as chosen, on each leg if it has two.
            for ((i, step) in s.steps.withIndex()) {
                val holds = phases.filter { it.round == i + 1 && it.kind == PhaseKind.POSE_HOLD }
                assertThat(holds.map { it.durationMs }).isEqualTo(List(if (step.pose.sides) 2 else 1) { step.holdSec * 1000L })
            }
        }
    }

    @Test fun nothingIsSaidOverSomethingElse() {
        for (s in everySession()) for (p in s.phases()) {
            val cues = s.cues(p)
            for ((a, b) in cues.zipWithNext()) assertWithMessage("${s.saved} ${s.guide} $p: $a, $b").that(b.atMs).isAtLeast(a.atMs + a.lengthMs)
            cues.lastOrNull()?.let { assertWithMessage("${s.saved} ${s.guide} $p: $it").that(it.atMs + it.lengthMs).isAtMost(p.durationMs) }
        }
    }

    @Test fun aMinuteOfTheBow() {
        val s = session(BioSeries.BOW)
        val hold = s.phases().first { it.kind == PhaseKind.POSE_HOLD }
        assertThat(s.cues(hold).map { it.atMs / 1000 to it.text }).containsExactly(
            0L to "Остани така. Една минута.",
            11L to "Дишай дълбоко, с корема.",
            33L to "Ако краката затреперят, остави ги.",
            50L to "Още десет секунди.",
            30L to "Изминаха тридесет секунди.",
        )
        val ready = s.cues(s.phases().first()).map { it.text }
        assertThat(ready).isEqualTo(listOf("Лък.") + BgPosePhrases.steps(Pose.BOW, null))
        val bend = s.cues(s.phases()[2]).map { it.text }
        assertThat(bend).isEqualTo(listOf("Бавно се изправи.", "Наклон напред.") + BgPosePhrases.steps(Pose.BEND, null))
        // Told how to do it once: from the second time on only what comes.
        val again = session(BioSeries.BOW, rounds = 2)
        assertThat(again.cues(again.phases()[4]).map { it.text }).containsExactly("Бавно се изправи, прешлен по прешлен.", "Лък.").inOrder()
    }

    @Test fun halfwayIsSaidWhenNoTimeIs() {
        val s = session(BioSeries.BOW, every = 0)
        assertThat(s.cues(s.phases()[1]).map { it.text }).contains("Половината!")
        val hips = session(BioSeries.FULL, BioGuide.BRIEF)
        val hold = hips.phases().first { it.pose == Pose.HIPS && it.kind == PhaseKind.POSE_HOLD }
        assertThat(hips.cues(hold).single { it.atMs == 30_000L }.text).isEqualTo("Смени посоката.")
    }

    @Test fun briefSaysNoStepsAndNoReminders() {
        val s = session(BioSeries.FULL, BioGuide.BRIEF)
        val all = s.phases().flatMap { s.cues(it) }
        assertThat(all.none { it.step != null || it.reminder }).isTrue()
        assertThat(s.totalSec).isLessThan(session(BioSeries.FULL).totalSec)
        val tones = session(BioSeries.FULL, BioGuide.TONES)
        assertThat(tones.phases().filter { it.kind != PhaseKind.POSE_HOLD }.flatMap { tones.cues(it) }).isEmpty()
        assertThat(tones.phases().filter { it.kind == PhaseKind.POSE_HOLD }.all { p -> tones.cues(p).any { it.tone } }).isTrue()
    }

    @Test fun theLegsChange() {
        val s = session(BioSeries.FULL)
        val leg = s.phases().filter { it.pose == Pose.ONE_LEG }
        assertThat(leg.map { it.side }).containsExactly(Side.LEFT, Side.LEFT, Side.RIGHT, Side.RIGHT).inOrder()
        assertThat(s.cues(leg[2]).map { it.text }).containsExactly("Смени крака.", "Сега тежестта е на десния крак.").inOrder()
    }

    @Test fun gettingUpFromTheFloorIsSaid() {
        val s = session(BioSeries.FULL, rounds = 2)
        val second = s.phases().first { it.round == Pose.entries.size + 1 }
        assertThat(s.cues(second).map { it.text }).containsExactly("Бавно свали краката.", "Обърни се настрани и стани бавно.", "Основна стойка.").inOrder()
        // Already lying down, it doesn't ask to lie down again.
        val up = s.phases().first { it.pose == Pose.LEGS_UP }
        assertThat(s.cues(up).map { it.text }).doesNotContain("Легни по гръб.")
    }

    @Test fun theScreenAlwaysSaysSomething() {
        for (s in everySession()) for (p in s.phases()) for (ms in 0..p.durationMs step 1_500) {
            assertThat(s.caption(p, ms)).isNotEmpty()
            if (p.kind == PhaseKind.POSE_READY) assertThat(s.stepAt(p, ms)).isIn(-1 until PoseTalk.steps(p.pose!!, p.side).size)
        }
    }

    @Test fun savedAndReadBack() {
        val s = session(BioSeries.SHORT, rounds = 2, hold = 75)
        assertThat(s.saved).isEqualTo("short*2:stance=75,shake=75,bow=75,bend=75")
        val back = BioSession.parse(s.saved)!!
        assertThat(back.poses).isEqualTo(s.poses)
        assertThat(back.rounds).isEqualTo(2)
        assertThat(programTitle(ActivityType.BIO, s.saved)).isEqualTo(tr("Кратка серия × 2", ""))
        for (bad in listOf("", "bow", "Табата", "478:4-7-8", "bow*1:", "bow*1:xyz=3")) assertThat(BioSession.parse(bad)).isNull()
    }

    @Test fun holdTimesStepUpAndDown() {
        var sec = Pose.MIN_SEC
        val up = generateSequence(sec) { Pose.longer(it).takeIf { n -> n != it } }.toList()
        assertThat(up).containsAtLeast(15, 60, 120, 150, 300, 360, 900).inOrder()
        assertThat(up.last()).isEqualTo(Pose.MAX_SEC)
        sec = up.last()
        assertThat(generateSequence(sec) { Pose.shorter(it).takeIf { n -> n != it } }.toList()).isEqualTo(up.reversed())
    }
}
