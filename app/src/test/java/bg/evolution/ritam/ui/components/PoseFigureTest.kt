package bg.evolution.ritam.ui.components

import bg.evolution.ritam.core.BioGuide
import bg.evolution.ritam.core.BioSeries
import bg.evolution.ritam.core.BioSession
import bg.evolution.ritam.core.PhaseKind
import bg.evolution.ritam.core.Pose
import bg.evolution.ritam.core.PoseStep
import bg.evolution.ritam.core.PoseTalk
import bg.evolution.ritam.core.Side
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import org.junit.Test
import kotlin.math.abs
import kotlin.math.hypot

class PoseFigureTest {
    private fun sessions() = BioGuide.entries.flatMap { g ->
        listOf(
            BioSession(BioSeries.FULL, Pose.entries.map { PoseStep(it, 40) }, 2, g),
            BioSession(BioSeries.OWN, listOf(PoseStep(Pose.LEGS_UP, 40)), 1, g),
            BioSession(BioSeries.OWN, listOf(PoseStep(Pose.HIPS, 40), PoseStep(Pose.LEGS_UP, 40)), 1, g),
        )
    }

    @Test fun oneDrawingForEveryStep() {
        for (p in Pose.entries) assertWithMessage("$p").that(Bodies.steps(p)).hasSize(PoseTalk.steps(p, null).size)
        assertThat(Bodies.steps(Pose.ONE_LEG, Side.RIGHT)).hasSize(PoseTalk.steps(Pose.ONE_LEG, Side.RIGHT).size)
    }

    @Test fun nothingGoesThroughTheFloorOrOutOfThePicture() {
        val j = Joints()
        for (s in sessions()) for (p in s.phases()) {
            val m = PoseMotion(s, p)
            for (ms in 0..p.durationMs step 90) {
                val b = m.at(ms)
                j.of(b)
                val points = listOf(
                    b.hipX to b.hipY, j.neckX to j.neckY, j.headX to j.headY, j.nearKnee[0] to j.nearKnee[1], j.farKnee[0] to j.farKnee[1],
                    j.nearAnkle[0] to j.nearAnkle[1], j.farAnkle[0] to j.farAnkle[1], j.nearHand[0] to j.nearHand[1], j.farHand[0] to j.farHand[1],
                    j.nearElbow[0] to j.nearElbow[1], j.farElbow[0] to j.farElbow[1],
                )
                for ((x, y) in points) {
                    val where = "${s.guide} $p at $ms: ($x, $y)"
                    assertWithMessage(where).that(y).isGreaterThan(-0.035f)
                    // The ring round the figure is 1.2 across.
                    assertWithMessage(where).that(hypot(x - b.eyeX, y - b.eyeY)).isLessThan(0.62f)
                }
            }
        }
    }

    /** From phase to phase and from moment to moment the figure moves; it never jumps. */
    @Test fun theFigureNeverJumps() {
        for (s in sessions()) {
            var last: FloatArray? = null
            for (p in s.phases()) {
                val m = PoseMotion(s, p)
                for (ms in 0 until p.durationMs step 20) {
                    val v = m.at(ms).v.copyOf()
                    last?.let { l ->
                        val quick = if (p.pose == Pose.KICK) 0.09f else 0.035f
                        for (i in listOf(0, 1, 5, 6, 8, 9, 11, 12, 13, 14)) assertWithMessage("${s.guide} $p at $ms: $i").that(abs(v[i] - l[i])).isLessThan(quick)
                        for (i in listOf(2, 3, 4)) assertWithMessage("${s.guide} $p at $ms: $i").that(abs(v[i] - l[i])).isLessThan(6f)
                    }
                    last = v
                }
            }
        }
    }

    @Test fun theBowIsABow() {
        val b = Bodies.held(Pose.BOW)
        val j = Joints().of(b)
        // Hips in front of the feet, shoulders back over the heels, knees bent, heels down, fists at the waist.
        assertThat(b.hipX).isGreaterThan(b.nearX + 0.08f)
        assertThat(j.neckX).isWithin(0.05f).of(b.nearX - 0.03f)
        assertThat(j.nearKnee[0]).isGreaterThan(b.hipX)
        assertThat(b.nearFoot).isEqualTo(0f)
        assertThat(j.nearHand[1]).isIn(com.google.common.collect.Range.closed(b.hipY, j.midY))
        // And afterwards the other way: head and hands down.
        val bend = Joints().of(Bodies.held(Pose.BEND))
        assertThat(bend.headY).isLessThan(0.3f)
        assertThat(bend.nearHand[1]).isLessThan(0.04f)
    }

    @Test fun itStandsUpAtTheEnd() {
        for (s in sessions()) {
            val rest = s.phases().last { it.kind == PhaseKind.POSE_REST }
            val b = PoseMotion(s, rest).at(rest.durationMs)
            assertWithMessage("${s.guide} ${s.saved}").that(b.hipY).isWithin(0.01f).of(Bodies.stand.hipY)
        }
    }
}
