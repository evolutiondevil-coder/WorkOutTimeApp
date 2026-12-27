package bg.evolution.ritam.voice

import bg.evolution.ritam.core.tr
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/** A note: its frequency in Hz and when it begins, in ms. */
typealias Note = Pair<Double, Int>

/** What a signal says; how it sounds is up to the [Melody]. */
enum class Sound(
    /** Its notes, unless a melody has its own. */
    val notes: List<Note>,
    /** The loudest eighth of a second at full volume, in dB as the ear hears it. The same in every melody. */
    val loudness: Double,
    /** How many times longer than the melody's other notes it rings. */
    val ring: Double = 1.0,
    /** It is over by then, whatever the melody. */
    val longestMs: Int = 3_500,
) {
    /** Countdown "3, 2, 1", a second apart. */
    TICK(listOf(880.0 to 0), -12.5, longestMs = 850),
    /** Start / work phase begins: rising. */
    GO(listOf(784.0 to 0, 1175.0 to 110), -11.9),
    /** Rest begins: gently falling. */
    REST(listOf(659.0 to 0, 523.0 to 140), -16.0),
    /** Lap or milestone. */
    MARK(listOf(1047.0 to 0), -13.7),
    /** Workout complete: major arpeggio. */
    FINISH(listOf(523.0 to 0, 659.0 to 120, 784.0 to 240, 1047.0 to 360), -13.5),
    /** Breathing: breathe in, a slow low rise. */
    BREATH_IN(listOf(392.0 to 0, 523.0 to 220), -18.0),
    /** Breathing: hold, one soft note. */
    BREATH_HOLD(listOf(587.0 to 0), -19.5),
    /** Breathing: breathe out, a slow fall. */
    BREATH_OUT(listOf(523.0 to 0, 392.0 to 220), -18.0),
    /** A pose begins: one long stroke. */
    POSE_ON(listOf(293.7 to 0, 440.0 to 30), -17.5, ring = 3.4),
    /** A pose ends: two lower strokes. */
    POSE_OFF(listOf(440.0 to 0, 293.7 to 420), -18.0, ring = 2.9),
}

/** One tone of a note: how many times its frequency, how strong, and how much faster it fades, per second. */
class Partial(val ratio: Double, val strength: Double, val fade: Double = 0.0)

