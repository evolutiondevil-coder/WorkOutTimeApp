package bg.evolution.ritam.wearlink

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream

/** Message paths and capabilities shared by the phone and the watch app. */
object WearPaths {
    /** Phone → watch: a [Snapshot] of the workout. */
    const val STATE = "/ritam/state"

    /** Watch → phone: a [Command]. */
    const val COMMAND = "/ritam/command"

    /** Watch → phone: the watch's heart rate, in bpm as text. */
    const val HEART_RATE = "/ritam/hr"

    /** Watch → phone: "send me the current state". */
    const val HELLO = "/ritam/hello"

    const val PHONE_CAPABILITY = "ritam_phone"
    const val WATCH_CAPABILITY = "ritam_watch"
}

enum class LinkStatus { IDLE, COUNTDOWN, RUNNING, PAUSED, FINISHED }

/** New phases go at the end: the watch reads them by position. */
enum class LinkPhase {
    NONE, WARMUP, WORK, REST, COOLDOWN, INHALE, HOLD, EXHALE,
    /** The bioenergetic exercises: getting into a pose, holding it, and the moment after the last one. */
    READY, POSE, FEEL,
}

/** Where the pace is against the target; NONE without a target. */
enum class LinkPaceZone { NONE, SLOW, ON_TARGET, FAST }

/**
 * The workout as the watch shows it. Times are as of the moment the phone sent it; the watch
 * moves the clock on by itself between messages.
 */
data class Snapshot(
    /** ActivityType name on the phone: RUN, WALK, BIKE, ROPE, FREE, BREATH or BIO. */
    val activity: String = "FREE",
    val status: LinkStatus = LinkStatus.IDLE,
    val activeMs: Long = 0,
    val countdownLeftMs: Long = 0,
    val phase: LinkPhase = LinkPhase.NONE,
    val phaseLeftMs: Long = 0,
    val phaseDurationMs: Long = 0,
    val round: Int = 0,
    val rounds: Int = 0,
    /** Every how many ms the voice tells the time (0 = never), for the progress ring. */
    val timeEveryMs: Long = 0,
    val distanceM: Double = 0.0,
    /** Seconds per km, 0 when unknown. */
    val paceNow: Int = 0,
    val paceAvg: Int = 0,
    val targetPace: Int = 0,
    val paceZone: LinkPaceZone = LinkPaceZone.NONE,
    /** The heart rate the phone uses (from a strap or this watch), 0 when unknown. */
    val heartRate: Int = 0,
    val jumps: Int = 0,
    val laps: Int = 0,
    val lastLapMs: Long = 0,
    /** What the voice is saying right now, if anything. */
    val speaking: String = "",
    /** Set when the phone could not start a workout the watch asked for. */
    val problem: String = "",
    /** The name of the pose, for the phases that have one. */
    val label: String = "",
    /** On the bike: the speed in tenths of km/h and the battery in percent; -1 when unknown. */
    val speed10: Int = -1,
    val battery: Int = -1,
    /** What the stopwatch had counted before it was set back to zero, on top of [activeMs]. */
    val earlierMs: Long = 0,
) {
    val isLive: Boolean get() = status == LinkStatus.COUNTDOWN || status == LinkStatus.RUNNING || status == LinkStatus.PAUSED

    /** Set back to 0:00 and waiting for "Start". */
    val ready: Boolean get() = status == LinkStatus.PAUSED && activeMs == 0L

    fun encode(): ByteArray {
        val bytes = ByteArrayOutputStream()
        DataOutputStream(bytes).use { o ->
            o.writeByte(VERSION)
            o.writeUTF(activity)
            o.writeByte(status.ordinal)
            o.writeLong(activeMs)
            o.writeLong(countdownLeftMs)
            o.writeByte(phase.ordinal)
            o.writeLong(phaseLeftMs)
            o.writeLong(phaseDurationMs)
            o.writeShort(round)
            o.writeShort(rounds)
            o.writeLong(timeEveryMs)
            o.writeDouble(distanceM)
            o.writeInt(paceNow)
            o.writeInt(paceAvg)
            o.writeInt(targetPace)
            o.writeByte(paceZone.ordinal)
            o.writeShort(heartRate)
            o.writeInt(jumps)
            o.writeShort(laps)
            o.writeLong(lastLapMs)
            o.writeUTF(speaking.take(400))
            o.writeUTF(problem.take(200))
            o.writeUTF(label.take(60))
            o.writeShort(speed10)
            o.writeByte(battery)
            o.writeLong(earlierMs)
        }
        return bytes.toByteArray()
    }

    companion object {
        const val VERSION = 1

        /** Null for a message this version does not understand. */
        fun decode(data: ByteArray): Snapshot? = runCatching {
            DataInputStream(ByteArrayInputStream(data)).use { i ->
                if (i.readByte().toInt() != VERSION) return null
                Snapshot(
                    activity = i.readUTF(),
                    status = LinkStatus.entries[i.readByte().toInt()],
                    activeMs = i.readLong(),
                    countdownLeftMs = i.readLong(),
                    phase = LinkPhase.entries[i.readByte().toInt()],
                    phaseLeftMs = i.readLong(),
                    phaseDurationMs = i.readLong(),
                    round = i.readShort().toInt(),
                    rounds = i.readShort().toInt(),
                    timeEveryMs = i.readLong(),
                    distanceM = i.readDouble(),
                    paceNow = i.readInt(),
                    paceAvg = i.readInt(),
                    targetPace = i.readInt(),
                    paceZone = LinkPaceZone.entries[i.readByte().toInt()],
                    heartRate = i.readShort().toInt(),
                    jumps = i.readInt(),
                    laps = i.readShort().toInt(),
                    lastLapMs = i.readLong(),
                    speaking = i.readUTF(),
                    problem = i.readUTF(),
                    // Not there in messages from before 2.3.
                    label = if (i.available() > 0) i.readUTF() else "",
                    // Not there in messages from before 2.5.
                    speed10 = if (i.available() > 0) i.readShort().toInt() else -1,
                    battery = if (i.available() > 0) i.readByte().toInt() else -1,
                    // Not there in messages from before 2.7.
                    earlierMs = if (i.available() > 0) i.readLong() else 0,
                )
            }
        }.getOrNull()
    }
}

