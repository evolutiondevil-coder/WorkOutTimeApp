package bg.evolution.ritam.core

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class EnPhrasesTest {
    private val p = EnPhrases

    @Test fun durations() {
        assertThat(p.duration(0)).isEqualTo("0 seconds")
        assertThat(p.duration(1_000)).isEqualTo("1 second")
        assertThat(p.duration(65_000)).isEqualTo("1 minute and 5 seconds")
        assertThat(p.duration(3_600_000 + 120_000 + 1_000)).isEqualTo("1 hour, 2 minutes and 1 second")
        assertThat(p.elapsed(30_000)).isEqualTo("30 seconds.")
    }

    @Test fun distances() {
        assertThat(p.distance(400.0)).isEqualTo("400 metres")
        assertThat(p.distance(1000.0)).isEqualTo("1 kilometre")
        assertThat(p.distance(2500.0)).isEqualTo("2.5 kilometres")
        assertThat(p.distance(3010.0)).isEqualTo("3.01 kilometres")
    }

    @Test fun paceTheWayRunnersSayIt() {
        assertThat(p.paceShort(330.0)).isEqualTo("5 30")
        assertThat(p.paceShort(305.0)).isEqualTo("5 oh 5")
        assertThat(p.paceShort(360.0)).isEqualTo("6 minutes")
        assertThat(p.paceAdvice(PaceZone.SLOW, 400.0)).isEqualTo("Speed up. Pace 6 40.")
        assertThat(p.paceAdvice(PaceZone.ON_TARGET, 300.0)).isEqualTo("Good pace.")
    }

    @Test fun rounds() {
        val type = ActivityType.entries.first { !it.usesGps }
        assertThat(p.workStart(2, 8, type)).isEqualTo("Round 2 of 8. Go!")
        assertThat(p.workStart(8, 8, type)).isEqualTo("Last round! Go!")
        assertThat(p.workStart(1, 1, type)).isEqualTo("Go!")
        assertThat(p.restStart(20_000, type)).isEqualTo("Rest. 20 seconds.")
    }

    @Test fun lapsUseOrdinals() {
        assertThat(p.lap(1, 90_000, 0.0, withDistance = false)).isEqualTo("First lap: 1 minute and 30 seconds.")
        assertThat(p.lap(22, 60_000, 0.0, withDistance = false)).isEqualTo("22nd lap: 1 minute.")
        assertThat(p.lap(111, 60_000, 0.0, withDistance = false)).isEqualTo("111th lap: 1 minute.")
    }

    @Test fun countdown() {
        assertThat(p.countdown(3)).isEqualTo("Three")
        assertThat(p.countdown(15)).isEqualTo("15")
    }

    @Test fun aRide() {
        val stats = SpeechStats(1_500_000, distanceM = 10_000.0, avgPaceSecPerKm = 150.0, avgPower = 124)
        assertThat(p.distanceMark(10_000, 5000, 1_500_000, 730_000, stats, SpeechContent(), ActivityType.BIKE))
            .isEqualTo("10 kilometres. Time: 25 minutes. Last 5 kilometres in 12 minutes and 10 seconds. Average speed: 24 kilometres per hour.")
        assertThat(p.finished(stats, ActivityType.BIKE, true)).endsWith("Average speed: 24 kilometres per hour. Average power: 120 watts.")
        assertThat(p.bikeConnected(81)).isEqualTo("Bike connected. Battery: 81 percent.")
    }
}
