package bg.evolution.ritam.voice

import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.os.Bundle
import android.os.SystemClock
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import android.util.Log
import android.util.LruCache
import bg.evolution.ritam.core.I18n
import bg.evolution.ritam.core.Lang
import bg.evolution.ritam.core.ActivityType
import bg.evolution.ritam.core.BreathCue
import bg.evolution.ritam.core.Phrases
import bg.evolution.ritam.core.VoicePreset
import bg.evolution.ritam.core.tr
import bg.evolution.ritam.data.AppSettings
import bg.evolution.ritam.voice.piper.DimitarModel
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

/** A voice for the app's language offered by a speech engine on the phone. */
data class VoiceOption(val name: String, val label: String, val needsNetwork: Boolean, val maleHint: Boolean)

data class EngineOption(val packageName: String, val label: String)

data class VoiceState(
    val status: Status = Status.IDLE,
    val engine: String? = null,
    val engines: List<EngineOption> = emptyList(),
    val voices: List<VoiceOption> = emptyList(),
    val voice: String? = null,
    /** Text being spoken right now, shown as subtitles on the workout screen. */
    val speaking: String? = null,
    /** The voice that is speaking it. */
    val speakingVoice: VoicePreset? = null,
    /**
     * Why Elena could not be reshaped on this phone, if she couldn't; she then differs from Maria
     * only in pitch.
     */
    val reshapeProblem: String? = null,
) {
    /** NO_LANGUAGE: the engine has no voice for the app's language (or it isn't downloaded). */
    enum class Status { IDLE, LOADING, READY, NO_LANGUAGE, NO_ENGINE }
}

/**
 * The voice coach: speaks through the phone's text-to-speech engine in the app's language.
 *
 * - Prefers an engine that has the language (on many Samsung phones the default engine has no
 *   Bulgarian, so Google's engine is used automatically when it is installed).
 * - The voices ([VoicePreset]). English uses real voices of the engine where it has them. The
 *   Bulgarian engine has one woman's voice: Elena is made from it (rendered to a file, reshaped
 *   with [VoiceShaper] and played here), and the man, Dimitar, is a Piper voice that runs on the
 *   phone ([DimitarModel]). Short sentences such as the countdown are kept ready.
 * - Music and podcasts are lowered (ducked) while the coach speaks, then come back.
 */