/** What the watch asks the phone to do. */
sealed class Command {
    data class Start(val activity: String) : Command()
    data object Pause : Command()
    data object Resume : Command()
    data object Lap : Command()
    data object Finish : Command()
    data object SkipCountdown : Command()
    /** On to the next phase of the bioenergetic exercises. */
    data object Next : Command()
    /** A paused workout back to 0:00. */
    data object Reset : Command()

    fun encode(): ByteArray = when (this) {
        is Start -> "start:$activity"
        Pause -> "pause"
        Resume -> "resume"
        Lap -> "lap"
        Finish -> "finish"
        SkipCountdown -> "skip"
        Next -> "next"
        Reset -> "reset"
    }.toByteArray(Charsets.UTF_8)

    companion object {
        fun decode(data: ByteArray): Command? {
            val s = data.toString(Charsets.UTF_8)
            return when {
                s.startsWith("start:") -> Start(s.removePrefix("start:")).takeIf { it.activity in ACTIVITIES }
                s == "pause" -> Pause
                s == "resume" -> Resume
                s == "lap" -> Lap
                s == "finish" -> Finish
                s == "skip" -> SkipCountdown
                s == "next" -> Next
                s == "reset" -> Reset
                else -> null
            }
        }

        val ACTIVITIES = setOf("RUN", "WALK", "BIKE", "ROPE", "FREE", "BREATH", "BIO")
    }
}

/** The watch's heart rate as sent to the phone. */
object HeartRateMessage {
    fun encode(bpm: Int): ByteArray = bpm.toString().toByteArray(Charsets.UTF_8)
    fun decode(data: ByteArray): Int? = data.toString(Charsets.UTF_8).toIntOrNull()?.takeIf { it in 25..250 }
}
