package bg.evolution.ritam.voice

import android.content.Context
import android.util.Log
import bg.evolution.ritam.core.VoicePreset
import io.github.jaredmdobson.concentus.OpusDecoder
import java.io.FileInputStream
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.channels.FileChannel
import java.util.Locale

/**
 * One Bulgarian voice: recordings of everything the coach can say, kept in the app.
 *
 * The recordings are phrases ("време от старта:", "пет минути,", "и дванадесет секунди.") that
 * the Глас БГ voices said inside whole sentences and that were cut out where a speaker pauses
 * anyway (tools/voice). A sentence is put together from the longest phrases there are, so the
 * coach answers at once, without the internet and without a speech engine on the phone.
 *
 * File: "RVB1", the number of phrases, the decoder's delay in samples, then for every phrase of
 * units.txt where its Opus packets start and how many samples it has, then the packets, each
 * after a byte with its length. Numbers are little endian.
 */
class VoiceBank internal constructor(private val units: Map<String, Int>, private val data: ByteBuffer) {
    private val delay: Int
    /** At 48 kHz, whatever the recordings have: at 24 kHz Concentus loses the low half of the voice. */
    private val decoder = OpusDecoder(DECODED_RATE, 1)

    init {
        data.order(ByteOrder.LITTLE_ENDIAN)
        if (data.getInt(0) != MAGIC || data.getInt(4) != units.size) throw IOException("not this version's voice file")
        delay = data.getInt(8)
    }

    /** [text] in this voice, [rate] times as fast and [pitch] times as high as it was recorded. */
    fun say(text: String, rate: Float = 1f, pitch: Float = 1f): Pcm {
        val plan = SpeechPlan.of(text, units::containsKey)
        val clips = plan.map(::clip)
        val gaps = plan.mapIndexed { i, unit -> if (i == plan.lastIndex) 0 else SpeechPlan.pauseMs(unit) * RATE / 1000 }
        val out = ShortArray(clips.sumOf { it.size } + gaps.sum())
        var at = 0
        clips.forEachIndexed { i, clip ->
            clip.copyInto(out, at)
            at += clip.size + gaps[i]
        }
        return VoiceShaper.change(Pcm(out, RATE), rate, pitch)
    }

    /** The recording of one phrase. */
    @Synchronized
    internal fun clip(unit: String): ShortArray {
        val i = units.getValue(unit)
        var at = data.getInt(HEADER + i * ENTRY)
        val size = data.getInt(HEADER + i * ENTRY + 4)
        val out = ShortArray(size)
        val packet = ByteArray(256)
        val decoded = ShortArray(FRAME * STEP)
        var made = -delay
        decoder.resetState()
        while (made < size) {
            val n = data.get(at).toInt() and 0xFF
            for (k in 0 until n) packet[k] = data.get(at + 1 + k)
            at += 1 + n
            decoder.decode(packet, 0, n, decoded, 0, decoded.size, false)
            // The recordings have nothing above 12 kHz, so every other sample is all of the sound.
            for (k in 0 until FRAME) if (made + k in 0 until size) out[made + k] = decoded[k * STEP]
            made += FRAME
        }
        return out
    }

