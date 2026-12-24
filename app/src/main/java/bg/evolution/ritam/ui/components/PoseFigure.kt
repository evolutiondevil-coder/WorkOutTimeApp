package bg.evolution.ritam.ui.components

import androidx.compose.foundation.layout.Spacer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.lerp
import bg.evolution.ritam.core.BioSession
import bg.evolution.ritam.core.Phase
import bg.evolution.ritam.core.PhaseKind
import bg.evolution.ritam.core.Pose
import bg.evolution.ritam.core.PoseTalk
import bg.evolution.ritam.core.Side
import bg.evolution.ritam.ui.theme.Accent
import bg.evolution.ritam.ui.theme.LocalRitam
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * A person seen from the side, facing right, 1 unit tall, standing on y = 0 with y going up. Angles
 * are in degrees: of the spine and the head from straight up, forward being positive; of the feet
 * from flat on the floor, turning with the body as it lies back.
 */
internal class Body(val v: FloatArray = FloatArray(SIZE)) {
    var hipX: Float get() = v[0]; set(x) { v[0] = x }
    var hipY: Float get() = v[1]; set(x) { v[1] = x }
    var spineLow: Float get() = v[2]; set(x) { v[2] = x }
    var spineHigh: Float get() = v[3]; set(x) { v[3] = x }
    var head: Float get() = v[4]; set(x) { v[4] = x }
    /** The leg and the arm on the viewer's side, which is the person's right. */
    var nearX: Float get() = v[5]; set(x) { v[5] = x }
    var nearY: Float get() = v[6]; set(x) { v[6] = x }
    var nearFoot: Float get() = v[7]; set(x) { v[7] = x }
    var farX: Float get() = v[8]; set(x) { v[8] = x }
    var farY: Float get() = v[9]; set(x) { v[9] = x }
    var farFoot: Float get() = v[10]; set(x) { v[10] = x }
    var nearHandX: Float get() = v[11]; set(x) { v[11] = x }
    var nearHandY: Float get() = v[12]; set(x) { v[12] = x }
    var farHandX: Float get() = v[13]; set(x) { v[13] = x }
    var farHandY: Float get() = v[14]; set(x) { v[14] = x }
    /** How much a leg is lit: it carries the weight. */
    var nearLoad: Float get() = v[15]; set(x) { v[15] = x }
    var farLoad: Float get() = v[16]; set(x) { v[16] = x }
    var mattress: Float get() = v[17]; set(x) { v[17] = x }
    var chair: Float get() = v[18]; set(x) { v[18] = x }
    /** The bow and its string, drawn along the body. */
    var bow: Float get() = v[19]; set(x) { v[19] = x }
    /** The path of the hips when they go round. */
    var circle: Float get() = v[20]; set(x) { v[20] = x }
    /** What is in the middle of the picture. */
    var eyeX: Float get() = v[21]; set(x) { v[21] = x }
    var eyeY: Float get() = v[22]; set(x) { v[22] = x }
    /** How full the belly is, from -1 to 1. */
    var breath: Float get() = v[23]; set(x) { v[23] = x }
    /** Where on their way round the hips are, in radians. */
    var angle: Float get() = v[24]; set(x) { v[24] = x }
    /** How much further away the far side is: its hip and foot are that much higher in the picture. */
    var depth: Float get() = v[25]; set(x) { v[25] = x }

    fun with(change: Body.() -> Unit) = Body(v.copyOf()).apply(change)
    fun set(from: Body) { from.v.copyInto(v) }
    /** Goes [f] of the way to [to]. */
    fun towards(to: Body, f: Float) { for (i in v.indices) v[i] += (to.v[i] - v[i]) * f }

    /** Moves the whole person, not what they lie on. */
    fun lift(dy: Float) { hipY += dy; nearY += dy; farY += dy; nearHandY += dy; farHandY += dy }
    fun shift(dx: Float, dy: Float) { hipX += dx; hipY += dy; nearHandX += dx; nearHandY += dy; farHandX += dx; farHandY += dy }

    companion object { const val SIZE = 26 }
}

/** The poses as drawings: one for each step the voice explains, the last being the pose itself. */
internal object Bodies {
    const val MATTRESS = 0.11f

    val stand = Body().apply {
        hipX = -0.01f; hipY = 0.526f; spineLow = 1f; spineHigh = 3f; head = 2f
        nearX = -0.03f; nearY = 0.04f; farX = 0.0f; farY = 0.052f; depth = 0.012f
        nearHandX = 0.022f; nearHandY = 0.492f; farHandX = 0.045f; farHandY = 0.500f
        eyeY = 0.5f
    }
    private val wide = stand.with { nearX = -0.045f; nearY = 0.030f; farX = 0.015f; farY = 0.066f; hipY = 0.516f; depth = 0.036f; nearHandY = 0.482f; farHandY = 0.492f }

