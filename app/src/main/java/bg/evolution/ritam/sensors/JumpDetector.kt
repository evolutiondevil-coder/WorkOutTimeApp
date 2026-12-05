package bg.evolution.ritam.sensors

import kotlin.math.sqrt

/**
 * Counts rope jumps from the accelerometer while the phone is in a pocket or an armband.
 *
 * Every jump is a short free fall (the measured acceleration drops well below 1 g) followed by a
 * landing spike (well above 1 g). A jump is counted on the spike, only after a dip, and never
 * faster than about four jumps a second, so walking and phone shaking don't add jumps.
 */
class JumpDetector(sensitivity: Int = 1) {
    private val high: Float
    private val low: Float

    init {
        val g = 9.81f
        when (sensitivity) {
            0 -> { high = 1.9f * g; low = 0.55f * g }
            2 -> { high = 1.35f * g; low = 0.75f * g }
            else -> { high = 1.6f * g; low = 0.65f * g }
        }
    }

    var count = 0
        private set

    private var smoothed = 9.81f
    private var armed = false
    private var lastJumpNs = Long.MIN_VALUE / 2
    private val recent = ArrayDeque<Long>()

    /** Feed one accelerometer sample; returns true when it completed a jump. */
    fun onSample(timeNs: Long, x: Float, y: Float, z: Float): Boolean {
        val m = sqrt(x * x + y * y + z * z)
        smoothed = smoothed * 0.4f + m * 0.6f
        if (smoothed < low) armed = true
        if (armed && smoothed > high && timeNs - lastJumpNs >= MIN_GAP_NS) {
            armed = false
            lastJumpNs = timeNs
            count++
            recent.addLast(timeNs)
            while (recent.isNotEmpty() && timeNs - recent.first() > RATE_WINDOW_NS) recent.removeFirst()
            return true
        }
        return false
    }

    /** Jumps per minute over the last 10 seconds; null when not jumping. */
    fun ratePerMinute(nowNs: Long): Int? {
        while (recent.isNotEmpty() && nowNs - recent.first() > RATE_WINDOW_NS) recent.removeFirst()
        if (recent.size < 3) return null
        return (recent.size * 60_000_000_000L / RATE_WINDOW_NS).toInt()
    }

    private companion object {
        const val MIN_GAP_NS = 230_000_000L
        const val RATE_WINDOW_NS = 10_000_000_000L
    }
}

/** Parses the Bluetooth "Heart Rate Measurement" characteristic (0x2A37). */
object HeartRateParser {
    fun parse(value: ByteArray?): Int? {
        if (value == null || value.size < 2) return null
        val flags = value[0].toInt()
        val bpm = if (flags and 0x01 == 0) {
            value[1].toInt() and 0xFF
        } else {
            if (value.size < 3) return null
            (value[1].toInt() and 0xFF) or ((value[2].toInt() and 0xFF) shl 8)
        }
        return bpm.takeIf { it in 25..250 }
    }
}
