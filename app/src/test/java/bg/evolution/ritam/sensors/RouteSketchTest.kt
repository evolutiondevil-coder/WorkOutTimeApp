package bg.evolution.ritam.sensors

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class RouteSketchTest {
    private val metre = 1.0 / 111_195.0

    private fun point(i: Int, northM: Double, segment: Int = 0) = RoutePoint(i * 1000L, 42.6977 + northM * metre, 23.3219, null, segment)

    @Test fun emptyRouteHasNoPoints() {
        assertThat(RouteSketch().points()).isEmpty()
    }

    @Test fun aMarathonStaysSmallAndKeepsItsEnds() {
        val sketch = RouteSketch(maxPoints = 400)
        val all = (0..14_000).map { point(it, it * 3.0) }
        all.forEach { sketch.add(it); assertThat(sketch.points().size).isAtMost(401) }
        val drawn = sketch.points()
        assertThat(drawn.first()).isEqualTo(all.first())
        assertThat(drawn.last()).isEqualTo(all.last())
        assertThat(drawn.size).isAtLeast(150)
        assertThat(drawn.map { it.activeMs }).isInStrictOrder()
        // Evenly thinned: no gap a runner would notice on the map.
        assertThat(drawn.zipWithNext { a, b -> Geo.distance(a.lat, a.lon, b.lat, b.lon) }.max()).isLessThan(42_000.0 / 100)
    }

    @Test fun standingStillAddsNothingButTheLastPoint() {
        val sketch = RouteSketch()
        (0..100).forEach { sketch.add(point(it, it * 0.02)) }
        assertThat(sketch.points()).hasSize(2)
    }

    @Test fun pausesKeepBothOfTheirEnds() {
        val sketch = RouteSketch()
        listOf(point(0, 0.0), point(1, 10.0), point(2, 12.0), point(3, 40.0, segment = 1), point(4, 50.0, segment = 1)).forEach(sketch::add)
        // 12 m is closer than a step to 10 m, but that is where the pause began.
        assertThat(sketch.points().map { it.activeMs }).containsExactly(0L, 1000L, 2000L, 3000L, 4000L).inOrder()
    }
}