    /** On the back with the knees up. */
    val lying = Body().apply {
        hipX = 0.06f; hipY = 0.062f; spineLow = -90f; spineHigh = -90f; head = -86f
        nearX = 0.30f; nearY = 0.04f; farX = 0.33f; farY = 0.05f
        nearHandX = 0.10f; nearHandY = 0.035f; farHandX = 0.12f; farHandY = 0.05f
        eyeX = -0.02f; eyeY = 0.2f
    }
    val sitting = Body().apply {
        hipX = -0.04f; hipY = 0.07f; spineLow = 4f; spineHigh = 18f; head = 14f
        nearX = 0.27f; nearY = 0.04f; farX = 0.30f; farY = 0.05f
        nearHandX = 0.12f; nearHandY = 0.22f; farHandX = 0.16f; farHandY = 0.24f
        eyeX = 0.02f; eyeY = 0.3f
    }
    /** On the way up from the floor. */
    val crouch = Body().apply {
        hipX = -0.10f; hipY = 0.24f; spineLow = 48f; spineHigh = 62f; head = 50f
        nearX = -0.02f; nearY = 0.04f; farX = 0.05f; farY = 0.05f
        nearHandX = 0.20f; nearHandY = 0.09f; farHandX = 0.23f; farHandY = 0.10f
        eyeY = 0.4f
    }

    private val stance = listOf(
        stand,
        stand.with { hipX = -0.02f; hipY = 0.504f; spineLow = 2f; nearHandX = 0.03f; nearHandY = 0.470f; farHandX = 0.053f; farHandY = 0.478f },
        stand.with { hipX = -0.005f; hipY = 0.504f; spineLow = 1f; nearHandX = 0.04f; nearHandY = 0.470f; farHandX = 0.063f; farHandY = 0.478f; nearLoad = 1f; farLoad = 1f },
    ).let { it + it.last().with { spineHigh = 5f; head = 3f; nearHandX = 0.045f; nearHandY = 0.462f; farHandX = 0.068f; farHandY = 0.470f; nearLoad = 0.6f; farLoad = 0.6f } }

    private val shake = listOf(
        stance[1],
        stance[1].with { nearLoad = 1f; farLoad = 1f },
        stance[1].with { hipY = 0.496f; spineHigh = 6f; nearHandY = 0.466f; farHandY = 0.474f },
    )
    private val hips = listOf(
        wide,
        wide.with { hipY = 0.496f; nearHandX = 0.035f; nearHandY = 0.565f; farHandX = 0.05f; farHandY = 0.575f },
    ).let { it + it.last().with { circle = 1f } }

    /** Weight on the left leg, the far one. */
    private val left = stand.with {
        hipX = 0.0f; hipY = 0.496f; farX = 0.0f; farY = 0.05f; farLoad = 1f; spineLow = 3f
        nearX = -0.035f; nearY = 0.042f; nearHandX = 0.045f; nearHandY = 0.462f; farHandX = 0.08f; farHandY = 0.48f
    }
    private val oneLeg = listOf(
        left,
        left.with { nearX = -0.16f; nearY = 0.085f; nearFoot = -42f; nearHandX = 0.02f; farHandX = 0.12f; farHandY = 0.53f },
    ).let { it + it.last().with { chair = 1f; farHandX = 0.20f; farHandY = 0.575f; eyeX = 0.03f } }
    private val right = oneLeg.last().with {
        nearX = -0.02f; nearY = 0.036f; nearFoot = 0f; nearLoad = 1f
        farX = -0.15f; farY = 0.098f; farFoot = -42f; farLoad = 0f
    }

    private val bow = listOf(
        wide, wide,
        wide.with { spineHigh = 0f; nearHandX = -0.066f; nearHandY = 0.605f; farHandX = -0.050f; farHandY = 0.62f },
        wide.with { hipX = 0.0f; hipY = 0.488f; spineLow = 0f; spineHigh = -2f; nearHandX = -0.056f; nearHandY = 0.572f; farHandX = -0.040f; farHandY = 0.587f },
    ).let {
        it + it.last().with {
            hipX = 0.075f; hipY = 0.482f; spineLow = -15f; spineHigh = -29f; head = -24f
            nearHandX = -0.002f; nearHandY = 0.560f; farHandX = 0.014f; farHandY = 0.575f; bow = 1f
        }
    }

