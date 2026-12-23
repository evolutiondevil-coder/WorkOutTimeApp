package bg.evolution.ritam.workout

import bg.evolution.ritam.core.Phase
import bg.evolution.ritam.core.PhaseKind

/** The stretches of the bar in the notification that shows a whole program. */
object ProgramBar {
    data class Stretch(val sec: Int, val rest: Boolean)

    /** Android joins a bar with more stretches than this into a single one. */
    const val MAX = 10

    /**
     * A stretch for each phase when they fit; otherwise, or [byRound], one for each round with its
     * rest, and with very many rounds one for every few of them.
     */
    fun stretches(phases: List<Phase>, byRound: Boolean): List<Stretch> {
        if (!byRound && phases.size <= MAX) return phases.map { Stretch(seconds(listOf(it)), it.kind != PhaseKind.WORK) }
        val rounds = ArrayList<MutableList<Phase>>()
        phases.forEach { p -> if (rounds.isEmpty() || rounds.last().first().round != p.round) rounds += mutableListOf(p) else rounds.last() += p }
        val each = (rounds.size + MAX - 1) / MAX
        return rounds.chunked(each.coerceAtLeast(1)).map { Stretch(seconds(it.flatten()), rest = false) }
    }

    private fun seconds(phases: List<Phase>) = (phases.sumOf { it.durationMs } / 1000).toInt().coerceAtLeast(1)
}
