package bg.evolution.ritam.voice

import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import android.util.Log
import bg.evolution.ritam.core.VoiceGender
import bg.evolution.ritam.data.AppSettings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import java.util.Locale
import java.util.concurrent.atomic.AtomicInteger

/** A Bulgarian voice offered by a speech engine on the phone. */
data class VoiceOption(val name: String, val label: String, val needsNetwork: Boolean, val maleHint: Boolean)

data class EngineOption(val packageName: String, val label: String)

data class VoiceState(
    val status: Status = Status.IDLE,
    val engine: String? = null,
    val engines: List<EngineOption> = emptyList(),
    val voices: List<VoiceOption> = emptyList(),
    val voice: String? = null,
    /** The selected male voice is a real one (not the female voice with a lower pitch). */
    val realMaleVoice: Boolean = false,
    /** Text being spoken right now, shown as subtitles on the workout screen. */
    val speaking: String? = null,
) {
    enum class Status { IDLE, LOADING, READY, NO_BULGARIAN, NO_ENGINE }
}

/**
 * The voice coach: speaks Bulgarian through the phone's text-to-speech engine.
 *
 * - Prefers an engine that has Bulgarian (on many Samsung phones the default engine doesn't, so
 *   Google's engine is used automatically when it is installed).
 * - "Male" uses a real male Bulgarian voice when an engine offers one; otherwise the voice is
 *   lowered in pitch, which sounds clearly male.
 * - Music and podcasts are lowered (ducked) while the coach speaks, then come back.
 */