    private val bend = listOf(
        stand,
        stand.with {
            hipX = -0.075f; hipY = 0.518f; spineLow = 98f; spineHigh = 142f; head = 172f
            nearHandX = 0.150f; nearHandY = 0.075f; farHandX = 0.178f; farHandY = 0.085f; eyeX = 0.02f; eyeY = 0.42f
        },
    ).let { it + it.last().with { spineLow = 114f; spineHigh = 160f; head = 176f; nearHandX = 0.125f; nearHandY = 0.022f; farHandX = 0.153f; farHandY = 0.034f; nearLoad = 0.4f; farLoad = 0.4f } }
        .let { it + it.last().with { hipX = -0.08f; hipY = 0.500f; nearLoad = 0.7f; farLoad = 0.7f } }

    private val onBed = lying.with { lift(MATTRESS); mattress = 1f; eyeX = 0.07f; eyeY = 0.26f }
    private val kick = listOf(
        onBed,
        onBed.with { nearX = hipX + 0.486f; nearY = MATTRESS + 0.05f; nearFoot = 74f; farX = hipX + 0.478f; farY = MATTRESS + 0.062f; farFoot = 74f; nearHandX = 0.11f; farHandX = 0.13f },
    )
    private val up = lying.with { nearX = 0.10f; nearY = 0.538f; nearFoot = 178f; farX = 0.13f; farY = 0.545f; farFoot = 178f; nearHandX = 0.13f; farHandX = 0.15f; eyeX = -0.06f; eyeY = 0.33f }
    private val legsUp = listOf(lying, up, up.with { nearY = 0.520f; farY = 0.527f; nearX = 0.085f; farX = 0.115f; nearLoad = 0.7f; farLoad = 0.7f })
    private val legsUpOnBed = legsUp.map { b -> b.with { lift(MATTRESS); mattress = 1f; eyeY += 0.05f } }

    /** One for each of the steps the voice says. */
    fun steps(pose: Pose, side: Side? = null, onBed: Boolean = false): List<Body> = when (pose) {
        Pose.STANCE -> stance
        Pose.SHAKE -> shake
        Pose.HIPS -> hips
        Pose.ONE_LEG -> if (side == Side.RIGHT) listOf(right) else oneLeg
        Pose.BOW -> bow
        Pose.BEND -> bend
        Pose.KICK -> kick
        Pose.LEGS_UP -> if (onBed) legsUpOnBed else legsUp
    }

    fun held(pose: Pose, side: Side? = null, onBed: Boolean = false): Body = steps(pose, side, onBed).last()
}

/** The figure through one phase of a series: it does what the voice says, when it says it. */
internal class PoseMotion(session: BioSession, private val phase: Phase) {
    private class Key(val at: Long, val ms: Int, val to: Body)

    private val pose = phase.pose ?: Pose.STANCE
    private val start: Body
    private val keys: List<Key>
    private val out = Body()

    init {
        val before = session.before(phase)
        val list = ArrayList<Key>()

        /** Out of [from], standing up if [stand]. */
        fun leave(from: Pose, stand: Boolean, turnAt: Long?) {
            if (!from.lying) {
                list += Key(300, if (from == Pose.BEND) 4_200 else 1_800, Bodies.stand)
                return
            }
            val bed = onBed(session, phase.round - if (phase.kind == PhaseKind.POSE_READY) 1 else 0)
            val down = if (bed) Bodies.lying.with { lift(Bodies.MATTRESS); mattress = 1f; eyeY += 0.05f } else Bodies.lying
            list += Key(300, 1_600, down)
            if (stand && turnAt != null) {
                list += Key(turnAt + 700, 1_500, Bodies.sitting.with { if (bed) { lift(Bodies.MATTRESS); mattress = 1f } })
                list += Key(turnAt + 2_400, 1_300, Bodies.crouch)
                list += Key(turnAt + 3_700, 1_700, Bodies.stand)
            }
        }

        when (phase.kind) {
            PhaseKind.POSE_READY -> {
                val bed = onBed(session, phase.round)
                start = when {
                    phase.side == Side.RIGHT -> Bodies.held(pose, Side.LEFT)
                    before == null -> Bodies.stand
                    else -> Bodies.held(before, if (before.sides) Side.RIGHT else null, onBed(session, phase.round - 1))
                }
                if (before != null) leave(before, !pose.lying, session.turnOverAt(phase))
                val steps = Bodies.steps(pose, phase.side, bed)
                session.stepTimes(phase).forEachIndexed { i, at ->
                    if (i == 0 && pose.lying) {
                        if (before?.lying != true) {
                            // Down on the floor: first sitting, then back.
                            list += Key(at + 400, 1_900, Bodies.sitting.with { if (bed) { lift(Bodies.MATTRESS); mattress = 1f } })
                            list += Key(at + 2_300, 1_800, steps[0])
                        }
                    } else {
                        // In position by the time the hold begins, however little time there was.
                        val from = at + if (i == 0 && before == null) 0 else 350
                        list += Key(from, (if (pose == Pose.BEND && i == 1) 2_800L else 1_500L).coerceAtMost(phase.durationMs - from).coerceAtLeast(300).toInt(), steps[i])
                    }
                }
            }
            PhaseKind.POSE_REST -> {
                val side = if (pose.sides) Side.RIGHT else null
                start = Bodies.held(pose, side, onBed(session, session.steps.size))
                val turn = session.cues(phase).firstOrNull { it.text == PoseTalk.turnOver }?.atMs ?: (phase.durationMs - 8_000).coerceAtLeast(3_000)
                leave(pose, true, turn)
            }
            else -> start = Bodies.held(pose, phase.side, onBed(session, phase.round))
        }
        keys = list.sortedBy { it.at }
    }

