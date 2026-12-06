package bg.evolution.ritam.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PaceCoachTest {
    private val target = 330 // 5:30 /km

    /** Feeds a constant pace every second from [fromS] to [toS] and returns what was announced, with times. */
    private fun PaceCoach.run(fromS: Int, toS: Int, pace: Double): List<Pair<Int, PaceZone>> =
        (fromS..toS).mapNotNull { s -> update(s * 1000L, pace, 500.0 + s * 3)?.let { s to it } }

    @Test fun quietDuringWarmup() {
        val c = PaceCoach(target, 10)
        assertEquals(emptyList<Pair<Int, PaceZone>>(), c.run(0, 59, 400.0))
        assertEquals(PaceZone.SLOW, c.zone)
    }

    @Test fun saysFasterAfterTheZoneHolds() {
        val c = PaceCoach(target, 10)
        val said = c.run(60, 100, 360.0)
        assertEquals(listOf(72 to PaceZone.SLOW), said)
    }

    @Test fun repeatsTheSameAdviceOnlyAfterAWhile() {
        val c = PaceCoach(target, 10)
        val said = c.run(60, 200, 360.0)
        assertEquals(listOf(72 to PaceZone.SLOW, 147 to PaceZone.SLOW), said)
    }

    @Test fun praisesOnlyAfterACorrection() {
        val c = PaceCoach(target, 10)
        assertEquals(emptyList<Pair<Int, PaceZone>>(), c.run(60, 120, 331.0))
        c.run(121, 140, 300.0) // too fast
        val back = c.run(141, 170, 332.0)
        assertEquals(listOf(153 to PaceZone.ON_TARGET), back)
    }

    @Test fun hysteresisKeepsTheEdgeQuiet() {
        val c = PaceCoach(target, 10)
        c.run(60, 100, 345.0) // slow
        assertEquals(PaceZone.SLOW, c.zone)
        // 338 is inside ±10 but not clearly (60 % of the tolerance), so still slow.
        c.update(101_000, 338.0, 900.0)
        assertEquals(PaceZone.SLOW, c.zone)
        c.update(102_000, 334.0, 900.0)
        assertEquals(PaceZone.ON_TARGET, c.zone)
    }

    @Test fun unknownPaceResets() {
        val c = PaceCoach(target, 10)
        c.run(60, 65, 360.0)
        assertNull(c.update(66_000, null, 800.0))
        assertNull(c.zone)
        // The zone must hold again from scratch.
        assertEquals(listOf(79 to PaceZone.SLOW), c.run(67, 90, 360.0))
    }

    @Test fun phrases() {
        assertEquals("пет и тридесет", Phrases.paceShort(331.0))
        assertEquals("шест минути", Phrases.paceShort(358.0))
        assertEquals("четири и петдесет и пет", Phrases.paceShort(296.0))
        assertEquals("една и пет", Phrases.paceShort(65.0))
        assertEquals("По-бързо. Темпо шест и пет.", Phrases.paceAdvice(PaceZone.SLOW, 365.0))
        assertEquals("По-бавно. Темпо четири и петдесет.", Phrases.paceAdvice(PaceZone.FAST, 290.0))
        assertEquals("Добро темпо.", Phrases.paceAdvice(PaceZone.ON_TARGET, 330.0))
    }

    @Test fun steps() {
        assertEquals(335, PaceCoach.stepUp(330))
        assertEquals(615, PaceCoach.stepUp(600))
        assertEquals(595, PaceCoach.stepDown(600))
        assertEquals(PaceCoach.MIN_TARGET, PaceCoach.stepDown(PaceCoach.MIN_TARGET))
    }
}
