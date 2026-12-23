package bg.evolution.ritam.data

import bg.evolution.ritam.core.ActivityType
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

class JournalTest {
    private val zone = ZoneId.of("Europe/Sofia")
    // A Wednesday.
    private val today = LocalDate.of(2026, 12, 23)

    private fun workout(type: ActivityType, day: LocalDate, minutes: Int, hour: Int = 9, km: Double = 0.0, jumps: Int = 0): WorkoutEntity {
        val at = day.atTime(hour, 0).atZone(zone).toInstant().toEpochMilli()
        return WorkoutEntity(activity = type, startedAt = at, endedAt = at + minutes * 60_000L, activeMs = minutes * 60_000L, distanceM = km * 1000, jumps = jumps, finished = true)
    }

    private val all = listOf(
        workout(ActivityType.RUN, today, 25, km = 5.03),
        workout(ActivityType.BREATH, today, 2, hour = 21),
        workout(ActivityType.ROPE, today.minusDays(1), 14, jumps = 1284),
        workout(ActivityType.RUN, today.minusDays(2), 40, km = 6.52),
        workout(ActivityType.ROPE, today.minusDays(9), 20, jumps = 900),
    )

    @Test fun lastAndBestOfEachActivity() {
        val best = WorkoutRepository.best(all)
        assertThat(best.keys).containsExactly(ActivityType.RUN, ActivityType.BREATH, ActivityType.ROPE)
        assertThat(best.getValue(ActivityType.RUN).last.distanceM).isEqualTo(5030.0)
        assertThat(best.getValue(ActivityType.RUN).top.distanceM).isEqualTo(6520.0)
        // The most jumps wins, not the longest time.
        assertThat(best.getValue(ActivityType.ROPE).top.jumps).isEqualTo(1284)
        assertThat(best.getValue(ActivityType.ROPE).count).isEqualTo(2)
    }

    @Test fun daysOfTheCalendar() {
        val days = WorkoutRepository.days(all, zone)
        assertThat(days).hasSize(4)
        // Two workouts in one day: the minutes together, the colour of the longer one.
        assertThat(days[today]).isEqualTo(DayTotal(27 * 60_000L, ActivityType.RUN))
        assertThat(days[today.minusDays(1)]!!.activity).isEqualTo(ActivityType.ROPE)
    }

    @Test fun aLateWorkoutBelongsToTheLocalDay() {
        val late = workout(ActivityType.FREE, today, 10, hour = 1)
        // 01:00 in Sofia is still the day before in UTC.
        assertThat(WorkoutRepository.days(listOf(late), zone).keys).containsExactly(today)
        assertThat(WorkoutRepository.days(listOf(late), ZoneId.of("UTC")).keys).containsExactly(today.minusDays(1))
    }

    @Test fun weekDotsAndStreak() {
        val stats = WorkoutRepository.stats(all, zone, today)
        assertThat(stats.weekDays).containsExactly(true, true, true, false, false, false, false).inOrder()
        assertThat(stats.streakDays).isEqualTo(3)
        assertThat(stats.weekCount).isEqualTo(4)
    }
}