    /** The body [ms] into the phase. The result is used again by the next call. */
    fun at(ms: Long): Body {
        out.set(start)
        for (k in keys) {
            if (ms < k.at) break
            out.towards(k.to, ease((ms - k.at).toFloat() / k.ms))
        }
        // The breath goes on through everything, about eleven a minute.
        out.breath = sin(turns(ms, 5_400))
        if (phase.kind == PhaseKind.POSE_HOLD) hold(ms)
        return out
    }

    /** What moves while a pose is held. */
    private fun hold(ms: Long) = with(out) {
        // The legs begin to tremble after a while.
        val tired = ((ms - 14_000) / 25_000f).coerceIn(0f, 1f)
        val tremble = tired * (0.55f + 0.45f * sin(turns(ms, 3_100))) * (sin(turns(ms, 131)) + 0.6f * sin(turns(ms, 89)))
        // It comes to rest just before the end.
        val calm = ease(ms / 1_200f) * ease((phase.durationMs - ms) / 900f)
        when (pose) {
            Pose.STANCE -> shift(0f, 0.0016f * tremble)
            Pose.SHAKE -> {
                val up = 0.014f * calm * sin(turns(ms, 330))
                val late = calm * sin(turns(ms, 330) - 1.1f)
                shift(0f, up)
                spineHigh += 1.6f * late
                head += 2.5f * late
                nearHandX += 0.022f * calm * sin(turns(ms, 330) - 1.6f); nearHandY += 0.018f * late
                farHandX -= 0.020f * calm * sin(turns(ms, 330) - 1.3f); farHandY += 0.016f * late
            }
            Pose.HIPS -> {
                // Round one way, and the other way in the second half.
                val half = phase.durationMs / 2
                val a = if (ms < half) turns(ms, HIPS_MS) else turns(half - (ms - half), HIPS_MS)
                val x = 0.060f * calm * sin(a)
                shift(x, 0.010f * calm * cos(a))
                // The shoulders hardly move.
                spineLow -= x * 330f
                spineHigh -= x * 60f
                head += x * 60f
                circle = 1f
                angle = a
            }
            Pose.ONE_LEG -> {
                shift(0.004f * sin(turns(ms, 4_300)), 0.0018f * tremble)
                spineLow += 0.8f * sin(turns(ms, 5_100))
            }
            Pose.BOW -> {
                shift(0.004f * breath, 0.0022f * tremble)
                spineHigh -= 1.4f * breath
            }
            Pose.BEND -> {
                // The knees straighten a little and give in again.
                hipY += 0.007f * sin(turns(ms, 9_000)) + 0.0022f * tremble
                spineHigh += 1.6f * breath
                head += 1.5f * sin(turns(ms, 6_100))
            }
            Pose.KICK -> {
                val a = turns(ms, KICK_MS)
                kick(5, 7, sin(a).coerceAtLeast(0f) * calm)
                kick(8, 10, (-sin(a)).coerceAtLeast(0f) * calm)
                head += 2f * sin(a) * calm
            }
            Pose.LEGS_UP -> {
                nearX += 0.0045f * tremble; farX += 0.0045f * tired * sin(turns(ms, 117))
                nearY += 0.0025f * tremble
            }
        }
    }

    /** The leg whose ankle is at [at] goes up by [f] and falls on the mattress. */
    private fun Body.kick(at: Int, foot: Int, f: Float) {
        val angle = (2f + 50f * f) / 180f * PI.toFloat()
        v[at] = hipX + 0.4875f * cos(angle)
        v[at + 1] = hipY + 0.4875f * sin(angle) - 0.02f * (1f - f)
        v[foot] = 72f + 50f * f
    }

    companion object {
        const val HIPS_MS = 4_200
        const val KICK_MS = 1_250

        private fun turns(ms: Long, period: Int): Float = ((ms % period).toFloat() / period) * 2f * PI.toFloat()

        fun ease(f: Float): Float { val x = f.coerceIn(0f, 1f); return x * x * (3f - 2f * x) }

        /** Legs up right after the kicking is done where the kicking was. */
        private fun onBed(s: BioSession, number: Int): Boolean {
            val p = s.steps.getOrNull(number - 1)?.pose
            return p == Pose.KICK || (p == Pose.LEGS_UP && s.steps.getOrNull(number - 2)?.pose == Pose.KICK)
        }
    }
}

