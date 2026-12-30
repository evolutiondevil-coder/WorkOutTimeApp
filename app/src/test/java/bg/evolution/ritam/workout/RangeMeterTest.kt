package bg.evolution.ritam.workout

import bg.evolution.ritam.core.ActivityType
import bg.evolution.ritam.data.WorkoutEntity
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class RangeMeterTest {
    /** Rides [km] with [use] percent for each of them, told in whole percents only or with decimals too. */
    private inner class Ride(val r: RangeMeter, val decimals: Boolean, var percent: Double = 90.4) {
        var m = 0.0
        fun go(km: Double, use: Double) {
            repeat((km * 200).toInt()) {
                m += 5
                percent -= use / 200
                r.update(m, percent.toInt(), percent.takeIf { decimals })
            }
        }
        val left get() = r.left(m)
    }

    @Test fun theLastKilometresDecide() {
        for (decimals in listOf(true, false)) {
            val ride = Ride(RangeMeter(), decimals)
            ride.go(0.8, 1.5)
            assertThat(ride.left).isNull()
            ride.go(5.2, 1.5)
            assertThat(ride.left!!).isWithin(3.0).of(81 / 1.5)
            // Up into the mountains with everything the motor has.
            ride.go(8.0, 4.0)
            assertThat(ride.left!!).isWithin(1.0).of(ride.percent / 4)
        }
    }

    @Test fun usualRidesUntilThen() {
        val ride = Ride(RangeMeter(usual = 1.0), decimals = true)
        ride.go(0.1, 2.0)
        assertThat(ride.left!!).isWithin(1.5).of(90.0)
        ride.go(2.0, 2.0)
        assertThat(ride.left!!).isIn(com.google.common.collect.Range.closed(50.0, 65.0))
        ride.go(3.0, 2.0)
        assertThat(ride.left!!).isWithin(1.0).of(ride.percent / 2)
        // Nothing at all is known.
        assertThat(RangeMeter(1.0).left(0.0)).isNull()
    }

    @Test fun downhillIsNotForEver() {
        val ride = Ride(RangeMeter(), decimals = true)
        ride.go(10.0, 2.0)
        ride.go(10.0, 0.0)
        // A percent for each of the twenty kilometres; at most twice as far as that says.
        assertThat(ride.left!!).isWithin(4.0).of(2 * ride.percent)
        val whole = Ride(RangeMeter(), decimals = true)
        whole.go(5.0, 0.0)
        assertThat(whole.left!!).isAtMost(300.0)
    }

    @Test fun chargedOnTheWayOrRiddenInAPause() {
        val ride = Ride(RangeMeter(), decimals = true)
        ride.go(6.0, 2.0)
        ride.percent += 10
        ride.go(0.5, 2.0)
        assertThat(ride.left!!).isWithin(1.0).of(ride.percent / 2)
        ride.percent -= 8
        ride.go(2.0, 2.0)
        assertThat(ride.left!!).isWithin(1.0).of(ride.percent / 2)
    }

    /** The bike is gone from the air: what is ridden meanwhile is taken off. */
    @Test fun withoutAWordFromTheBike() {
        val ride = Ride(RangeMeter(), decimals = true)
        ride.go(6.0, 2.0)
        val before = ride.left!!
        assertThat(ride.r.left(ride.m + 3_000)!!).isWithin(0.01).of(before - 3)
        assertThat(ride.r.left(ride.m + 900_000)!!).isAtLeast(0.0)
    }

    @Test fun whatEarlierRidesTook() {
        fun ride(at: Long, m: Double, from: Int?, to: Int?, type: ActivityType = ActivityType.BIKE) =
            WorkoutEntity(activity = type, startedAt = at, endedAt = at, activeMs = 1, distanceM = m, batteryStart = from, batteryEnd = to)
        assertThat(RangeMeter.usual(emptyList())).isNull()
        assertThat(RangeMeter.usual(listOf(ride(1, 20_000.0, null, null), ride(2, 500.0, 80, 70), ride(3, 9_000.0, 80, 79), ride(4, 9_000.0, 50, 90)))).isNull()
        assertThat(RangeMeter.usual(listOf(ride(1, 20_000.0, 90, 60), ride(2, 10_000.0, 60, 45)))).isWithin(1e-9).of(1.5)
        // Only the last ones.
        assertThat(RangeMeter.usual((1L..5L).map { ride(10 + it, 10_000.0, 80, 70) } + ride(1, 10_000.0, 90, 10))).isWithin(1e-9).of(1.0)
    }
}
