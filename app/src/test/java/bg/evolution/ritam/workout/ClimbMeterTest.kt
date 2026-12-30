package bg.evolution.ritam.workout

import bg.evolution.ritam.sensors.GpsTracker
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import kotlin.math.sin

class ClimbMeterTest {
    private val noise = java.util.Random(11)

    /** An hour over hills of forty metres: ten of them, 400 m up in all. The height by GPS wanders by a few metres. */
    private fun hills(air: Boolean): ClimbMeter {
        val c = ClimbMeter()
        var drift = 0.0
        for (s in 0..3600) {
            val h = 600 + 20 * sin(s / 3600.0 * 10 * 2 * Math.PI)
            drift = drift * 0.98 + noise.nextGaussian() * 0.6
            c.tick(s * 1000L, 6.0 * s, h + drift, if (air) h - 137 + noise.nextGaussian() * 0.15 else null)
        }
        return c
    }

    @Test fun overTheHills() {
        assertThat(hills(air = true).ascent).isWithin(15.0).of(400.0)
        assertThat(hills(air = false).ascent).isWithin(80.0).of(400.0)
        assertThat(hills(air = true).altitude!!).isWithin(5.0).of(600.0)
    }

    @Test fun onTheFlat() {
        for (air in listOf(true, false)) {
            val c = ClimbMeter()
            var drift = 0.0
            for (s in 0..3600) {
                drift = drift * 0.98 + noise.nextGaussian() * 0.4
                c.tick(s * 1000L, 6.0 * s, 550 + drift, if (air) 412 + noise.nextGaussian() * 0.15 else null)
            }
            assertThat(c.ascent).isAtMost(if (air) 3.0 else 40.0)
            assertThat(c.gradient!!).isIn(-2..2)
        }
    }

    @Test fun howSteep() {
        val c = ClimbMeter()
        for (s in 0..60) c.tick(s * 1000L, 4.0 * s, null, 100 + 0.08 * 4 * s)
        assertThat(c.gradient).isEqualTo(8)
        // The height over the sea is only known with the GPS.
        assertThat(c.altitude).isNull()
        for (s in 61..120) c.tick(s * 1000L, 4.0 * s, null, 119.2 - 0.05 * 4 * (s - 60))
        assertThat(c.gradient).isEqualTo(-5)
        assertThat(c.ascent).isWithin(2.0).of(19.2)
        // Standing it stays as steep as it is.
        for (s in 121..200) c.tick(s * 1000L, 480.0, null, 107.2)
        assertThat(c.gradient).isEqualTo(-5)
        // Taken up by a lift during a pause: that wasn't climbed.
        c.moved()
        assertThat(c.gradient).isNull()
        c.tick(201_000, 480.0, null, 507.2)
        assertThat(c.ascent).isWithin(2.0).of(19.2)
    }

    @Test fun theSea() {
        assertThat(GpsTracker.seaLevelIn("\$GPGGA,123519,4241.038,N,02319.000,E,1,08,0.9,545.4,M,41.9,M,,*47")).isEqualTo(41.9)
        assertThat(GpsTracker.seaLevelIn("\$GNGGA,123519,4241.038,N,02319.000,E,1,08,0.9,545.4,M,-3.0,M,,*47")).isEqualTo(-3.0)
        for (s in listOf("", "\$GPGGA", "\$GPGGA,123519,,,,,0,,,,,,,,*47", "\$GPGGA,123519,4241.038,N,02319.000,E,1,08,0.9,545.4,M,0.0,M,,*47", "\$GPRMC,123519,A,4807.038,N,01131.000,E,022.4,084.4,230394,003.1,W*6A"))
            assertThat(GpsTracker.seaLevelIn(s)).isNull()
    }
}