/** Where the joints of a [Body] are; the knees and elbows follow from the ankles and hands. */
internal class Joints {
    var midX = 0f; var midY = 0f; var neckX = 0f; var neckY = 0f; var headX = 0f; var headY = 0f
    val nearKnee = FloatArray(2); val farKnee = FloatArray(2)
    val nearElbow = FloatArray(2); val farElbow = FloatArray(2)
    val nearHand = FloatArray(2); val farHand = FloatArray(2)
    val nearAnkle = FloatArray(2); val farAnkle = FloatArray(2)
    var shoulderX = 0f; var shoulderY = 0f

    fun of(b: Body): Joints {
        midX = b.hipX + SPINE * sinDeg(b.spineLow); midY = b.hipY + SPINE * cosDeg(b.spineLow)
        neckX = midX + SPINE * sinDeg(b.spineHigh); neckY = midY + SPINE * cosDeg(b.spineHigh)
        headX = neckX + HEAD_AT * sinDeg(b.head) + 0.010f * cosDeg(b.head)
        headY = neckY + HEAD_AT * cosDeg(b.head) - 0.010f * sinDeg(b.head)
        shoulderX = neckX - 0.020f * sinDeg(b.spineHigh); shoulderY = neckY - 0.020f * cosDeg(b.spineHigh)
        // Knees bend forward, elbows back.
        joint(b.hipX, b.hipY, b.nearX, b.nearY, THIGH, SHIN, 1f, nearKnee, nearAnkle)
        joint(b.hipX + b.depth * 0.8f, b.hipY + b.depth, b.farX, b.farY, THIGH, SHIN, 1f, farKnee, farAnkle)
        joint(shoulderX, shoulderY, b.nearHandX, b.nearHandY, UPPER_ARM, FOREARM, -1f, nearElbow, nearHand)
        joint(shoulderX + b.depth * 0.4f, shoulderY + b.depth * 0.4f, b.farHandX, b.farHandY, UPPER_ARM, FOREARM, -1f, farElbow, farHand)
        return this
    }

    /** The joint between two bones that go from one point to another; what is too far to reach is reached for. */
    private fun joint(x: Float, y: Float, toX: Float, toY: Float, a: Float, b: Float, side: Float, joint: FloatArray, end: FloatArray) {
        var dx = toX - x
        var dy = toY - y
        var d = sqrt(dx * dx + dy * dy).coerceAtLeast(1e-4f)
        val most = (a + b) * 0.9995f
        if (d > most) { dx *= most / d; dy *= most / d; d = most }
        end[0] = x + dx; end[1] = y + dy
        val along = (a * a - b * b + d * d) / (2 * d)
        val off = sqrt((a * a - along * along).coerceAtLeast(0f)) * side
        joint[0] = x + dx / d * along - dy / d * off
        joint[1] = y + dy / d * along + dx / d * off
    }

    companion object {
        const val SPINE = 0.145f
        const val HEAD_AT = 0.112f
        const val THIGH = 0.245f
        const val SHIN = 0.245f
        const val UPPER_ARM = 0.160f
        const val FOREARM = 0.160f
        fun sinDeg(a: Float) = sin(a / 180f * PI.toFloat())
        fun cosDeg(a: Float) = cos(a / 180f * PI.toFloat())
    }
}

/** The colours of the figure, with the light coming from above. */
private class Ink(accent: Accent, dark: Boolean, back: Color) {
    val body = if (dark) accent.main else lerp(accent.main, accent.deep, 0.55f)
    val far = lerp(if (dark) accent.deep else lerp(accent.deep, accent.main, 0.25f), back, if (dark) 0.30f else 0.38f)
    val arm = if (dark) accent.glow else lerp(accent.main, accent.deep, 0.25f)
    val edge = lerp(body, if (dark) Color.Black else accent.deep, if (dark) 0.45f else 0.55f)
    val load = if (dark) accent.glow else accent.deep
    val line = accent.glow.takeIf { dark } ?: accent.deep
}

/** Draws [b] so that a person standing up takes four fifths of the smaller side. */
private class FigureArtist(private val ink: Ink, private val floor: Color, private val thing: Color) {
    private val j = Joints()
    private val torso = Path()
    private val curve = Path()

