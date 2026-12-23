package bg.evolution.ritam.workout

import bg.evolution.ritam.core.BreathPattern
import bg.evolution.ritam.core.IntervalProgram
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class ProgramBarTest {
    @Test fun aShortProgramShowsWorkAndRest() {
        val p = IntervalProgram("test", "test", workSec = 60, restSec = 30, rounds = 5)
        val bar = ProgramBar.stretches(p.phases(), byRound = false)
        assertThat(bar.size).isEqualTo(p.phases().size)
        assertThat(bar.first()).isEqualTo(ProgramBar.Stretch(60, rest = false))
        assertThat(bar[1]).isEqualTo(ProgramBar.Stretch(30, rest = true))
        assertThat(bar.sumOf { it.sec }).isEqualTo(p.totalSec)
    }

    @Test fun aLongProgramShowsItsRounds() {
        for (rounds in listOf(8, 10, 11, 25, 60)) {
            val p = IntervalProgram("test", "test", workSec = 20, restSec = 10, rounds = rounds)
            val bar = ProgramBar.stretches(p.phases(), byRound = false)
            assertThat(bar.size).isAtMost(ProgramBar.MAX)
            assertThat(bar.size).isAtLeast(6)
            assertThat(bar.sumOf { it.sec }).isEqualTo(p.totalSec)
        }
    }

    @Test fun breathingShowsItsCycles() {
        val p = BreathPattern.relax()
        assertThat(ProgramBar.stretches(p.phases(), byRound = true).sumOf { it.sec }).isEqualTo(p.totalSec)
    }
}
