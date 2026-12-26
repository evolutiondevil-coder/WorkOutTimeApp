package bg.evolution.ritam.sensors

import com.google.common.truth.Truth.assertThat
import org.junit.Test

/** The way counted by the bike, with the GPS in reserve. */
class OdometerTest {
    private val metre = 1.0 / 111_195.0
    private fun fix(t: Long, northM: Double) = GeoFix(t, 42.6977 + northM * metre, 23.3219, 5f)
    private fun tracker() = DistanceTracker(announceStepM = 1000, maxSpeedMps = DistanceTracker.MAX_RIDE_MPS)

    /** The odometer on the hour, the way it has been ridden long before today. */
    private val old = 4_213_777L

    @Test fun theBikeCountsAndTheGpsDraws() {
        val t = tracker()
        val marks = ArrayList<DistanceMark>()
        for (s in 0..400) {
            marks += t.onOdometer(s * 1000L, old + s * 7).marks
            // The GPS sees the same way a little longer than it is.
            marks += t.onFix(fix(s * 1000L, s * 7.4)).marks
        }
        assertThat(t.distanceM).isEqualTo(2800.0)
        assertThat(marks.map { it.markM }).containsExactly(1000, 2000).inOrder()
        assertThat(marks[1].splitMs.toDouble()).isWithin(1_000.0).of(142_857.0)
        assertThat(t.route.size).isGreaterThan(300)
        assertThat(3600 / t.currentPace(400_000)!!).isWithin(0.5).of(25.2)
    }

    @Test fun whenTheBikeFallsSilentTheGpsGoesOn() {
        val t = tracker()
        for (s in 0..100) { t.onOdometer(s * 1000L, old + s * 5); t.onFix(fix(s * 1000L, s * 5.0)) }
        assertThat(t.distanceM).isEqualTo(500.0)
        // Out of reach for 20 seconds before the phone notices.
        for (s in 101..120) t.onFix(fix(s * 1000L, s * 5.0))
        assertThat(t.distanceM).isEqualTo(500.0)
        t.odometerLost(120_000)
        // The two may be a fix apart when one takes over from the other.
        assertThat(t.distanceM).isWithin(5.1).of(600.0)
        for (s in 121..200) t.onFix(fix(s * 1000L, s * 5.0))
        assertThat(t.distanceM).isWithin(5.1).of(1000.0)
        // Back again: the bike knows the whole way, and nothing is counted twice.
        t.onOdometer(201_000, old + 1006)
        assertThat(t.distanceM).isWithin(0.01).of(1006.0)
        for (s in 202..240) { t.onOdometer(s * 1000L, old + 1 + s * 5); t.onFix(fix(s * 1000L, s * 5.0)) }
        assertThat(t.distanceM).isWithin(0.01).of(1201.0)
    }

    @Test fun theGpsMayHaveCountedMoreMeanwhile() {
        val t = tracker()
        for (s in 0..100) t.onOdometer(s * 1000L, old + s * 5)
        t.onFix(fix(100_000, 500.0))
        t.odometerLost(101_000)
        for (s in 102..200) t.onFix(fix(s * 1000L, 500 + (s - 100) * 5.5))
        val byGps = t.distanceM
        assertThat(byGps).isWithin(1.0).of(1050.0)
        t.onOdometer(200_000, old + 1000)
        // It never goes back.
        assertThat(t.distanceM).isEqualTo(byGps)
        t.onOdometer(210_000, old + 1050)
        assertThat(t.distanceM).isWithin(0.01).of(byGps + 50)
    }

    @Test fun theBikeConnectsUnderWay() {
        val t = tracker()
        for (s in 0..100) t.onFix(fix(s * 1000L, s * 5.0))
        assertThat(t.distanceM).isWithin(1.0).of(500.0)
        // What it has ridden in its life isn't part of today's ride.
        t.onOdometer(100_000, old)
        assertThat(t.distanceM).isWithin(1.0).of(500.0)
        t.onOdometer(110_000, old + 50)
        assertThat(t.distanceM).isWithin(1.0).of(550.0)
    }

    @Test fun aPauseIsNotPartOfTheWay() {
        val t = tracker()
        for (s in 0..100) t.onOdometer(s * 1000L, old + s * 5)
        t.newSegment()
        // Two kilometres with the clock stopped.
        t.onOdometer(100_000, old + 2500)
        t.onOdometer(110_000, old + 2550)
        assertThat(t.distanceM).isEqualTo(550.0)
    }

    /** At a traffic light the clock stops a little after the bike and starts a little after it, but the way is all there. */
    @Test fun nothingIsLostAtATrafficLight() {
        val t = tracker()
        for (s in 0..100) t.onOdometer(s * 1000L, old + s * 5)
        t.newSegment(stood = true)
        t.onOdometer(100_000, old + 507)
        t.onOdometer(101_000, old + 512)
        assertThat(t.distanceM).isEqualTo(512.0)
    }

    @Test fun standingInTheNoiseOfTheGps() {
        val t = tracker()
        for (s in 0..100) { t.onOdometer(s * 1000L, old + s * 5); t.onFix(fix(s * 1000L, s * 5.0)) }
        t.onOdometer(101_000, old + 500, standing = true)
        for (s in 102..400) t.onFix(fix(s * 1000L, if (s % 10 < 5) 500.0 else 520.0))
        t.odometerLost(400_000)
        assertThat(t.distanceM).isEqualTo(500.0)
    }

    @Test fun anotherOdometerIsOnlyAStart() {
        val t = tracker()
        t.onOdometer(0, old)
        t.onOdometer(10_000, old + 50)
        // Reset at the workshop, or another bike.
        t.onOdometer(11_000, 12)
        t.onOdometer(12_000, 17)
        assertThat(t.distanceM).isEqualTo(55.0)
        t.onOdometer(13_000, 900_000)
        t.onOdometer(14_000, 900_005)
        assertThat(t.distanceM).isEqualTo(60.0)
    }

    @Test fun downTheHillWithoutABike() {
        // 72 km/h, too fast for a runner, not for a ride.
        val t = tracker()
        val r = DistanceTracker(announceStepM = 0)
        for (s in 0..50) { t.onFix(fix(s * 1000L, s * 20.0)); r.onFix(fix(s * 1000L, s * 20.0)) }
        assertThat(t.distanceM).isWithin(1.0).of(1000.0)
        assertThat(r.distanceM).isLessThan(1.0)
    }
}
