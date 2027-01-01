package bg.evolution.ritam.core

import android.util.Log
import java.io.File
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.concurrent.Executors

/**
 * What kept the voice from being on time: the phone slept, the sound got stuck, Android didn't let
 * the workout stay in the foreground. Kept on the phone only, for the person to read or send along.
 */
class TechLog(private val file: File) {
    private val writer = Executors.newSingleThreadExecutor { Thread(it, "tech-log").apply { isDaemon = true } }
    private val lines: ArrayDeque<String> by lazy {
        ArrayDeque(runCatching { if (file.exists()) file.readLines().takeLast(MAX) else emptyList() }.getOrDefault(emptyList()))
    }

    /** The newest last. */
    val notes: List<String> get() = synchronized(this) { lines.toList() }

    fun note(text: String) {
        Log.i("Ritam", text)
        val line = LocalDateTime.now().format(TIME) + " " + text
        writer.execute {
            val all = synchronized(this) {
                lines.addLast(line)
                while (lines.size > MAX) lines.removeFirst()
                lines.joinToString("\n")
            }
            runCatching { file.writeText(all) }
        }
    }

    private companion object {
        const val MAX = 120
        val TIME: DateTimeFormatter = DateTimeFormatter.ofPattern("dd.MM HH:mm:ss", Locale.ROOT)
    }
}