    companion object {
        const val RATE = 24_000
        /** Samples in a packet: 20 ms. */
        private const val FRAME = 480
        private const val DECODED_RATE = 48_000
        private const val STEP = DECODED_RATE / RATE
        private const val HEADER = 12
        private const val ENTRY = 8
        private const val MAGIC = 0x31425652 // "RVB1"
        private const val DIR = "voice"

        @Volatile private var open: Pair<VoicePreset, VoiceBank>? = null

        /** The recordings of [voice]; only the last one used stays open. Null if they can't be read. */
        fun of(context: Context, voice: VoicePreset): VoiceBank? {
            open?.let { (v, bank) -> if (v == voice) return bank }
            val file = voice.recordings ?: return null
            return synchronized(this) {
                open?.takeIf { it.first == voice }?.second ?: try {
                    VoiceBank(readUnits(context), map(context, "$DIR/$file.bank")).also { open = voice to it }
                } catch (e: IOException) {
                    Log.w("VoiceBank", "Can't open the voice $voice", e)
                    null
                }
            }
        }

        /** The phrases, one per line, in the order of the recordings. */
        internal fun readUnits(context: Context): Map<String, Int> =
            context.assets.open("$DIR/units.txt").bufferedReader().useLines { lines ->
                HashMap<String, Int>(4096).apply { lines.forEachIndexed { i, unit -> put(unit, i) } }
            }

        /** The file straight from the installed app, without a copy of it in memory. */
        private fun map(context: Context, path: String): ByteBuffer = try {
            context.assets.openFd(path).use { fd ->
                FileInputStream(fd.fileDescriptor).use { it.channel.map(FileChannel.MapMode.READ_ONLY, fd.startOffset, fd.length) }
            }
        } catch (_: IOException) {
            ByteBuffer.wrap(context.assets.open(path).use { it.readBytes() })
        }
    }
}

/**
 * Splits a sentence into recorded phrases.
 *
 * A phrase is written in lower case with how it ends: "." and "!" end a sentence, ":" comes
 * before what follows, "," is a pause inside a sentence and "~" almost none.
 */
object SpeechPlan {
    private val TOKEN = Regex("[\\p{L}\\p{N}-]+|[.,:!]")
    private const val LONGEST = 12
    /** Added for a phrase recorded with another ending: right words, not quite the right melody. */
    private const val OTHER_ENDING = 10
    /** Added for a word nobody recorded; it is left out. */
    private const val MISSING = 1_000
    private const val ENDINGS = ",~.:!"

    /** The fewest phrases that say [text], best endings first. */
    fun of(text: String, has: (String) -> Boolean): List<String> {
        val words = ArrayList<String>()
        val marks = ArrayList<String>()
        for (t in TOKEN.findAll(text.lowercase(Locale.ROOT))) {
            if (t.value.length == 1 && t.value[0] in ".,:!") {
                if (marks.isNotEmpty()) marks[marks.lastIndex] = t.value
            } else {
                words += t.value
                marks += ""
            }
        }
        val n = words.size
        if (n > 0 && marks[n - 1].isEmpty()) marks[n - 1] = "."
        // best[i]: the cheapest way to say everything from word i on.
        val cost = IntArray(n + 1)
        val next = IntArray(n + 1)
        val unit = arrayOfNulls<String>(n)
        for (i in n - 1 downTo 0) {
            cost[i] = cost[i + 1] + MISSING
            next[i] = i + 1
            val said = StringBuilder()
            for (j in i until minOf(n, i + LONGEST)) {
                if (j > i) said.append(marks[j - 1]).append(' ')
                said.append(words[j])
                val (found, extra) = ending(said.toString(), marks[j], has) ?: continue
                val c = cost[j + 1] + 1 + extra
                if (c < cost[i]) {
                    cost[i] = c
                    next[i] = j + 1
                    unit[i] = found
                }
            }
        }
        return buildList {
            var i = 0
            while (i < n) {
                unit[i]?.let(::add)
                i = next[i]
            }
        }
    }

    /** [said] with the ending that fits [mark] best, and what it costs. */
    private fun ending(said: String, mark: String, has: (String) -> Boolean): Pair<String, Int>? {
        val right = mark.ifEmpty { "~," }
        for (e in right) if (has(said + e)) return said + e to 0
        for (e in ENDINGS) if (has(said + e)) return said + e to OTHER_ENDING
        return null
    }

    /** The silence after a phrase, before the next one. */
    fun pauseMs(unit: String): Int = when (unit.last()) {
        '.' -> 420
        '!' -> 380
        ':' -> 220
        ',' -> 110
        else -> 20
    }
}