    fun draw(scope: DrawScope, b: Body, share: Float = 0.80f) = with(scope) {
        val k = size.minDimension * share
        val ox = size.width / 2 - b.eyeX * k
        val oy = size.height / 2 + b.eyeY * k
        fun at(x: Float, y: Float) = Offset(ox + x * k, oy - y * k)
        fun at(p: FloatArray) = at(p[0], p[1])
        fun bone(color: Color, from: Offset, to: Offset, w: Float) = drawLine(color, from, to, w * k, StrokeCap.Round)
        j.of(b)
        val hip = at(b.hipX, b.hipY)

        // The floor, with the shade of who stands on it.
        val lyingDown = (-b.spineLow / 90f).coerceIn(0f, 1f)
        val middle = if (lyingDown > 0.5f) b.eyeX else (b.nearX + b.farX) / 2 + 0.03f
        val half = 0.20f + 0.26f * lyingDown
        drawOval(floor.copy(alpha = floor.alpha * (1f - b.mattress)), Offset(ox + (middle - half) * k, oy - 0.018f * k), Size(half * 2 * k, 0.052f * k))

        if (b.mattress > 0.01f) {
            val h = Bodies.MATTRESS * k * b.mattress
            drawRoundRect(thing.copy(alpha = thing.alpha * b.mattress), Offset(ox - 0.47f * k, oy - h), Size(1.08f * k, h), CornerRadius(0.035f * k * b.mattress))
        }
        if (b.chair > 0.01f) {
            val wood = thing.copy(alpha = thing.alpha * b.chair)
            bone(wood, at(0.225f, 0.02f), at(0.205f, 0.56f), 0.022f)
            bone(wood, at(0.215f, 0.28f), at(0.42f, 0.28f), 0.030f)
            bone(wood, at(0.40f, 0.27f), at(0.415f, 0.02f), 0.022f)
        }
        if (b.bow > 0.01f) {
            // The body is the bow; the string goes straight from the heels to the shoulders.
            val color = ink.line.copy(alpha = 0.55f * b.bow)
            curve.rewind()
            val low = at(b.nearX - 0.04f, -0.015f)
            val high = at(j.headX - 0.01f, j.headY + 0.12f)
            val front = at(b.hipX + 0.50f, b.hipY - 0.02f)
            curve.moveTo(low.x, low.y)
            curve.quadraticTo(front.x, front.y, high.x, high.y)
            drawPath(curve, color, style = Stroke(0.012f * k, cap = StrokeCap.Round))
            drawLine(color, low, high, 0.008f * k, StrokeCap.Round, PathEffect.dashPathEffect(floatArrayOf(0.022f * k, 0.026f * k)))
        }
        if (b.circle > 0.01f) hipCircle(b, hip, k, front = false)

        // Far arm and leg first, then the body, then the near ones.
        arm(ink.far, null, at(j.shoulderX, j.shoulderY), at(j.farElbow), at(j.farHand), k)
        leg(ink.far, b.farLoad, at(b.hipX + b.depth * 0.8f, b.hipY + b.depth), at(j.farKnee), at(j.farAnkle), b.farFoot, k)

        val neck = at(j.neckX, j.neckY)
        val head = at(j.headX, j.headY)
        body(b, k, ::at)
        drawPath(torso, ink.body)
        drawCircle(ink.body, 0.056f * k, hip)
        drawCircle(ink.body, 0.040f * k, neck)
        bone(ink.body, neck, head, 0.048f)
        rotate(b.head, head) {
            drawOval(ink.body, Offset(head.x - 0.058f * k, head.y - 0.070f * k), Size(0.116f * k, 0.140f * k))
            // The nose tells which way the face looks.
            drawCircle(ink.body, 0.013f * k, Offset(head.x + 0.055f * k, head.y + 0.012f * k))
        }
        leg(ink.body, b.nearLoad, hip, at(j.nearKnee), at(j.nearAnkle), b.nearFoot, k)
        arm(ink.arm, ink.edge, at(j.shoulderX, j.shoulderY), at(j.nearElbow), at(j.nearHand), k)
        if (b.circle > 0.01f) hipCircle(b, hip, k, front = true)
    }

    private fun DrawScope.leg(color: Color, load: Float, hip: Offset, knee: Offset, ankle: Offset, foot: Float, k: Float) {
        drawLine(color, hip, knee, 0.084f * k, StrokeCap.Round)
        drawLine(color, knee, ankle, 0.060f * k, StrokeCap.Round)
        val a = -foot / 180f * PI.toFloat()
        fun toe(x: Float, y: Float) = Offset(ankle.x + (x * cos(a) - y * sin(a)) * k, ankle.y + (x * sin(a) + y * cos(a)) * k)
        drawLine(color, toe(-0.022f, 0.016f), toe(0.095f, 0.021f), 0.038f * k, StrokeCap.Round)
        drawLine(color, ankle, toe(0.045f, 0.012f), 0.046f * k, StrokeCap.Round)
        if (load > 0.01f) {
            // A light inside the leg that works.
            val light = ink.load.copy(alpha = 0.6f * load)
            drawLine(light, hip, knee, 0.024f * k, StrokeCap.Round)
            drawLine(light, knee, ankle, 0.024f * k, StrokeCap.Round)
        }
    }