class VoiceCoach(
    private val context: Context,
    private val settings: StateFlow<AppSettings>,
    private val scope: CoroutineScope,
) {
    private val _state = MutableStateFlow(VoiceState())
    val state: StateFlow<VoiceState> = _state.asStateFlow()

    private var tts: TextToSpeech? = null
    private var ready = false
    private var triedFallback = false
    private val pending = ArrayList<Pair<String, Boolean>>()
    private val inFlight = AtomicInteger(0)
    private val ids = AtomicInteger(0)
    private val texts = HashMap<String, String>()
    private val audio = context.getSystemService(AudioManager::class.java)
    private var focus: AudioFocusRequest? = null

    private val attributes = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE)
        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
        .build()

    init {
        // A different engine in Settings means starting over with that engine.
        scope.launch {
            settings.distinctUntilChangedBy { it.ttsEngine }.drop(1).collect {
                if (tts != null) restart()
            }
        }
    }

    /** Starts the engine early (when a workout screen opens) so the first sentence isn't late. */
    fun warmUp() {
        if (tts == null) open(settings.value.ttsEngine)
    }

    private fun open(engine: String?) {
        ready = false
        _state.value = _state.value.copy(status = VoiceState.Status.LOADING)
        val listener = TextToSpeech.OnInitListener { status -> scope.launch(Dispatchers.Main) { onInit(status) } }
        tts = try {
            if (engine != null) TextToSpeech(context, listener, engine) else TextToSpeech(context, listener)
        } catch (e: Exception) {
            Log.w(TAG, "TTS init failed", e)
            _state.value = _state.value.copy(status = VoiceState.Status.NO_ENGINE)
            null
        }
    }

    private fun restart() {
        tts?.shutdown()
        tts = null
        triedFallback = false
        open(settings.value.ttsEngine)
    }

    private fun onInit(status: Int) {
        val t = tts ?: return
        val engines = runCatching { t.engines.map { EngineOption(it.name, it.label) } }.getOrDefault(emptyList())
        if (status != TextToSpeech.SUCCESS) {
            _state.value = VoiceState(VoiceState.Status.NO_ENGINE, engines = engines)
            if (tryGoogleFallback(engines)) return
            return
        }
        val lang = t.setLanguage(BULGARIAN)
        if (lang == TextToSpeech.LANG_MISSING_DATA || lang == TextToSpeech.LANG_NOT_SUPPORTED) {
            if (tryGoogleFallback(engines)) return
            _state.value = VoiceState(VoiceState.Status.NO_BULGARIAN, engine = t.defaultEngine, engines = engines)
            return
        }
        t.setAudioAttributes(attributes)
        t.setOnUtteranceProgressListener(progress)
        ready = true
        val voices = bulgarianVoices(t)
        _state.value = VoiceState(
            status = VoiceState.Status.READY,
            engine = settings.value.ttsEngine ?: t.defaultEngine,
            engines = engines,
            voices = voices,
        )
        applyVoice()
        val queued = pending.toList()
        pending.clear()
        queued.forEach { (text, flush) -> speak(text, flush) }
    }

    /** The default engine has no Bulgarian: switch to Google's engine if it's on the phone. */
    private fun tryGoogleFallback(engines: List<EngineOption>): Boolean {
        if (triedFallback || settings.value.ttsEngine != null) return false
        val current = tts?.defaultEngine
        if (current == GOOGLE_TTS || engines.none { it.packageName == GOOGLE_TTS }) return false
        triedFallback = true
        tts?.shutdown()
        open(GOOGLE_TTS)
        return true
    }

    private fun bulgarianVoices(t: TextToSpeech): List<VoiceOption> =
        runCatching { t.voices.orEmpty() }.getOrDefault(emptySet())
            .filter { it.locale.language == "bg" && !it.features.orEmpty().contains(TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED) }
            .sortedWith(compareBy<Voice>({ it.isNetworkConnectionRequired }, { -it.quality }, { it.name }))
            .mapIndexed { i, v ->
                val hint = isMale(v)
                VoiceOption(
                    name = v.name,
                    label = buildString {
                        append("Глас ").append(i + 1)
                        if (hint) append(" (мъжки)")
                        if (v.isNetworkConnectionRequired) append(" · нужен е интернет")
                    },
                    needsNetwork = v.isNetworkConnectionRequired,
                    maleHint = hint,
                )
            }

    private fun isMale(v: Voice): Boolean {
        val n = v.name.lowercase(Locale.ROOT)
        val f = v.features.orEmpty().map { it.lowercase(Locale.ROOT) }
        return (n.contains("male") && !n.contains("female")) || f.any { it == "male" || it == "gender=male" || it.endsWith("_male") }
    }

    /** Picks the voice and pitch for the current settings. */
    private fun applyVoice() {
        val t = tts ?: return
        if (!ready) return
        val s = settings.value
        val all = runCatching { t.voices.orEmpty() }.getOrDefault(emptySet()).filter { it.locale.language == "bg" }
        val offline = all.filter { !it.isNetworkConnectionRequired && !it.features.orEmpty().contains(TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED) }
        val chosen = s.ttsVoice?.let { name -> all.firstOrNull { it.name == name } }
            ?: (if (s.voiceGender == VoiceGender.MALE) offline.firstOrNull(::isMale) ?: all.firstOrNull(::isMale) else null)
            ?: offline.filterNot(::isMale).maxByOrNull { it.quality }
            ?: offline.maxByOrNull { it.quality }
        if (chosen != null) runCatching { t.voice = chosen }
        val realMale = s.voiceGender == VoiceGender.MALE && chosen != null && isMale(chosen)
        val pitch = if (realMale) s.pitchAdjust else s.pitch
        t.setPitch(pitch.coerceIn(0.4f, 2f))
        t.setSpeechRate(s.speechRate.coerceIn(0.5f, 2f))
        _state.value = _state.value.copy(voice = chosen?.name, realMaleVoice = realMale)
    }

    /** Says [text]; [flush] drops whatever is still waiting to be said (used for the countdown). */
    fun speak(text: String, flush: Boolean = false) {
        if (!settings.value.voiceEnabled) return
        val t = tts
        if (t == null || !ready) {
            if (flush) pending.clear()
            pending += text to flush
            if (t == null) open(settings.value.ttsEngine)
            return
        }
        applyVoice()
        val id = "u" + ids.incrementAndGet()
        synchronized(texts) { texts[id] = text }
        requestFocus()
        inFlight.incrementAndGet()
        val params = Bundle().apply { putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME, 1f) }
        val r = t.speak(text, if (flush) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD, params, id)
        if (r != TextToSpeech.SUCCESS) done(id)
    }

    /** Speaks even when the voice is off in Settings (the "Изпробвай" button). */
    fun preview(text: String) {
        val t = tts
        if (t == null || !ready) {
            pending.clear()
            pending += text to true
            if (t == null) open(settings.value.ttsEngine)
            return
        }
        applyVoice()
        val id = "p" + ids.incrementAndGet()
        synchronized(texts) { texts[id] = text }
        requestFocus()
        inFlight.incrementAndGet()
        if (t.speak(text, TextToSpeech.QUEUE_FLUSH, null, id) != TextToSpeech.SUCCESS) done(id)
    }

    fun stop() {
        tts?.stop()
        pending.clear()
        inFlight.set(0)
        abandonFocus()
        _state.value = _state.value.copy(speaking = null)
    }

    /** Opens the engine's screen for downloading the Bulgarian voice. */
    fun installDataIntent(): Intent = Intent(TextToSpeech.Engine.ACTION_INSTALL_TTS_DATA).apply {
        _state.value.engine?.let { setPackage(it) }
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }

    fun refresh() = restart()

    private val progress = object : UtteranceProgressListener() {
        override fun onStart(utteranceId: String) {
            val text = synchronized(texts) { texts[utteranceId] }
            _state.value = _state.value.copy(speaking = text)
        }
        override fun onDone(utteranceId: String) = done(utteranceId)
        @Deprecated("Deprecated in Java")
        override fun onError(utteranceId: String) = done(utteranceId)
        override fun onError(utteranceId: String, errorCode: Int) = done(utteranceId)
        override fun onStop(utteranceId: String, interrupted: Boolean) = done(utteranceId)
    }

    private fun done(id: String) {
        synchronized(texts) { texts.remove(id) }
        if (inFlight.decrementAndGet() <= 0) {
            inFlight.set(0)
            abandonFocus()
            _state.value = _state.value.copy(speaking = null)
        }
    }

    private fun requestFocus() {
        if (focus != null) return
        val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
            .setAudioAttributes(attributes)
            .setWillPauseWhenDucked(false)
            .build()
        runCatching { audio?.requestAudioFocus(req) }
        focus = req
    }

    private fun abandonFocus() {
        val f = focus ?: return
        focus = null
        runCatching { audio?.abandonAudioFocusRequest(f) }
    }

    fun shutdown() {
        stop()
        tts?.shutdown()
        tts = null
        ready = false
    }

    companion object {
        private const val TAG = "VoiceCoach"
        const val GOOGLE_TTS = "com.google.android.tts"
        val BULGARIAN: Locale = Locale.forLanguageTag("bg-BG")
    }
}