class VoiceCoach(
    private val context: Context,
    private val settings: StateFlow<AppSettings>,
    private val scope: CoroutineScope,
    private val dimitar: DimitarModel,
) {
    private val _state = MutableStateFlow(VoiceState())
    val state: StateFlow<VoiceState> = _state.asStateFlow()

    private var tts: TextToSpeech? = null
    private var ready = false
    private var triedFallback = false
    private var lang: Lang = I18n.lang
    private val pending = ArrayList<Request>()
    private val inFlight = AtomicInteger(0)
    private val ids = AtomicInteger(0)
    private val texts = HashMap<String, Pair<String, VoicePreset>>()
    /** Short silences said before a sentence while the music is being lowered. */
    private val silences = ConcurrentHashMap.newKeySet<String>()
    private val audio = context.getSystemService(AudioManager::class.java)
    private var focus: AudioFocusRequest? = null

    /** A sentence to say, in [preset]'s voice. */
    private data class Request(val text: String, val flush: Boolean, val preset: VoicePreset, val generation: Int = 0)

    // Reshaped voices: rendered to a file by the engine, reshaped, then played here in order.
    private val shapedQueue = Channel<Request>(Channel.UNLIMITED)
    private val shapedWaiting = AtomicInteger(0)
    private val generation = AtomicInteger(0)
    private val synths = ConcurrentHashMap<String, CompletableDeferred<Boolean>>()
    private val cache = LruCache<String, Pcm>(48)
    /** Reshaping failed this many times in a row with the current engine. */
    private val reshapeFailures = AtomicInteger(0)
    @Volatile private var track: AudioTrack? = null
    private val voiceDir = File(context.cacheDir, "voice")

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
        // A different language: the engine starts over in it and the ready sentences go.
        scope.launch {
            settings.map { I18n.resolve(it.language) }.distinctUntilChanged().drop(1).collect { l ->
                withContext(Dispatchers.Main) { switchLanguage(l) }
            }
        }
        scope.launch(Dispatchers.Default) { playShaped() }
    }

    /** Starts the engine early (on the home screen, and when a workout starts) so nothing is late. */
    fun warmUp() {
        if (tts == null) open(settings.value.ttsEngine)
        // Dimitar doesn't wait for the engine: his model loads and the countdown is made now.
        if (ready || usesDimitar(settings.value.voice)) prepareCommon()
    }

    /** [preset] is Dimitar here and now: Bulgarian, with the model on the phone. */
    private fun usesDimitar(preset: VoicePreset) = lang == Lang.BG && preset.inLang(lang) == VoicePreset.DIMITAR && dimitar.ready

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
        cache.evictAll()
        reshapeFailures.set(0)
        open(settings.value.ttsEngine)
    }

    private fun switchLanguage(l: Lang) {
        if (l == lang) return
        lang = l
        stop()
        cache.evictAll()
        if (tts != null) restart()
    }

    private fun onInit(status: Int) {
        val t = tts ?: return
        val engines = runCatching { t.engines.map { EngineOption(it.name, it.label) } }.getOrDefault(emptyList())
        if (status != TextToSpeech.SUCCESS) {
            _state.value = VoiceState(VoiceState.Status.NO_ENGINE, engines = engines)
            tryGoogleFallback(engines)
            return
        }
        lang = I18n.lang
        val result = t.setLanguage(localeOf(lang))
        if (result == TextToSpeech.LANG_MISSING_DATA || result == TextToSpeech.LANG_NOT_SUPPORTED) {
            if (tryGoogleFallback(engines)) return
            _state.value = VoiceState(VoiceState.Status.NO_LANGUAGE, engine = t.defaultEngine, engines = engines)
            return
        }
        t.setAudioAttributes(attributes)
        t.setOnUtteranceProgressListener(progress)
        ready = true
        _state.value = VoiceState(
            status = VoiceState.Status.READY,
            engine = settings.value.ttsEngine ?: t.defaultEngine,
            engines = engines,
            voices = voicesFor(t),
        )
        val queued = pending.toList()
        pending.clear()
        queued.forEach { say(it.text, it.flush, it.preset) }
        prepareCommon()
    }

    /** The default engine lacks the language: switch to Google's engine if it's on the phone. */
    private fun tryGoogleFallback(engines: List<EngineOption>): Boolean {
        if (triedFallback || settings.value.ttsEngine != null) return false
        val current = tts?.defaultEngine
        if (current == GOOGLE_TTS || engines.none { it.packageName == GOOGLE_TTS }) return false
        triedFallback = true
        tts?.shutdown()
        open(GOOGLE_TTS)
        return true
    }

    private fun installed(v: Voice) = !v.features.orEmpty().contains(TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED)

    private fun languageVoices(t: TextToSpeech): List<Voice> =
        runCatching { t.voices.orEmpty() }.getOrDefault(emptySet()).filter { it.locale.language == lang.tag }

    private fun voicesFor(t: TextToSpeech): List<VoiceOption> =
        languageVoices(t)
            .filter(::installed)
            .sortedWith(compareBy<Voice>({ it.isNetworkConnectionRequired }, { -it.quality }, { it.name }))
            .mapIndexed { i, v ->
                val hint = isMale(v)
                VoiceOption(
                    name = v.name,
                    label = buildString {
                        append(tr("Глас ", "Voice ")).append(i + 1)
                        if (lang == Lang.EN && v.locale.country.isNotEmpty()) append(" (").append(v.locale.country).append(')')
                        if (hint) append(tr(" · мъжки", " · male"))
                        if (v.isNetworkConnectionRequired) append(tr(" · нужен е интернет", " · needs internet"))
                    },
                    needsNetwork = v.isNetworkConnectionRequired,
                    maleHint = hint,
                )
            }

    private fun isMale(v: Voice): Boolean {
        val n = v.name.lowercase(Locale.ROOT)
        if (n.contains("female")) return false
        val f = v.features.orEmpty().map { it.lowercase(Locale.ROOT) }
        return n.contains("male") || f.any { it == "male" || it == "gender=male" || it.endsWith("_male") } ||
            GOOGLE_MALE.any { n.startsWith(it) }
    }

    /**
     * The engine's own voice for [preset] in English, where the engines have several real voices.
     * Null in Bulgarian: the engines have one woman's voice, and guessing a "man's" voice from its
     * name turned out to pick that same voice, so every Bulgarian preset but Maria is reshaped.
     */
    private fun realVoiceFor(t: TextToSpeech, preset: VoicePreset): Voice? {
        if (lang != Lang.EN) return null
        val offline = languageVoices(t).filter { installed(it) && !it.isNetworkConnectionRequired }
        ENGLISH[preset].orEmpty().forEach { prefix ->
            offline.firstOrNull { it.name.startsWith(prefix) }?.let { return it }
        }
        return offline.filter { isMale(it) == preset.male }.maxByOrNull { it.quality }
    }

    /** The voice to reshape: the best plain voice of the language. */
    private fun baseVoice(t: TextToSpeech): Voice? {
        val offline = languageVoices(t).filter { installed(it) && !it.isNetworkConnectionRequired }
        return offline.filterNot(::isMale).maxByOrNull { it.quality } ?: offline.maxByOrNull { it.quality }
    }

    /** How a sentence in a preset is made right now. */
    private class Plan(val voice: Voice?, val shaped: Boolean, val pitch: Float, val rate: Float, val formant: Float)

    private fun plan(t: TextToSpeech, preset: VoicePreset): Plan {
        val s = settings.value
        val rate = (s.speechRate * preset.rate).coerceIn(0.5f, 2f)
        val real = realVoiceFor(t, preset)
        if (real != null) return Plan(real, shaped = false, pitch = s.pitchAdjust.coerceIn(0.4f, 2f), rate = rate, formant = 1f)
        // Dimitar before his model is on the phone: Maria speaks meanwhile.
        if (preset == VoicePreset.MARIA || preset == VoicePreset.DIMITAR) return Plan(baseVoice(t), shaped = false, pitch = s.pitchAdjust.coerceIn(0.4f, 2f), rate = rate, formant = 1f)
        // Reshaping doesn't work with this engine: at least the pitch tells the voices apart,
        // without waiting for a sentence that won't come.
        if (reshapeFailures.get() >= GIVE_UP_AFTER) return plainPlan(t, preset)
        // Reshaped: moving the formants also moves the pitch by the same factor, so the engine is
        // asked only for the rest of the change.
        val pitch = (preset.pitch / preset.formant * s.pitchAdjust).coerceIn(0.4f, 2f)
        return Plan(baseVoice(t), shaped = true, pitch = pitch, rate = rate, formant = preset.formant)
    }

    /** [preset] said by the engine directly, with only its pitch and pace. */
    private fun plainPlan(t: TextToSpeech, preset: VoicePreset): Plan {
        val s = settings.value
        return Plan(
            baseVoice(t), shaped = false,
            pitch = (preset.pitch * s.pitchAdjust).coerceIn(0.4f, 2f),
            rate = (s.speechRate * preset.rate).coerceIn(0.5f, 2f),
            formant = 1f,
        )
    }

    private fun applyPlan(t: TextToSpeech, p: Plan) {
        if (p.voice != null && t.voice?.name != p.voice.name) runCatching { t.voice = p.voice }
        t.setPitch(p.pitch)
        t.setSpeechRate(p.rate)
        _state.value = _state.value.copy(voice = p.voice?.name)
    }

    /** Says [text]; [flush] drops whatever is still waiting to be said (used for the countdown). */
    fun speak(text: String, flush: Boolean = false) {
        if (!settings.value.voiceEnabled) return
        say(text, flush, settings.value.voice)
    }

    /** Speaks even when the voice is off in Settings (the "Try it" buttons), in [preset]'s voice. */
    fun preview(text: String, preset: VoicePreset = settings.value.voice) = say(text, flush = true, chosen = preset)

    private fun say(text: String, flush: Boolean, chosen: VoicePreset) {
        val preset = chosen.inLang(lang)
        if (usesDimitar(preset)) {
            // Dimitar needs nothing from the speech engine.
            if (flush) { tts?.stop(); stopShaped() }
            shapedWaiting.incrementAndGet()
            shapedQueue.trySend(Request(text, flush, preset, generation.get()))
            return
        }
        val t = tts
        if (t == null || !ready) {
            if (flush) pending.clear()
            pending += Request(text, flush, preset)
            if (t == null) open(settings.value.ttsEngine)
            return
        }
        val p = plan(t, preset)
        if (flush) stopShaped()
        if (p.shaped) {
            if (flush) t.stop()
            shapedWaiting.incrementAndGet()
            shapedQueue.trySend(Request(text, flush, preset, generation.get()))
            return
        }
        speakNow(t, p, text, preset, flush)
    }

    private fun speakNow(t: TextToSpeech, p: Plan, text: String, preset: VoicePreset, flush: Boolean) {
        applyPlan(t, p)
        val id = "u" + ids.incrementAndGet()
        synchronized(texts) { texts[id] = text to preset }
        val lowering = requestFocus()
        inFlight.incrementAndGet()
        val params = Bundle().apply { putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME, 1f) }
        var mode = if (flush) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD
        if (lowering) {
            // The music has only just been asked to go down: a moment of silence first, so the
            // first word isn't lost under it.
            val gap = "g" + ids.incrementAndGet()
            silences += gap
            if (t.playSilentUtterance(LEAD_MS, mode, gap) == TextToSpeech.SUCCESS) mode = TextToSpeech.QUEUE_ADD else silences -= gap
        }
        val r = t.speak(text, mode, params, id)
        if (r != TextToSpeech.SUCCESS) done(id)
    }

    // ---- reshaped voices ------------------------------------------------------------------------

    private fun cacheKey(text: String, preset: VoicePreset): String {
        val s = settings.value
        return "${lang.tag}|${preset.name}|${s.speechRate}|${s.pitchAdjust}|${s.ttsVoice}|$text"
    }

    /** Renders the sentences every workout uses, so the countdown is never late. */
    private fun prepareCommon() {
        val preset = settings.value.voice.inLang(lang)
        if (!usesDimitar(preset)) {
            val t = tts ?: return
            if (!ready || !plan(t, preset).shaped) return
        }
        val phrases = buildList {
            for (n in settings.value.countdownSec.coerceIn(0, 10) downTo 1) add(Phrases.countdown(n))
            add(Phrases.START); add(Phrases.PAUSE); add(Phrases.RESUME); add(Phrases.HALFWAY)
            // A breath's cue has to come on the second, so the breathing words are made early.
            val s = settings.value
            if (s.lastActivity == ActivityType.BREATH && s.breathCue == BreathCue.VOICE) addAll(s.breath.cues())
        }
        scope.launch(Dispatchers.Default) {
            for (p in phrases) if (cache.get(cacheKey(p, preset)) == null) render(p, preset)
        }
    }

    /** The sentence in [preset]'s voice, from the cache or freshly rendered and reshaped. */
    private suspend fun render(text: String, preset: VoicePreset): Pcm? {
        val key = cacheKey(text, preset)
        cache.get(key)?.let { return it }
        if (preset == VoicePreset.DIMITAR) return renderDimitar(text, key)
        val t = tts ?: return null
        voiceDir.mkdirs()
        val id = "s" + ids.incrementAndGet()
        val file = File(voiceDir, "$id.wav")
        val finished = CompletableDeferred<Boolean>()
        synths[id] = finished
        val plan = withContext(Dispatchers.Main) {
            val p = plan(t, preset)
            if (!p.shaped) return@withContext null
            applyPlan(t, p)
            if (t.synthesizeToFile(text, Bundle(), file, id) == TextToSpeech.SUCCESS) p else null
        }
        if (plan == null && !withContext(Dispatchers.Main) { plan(t, preset).shaped }) {
            // Not a failure: this voice is no longer reshaped (reshaping was given up on).
            synths.remove(id)
            return null
        }
        val result = if (plan == null) null else withTimeoutOrNull(10_000) { finished.await() }
        synths.remove(id)
        val raw = if (result == true) Wav.read(file) else null
        val size = file.length()
        file.delete()
        if (raw == null || plan == null) {
            reshapeFailed(
                when {
                    plan == null -> "synth"
                    result == null -> "timeout"
                    result == false -> "engine"
                    else -> "wav $size"
                },
            )
            return null
        }
        val shaped = VoiceShaper.shape(raw, plan.formant)
        cache.put(key, shaped)
        reshapeFailures.set(0)
        if (_state.value.reshapeProblem != null) _state.value = _state.value.copy(reshapeProblem = null)
        return shaped
    }

    /** Dimitar says [text] on the phone; the pitch setting moves his voice like the engine's. */
    private suspend fun renderDimitar(text: String, key: String): Pcm? = withContext(Dispatchers.Default) {
        val v = dimitar.voice() ?: return@withContext null
        val s = settings.value
        try {
            val pcm = v.speak(text, rate = s.speechRate * VoicePreset.DIMITAR.rate)
            VoiceShaper.shape(pcm, s.pitchAdjust.coerceIn(0.5f, 1.6f)).also { cache.put(key, it) }
        } catch (e: Exception) {
            Log.w(TAG, "Dimitar failed", e)
            null
        }
    }

    private fun reshapeFailed(reason: String) {
        Log.w(TAG, "Reshaping failed: $reason")
        reshapeFailures.incrementAndGet()
        _state.value = _state.value.copy(reshapeProblem = reason)
    }

    /** Plays reshaped sentences one after another; a flush or stop skips what is left. */
    private suspend fun playShaped() {
        for (r in shapedQueue) {
            try {
                if (r.generation != generation.get()) continue
                val pcm = render(r.text, r.preset)
                if (r.generation != generation.get()) continue
                if (pcm == null) {
                    // Said by the engine at the voice's pitch rather than not at all.
                    withContext(Dispatchers.Main) { tts?.let { t -> speakNow(t, plainPlan(t, r.preset), r.text, r.preset, flush = false) } }
                    continue
                }
                if (requestFocus()) delay(LEAD_MS)
                if (r.generation != generation.get()) continue
                _state.value = _state.value.copy(speaking = r.text, speakingVoice = r.preset)
                play(pcm, r.generation)
            } catch (e: Exception) {
                Log.w(TAG, "Voice failed", e)
            } finally {
                if (shapedWaiting.decrementAndGet() <= 0) {
                    shapedWaiting.set(0)
                    if (inFlight.get() == 0) {
                        releaseFocusSoon()
                        _state.value = _state.value.copy(speaking = null, speakingVoice = null)
                    }
                }
            }
        }
    }

    private suspend fun play(pcm: Pcm, gen: Int) {
        val t = AudioTrack.Builder()
            .setAudioAttributes(attributes)
            .setAudioFormat(
                AudioFormat.Builder()
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setSampleRate(pcm.sampleRate)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .build(),
            )
            .setTransferMode(AudioTrack.MODE_STATIC)
            .setBufferSizeInBytes(pcm.samples.size * 2)
            .build()
        try {
            t.write(pcm.samples, 0, pcm.samples.size)
            track = t
            t.play()
            val end = SystemClock.elapsedRealtime() + pcm.durationMs + 600
            while (t.playbackHeadPosition < pcm.samples.size && SystemClock.elapsedRealtime() < end && gen == generation.get()) delay(15)
        } finally {
            track = null
            runCatching { t.stop() }
            t.release()
        }
    }

    private fun stopShaped() {
        generation.incrementAndGet()
        track?.let { runCatching { it.pause(); it.flush() } }
    }

    fun stop() {
        tts?.stop()
        stopShaped()
        pending.clear()
        inFlight.set(0)
        abandonFocus()
        _state.value = _state.value.copy(speaking = null, speakingVoice = null)
    }

    /** Opens the engine's screen for downloading voices. */
    fun installDataIntent(): Intent = Intent(TextToSpeech.Engine.ACTION_INSTALL_TTS_DATA).apply {
        _state.value.engine?.let { setPackage(it) }
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }

    fun refresh() = restart()

    private val progress = object : UtteranceProgressListener() {
        override fun onStart(utteranceId: String) {
            if (synths.containsKey(utteranceId) || utteranceId in silences) return
            val said = synchronized(texts) { texts[utteranceId] }
            _state.value = _state.value.copy(speaking = said?.first, speakingVoice = said?.second)
        }
        override fun onDone(utteranceId: String) = finish(utteranceId, true)
        @Deprecated("Deprecated in Java")
        override fun onError(utteranceId: String) = finish(utteranceId, false)
        override fun onError(utteranceId: String, errorCode: Int) = finish(utteranceId, false)
        override fun onStop(utteranceId: String, interrupted: Boolean) = finish(utteranceId, false)
    }

    private fun finish(id: String, ok: Boolean) {
        if (silences.remove(id)) return
        val synth = synths[id]
        if (synth != null) synth.complete(ok) else done(id)
    }

    private fun done(id: String) {
        synchronized(texts) { texts.remove(id) }
        if (inFlight.decrementAndGet() <= 0) {
            inFlight.set(0)
            if (shapedWaiting.get() == 0) {
                releaseFocusSoon()
                _state.value = _state.value.copy(speaking = null, speakingVoice = null)
            }
        }
    }

    /**
     * Asks Android to lower other apps' sound (music, podcasts) while the coach speaks. True if
     * it wasn't lowered yet, so the coach waits a moment before the first word.
     */
    @Synchronized
    private fun requestFocus(): Boolean {
        releaseJob?.cancel()
        releaseJob = null
        if (focus != null) return false
        val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
            .setAudioAttributes(attributes)
            .setWillPauseWhenDucked(false)
            .build()
        runCatching { audio?.requestAudioFocus(req) }
        focus = req
        return true
    }

    private var releaseJob: kotlinx.coroutines.Job? = null

    /** The music comes back up a little after the last sentence, not between two sentences. */
    @Synchronized
    private fun releaseFocusSoon() {
        releaseJob?.cancel()
        releaseJob = scope.launch {
            delay(HOLD_MS)
            if (inFlight.get() == 0 && shapedWaiting.get() == 0) abandonFocus()
        }
    }

    @Synchronized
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
        /** After this many failed sentences in a row the engine's plain voice is used straight away. */
        private const val GIVE_UP_AFTER = 2

        /** Time for the music to go down before the first word. */
        private const val LEAD_MS = 250L
        /** How long the music stays down after a sentence, in case another follows. */
        private const val HOLD_MS = 700L

        private const val TAG = "VoiceCoach"
        const val GOOGLE_TTS = "com.google.android.tts"
        val BULGARIAN: Locale = Locale.forLanguageTag("bg-BG")

        fun localeOf(lang: Lang): Locale = if (lang == Lang.BG) BULGARIAN else Locale.US

        /** Google's English voices for each preset, best first. */
        private val ENGLISH = mapOf(
            VoicePreset.MARIA to listOf("en-us-x-sfg", "en-us-x-tpf", "en-us-x-iob"),
            VoicePreset.ELENA to listOf("en-gb-x-gba", "en-gb-x-gbc", "en-us-x-tpc"),
            VoicePreset.PETAR to listOf("en-us-x-iom", "en-us-x-tpd", "en-us-x-iol"),
            VoicePreset.GEORGI to listOf("en-gb-x-rjs", "en-gb-x-gbd", "en-us-x-iol"),
        )

        /** Google voices that are men although their names don't say so. */
        private val GOOGLE_MALE = listOf("en-us-x-iom", "en-us-x-tpd", "en-us-x-iol", "en-gb-x-rjs", "en-gb-x-gbd", "en-gb-x-gbb")
    }
}
