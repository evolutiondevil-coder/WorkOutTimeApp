package bg.evolution.ritam.core

import kotlin.math.roundToInt
import kotlin.math.roundToLong

/** The coach's sentences in English. Numbers stay as digits: English voices read them well. */
object EnPhrases : SpeechPhrases {
    private fun count(n: Int, one: String, many: String = one + "s") = "$n " + if (n == 1) one else many

    private fun ordinal(n: Int): String {
        val words = listOf("first", "second", "third", "fourth", "fifth", "sixth", "seventh", "eighth", "ninth", "tenth",
            "eleventh", "twelfth", "thirteenth", "fourteenth", "fifteenth", "sixteenth", "seventeenth", "eighteenth", "nineteenth", "twentieth")
        if (n in 1..words.size) return words[n - 1]
        val suffix = if (n % 100 in 11..13) "th" else when (n % 10) { 1 -> "st"; 2 -> "nd"; 3 -> "rd"; else -> "th" }
        return "$n$suffix"
    }

    /** "1 hour, 5 minutes and 10 seconds"; "0 seconds" for zero. */
    override fun duration(ms: Long): String {
        val total = (ms.coerceAtLeast(0) / 1000.0).roundToLong()
        val h = (total / 3600).toInt()
        val m = ((total % 3600) / 60).toInt()
        val s = (total % 60).toInt()
        val parts = buildList {
            if (h > 0) add(count(h, "hour"))
            if (m > 0) add(count(m, "minute"))
            if (s > 0) add(count(s, "second"))
        }
        return when (parts.size) {
            0 -> "0 seconds"
            1 -> parts[0]
            2 -> parts[0] + " and " + parts[1]
            else -> parts[0] + ", " + parts[1] + " and " + parts[2]
        }
    }

    override fun elapsed(ms: Long): String = duration(ms).capitalizeFirst() + "."

    /** "500 metres", "1 kilometre", "2.5 kilometres". */
    override fun distance(meters: Double): String {
        val m = meters.roundToInt().coerceAtLeast(0)
        val km = m / 1000
        val rest = m % 1000
        return when {
            km == 0 -> count(rest, "metre")
            rest == 0 -> count(km, "kilometre")
            else -> String.format(Lang.EN.locale, "%.2f", m / 1000.0).trimEnd('0').trimEnd('.') + " kilometres"
        }
    }

    override fun pace(secPerKm: Double): String = duration((secPerKm * 1000).roundToLong()) + " per kilometre"

    private fun lastSegment(stepM: Int): String =
        if (stepM == 1000) "Last kilometre" else "Last " + distance(stepM.toDouble())

    override fun distanceMark(markM: Int, stepM: Int, totalMs: Long, splitMs: Long, stats: SpeechStats, content: SpeechContent, type: ActivityType): String =
        buildString {
            append(distance(markM.toDouble()).capitalizeFirst()).append('.')
            if (content.total) append(" Time: ").append(duration(totalMs)).append('.')
            if (content.split && markM > stepM) append(' ').append(lastSegment(stepM)).append(" in ").append(duration(splitMs)).append('.')
            if (content.pace) appendAverage(stats, type)
            appendExtras(stats, content)
        }

    private fun StringBuilder.appendAverage(stats: SpeechStats, type: ActivityType) {
        if (type.bySpeed) stats.avgSpeedKmh?.let { append(" Average speed: ").append(count(it, "kilometre")).append(" per hour.") }
        else stats.avgPaceSecPerKm?.takeIf { it in 60.0..3600.0 }?.let { append(" Average pace: ").append(paceShort(it)).append('.') }
    }

    override fun timeMark(stats: SpeechStats, type: ActivityType, content: SpeechContent): String = buildString {
        append(elapsed(stats.activeMs))
        if (type.usesGps && content.distance && stats.distanceM >= 10) {
            append(" Distance: ").append(distanceRounded(stats.distanceM)).append('.')
        }
        if (type.usesGps && content.pace) appendAverage(stats, type)
        if (type.countsJumps && content.jumps && stats.jumps > 0) append(' ').append(count(stats.jumps, "jump")).append('.')
        appendExtras(stats, content)
    }

    override fun jumpMark(jumps: Int, stats: SpeechStats, content: SpeechContent): String = buildString {
        append(count(jumps, "jump"))
        if (content.total) append(" in ").append(duration(stats.activeMs))
        append('.')
        if (content.heartRate) stats.heartRate?.let { append(" Heart rate ").append(it).append('.') }
    }

    private fun StringBuilder.appendExtras(stats: SpeechStats, content: SpeechContent) {
        if (content.heartRate) stats.heartRate?.let { append(" Heart rate ").append(it).append('.') }
        if (content.steps && stats.steps > 0) {
            append(' ').append(count(stats.steps, "step")).append('.')
            stats.cadence?.takeIf { it > 0 }?.let { append(" Cadence ").append(it).append('.') }
        }
    }

    override fun workStart(round: Int, rounds: Int, type: ActivityType): String {
        val go = if (type.usesGps) "Go fast!" else "Go!"
        return when {
            rounds <= 1 -> go
            round == rounds -> "Last round! $go"
            else -> "Round $round of $rounds. $go"
        }
    }

