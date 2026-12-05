package bg.evolution.ritam.sensors

import com.google.common.truth.Truth.assertThat
import org.junit.Test
import kotlin.math.PI
import kotlin.math.sin

class DistanceTrackerTest {
    // One metre north is about 1/111 195 of a degree of latitude.
    private val metre = 1.0 / 111_195.0
    private val lat0 = 42.6977
    private val lon0 = 23.3219

    private fun fix(t: Long, northM: Double, acc: Float = 5f) = GeoFix(t, lat0 + northM * metre, lon0, acc)

    @Test fun haversine() {
        // Sofia (NDK) to Plovdiv (centre), about 131 km.
        val d = Geo.distance(42.6853, 23.3190, 42.1500, 24.7500)
        assertThat(d).isWithin(2_000.0).of(131_500.0)
    }

    @Test fun steadyRunCountsDistanceAndMarks() {
        val t = DistanceTracker(announceStepM = 500)
        val marks = ArrayList<DistanceMark>()
        val kms = ArrayList<DistanceMark>()
        // 3 m/s for 400 s = 1200 m, one fix a second.
        for (s in 0..400) {
            val r = t.onFix(fix(s * 1000L, s * 3.0))
            marks += r.marks
            kms += r.kilometres
        }
        assertThat(t.distanceM).isWithin(2.0).of(1200.0)
        assertThat(marks.map { it.markM }).containsExactly(500, 1000).inOrder()
        assertThat(marks[0].atMs.toDouble()).isWithin(1_000.0).of(166_667.0)
        assertThat(marks[1].splitMs.toDouble()).isWithin(1_000.0).of(166_667.0)
        assertThat(kms.map { it.markM }).containsExactly(1000)
        assertThat(t.currentPace(400_000)!!).isWithin(5.0).of(333.3)
        assertThat(t.averagePace(400_000)!!).isWithin(5.0).of(333.3)
    }

    @Test fun standingStillJitterIsIgnored() {
        val t = DistanceTracker(announceStepM = 500)
        for (s in 0..300) t.onFix(fix(s * 1000L, 2.0 * sin(s * 0.7), acc = 8f))
        assertThat(t.distanceM).isLessThan(10.0)
        assertThat(t.currentPace(300_000)).isNull()
    }

    @Test fun inaccurateAndImpossibleFixesAreDropped() {
        val t = DistanceTracker(announceStepM = 0)
        t.onFix(fix(0, 0.0))
        assertThat(t.onFix(fix(1000, 500.0)).accepted).isFalse() // 500 m in one second
        assertThat(t.onFix(fix(2000, 6.0, acc = 80f)).accepted).isFalse()
        assertThat(t.onFix(fix(3000, 9.0)).accepted).isTrue()
        assertThat(t.distanceM).isWithin(0.5).of(9.0)
    }

    @Test fun pauseStartsANewSegment() {
        val t = DistanceTracker(announceStepM = 0)
        t.onFix(fix(0, 0.0))
        t.onFix(fix(10_000, 30.0))
        t.newSegment()
        // Walked 200 m while paused: not counted.
        t.onFix(fix(10_500, 230.0))
        t.onFix(fix(20_000, 260.0))
        assertThat(t.distanceM).isWithin(0.5).of(60.0)
        assertThat(t.route.map { it.segment }.distinct()).containsExactly(0, 1)
    }
}

class JumpDetectorTest {
    /** Simulated accelerometer magnitude while jumping at [perMinute] for [seconds], sampled at 100 Hz. */
    private fun jumping(d: JumpDetector, perMinute: Int, seconds: Int, startNs: Long = 0): Long {
        val period = 60.0 / perMinute
        var t = startNs
        repeat(seconds * 100) { i ->
            val phase = (i / 100.0 % period) / period
            // Free fall most of the cycle, then a sharp landing.
            val g = if (phase < 0.7) 0.3f else (1f + 2.2f * sin((phase - 0.7) / 0.3 * PI).toFloat())
            d.onSample(t, 0f, 0f, g * 9.81f)
            t += 10_000_000L
        }
        return t
    }

    @Test fun countsJumps() {
        val d = JumpDetector()
        val end = jumping(d, perMinute = 120, seconds = 30)
        assertThat(d.count).isIn(58..61)
        assertThat(d.ratePerMinute(end)!!).isIn(108..132)
    }

    @Test fun walkingIsNotCounted() {
        val d = JumpDetector()
        var t = 0L
        repeat(3000) { i ->
            val g = 1f + 0.25f * sin(i / 100.0 * 2 * PI * 1.8).toFloat()
            d.onSample(t, 0f, 0f, g * 9.81f)
            t += 10_000_000L
        }
        assertThat(d.count).isEqualTo(0)
    }
}

class HeartRateParserTest {
    @Test fun parsesBothFormats() {
        assertThat(HeartRateParser.parse(byteArrayOf(0x00, 0x8C.toByte()))).isEqualTo(140)
        assertThat(HeartRateParser.parse(byteArrayOf(0x01, 0x9A.toByte(), 0x00))).isEqualTo(154)
        assertThat(HeartRateParser.parse(byteArrayOf(0x00))).isNull()
        assertThat(HeartRateParser.parse(byteArrayOf(0x00, 0x00))).isNull()
    }
}