    private fun DrawScope.arm(color: Color, edge: Color?, shoulder: Offset, elbow: Offset, hand: Offset, k: Float) {
        if (edge != null) {
            drawLine(edge, shoulder, elbow, 0.064f * k, StrokeCap.Round)
            drawLine(edge, elbow, hand, 0.056f * k, StrokeCap.Round)
        }
        drawLine(color, shoulder, elbow, 0.050f * k, StrokeCap.Round)
        drawLine(color, elbow, hand, 0.042f * k, StrokeCap.Round)
        drawCircle(color, 0.026f * k, hand)
    }

    /** The trunk: a curve through hip, waist and neck, as wide as a body is at each place. */
    private inline fun body(b: Body, k: Float, at: (Float, Float) -> Offset) {
        val cx = 2 * j.midX - (b.hipX + j.neckX) / 2
        val cy = 2 * j.midY - (b.hipY + j.neckY) / 2
        torso.rewind()
        for (pass in 0..1) for (n in 0..CUTS) {
            val i = if (pass == 0) n else CUTS - n
            val u = i.toFloat() / CUTS
            val m = 1 - u
            val x = m * m * b.hipX + 2 * m * u * cx + u * u * j.neckX
            val y = m * m * b.hipY + 2 * m * u * cy + u * u * j.neckY
            val tx = 2 * m * (cx - b.hipX) + 2 * u * (j.neckX - cx)
            val ty = 2 * m * (cy - b.hipY) + 2 * u * (j.neckY - cy)
            val l = sqrt(tx * tx + ty * ty).coerceAtLeast(1e-4f)
            // To the front first, then back along the back.
            val w = if (pass == 0) FRONT[i] + BELLY[i] * b.breath else -BACK[i]
            val p = at(x + ty / l * w, y - tx / l * w)
            if (pass == 0 && n == 0) torso.moveTo(p.x, p.y) else torso.lineTo(p.x, p.y)
        }
        torso.close()
    }

    private fun DrawScope.hipCircle(b: Body, hip: Offset, k: Float, front: Boolean) {
        val color = ink.line.copy(alpha = 0.75f * b.circle)
        val w = 0.17f * k
        val h = 0.045f * k
        val box = Offset(size.width / 2 - b.eyeX * k - w - 0.01f * k, hip.y - h)
        drawArc(color.copy(alpha = color.alpha * if (front) 1f else 0.45f), if (front) 0f else 180f, 180f, false, box, Size(2 * w, 2 * h), style = Stroke(0.010f * k, cap = StrokeCap.Round))
        // The dot is where the hips are now: in front of the body on one half of its way, behind it on the other.
        val nearer = cos(b.angle) < 0
        if (nearer == front) drawCircle(ink.line.copy(alpha = b.circle), 0.020f * k, Offset(box.x + w + w * sin(b.angle), box.y + h - h * cos(b.angle)))
    }

    private companion object {
        const val CUTS = 10
        val FRONT = floatArrayOf(0.046f, 0.052f, 0.057f, 0.059f, 0.060f, 0.062f, 0.064f, 0.064f, 0.058f, 0.048f, 0.036f)
        val BELLY = floatArrayOf(0f, 0.004f, 0.009f, 0.012f, 0.012f, 0.009f, 0.006f, 0.003f, 0.001f, 0f, 0f)
        val BACK = floatArrayOf(0.058f, 0.060f, 0.055f, 0.049f, 0.046f, 0.047f, 0.050f, 0.053f, 0.053f, 0.048f, 0.040f)
    }
}

/** The figure of a series under way: [phase] at [ms] of it, both read while drawing. */
@Composable
fun LivePoseFigure(session: BioSession, phase: Phase?, accent: Accent, now: () -> Long, ms: () -> Long, modifier: Modifier = Modifier) {
    val c = LocalRitam.current
    val motion = remember(session, phase?.round, phase?.kind, phase?.side, phase?.durationMs) { phase?.let { PoseMotion(session, it) } }
    val shown = remember { Shown() }
    val ink = remember(accent, c) { FigureArtist(Ink(accent, c.dark, c.background), c.text.copy(alpha = 0.10f), c.text.copy(alpha = 0.22f)) }
    Spacer(
        modifier.drawBehind {
            val t = now()
            val target = motion?.at(ms()) ?: Bodies.stand.with { breath = sin((t % 5_400) / 5_400f * 2f * PI.toFloat()) }
            ink.draw(this, shown.follow(motion, target, t))
        },
    )
}