    override fun restStart(durationMs: Long, type: ActivityType): String =
        (if (type.usesGps) "Easy" else "Rest") + ". " + duration(durationMs).capitalizeFirst() + "."

    override fun warmupStart(durationMs: Long): String = "Warm-up. " + duration(durationMs).capitalizeFirst() + "."

    override fun cooldownStart(durationMs: Long): String = "Cool-down. " + duration(durationMs).capitalizeFirst() + "."

    override val HALFWAY = "Halfway!"

    override fun lap(index: Int, lapMs: Long, lapM: Double, withDistance: Boolean): String = buildString {
        append(ordinal(index).capitalizeFirst()).append(" lap: ").append(duration(lapMs))
        if (withDistance && lapM >= 10) append(", ").append(distanceRounded(lapM))
        append('.')
    }

    override fun finished(stats: SpeechStats, type: ActivityType, programDone: Boolean): String = buildString {
        append(if (programDone) "Well done! Workout complete." else "Workout complete.")
        append(" Total time: ").append(duration(stats.activeMs)).append('.')
        if (type.usesGps && stats.distanceM >= 10) {
            append(" Distance: ").append(distanceRounded(stats.distanceM)).append('.')
            appendAverage(stats, type)
            stats.avgPowerTens?.let { append(" Average power: ").append(count(it, "watt")).append('.') }
        }
        if (type.countsJumps && stats.jumps > 0) append(' ').append(count(stats.jumps, "jump")).append('.')
    }

    /** "5 30" (5:30), "6 minutes" (6:00), rounded to 5 seconds, the way runners say it. */
    override fun paceShort(secPerKm: Double): String {
        val total = PaceCoach.round5(secPerKm)
        val m = total / 60
        val s = total % 60
        return when {
            s == 0 -> count(m, "minute")
            s < 10 -> "$m oh $s"
            else -> "$m $s"
        }
    }

    override fun paceAdvice(zone: PaceZone, paceSecPerKm: Double): String = when (zone) {
        PaceZone.SLOW -> "Speed up. Pace " + paceShort(paceSecPerKm) + "."
        PaceZone.FAST -> "Slow down. Pace " + paceShort(paceSecPerKm) + "."
        PaceZone.ON_TARGET -> "Good pace."
    }

    override fun breath(kind: PhaseKind, technique: BreathTechnique, part: DrainPart?): String {
        if (part != null) return when (kind) {
            PhaseKind.INHALE -> when (part) {
                DrainPart.CANDLE -> "Breathe in through the nose."
                DrainPart.DEEP -> "Breathe in deeply."
                DrainPart.LIGHT -> "Breathe in lightly, through the nose."
                DrainPart.MEDIUM -> "Breathe in normally."
                DrainPart.HUFF -> "Breathe in as much as you can."
            }
            PhaseKind.EXHALE -> when (part) {
                DrainPart.CANDLE -> "Breathe out through the mouth, as if blowing out a candle."
                DrainPart.DEEP -> "Breathe out all the way, as far as you can."
                DrainPart.LIGHT, DrainPart.MEDIUM -> "Breathe out hard, but not with all your strength."
                DrainPart.HUFF -> "Breathe out all the air, as if fogging a mirror."
            }
            else -> "Hold."
        }
        val how = technique == BreathTechnique.RELAX
        return when (kind) {
            PhaseKind.CLEANSE -> "Breathe out fully through the mouth."
            PhaseKind.INHALE -> if (how) "Breathe in quietly, through the nose." else "Breathe in."
            PhaseKind.HOLD_IN, PhaseKind.HOLD_OUT -> if (how) "Hold, don’t breathe." else "Hold."
            PhaseKind.EXHALE -> if (how) "Breathe out through the mouth, lips slightly pursed." else "Breathe out."
            else -> ""
        }
    }

    override fun breathFinished(activeMs: Long, cycles: Int?, complete: Boolean): String = buildString {
        append(if (complete) "Well done! Breathing complete." else "Breathing complete.")
        if (cycles == null) append(" Total time: ").append(duration(activeMs)).append('.')
        else if (cycles > 0) append(' ').append(count(cycles, "cycle").replaceFirstChar { it.uppercase() }).append(" in ").append(duration(activeMs)).append('.')
    }

    override fun countdown(n: Int): String = listOf("Zero", "One", "Two", "Three", "Four", "Five", "Six", "Seven", "Eight", "Nine", "Ten").getOrElse(n) { "$n" }

    override fun bikeConnected(battery: Int?): String = "Bike connected." + battery?.let { " " + battery(it) }.orEmpty()

    override fun battery(percent: Int): String = "Battery: $percent percent."

    override fun tookOver(ms: Long, meters: Double): String =
        "Carrying on from the bike’s own count. Total time: " + duration(ms) + ". Distance: " + distanceRounded(meters) + "."

    override val BIKE_LOST = "Bike disconnected."
    override val START = "Go!"
    override val PAUSE = "Paused."
    override val AUTO_PAUSE = "Auto pause."
    override val RESUME = "Resuming."
    override val GPS_LOST = "GPS signal lost."
    override val HR_LOST = "Heart rate sensor disconnected."
    override val TEST = "Hi! I'm your coach. I'll tell you your time, distance and pace."
}
