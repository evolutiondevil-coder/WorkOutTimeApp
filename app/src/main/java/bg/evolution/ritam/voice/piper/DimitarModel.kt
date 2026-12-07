package bg.evolution.ritam.voice.piper

import android.content.Context
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/**
 * The Dimitar voice: Piper's Bulgarian man's voice "dimitar" (medium), trained on a CC0
 * recording (Open Home Foundation's voice datasets) and published in rhasspy/piper-voices.
 *
 * The model is 63 MB, so it isn't in the app: it is downloaded once, when Dimitar is chosen, from
 * a fixed revision on Hugging Face and checked against its SHA-256 before it is used. The
 * pronunciation table and the voice's settings are small and ship in assets/voice.
 */
class DimitarModel(private val context: Context, private val scope: CoroutineScope) {
    sealed interface State {
        data object Missing : State
        data class Downloading(val progress: Float) : State
        data object Ready : State
        data class Failed(val reason: Reason) : State
    }

    enum class Reason { NETWORK, SPACE, DAMAGED, LOAD }

    // Not in the phone's backup: it would fill the 25 MB an app has there and leave the workouts out.
    private val dir = File(context.noBackupFilesDir, "voices")
    private val file = File(dir, FILE_NAME)
    private val _state = MutableStateFlow<State>(if (moveFromFiles() || file.length() == SIZE) State.Ready else State.Missing)

    /** 1.5.0 kept the model with the backed-up files; it is moved out of them. */
    private fun moveFromFiles(): Boolean {
        val oldDir = File(context.filesDir, "voices")
        if (!oldDir.exists()) return false
        val old = File(oldDir, FILE_NAME)
        dir.mkdirs()
        val ok = old.length() == SIZE && old.renameTo(file)
        oldDir.listFiles()?.forEach { it.delete() }
        oldDir.delete()
        return ok
    }
    val state: StateFlow<State> = _state.asStateFlow()

    private var job: Job? = null
    private var voice: PiperVoice? = null
    private var text: PiperText? = null

    val ready: Boolean get() = _state.value == State.Ready

    /** Downloads the model, unless it is already here or on its way. */
    fun download() {
        if (ready || job?.isActive == true) return
        _state.value = State.Downloading(0f)
        job = scope.launch(Dispatchers.IO) {
            _state.value = try {
                fetch()
                State.Ready
            } catch (e: NoSpace) {
                State.Failed(Reason.SPACE)
            } catch (e: Damaged) {
                State.Failed(Reason.DAMAGED)
            } catch (e: Exception) {
                Log.w(TAG, "Download failed", e)
                State.Failed(Reason.NETWORK)
            }
        }
    }

    private suspend fun fetch() {
        dir.mkdirs()
        if (dir.usableSpace < SIZE + 16L * 1024 * 1024) throw NoSpace()
        val part = File(dir, "$FILE_NAME.part")
        val sha = MessageDigest.getInstance("SHA-256")
        val conn = (URL(URL_MODEL).openConnection() as HttpURLConnection).apply {
            connectTimeout = 20_000
            readTimeout = 30_000
            instanceFollowRedirects = true
            setRequestProperty("User-Agent", "Ritam-Android")
        }
        try {
            if (conn.responseCode != HttpURLConnection.HTTP_OK) throw IOException("HTTP ${conn.responseCode}")
            var done = 0L
            var shown = -1
            conn.inputStream.use { input ->
                part.outputStream().use { out ->
                    val buf = ByteArray(64 * 1024)
                    while (true) {
                        if (!currentCoroutineContext().isActive) throw IOException("cancelled")
                        val n = input.read(buf)
                        if (n < 0) break
                        out.write(buf, 0, n)
                        sha.update(buf, 0, n)
                        done += n
                        val pct = (done * 100 / SIZE).toInt()
                        if (pct != shown) {
                            shown = pct
                            _state.value = State.Downloading((done.toFloat() / SIZE).coerceIn(0f, 1f))
                        }
                    }
                }
            }
        } finally {
            conn.disconnect()
        }
        val hex = sha.digest().joinToString("") { "%02x".format(it) }
        if (hex != SHA256) {
            part.delete()
            throw Damaged()
        }
        if (!part.renameTo(file)) throw IOException("rename")
    }

    /**
     * The voice, loaded the first time it is needed (a second or two). Null while the model isn't
     * here or if it can't be loaded on this phone.
     */
    @Synchronized
    fun voice(): PiperVoice? {
        if (!ready) return null
        voice?.let { return it }
        return try {
            val config = context.assets.open("voice/dimitar.onnx.json").bufferedReader().use { it.readText() }
            val t = text ?: PiperText.load(
                context.assets.open("voice/dimitar-lexicon.tsv").bufferedReader().use { it.readText() },
                config,
            ).also { text = it }
            PiperVoice(file, config, t).also { voice = it }
        } catch (e: Throwable) {
            // A broken file or a phone ONNX Runtime can't run on: say so, and use Maria meanwhile.
            Log.w(TAG, "Dimitar could not be loaded", e)
            _state.value = State.Failed(Reason.LOAD)
            null
        }
    }

    /** Removes the downloaded model (63 MB). */
    @Synchronized
    fun delete() {
        job?.cancel()
        voice?.close()
        voice = null
        file.delete()
        File(dir, "$FILE_NAME.part").delete()
        _state.value = State.Missing
    }

    private class NoSpace : IOException()
    private class Damaged : IOException()

    companion object {
        private const val TAG = "DimitarModel"
        private const val FILE_NAME = "bg_BG-dimitar-medium.onnx"
        /** rhasspy/piper-voices at a fixed revision, so the file never changes under the app. */
        const val URL_MODEL = "https://huggingface.co/rhasspy/piper-voices/resolve/7e394cbe8861b97c4b4bccbae60f2ce57dcd916f/bg/bg_BG/dimitar/medium/bg_BG-dimitar-medium.onnx"
        const val SIZE = 63_221_984L
        const val SHA256 = "2305bc55def71c799fbfc866d15415f57a3465097b7bf9be41a14a26574ad6f3"
        /** Rounded, for the screen. */
        const val SIZE_MB = 63
    }
}
