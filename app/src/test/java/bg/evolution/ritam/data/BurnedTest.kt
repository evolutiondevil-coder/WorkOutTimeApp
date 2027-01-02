package bg.evolution.ritam.data

import bg.evolution.ritam.core.ActivityType
import bg.evolution.ritam.core.Body
import bg.evolution.ritam.core.Calories
import bg.evolution.ritam.core.Sex
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

class BurnedTest {
    private val zone = ZoneId.of("Europe/Sofia")
    private val rider = Body(82, 44, 180, Sex.MAN)
    private val monday = LocalDate.of(2026, 12, 28)

    private fun at(day: LocalDate, hour: Int, min: Int = 0) = LocalDateTime.of(day.year, day.month, day.dayOfMonth, hour, min).atZone(zone).toInstant().toEpochMilli()

    private fun ride(day: LocalDate, hour: Int, min: Int = 0, modes: List<RideMode> = emptyList(), kcal: Int? = 372) = WorkoutEntity(
        activity = ActivityType.BIKE, startedAt = at(day, hour, min), endedAt = at(day, hour, min) + 3_900_000, activeMs = 3_600_000, distanceM = 20_000.0, finished = true,
        kcal = kcal, avgPower = 90, avgMotor = 135, riderShare = 40, rideModes = RideMode.write(modes),
    )

    private val run = WorkoutEntity(activity = ActivityType.RUN, startedAt = at(monday, 18), endedAt = at(monday, 19), activeMs = 1_800_000, distanceM = 5_000.0, kcal = 400, finished = true)

    @Test fun aDay() {
        val b = Burned.days(listOf(ride(monday, 9), ride(monday, 23, 50), run, ride(monday.plusDays(1), 0, 5)), monday, 7, rider, zone)
        // An hour at 90 W: 292 for the work, 73 for the legs, 76 for the body.
        val one = Calories.ofRide(324_000.0, 3_600_000, null, rider, 3_600_000, 20_000.0)!!
        assertThat(one).isIn(437..443)
        assertThat(b[0].kcal).isEqualTo(2 * one + 400)
        assertThat(b[0].byActivity).containsExactly(ActivityType.BIKE to 2 * one, ActivityType.RUN to 400).inOrder()
        assertThat(b[0].workouts).isEqualTo(3)
        assertThat(b[0].onlyRides).isFalse()
        assertThat(b[1].kcal).isEqualTo(one)
        assertThat(b[1].onlyRides).isTrue()
        assertThat(b.drop(2).all { it == Burned() }).isTrue()
        // The motor's 486 kJ in an hour would have taken 437 kcal.
        assertThat(b[1].riderShare).isEqualTo(40)
        assertThat(b[1].spared).isEqualTo(437)
        assertThat(Burned.between(listOf(ride(monday, 9), run, ride(monday.plusDays(6), 23), ride(monday.plusDays(7), 0), ride(monday.minusDays(1), 23)), monday, 7, rider, zone).workouts).isEqualTo(3)
    }

    @Test fun whoseNumberHolds() {
        val w = ride(monday, 9)
        // Without the weight, what was worked out from the work alone.
        assertThat(w.burned(Body())).isEqualTo(372)
        assertThat(w.burned(rider)).isGreaterThan(430)
        // Once the weight has counted, a later change of it doesn't rewrite the past.
        assertThat(w.copy(bodyKg = 82).burned(rider.copy(weightKg = 95))).isEqualTo(372)
        assertThat(run.burned(rider)).isEqualTo(400)
        // A workout from before the weight was entered gets its number now.
        val before = run.copy(kcal = null)
        assertThat(before.burned(Body())).isNull()
        assertThat(before.burned(rider)).isEqualTo(Calories.estimate(ActivityType.RUN, 82, 1_800_000, 5_000.0, 0))
        assertThat(Burned.of(listOf(before, w), Body()).unknown).isEqualTo(1)
        assertThat(Burned.of(listOf(before, w), rider).unknown).isEqualTo(0)
        // Breathing has no number, and nobody is asked for their weight because of it.
        val breath = WorkoutEntity(activity = ActivityType.BREATH, startedAt = 0, endedAt = 1, activeMs = 300_000, finished = true)
        assertThat(Burned.of(listOf(breath), Body()).unknown).isEqualTo(0)
        // Power was told for half of the time only.
        assertThat(w.copy(poweredMs = 1_800_000, pedalMs = 1_500_000).burned(rider)!!).isLessThan(w.burned(rider)!! + 40)
    }

    @Test fun byMode() {
        val modes = listOf(RideMode("ECO", 12_000.0, 2_400_000, 240_000.0, 120_000.0), RideMode("TURBO", 8_000.0, 1_200_000, 84_000.0, 366_000.0))
        val w = ride(monday, 9, modes = modes)
        val each = w.burnedInModes(rider, modes)
        assertThat(each[0]!! + each[1]!!).isIn(w.burned(rider)!! - 1..w.burned(rider)!! + 1)
        // Twice as long with more power: far more than twice.
        assertThat(each[0]!!).isGreaterThan(2 * each[1]!!)
        val day = Burned.of(listOf(w, ride(monday, 15, modes = modes.take(1))), rider)
        assertThat(day.modes.map { it.first.name }).containsExactly("ECO", "TURBO").inOrder()
        assertThat(day.modes[0].first.metres).isEqualTo(24_000.0)
        assertThat(day.modes[1].second).isEqualTo(each[1])
        // Rides from before know the modes, but not the work in them.
        val old = ride(monday, 9, modes = modes.map { it.copy(riderJ = null, motorJ = null) })
        assertThat(Burned.of(listOf(w, old), rider).modes.map { it.second }).containsExactly(null, null)
    }

    @Test fun nothing() = assertThat(Burned.of(emptyList(), rider)).isEqualTo(Burned())
}
