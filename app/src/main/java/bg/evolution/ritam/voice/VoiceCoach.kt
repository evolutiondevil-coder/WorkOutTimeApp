package bg.evolution.ritam.voice

import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.os.Bundle
import android.os.PowerManager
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
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

data class EngineOption(val packageName: String, val label: String)

data class VoiceState(
    val status: Status = Status.IDLE,
    val engine: String? = null,
    val engines: List<EngineOption> = emptyList(),
    val voice: String? = null,
    /** Text being spoken right now, shown as subtitles on the workout screen. */
    val speaking: String? = null,
    /** The voice that is speaking it. */
    val speakingVoice: VoicePreset? = null,
) {
    /**
     * NO_LANGUAGE and NO_ENGINE are about the phone's speech engine, which only English uses: it
     * has no English voice (or it isn't downloaded), or there is no engine.
     */
    enum class Status { IDLE, LOADING, READY, NO_LANGUAGE, NO_ENGINE }
}

/**
 * The voice coach.
 *
 * - Bulgarian: six voices recorded for the app ([VoiceBank]). They need nothing from the phone, and
 *   a sentence starts as soon as the music is lowered.
 * - English: voices of the phone's text-to-speech engine ([VoicePreset]), Google's when the
 *   default engine has no English.
 * - Music and podcasts are lowered (ducked) while the coach speaks, then come back.
 */
