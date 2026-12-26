package bg.evolution.ritam.export

import bg.evolution.ritam.core.ActivityType
import bg.evolution.ritam.data.RideSample
import bg.evolution.ritam.data.WorkoutEntity
import bg.evolution.ritam.sensors.RoutePoint
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Element
import java.time.Instant
import java.time.ZoneOffset
import javax.xml.parsers.DocumentBuilderFactory

class GpxTest {
    private val start = Instant.parse("2026-12-05T18:00:00Z").toEpochMilli()

    private val workout = WorkoutEntity(
        id = 7, activity = ActivityType.RUN, startedAt = start, endedAt = start + 1_800_000, activeMs = 1_500_000,
        distanceM = 5030.0, finished = true, program = "Бягане <лек> & бърз",
    )

    // Two segments: a pause of one minute between them (workout clock 20 s, wall clock 80 s).
    private val route = listOf(
        RoutePoint(0, 42.6840, 23.3350, 560.0, 0, start + 3_000),
        RoutePoint(10_000, 42.6841, 23.3352, 561.0, 0, start + 13_000),
        RoutePoint(20_000, 42.6842, 23.3354, null, 1, start + 83_000),
        RoutePoint(30_000, 42.6843, 23.3356, null, 1, 0),
    )

    private fun parse(xml: String) = DocumentBuilderFactory.newInstance().apply { isNamespaceAware = true }
        .newDocumentBuilder().parse(xml.byteInputStream()).documentElement

    @Test fun validGpxWithSegmentsTimesAndHeartRate() {
        val hr = listOf(0 to 120, 10 to 131, 20 to 140)
        val root = parse(Gpx.build(workout, route, hr))
        assertEquals("gpx", root.localName)
        assertEquals("1.1", root.getAttribute("version"))
        val segs = root.getElementsByTagNameNS("*", "trkseg")
        assertEquals(2, segs.length)
        val pts = root.getElementsByTagNameNS("*", "trkpt")
        assertEquals(4, pts.length)
        val first = pts.item(0) as Element
        assertEquals("42.6840000", first.getAttribute("lat"))
        assertEquals("560.0", first.getElementsByTagNameNS("*", "ele").item(0).textContent)
        assertEquals("2026-12-05T18:00:03Z", first.getElementsByTagNameNS("*", "time").item(0).textContent)
        assertEquals("120", first.getElementsByTagNameNS("*", "hr").item(0).textContent)
        // The last point has no wall time: it follows the offset of the fix before it (63 s after the start).
        val last = pts.item(3) as Element
        assertEquals("2026-12-05T18:01:33Z", last.getElementsByTagNameNS("*", "time").item(0).textContent)
        assertEquals("Бягане <лек> & бърз", root.getElementsByTagNameNS("*", "name").item(0).textContent)
        assertEquals("running", root.getElementsByTagNameNS("*", "type").item(0).textContent)
    }

    @Test fun wallClock() {
        val c = WallClock(start, route)
        assertEquals(start + 3_000, c.at(0))
        assertEquals(start + 3_000 + 15_000, c.at(15_000))
        assertEquals(start + 63_000 + 25_000, c.at(25_000))
        // Before the first fix: the first fix's offset; without fixes: from the start.
        assertEquals(start + 2_000, c.at(-1_000))
        assertEquals(start + 5_000, WallClock(start, emptyList()).at(5_000))
    }

    @Test fun heartRateLookup() {
        val h = SampleLookup(listOf(0 to 120, 10 to 131, 40 to 150))
        assertEquals(120, h.at(4_000))
        assertEquals(131, h.at(6_000))
        assertEquals(150, h.at(52_000))
        assertNull(h.at(80_000))
        assertNull(SampleLookup<Int>(emptyList()).at(0))
    }

    /** The way Strava reads it: the power on its own, the cadence beside the heart rate. */
    @Test fun aRideHasPowerAndCadence() {
        val ride = workout.copy(activity = ActivityType.BIKE)
        val samples = listOf(RideSample(0, 21.4, 118, 74), RideSample(10, 25.0, null, null), RideSample(20, 3.1, 0, 0))
        val root = parse(Gpx.build(ride, route, listOf(0 to 120), samples))
        assertEquals("cycling", root.getElementsByTagNameNS("*", "type").item(0).textContent)
        val pts = root.getElementsByTagNameNS("*", "trkpt")
        fun of(i: Int, name: String) = (pts.item(i) as Element).getElementsByTagNameNS("*", name).item(0)?.textContent
        assertEquals("118", of(0, "power"))
        assertEquals("74", of(0, "cad"))
        assertEquals("120", of(0, "hr"))
        assertNull(of(1, "power"))
        assertEquals("120", of(1, "hr"))
        assertEquals("0", of(2, "power"))
        assertEquals("0", of(2, "cad"))
        assertEquals("ritam-ride-2026-12-05-2000.gpx", Gpx.fileName(ride, ZoneOffset.ofHours(2)))
    }

    @Test fun fileName() {
        val name = Gpx.fileName(workout, ZoneOffset.ofHours(2))
        assertEquals("ritam-run-2026-12-05-2000.gpx", name)
        assertTrue(name.all { it.code < 128 })
    }
}
