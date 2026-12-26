package bg.evolution.ritam.workout

import bg.evolution.ritam.core.ActivityType
import bg.evolution.ritam.core.Calories
import bg.evolution.ritam.data.RideSample
import bg.evolution.ritam.sensors.BikeData
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class RideMeterTest {
    @Test fun averages() {
        val m = RideMeter()
        // A minute of pedalling at 150 W and 80 rpm, half a minute of rolling.
        for (s in 0..60) m.tick(s * 1000L, 24.0, BikeData(24.0, 80, 150, 90))
        for (s in 61..90) m.tick(s * 1000L, 38.5, BikeData(38.5, 0, 0, 88))
        assertThat(m.maxSpeedKmh).isEqualTo(38.5)
        assertThat(m.maxPower).isEqualTo(150)
        assertThat(m.avgPower).isEqualTo(100)
        // Rolling downhill doesn't lower the cadence.
        assertThat(m.avgCadence).isEqualTo(80)
        assertThat(m.batteryStart to m.batteryEnd).isEqualTo(90 to 88)
        assertThat(m.joules).isWithin(0.1).of(9_000.0)
    }

    @Test fun withoutABike() {
        val m = RideMeter()
        for (s in 0..60) m.tick(s * 1000L, 21.0, null)
        assertThat(m.maxSpeedKmh).isEqualTo(21.0)
        assertThat(listOf(m.avgPower, m.avgCadence, m.batteryStart, m.batteryEnd)).containsExactly(null, null, null, null)
        assertThat(RideSample.parse(m.saved).size).isEqualTo(13)
        assertThat(RideSample.parse(m.saved).first()).isEqualTo(RideSample(0, 21.0, null, null))
        // Nothing at all is known: nothing is kept.
        assertThat(RideMeter().apply { tick(5_000, null, null) }.saved).isNull()
    }

    @Test fun aGapIsNotFilled() {
        val m = RideMeter()
        m.tick(0, 20.0, BikeData(20.0, 70, 200))
        m.tick(1_000, 20.0, BikeData(20.0, 70, 200))
        // Ten minutes in which the phone slept.
        m.tick(601_000, 20.0, BikeData(20.0, 70, 200))
        assertThat(m.poweredMs).isEqualTo(4_000)
        assertThat(m.avgPower).isEqualTo(200)
    }

    @Test fun samplesComeBackAsTheyWere() {
        val m = RideMeter()
        for (s in 0..20) m.tick(s * 1000L, 20.0 + s / 10.0, BikeData(20.0, 60 + s, 100 + s))
        assertThat(RideSample.parse(m.saved)).containsExactly(
            RideSample(0, 20.0, 100, 60), RideSample(5, 20.5, 105, 65), RideSample(10, 21.0, 110, 70), RideSample(15, 21.5, 115, 75), RideSample(20, 22.0, 120, 80),
        ).inOrder()
        assertThat(RideSample.parse(null)).isEmpty()
        assertThat(RideSample.parse("rubbish,5:x:y:z,6:1.0")).isEmpty()
    }

    @Test fun theBatteryIsToldAtItsMarks() {
        val m = RideMeter()
        val told = (25 downTo 0).filter { m.lowBattery(it) }
        assertThat(told).containsExactly(20, 10, 5).inOrder()
        // It wavers, and is charged for a while at a café.
        val w = RideMeter()
        assertThat(listOf(21, 20, 21, 20, 19, 45, 21, 20, 11, 10, 11, 9).filter { w.lowBattery(it) }).containsExactly(20, 10).inOrder()
        // Low from the start: that is said with "connected".
        assertThat(RideMeter().lowBattery(18)).isFalse()
        // Several at once, after the link was gone for a while.
        val gone = RideMeter().apply { lowBattery(30) }
        assertThat(gone.lowBattery(8)).isTrue()
        assertThat(gone.lowBattery(7)).isFalse()
    }

    @Test fun caloriesFromTheWorkDone() {
        // An hour at 120 W is 432 kJ on the pedals, about 430 kcal burnt.
        assertThat(Calories.ofRide(432_000.0, 3_600_000, 0, 3_600_000, 24_000.0)).isEqualTo(430)
        // Without weight and without a bike nothing is known.
        assertThat(Calories.ofRide(0.0, 0, 0, 3_600_000, 24_000.0)).isNull()
        // Without a bike: by speed and weight.
        assertThat(Calories.ofRide(0.0, 0, 80, 3_600_000, 24_000.0)).isEqualTo(Calories.estimate(ActivityType.BIKE, 80, 3_600_000, 24_000.0, 0))
        // Half and half.
        val half = Calories.ofRide(216_000.0, 1_800_000, 80, 3_600_000, 24_000.0)!!
        assertThat(half.toDouble()).isWithin(2.0).of(215 + Calories.estimate(ActivityType.BIKE, 80, 3_600_000, 24_000.0, 0)!! / 2.0)
        assertThat(Calories.ofRide(216_000.0, 1_800_000, 0, 3_600_000, 24_000.0)).isNull()
    }
}