/** What the signals are played on. All synthesised on the phone (no audio files) and all equally loud. */
enum class Melody(
    private val partials: List<Partial>,
    /** How fast a note fades, per second, and how gently it begins. */
    private val fade: Double,
    private val attackMs: Double,
    /** How far a note slides up as it begins: 0.5 is half as high again. */
    private val slide: Double = 0.0,
    private val tunes: Map<Sound, List<Note>> = emptyMap(),
) {
    /** Low, nearly pure notes that swell instead of being struck. */
    SOFT(
        listOf(Partial(1.0, 1.0), Partial(2.0, 0.14, 4.0)), fade = 6.0, attackMs = 32.0,
        tunes = mapOf(
            Sound.TICK to listOf(523.3 to 0),
            Sound.GO to listOf(523.3 to 0, 659.3 to 150),
            Sound.REST to listOf(659.3 to 0, 523.3 to 170),
            Sound.MARK to listOf(659.3 to 0),
            Sound.FINISH to listOf(523.3 to 0, 659.3 to 170, 784.0 to 340),
        ),
    ),
    /** Wooden bars under soft mallets. */
    MARIMBA(
        listOf(Partial(1.0, 1.0), Partial(3.93, 0.16, 28.0), Partial(9.6, 0.03, 60.0)), fade = 9.0, attackMs = 4.0,
        tunes = mapOf(
            Sound.TICK to listOf(523.3 to 0),
            Sound.GO to listOf(523.3 to 0, 784.0 to 120),
            Sound.REST to listOf(784.0 to 0, 523.3 to 150),
            Sound.MARK to listOf(784.0 to 0),
            Sound.FINISH to listOf(523.3 to 0, 659.3 to 115, 784.0 to 230, 1046.5 to 345),
        ),
    ),
    /** Plucked strings, a few at a time. */
    HARP(
        listOf(Partial(1.0, 1.0), Partial(2.0, 0.42, 1.5), Partial(3.0, 0.2, 3.0), Partial(4.0, 0.09, 5.0), Partial(5.0, 0.04, 8.0)), fade = 4.5, attackMs = 6.0,
        tunes = mapOf(
            Sound.TICK to listOf(587.3 to 0),
            Sound.GO to listOf(392.0 to 0, 493.9 to 75, 587.3 to 150, 784.0 to 225),
            Sound.REST to listOf(784.0 to 0, 587.3 to 95, 493.9 to 190, 392.0 to 285),
            Sound.MARK to listOf(587.3 to 0, 784.0 to 85),
            Sound.FINISH to listOf(392.0 to 0, 493.9 to 110, 587.3 to 220, 784.0 to 330, 987.8 to 440),
        ),
    ),
    /** Drops of water: short, sliding up. */
    DROPS(
        listOf(Partial(1.0, 1.0), Partial(2.0, 0.06, 10.0)), fade = 17.0, attackMs = 7.0, slide = 0.55,
        tunes = mapOf(
            Sound.TICK to listOf(440.0 to 0),
            Sound.GO to listOf(440.0 to 0, 659.3 to 140),
            Sound.REST to listOf(587.3 to 0, 392.0 to 170),
            Sound.MARK to listOf(587.3 to 0),
            Sound.FINISH to listOf(392.0 to 0, 493.9 to 120, 587.3 to 240, 784.0 to 360),
        ),
    ),
    /** A singing bowl: deep, long and slowly swaying. */
    BOWL(
        listOf(Partial(1.0, 1.0), Partial(1.006, 0.5), Partial(2.71, 0.22, 2.5), Partial(5.15, 0.03, 8.0)), fade = 2.4, attackMs = 22.0,
        tunes = mapOf(
            Sound.TICK to listOf(554.4 to 0),
            Sound.GO to listOf(440.0 to 0, 659.3 to 230),
            Sound.REST to listOf(659.3 to 0, 440.0 to 280),
            Sound.MARK to listOf(554.4 to 0),
            Sound.FINISH to listOf(440.0 to 0, 554.4 to 300, 659.3 to 600),
        ),
    ),
    /** Bright little bells, the signals up to version 2.5.6. */
    BELLS(listOf(Partial(1.0, 1.0), Partial(2.0, 0.28, 6.0), Partial(3.0, 0.1, 12.0)), fade = 7.5, attackMs = 4.0),
    ;

    val title: String get() = when (this) {
        SOFT -> tr("Мека", "Soft")
        MARIMBA -> tr("Маримба", "Marimba")
        HARP -> tr("Арфа", "Harp")
        DROPS -> tr("Капки", "Drops")
        BOWL -> tr("Пееща купа", "Singing bowl")
        BELLS -> tr("Камбанки", "Bells")
    }

    /** [sound] on this melody, ready to play. */
    fun render(sound: Sound, rate: Int = RATE): ShortArray {
        val notes = tunes[sound] ?: sound.notes
        val slow = fade / sound.ring
        // Until it has faded by 36 dB.
        val ms = min(notes.last().second + 4_150 / slow, sound.longestMs.toDouble())
        val length = (rate * ms / 1000).toInt()
        val wave = DoubleArray(length)
        // The same with each tone as strong as the ear hears it, to make all melodies equally loud.
        val heard = DoubleArray(length)
        for ((frequency, startMs) in notes) for (p in partials) {
            val start = rate * startMs / 1000
            val f = frequency * p.ratio
            val ear = ear(f * (1 + slide))
            val keep = exp(-(slow + p.fade) / rate)
            val step = 2 * PI * f / rate
            // A sine from the two samples before it: no sin() for each of a hundred thousand samples.
            val turn = 2 * cos(step)
            var before = -sin(step)
            var now = 0.0
            var phase = 0.0
            var level = p.strength
            for (i in 0 until length - start) {
                val t = i * 1000.0 / rate
                val x = level * (if (t < attackMs) 0.5 - 0.5 * cos(PI * t / attackMs) else 1.0) * (if (slide == 0.0) now else sin(phase))
                wave[start + i] += x
                heard[start + i] += x * ear
                level *= keep
                if (slide == 0.0) {
                    val next = turn * now - before
                    before = now
                    now = next
                } else {
                    phase += step * (1 + slide * (1 - exp(-t / SLIDE_MS)))
                }
            }
        }
        // The end fades to nothing, also where a long note is cut short.
        val tail = length / 4
        for (i in 0 until tail) {
            val k = 0.5 - 0.5 * cos(PI * i / tail)
            wave[length - 1 - i] *= k
            heard[length - 1 - i] *= k
        }
        val gain = min(10.0.pow((sound.loudness - loudness(heard, rate)) / 20), PEAK / wave.maxOf { abs(it) })
        return ShortArray(length) { (wave[it] * gain * Short.MAX_VALUE).toInt().toShort() }
    }

    companion object {
        const val RATE = 44_100
        private const val SLIDE_MS = 28.0
        private const val PEAK = 0.9

        /** The loudest eighth of a second of [wave], in dB. */
        private fun loudness(wave: DoubleArray, rate: Int): Double {
            val window = rate / 8
            var sum = 0.0
            var most = 1e-12
            for (i in wave.indices) {
                sum += wave[i] * wave[i]
                if (i >= window) sum -= wave[i - window] * wave[i - window]
                most = max(most, sum)
            }
            return 10 * log10(most / window)
        }

        /** How strongly the ear hears a tone of [f] Hz beside one of 1000 Hz (the "A" curve of IEC 61672). */
        internal fun ear(f: Double): Double {
            val s = f * f
            return 1.2589 * 12194.0.pow(2) * s * s / ((s + 20.6 * 20.6) * sqrt((s + 107.7 * 107.7) * (s + 737.9 * 737.9)) * (s + 12194.0.pow(2)))
        }
    }
}