/** What was drawn last: when a phase is ended early, the figure goes on from where it was. */
private class Shown {
    private val from = Body()
    private val last = Body()
    private var motion: Any? = this
    private var since = Long.MIN_VALUE / 2

    fun follow(m: Any?, target: Body, now: Long): Body {
        if (m !== motion) {
            // Nothing to go on from at first.
            since = if (motion === this) Long.MIN_VALUE / 2 else now
            motion = m
            from.set(last)
        }
        val f = ((now - since) / JOIN_MS).coerceIn(0f, 1f)
        if (f < 1f) {
            last.set(from)
            last.towards(target, PoseMotion.ease(f))
        } else {
            last.set(target)
        }
        return last
    }

    private companion object { const val JOIN_MS = 900f }
}

/** A pose standing still, for lists. */
@Composable
fun PosePicture(pose: Pose, accent: Accent, modifier: Modifier = Modifier) {
    val body = remember(pose) { Bodies.held(pose).with { if (pose == Pose.KICK) { nearX = hipX + 0.33f; nearY = hipY + 0.35f; nearFoot = 118f } } }
    BodyPicture(body, accent, modifier, share = 0.86f)
}

@Composable
internal fun BodyPicture(body: Body, accent: Accent, modifier: Modifier = Modifier, share: Float = 0.80f) {
    val c = LocalRitam.current
    Spacer(
        modifier.drawWithCache {
            val artist = FigureArtist(Ink(accent, c.dark, c.card), c.text.copy(alpha = 0.10f), c.text.copy(alpha = 0.22f))
            onDrawBehind { artist.draw(this, body, share) }
        },
    )
}

/** How the feet stand, seen from above: how far apart, and how much the toes point in. */
@Composable
fun FeetPicture(pose: Pose, side: Side?, accent: Accent, modifier: Modifier = Modifier) {
    val feet = Feet.of(pose) ?: return
    val c = LocalRitam.current
    val on = if (c.dark) accent.main else lerp(accent.main, accent.deep, 0.55f)
    val off = c.text.copy(alpha = 0.22f)
    Spacer(
        modifier.drawWithCache {
            val sole = Path()
            // The widest stance fills the picture.
            val k = minOf(size.width / 0.42f, size.height / 0.20f)
            val l = 0.150f * k
            val w = 0.056f * k
            onDrawBehind {
                for (s in listOf(-1, 1)) {
                    val center = Offset(size.width / 2 + s * feet.apart / 2 * k, size.height / 2)
                    sole.rewind()
                    // A sole, the toes at the top, the big toe on the inner side.
                    sole.moveTo(center.x - s * w * 0.42f, center.y - l * 0.36f)
                    sole.cubicTo(center.x - s * w * 0.42f, center.y - l * 0.56f, center.x + s * w * 0.55f, center.y - l * 0.50f, center.x + s * w * 0.54f, center.y - l * 0.18f)
                    sole.cubicTo(center.x + s * w * 0.54f, center.y + l * 0.05f, center.x + s * w * 0.36f, center.y + l * 0.15f, center.x + s * w * 0.38f, center.y + l * 0.34f)
                    sole.cubicTo(center.x + s * w * 0.38f, center.y + l * 0.55f, center.x - s * w * 0.38f, center.y + l * 0.55f, center.x - s * w * 0.36f, center.y + l * 0.32f)
                    sole.cubicTo(center.x - s * w * 0.34f, center.y + l * 0.10f, center.x - s * w * 0.18f, center.y - l * 0.08f, center.x - s * w * 0.42f, center.y - l * 0.36f)
                    sole.close()
                    // Seen from above and behind: the left foot is on the left.
                    val carries = side == null || (side == Side.LEFT) == (s < 0)
                    rotate(-s * feet.inward, center) { drawPath(sole, if (carries) on else off) }
                }
            }
        },
    )
}

/** Where the feet are, in the units of the figure (1 is the height of a person). */
class Feet private constructor(val apart: Float, val inward: Float, val cm: Int) {
    companion object {
        private val near = Feet(0.125f, 0f, 20)
        private val shoulders = Feet(0.265f, 0f, 45)
        private val bow = Feet(0.265f, 13f, 45)
        private val bend = Feet(0.150f, 11f, 25)

        /** Null for the poses done lying down. */
        fun of(pose: Pose): Feet? = when (pose) {
            Pose.STANCE, Pose.SHAKE, Pose.ONE_LEG -> near
            Pose.HIPS -> shoulders
            Pose.BOW -> bow
            Pose.BEND -> bend
            Pose.KICK, Pose.LEGS_UP -> null
        }
    }
}
