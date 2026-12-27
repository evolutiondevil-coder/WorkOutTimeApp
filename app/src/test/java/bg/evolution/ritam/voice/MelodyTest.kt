package bg.evolution.ritam.voice

import com.google.common.collect.Range
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import org.junit.Test
import kotlin.math.abs

/** The melodies of the signals, as they are drawn sample by sample. */
class MelodyTest {
    private fun all() = Melody.entries.flatMap { m -> Sound.entries.map { Triple(m, it, m.render(it)) } }

    /** Never too loud for the speaker, and no click where a sound begins or ends. */
    @Test fun nothingClicksOrDistorts() {
        for ((m, s, x) in all()) {
            assertWithMessage("$m $s peak").that(x.maxOf { abs(it.toInt()) } / 32768.0).isIn(Range.closed(0.2, 0.91))
            assertWithMessage("$m $s start").that(abs(x.first().toInt())).isLessThan(40)
            assertWithMessage("$m $s end").that(abs(x.last().toInt())).isLessThan(40)
        }
    }

    /** "3, 2, 1" are a second apart: each is over before the next. */
    @Test fun theCountIsOverWithinASecond() {
        for ((m, s, x) in all()) assertWithMessage("$m $s").that(x.size * 1000 / Melody.RATE).isAtMost(if (s == Sound.TICK) 850 else 3_500)
    }

    @Test fun everyMelodyIsItsOwn() {
        for (s in listOf(Sound.TICK, Sound.GO, Sound.FINISH)) {
            assertThat(Melody.entries.map { it.render(s).toList() }.toSet()).hasSize(Melody.entries.size)
        }
    }

    /** What made the bells of before tiring is how high they are: the others count and start lower. */
    @Test fun theOthersAreLowerThanTheBells() {
        // Times the wave crosses zero in its loudest part, per second: about twice its pitch.
        fun pitch(x: ShortArray): Int {
            val part = x.take(Melody.RATE / 4)
            return part.zipWithNext().count { (a, b) -> (a < 0) != (b < 0) } * 2
        }
        for (s in listOf(Sound.TICK, Sound.GO)) {
            val bells = pitch(Melody.BELLS.render(s))
            for (m in Melody.entries - Melody.BELLS) assertWithMessage("$m $s").that(pitch(m.render(s))).isLessThan(bells * 85 / 100)
        }
    }

    @Test fun theEarCurveIsTheStandardOne() {
        fun db(f: Double) = 20 * kotlin.math.log10(Melody.ear(f))
        assertThat(db(1000.0)).isWithin(0.1).of(0.0)
        assertThat(db(250.0)).isWithin(0.1).of(-8.6)
        assertThat(db(500.0)).isWithin(0.1).of(-3.2)
        assertThat(db(4000.0)).isWithin(0.1).of(1.0)
    }
}