class VoiceCoach(
    private val context: Context,
    private val settings: StateFlow<AppSettings>,
    private val scope: CoroutineScope,
    /** Told when something kept the voice from being heard. */
    private val note: (String) -> Unit = {},
) {
    private val _state = MutableStateFlow(idle(I18n.lang))
    val state: StateFlow<VoiceState> = _state.asStateFlow()

    private var tts: TextToSpeech? = null
    private var ready = false
    private var triedFallback = false
    private var lang: Lang = I18n.lang
    private val pending = ArrayList<Request>()
    private val ids = AtomicInteger(0)
    /** What the phone's engine has been given to say and hasn't finished, the oldest first. */
    private val texts = LinkedHashMap<String, Request>()
    private var restartedAt = 0L
    /** Short silences said before a sentence while the music is being lowered. */
    private val silences = ConcurrentHashMap.newKeySet<String>()
    private val audio = context.getSystemService(AudioManager::class.java)
    private var focus: AudioFocusRequest? = null
    /** The phone doesn't fall asleep in the middle of a sentence, nor before it. */
    private val lock = context.getSystemService(PowerManager::class.java)
        ?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "Ritam:voice")?.apply { setReferenceCounted(false) }

    /** A sentence to say in [preset]'s voice, as long as [until] hasn't passed: later it wouldn't be true any more. */
    private class Request(val text: String, val flush: Boolean, val preset: VoicePreset, val until: Long, val generation: Int = 0) {
        val at = SystemClock.elapsedRealtime()
        val tooLate: Boolean get() = SystemClock.elapsedRealtime() > until
        val waitedSec: Long get() = (SystemClock.elapsedRealtime() - at) / 1000
    }

    /** Something is being said or is about to be. */
    val busy: Boolean get() = recordedWaiting.get() > 0 || synchronized(texts) { texts.isNotEmpty() }

    // The recorded voices: put together and played here, in order.
    private val recordedQueue = Channel<Request>(Channel.UNLIMITED)
    private val recordedWaiting = AtomicInteger(0)
    private val generation = AtomicInteger(0)
    /** Sentences ready to play, at most 4 MB of them (a minute and a half). */
    private val cache = object : LruCache<String, Pcm>(4 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Pcm) = value.samples.size * 2
    }
    @Volatile private var track: AudioTrack? = null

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
        // A different language has other voices: recorded in the app or the engine's.
        scope.launch {
            settings.map { I18n.resolve(it.language) }.distinctUntilChanged().drop(1).collect { l ->
                withContext(Dispatchers.Main) { switchLanguage(l) }
            }
        }
        scope.launch(Dispatchers.Default) { playRecorded() }
    }

    /** Gets the voice of [type] ready early (on the home screen, and when a workout starts) so nothing is late. */
    fun warmUp(type: ActivityType = settings.value.lastActivity) {
        if (lang == Lang.BG) prepareCommon(type) else if (tts == null) open(settings.value.ttsEngine)
    }

    private fun idle(l: Lang) = VoiceState(if (l == Lang.BG) VoiceState.Status.READY else VoiceState.Status.IDLE)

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
        synchronized(texts) { texts.clear() }
        triedFallback = false
        open(settings.value.ttsEngine)
    }

    private fun switchLanguage(l: Lang) {
        if (l == lang) return
        lang = l
        shutdown()
        cache.evictAll()
        triedFallback = false
        _state.value = idle(l)
        warmUp()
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
        val result = t.setLanguage(Locale.US)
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
        )
        val queued = pending.filterNot { it.tooLate }
        pending.clear()
        queued.forEach { say(it.text, it.flush, it.preset, it.until) }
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

    private fun isMale(v: Voice): Boolean {
        val n = v.name.lowercase(Locale.ROOT)
        if (n.contains("female")) return false
        val f = v.features.orEmpty().map { it.lowercase(Locale.ROOT) }
        return n.contains("male") || f.any { it == "male" || it == "gender=male" || it.endsWith("_male") } ||
            GOOGLE_MALE.any { n.startsWith(it) }
    }

    /**
     * The engine's own voice for [preset]: Google's by name, otherwise a man's or a woman's voice,
     * and any voice of the language if there is no such one.
     */
    private fun voiceFor(t: TextToSpeech, preset: VoicePreset): Voice? {
        val offline = languageVoices(t).filter { installed(it) && !it.isNetworkConnectionRequired }
        ENGLISH[preset].orEmpty().forEach { prefix ->
            offline.firstOrNull { it.name.startsWith(prefix) }?.let { return it }
        }
        return (offline.filter { isMale(it) == preset.male }.ifEmpty { offline }).maxByOrNull { it.quality }
    }

    /** Sets the engine to [preset] and the pace and pitch of Settings. */
    private fun apply(t: TextToSpeech, preset: VoicePreset) {
        val s = settings.value
        val voice = voiceFor(t, preset)
        if (voice != null && t.voice?.name != voice.name) runCatching { t.voice = voice }
        t.setPitch(s.pitchAdjust.coerceIn(0.4f, 2f))
        t.setSpeechRate(s.speechRate.coerceIn(0.5f, 2f))
        _state.value = _state.value.copy(voice = voice?.name)
    }

    /**
     * Says [text] in [preset]'s voice; [flush] drops whatever is still waiting to be said (used for
     * the countdown). If it can't be begun within [goodForMs], it isn't said at all: the coach never
     * reads out what it has missed.
     */
    fun speak(text: String, preset: VoicePreset, flush: Boolean = false, goodForMs: Long = GOOD_FOR_MS) {
        if (!settings.value.voiceEnabled) return
        say(text, flush, preset, SystemClock.elapsedRealtime() + goodForMs)
    }

    /** Speaks even when the voice is off in Settings (the "Try it" buttons), in [preset]'s voice. */
    fun preview(text: String, preset: VoicePreset) = say(text, flush = true, chosen = preset)

    private fun say(text: String, flush: Boolean, chosen: VoicePreset, until: Long = SystemClock.elapsedRealtime() + GOOD_FOR_MS) {
        val preset = chosen.inLang(lang)
        stayAwake()
        if (preset.recordings != null) {
            if (flush) stopRecorded()
            recordedWaiting.incrementAndGet()
            recordedQueue.trySend(Request(text, flush, preset, until, generation.get()))
            return
        }
        val r = Request(text, flush, preset, until)
        val t = tts
        if (t == null || !ready) {
            if (flush) pending.clear()
            pending.removeAll { it.tooLate }
            pending += r
            if (t == null) open(settings.value.ttsEngine)
            return
        }
        speakNow(t, r)
    }

    private fun speakNow(t: TextToSpeech, request: Request) {
        // An engine that got stuck would say all that has gathered meanwhile: it is opened anew instead.
        val stuck = synchronized(texts) { texts.values.firstOrNull() }?.takeIf { it.waitedSec * 1000 > ENGINE_STUCK_MS }
        if (stuck != null) {
            note(tr("Гласът на телефона чакаше ${stuck.waitedSec} с. Пропуснатото не се казва.", "The phone’s voice waited for ${stuck.waitedSec} s. What was missed isn’t said."))
            pending += request
            return restart()
        }
        val preset = request.preset
        val flush = request.flush
        apply(t, preset)
        val id = "u" + ids.incrementAndGet()
        synchronized(texts) {
            if (flush) texts.clear()
            texts[id] = request
        }
        val lowering = requestFocus()
        val params = Bundle().apply { putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME, 1f) }
        var mode = if (flush) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD
        if (lowering) {
            // The music has only just been asked to go down: a moment of silence first, so the
            // first word isn't lost under it.
            val gap = "g" + ids.incrementAndGet()
            silences += gap
            if (t.playSilentUtterance(LEAD_MS, mode, gap) == TextToSpeech.SUCCESS) mode = TextToSpeech.QUEUE_ADD else silences -= gap
        }
        if (t.speak(request.text, mode, params, id) == TextToSpeech.SUCCESS) return
        done(id)
        // The engine is gone, as when the phone has closed it: it is opened again, though not time after time.
        val now = SystemClock.elapsedRealtime()
        if (restartedAt != 0L && now - restartedAt < ENGINE_STUCK_MS) return
        restartedAt = now
        note(tr("Гласът на телефона не отговаря. Включва се отново.", "The phone’s voice doesn’t answer. Opening it again."))
        pending += request
        restart()
    }

    // ---- the recorded voices ---------------------------------------------------------------------

    private var preparing: Job? = null

    /** Puts together the sentences every workout of [type] uses, so the countdown is never late. */
    private fun prepareCommon(type: ActivityType) {
        val preset = settings.value.voiceFor(type).inLang(lang)
        val phrases = buildList {
            for (n in settings.value.countdownSec.coerceIn(0, 10) downTo 1) add(Phrases.countdown(n))
            add(Phrases.START); add(Phrases.PAUSE); add(Phrases.RESUME); add(Phrases.HALFWAY)
            // A breath's cue has to come on the second, so the breathing words are made early.
            val s = settings.value
            if (type == ActivityType.BREATH && s.breathCue == BreathCue.VOICE) addAll(s.breath.cues())
            if (type == ActivityType.BIO) s.bio.let { b -> b.phases().take(2).forEach { p -> addAll(b.cues(p).map { it.text }) } }
        }
        preparing?.cancel()
        preparing = scope.launch(Dispatchers.Default) {
            for (p in phrases) {
                ensureActive()
                recorded(p, preset)
            }
        }
    }

    /** The sentence in [preset]'s voice at the pace and pitch of Settings. */
    private fun recorded(text: String, preset: VoicePreset): Pcm? {
        val s = settings.value
        val key = "${preset.name}|${s.speechRate}|${s.pitchAdjust}|$text"
        cache.get(key)?.let { return it }
        return VoiceBank.of(context, preset)
            ?.say(text, rate = s.speechRate.coerceIn(0.5f, 2f), pitch = s.pitchAdjust.coerceIn(0.5f, 1.6f))
            ?.also { cache.put(key, it) }
    }

    /** Plays the sentences one after another; a flush or stop skips what is left. */
    private suspend fun playRecorded() {
        for (r in recordedQueue) {
            try {
                if (r.generation != generation.get()) continue
                if (r.tooLate) {
                    note(tr("Изпуснато след ${r.waitedSec} с чакане: ${r.text}", "Dropped after waiting for ${r.waitedSec} s: ${r.text}"))
                    continue
                }
                // The music goes down while the sentence is put together.
                val lowering = requestFocus()
                val since = SystemClock.elapsedRealtime()
                val pcm = recorded(r.text, r.preset) ?: continue
                if (lowering) delay((LEAD_MS - (SystemClock.elapsedRealtime() - since)).coerceIn(0, LEAD_MS))
                if (pcm.samples.isEmpty() || r.generation != generation.get()) continue
                _state.value = _state.value.copy(speaking = r.text, speakingVoice = r.preset)
                // A sound that got stuck is closed and begun anew, once.
                if (!play(pcm, r.generation)) {
                    val again = !r.tooLate && play(pcm, r.generation)
                    note(if (again) tr("Звукът заседна и беше пуснат отново.", "The sound got stuck and was started again.") else tr("Звукът заседна: ${r.text}", "The sound got stuck: ${r.text}"))
                }
            } catch (e: Exception) {
                Log.w(TAG, "Voice failed", e)
            } finally {
                if (recordedWaiting.decrementAndGet() <= 0) {
                    recordedWaiting.set(0)
                    releaseFocusSoon()
                    _state.value = _state.value.copy(speaking = null, speakingVoice = null)
                }
            }
        }
    }

    /**
     * Plays [pcm] to its end, or until a flush or stop. False if the phone stopped taking the
     * sound: it is never waited for, or everything after this sentence would wait as well.
     */
    private suspend fun play(pcm: Pcm, gen: Int): Boolean {
        stayAwake()
        val rate = pcm.sampleRate
        val least = AudioTrack.getMinBufferSize(rate, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT)
        val t = AudioTrack.Builder()
            .setAudioAttributes(attributes)
            .setAudioFormat(
                AudioFormat.Builder()
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setSampleRate(rate)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .build(),
            )
            .setTransferMode(AudioTrack.MODE_STREAM)
            .setBufferSizeInBytes(maxOf(least, rate * 2 * BUFFER_MS / 1000))
            .build()
        try {
            track = t
            t.play()
            // The phone starts a sound when its buffer is full, so silence follows the sentence.
            val length = pcm.samples.size
            val total = length + t.bufferSizeInFrames
            val chunk = ByteArray(rate / 10 * 2)
            var at = 0
            var movedAt = SystemClock.elapsedRealtime()
            while (at < total && gen == generation.get()) {
                val n = minOf(chunk.size / 2, total - at)
                for (i in 0 until n) {
                    val v = if (at + i < length) pcm.samples[at + i].toInt() else 0
                    chunk[2 * i] = v.toByte()
                    chunk[2 * i + 1] = (v shr 8).toByte()
                }
                val written = t.write(chunk, 0, n * 2, AudioTrack.WRITE_NON_BLOCKING)
                val now = SystemClock.elapsedRealtime()
                when {
                    written < 0 -> return false
                    written > 0 -> { at += written / 2; movedAt = now }
                    now - movedAt > STUCK_MS -> return false
                    else -> delay(25)
                }
            }
            val end = SystemClock.elapsedRealtime() + BUFFER_MS * 2
            while (t.playbackHeadPosition < length && SystemClock.elapsedRealtime() < end && gen == generation.get()) delay(15)
            return true
        } finally {
            track = null
            runCatching { t.pause(); t.flush() }
            t.release()
        }
    }

    private fun stopRecorded() {
        generation.incrementAndGet()
        track?.let { runCatching { it.pause(); it.flush() } }
    }

    fun stop() {
        tts?.stop()
        stopRecorded()
        pending.clear()
        synchronized(texts) { texts.clear() }
        abandonFocus()
        _state.value = _state.value.copy(speaking = null, speakingVoice = null)
    }

    /** Opens the engine's screen for downloading voices. */
    fun installDataIntent(): Intent = Intent(TextToSpeech.Engine.ACTION_INSTALL_TTS_DATA).apply {
        _state.value.engine?.let { setPackage(it) }
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }

    private val progress = object : UtteranceProgressListener() {
        override fun onStart(utteranceId: String) {
            if (utteranceId in silences) return
            val said = synchronized(texts) { texts[utteranceId] }
            if (said != null) _state.value = _state.value.copy(speaking = said.text, speakingVoice = said.preset)
        }
        override fun onDone(utteranceId: String) = finish(utteranceId)
        @Deprecated("Deprecated in Java")
        override fun onError(utteranceId: String) = finish(utteranceId)
        override fun onError(utteranceId: String, errorCode: Int) = finish(utteranceId)
        override fun onStop(utteranceId: String, interrupted: Boolean) = finish(utteranceId)
    }

    private fun finish(id: String) {
        if (!silences.remove(id)) done(id)
    }

    private fun done(id: String) {
        // One that was dropped says so later, when the next may already be on its way.
        val over = synchronized(texts) { texts.remove(id) != null && texts.isEmpty() }
        if (over && recordedWaiting.get() == 0) {
            releaseFocusSoon()
            _state.value = _state.value.copy(speaking = null, speakingVoice = null)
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

    private fun stayAwake() { runCatching { lock?.acquire(LOCK_MS) } }

    private var releaseJob: Job? = null

    /** The music comes back up a little after the last sentence, not between two sentences. */
    @Synchronized
    private fun releaseFocusSoon() {
        releaseJob?.cancel()
        releaseJob = scope.launch {
            delay(HOLD_MS)
            if (!busy) abandonFocus()
        }
    }

    @Synchronized
    private fun abandonFocus() {
        runCatching { if (lock?.isHeld == true) lock.release() }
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
        /** Time for the music to go down before the first word. */
        private const val LEAD_MS = 250L
        /** How long the music stays down after a sentence, in case another follows. */
        private const val HOLD_MS = 700L

        /** How much of a sentence waits in the phone's audio buffer. */
        private const val BUFFER_MS = 300

        /** What is said during a workout is about that moment. */
        private const val GOOD_FOR_MS = 15_000L
        /** How long the phone may take no sound before the sentence is begun anew. */
        private const val STUCK_MS = 1_500L
        private const val ENGINE_STUCK_MS = 30_000L
        private const val LOCK_MS = 60_000L

        private const val TAG = "VoiceCoach"
        const val GOOGLE_TTS = "com.google.android.tts"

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
