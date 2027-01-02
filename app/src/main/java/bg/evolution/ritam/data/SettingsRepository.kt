package bg.evolution.ritam.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import bg.evolution.ritam.core.ActivityType
import bg.evolution.ritam.core.AnnounceSettings
import bg.evolution.ritam.core.BreathCue
import bg.evolution.ritam.core.BreathPattern
import bg.evolution.ritam.core.BreathTechnique
import bg.evolution.ritam.core.BioGuide
import bg.evolution.ritam.core.Body
import bg.evolution.ritam.core.Sex
import bg.evolution.ritam.core.BioSeries
import bg.evolution.ritam.core.BioSession
import bg.evolution.ritam.core.IntervalProgram
import bg.evolution.ritam.core.Pose
import bg.evolution.ritam.core.PoseStep
import bg.evolution.ritam.core.SpeechContent
import bg.evolution.ritam.core.ThemeMode
import bg.evolution.ritam.core.VoicePreset
import bg.evolution.ritam.core.AppLanguage
import bg.evolution.ritam.core.IntroStyle
import bg.evolution.ritam.voice.Melody
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.runBlocking

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "settings")

/** Everything the user can set. */
data class AppSettings(
    // Voice
    val voiceEnabled: Boolean = true,
    /** Who speaks in each activity. */
    val voices: Map<ActivityType, VoicePreset> = ActivityType.entries.associateWith { VoicePreset.IVA },
    val speechRate: Float = 1.0f,
    /** Extra pitch on top of the voice's own (1.0 = none). */
    val pitchAdjust: Float = 1.0f,
    val ttsEngine: String? = null,
    val speech: SpeechContent = SpeechContent(),
    // Workout
    val countdownSec: Int = 3,
    val chimes: Boolean = true,
    /** How loud the chimes and the breathing tones are beside the voice, up to 1. */
    val chimeVolume: Float = 0.5f,
    val melody: Melody = Melody.SOFT,
    val vibrate: Boolean = true,
    val autoPause: Boolean = false,
    /** The same on the bike, where one stops at every traffic light. */
    val autoPauseBike: Boolean = true,
    val keepScreenOn: Boolean = false,
    val jumpCounter: Boolean = true,
    val jumpSensitivity: Int = 1,
    /** How far from the target pace still counts as "on target", in seconds per km. */
    val paceToleranceSec: Int = 10,
    // Per activity
    val lastActivity: ActivityType = ActivityType.RUN,
    val announce: Map<ActivityType, AnnounceSettings> = ActivityType.entries.associateWith { AnnounceSettings.defaultFor(it) },
    val intervalsOn: Map<ActivityType, Boolean> = ActivityType.entries.associateWith { it == ActivityType.ROPE },
    val programId: Map<ActivityType, String> = ActivityType.entries.associateWith { IntervalProgram.defaultFor(it) },
    val custom: IntervalProgram = IntervalProgram.custom(workSec = 45, restSec = 15, rounds = 10),
    // Breathing
    val breathTechnique: BreathTechnique = BreathTechnique.RELAX,
    val relax: BreathPattern = BreathPattern.relax(),
    val box: BreathPattern = BreathPattern.box(),
    val drain: BreathPattern = BreathPattern.drain(),
    val ownBreath: BreathPattern = BreathPattern.own(),
    val breathCue: BreathCue = BreathCue.VOICE,
    // Bioenergetics
    val bioSeries: BioSeries = BioSeries.BOW,
    /** How long each pose is held, in seconds, in every series. */
    val bioHold: Map<Pose, Int> = Pose.entries.associateWith { it.defaultSec },
    val bioRounds: Map<BioSeries, Int> = BioSeries.entries.associateWith { 1 },
    val bioOwn: Set<Pose> = BioSeries.OWN.poses.toSet(),
    val bioGuide: BioGuide = BioGuide.FULL,
    val bioReadySec: Int = 10,
    // Profile
    val weightKg: Int = 0,
    val age: Int = 0,
    val heightCm: Int = 0,
    val sex: Sex? = null,
    // Heart-rate sensor or watch over Bluetooth
    val hrAddress: String? = null,
    val hrName: String? = null,
    // A Bosch bike paired by eBike Flow
    val bikeAddress: String? = null,
    val bikeName: String? = null,
    /** The rider agreed that the bike is asked over the channel of eBike Flow, too. */
    val bikeMayAsk: Boolean = false,
    /** How far the bike's own ride is in the journal (see [bg.evolution.ritam.workout.BikeMark]). */
    val bikeMark: String? = null,
    // Look
    val theme: ThemeMode = ThemeMode.DARK,
    val autoUpdate: Boolean = true,
    /** "Later" on the update screen: that version isn't offered again until [updateLaterUntil]. */
    val updateLater: String? = null,
    val updateLaterUntil: Long = 0,
    /** Copy finished workouts to Health Connect. */
    val healthConnect: Boolean = false,
    val batteryTipDismissed: Boolean = false,
    val language: AppLanguage = AppLanguage.AUTO,
    val intro: IntroStyle = IntroStyle.LINE,
    /** The welcome pages and the tour of the home screen have been seen. */
    val onboardingDone: Boolean = false,
    /** Hints already shown once, such as the first time on the workout screen. */
    val tipsSeen: Set<String> = emptySet(),
) {
    fun voiceFor(type: ActivityType): VoicePreset = voices[type] ?: VoicePreset.IVA

    fun autoPauseFor(type: ActivityType) = if (type == ActivityType.BIKE) autoPauseBike else autoPause

    fun announceFor(type: ActivityType) = announce[type] ?: AnnounceSettings.defaultFor(type)

    /** The interval program for [type], or null when that activity runs as a plain stopwatch. */
    fun programFor(type: ActivityType): IntervalProgram? {
        if (intervalsOn[type] != true) return null
        val id = programId[type]
        return if (id == IntervalProgram.CUSTOM_ID) custom else IntervalProgram.PRESETS.firstOrNull { it.id == id } ?: custom
    }

    val body: Body get() = Body(weightKg, age, heightCm, sex)
    val maxHeartRate: Int get() = if (age in 10..100) 220 - age else 190

    /** The breathing exercise chosen on the home screen, with its settings. */
    val breath: BreathPattern get() = breathOf(breathTechnique)

    fun breathOf(t: BreathTechnique): BreathPattern = when (t) {
        BreathTechnique.RELAX -> relax
        BreathTechnique.BOX -> box
        BreathTechnique.DRAIN -> drain
        BreathTechnique.OWN -> ownBreath
    }

    /** The series of bioenergetic exercises chosen on the home screen, with its times. */
    val bio: BioSession get() = bioOf(bioSeries)

    fun bioOf(series: BioSeries): BioSession {
        val poses = if (series == BioSeries.OWN) BioSeries.ordered(bioOwn) else series.poses
        return BioSession(
            series, poses.map { PoseStep(it, bioHold[it] ?: it.defaultSec) }, bioRounds[series] ?: 1,
            // Without a voice, tones stand in for it.
            guide = if (voiceEnabled) bioGuide else BioGuide.TONES,
            readySec = bioReadySec, everySec = announceFor(ActivityType.BIO).timeEverySec, rate = speechRate,
        )
    }
}

class SettingsRepository(private val context: Context, scope: CoroutineScope) {
    private object K {
        val voiceEnabled = booleanPreferencesKey("voice_enabled")
        /** Before 1.3 there were only two voices: "FEMALE" and "MALE". */
        val voiceGender = stringPreferencesKey("voice_gender")
        /** The voice of every activity that has none of its own. */
        val voice = stringPreferencesKey("voice")
        val language = stringPreferencesKey("language")
        val intro = stringPreferencesKey("intro")
        val onboardingDone = booleanPreferencesKey("onboarding_done")
        val tipsSeen = stringSetPreferencesKey("tips_seen")
        val speechRate = floatPreferencesKey("speech_rate")
        val pitchAdjust = floatPreferencesKey("pitch_adjust")
        val ttsEngine = stringPreferencesKey("tts_engine")
        val sayTotal = booleanPreferencesKey("say_total")
        val saySplit = booleanPreferencesKey("say_split")
        val sayPace = booleanPreferencesKey("say_pace")
        val sayDistance = booleanPreferencesKey("say_distance")
        val sayHr = booleanPreferencesKey("say_hr")
        val saySteps = booleanPreferencesKey("say_steps")
        val sayJumps = booleanPreferencesKey("say_jumps")
        val countdown = intPreferencesKey("countdown")
        val chimes = booleanPreferencesKey("chimes")
        val chimeVolume = floatPreferencesKey("chime_volume")
        val melody = stringPreferencesKey("melody")
        val vibrate = booleanPreferencesKey("vibrate")
        val autoPause = booleanPreferencesKey("auto_pause")
        val autoPauseBike = booleanPreferencesKey("auto_pause_bike")
        val keepScreenOn = booleanPreferencesKey("keep_screen_on")
        val jumpCounter = booleanPreferencesKey("jump_counter")
        val jumpSensitivity = intPreferencesKey("jump_sensitivity")
        val paceTolerance = intPreferencesKey("pace_tolerance")
        val lastActivity = stringPreferencesKey("last_activity")
        val customWork = intPreferencesKey("custom_work")
        val customRest = intPreferencesKey("custom_rest")
        val customRounds = intPreferencesKey("custom_rounds")
        val customWarmup = intPreferencesKey("custom_warmup")
        val customCooldown = intPreferencesKey("custom_cooldown")
        val breathTechnique = stringPreferencesKey("breath_technique")
        val relaxCycles = intPreferencesKey("relax_cycles")
        val relaxCleanse = intPreferencesKey("relax_cleanse")
        val boxSide = intPreferencesKey("box_side")
        val boxCycles = intPreferencesKey("box_cycles")
        val ownIn = intPreferencesKey("own_in")
        val ownHoldIn = intPreferencesKey("own_hold_in")
        val ownOut = intPreferencesKey("own_out")
        val ownHoldOut = intPreferencesKey("own_hold_out")
        val ownCycles = intPreferencesKey("own_cycles")
        val breathCue = stringPreferencesKey("breath_cue")
        val drainIn = intPreferencesKey("drain_in")
        val drainHold = intPreferencesKey("drain_hold")
        val drainOut = intPreferencesKey("drain_out")
        val drainCycles = intPreferencesKey("drain_cycles")
        val bioSeries = stringPreferencesKey("bio_series")
        val bioOwn = stringSetPreferencesKey("bio_own")
        val bioGuide = stringPreferencesKey("bio_guide")
        val bioReady = intPreferencesKey("bio_ready")
        val weight = intPreferencesKey("weight")
        val age = intPreferencesKey("age")
        val height = intPreferencesKey("height")
        val sex = stringPreferencesKey("sex")
        val hrAddress = stringPreferencesKey("hr_address")
        val hrName = stringPreferencesKey("hr_name")
        val bikeAddress = stringPreferencesKey("bike_address")
        val bikeName = stringPreferencesKey("bike_name")
        val bikeMayAsk = booleanPreferencesKey("bike_may_ask")
        val bikeMark = stringPreferencesKey("bike_mark")
        val theme = stringPreferencesKey("theme")
        val autoUpdate = booleanPreferencesKey("auto_update")
        val updateLater = stringPreferencesKey("update_later")
        val updateLaterUntil = longPreferencesKey("update_later_until")
        val healthConnect = booleanPreferencesKey("health_connect")
        val batteryTip = booleanPreferencesKey("battery_tip_dismissed")
        fun voice(t: ActivityType) = stringPreferencesKey("voice_${t.name}")
        fun time(t: ActivityType) = intPreferencesKey("announce_time_${t.name}")
        fun distance(t: ActivityType) = intPreferencesKey("announce_distance_${t.name}")
        fun jumps(t: ActivityType) = intPreferencesKey("announce_jumps_${t.name}")
        fun pace(t: ActivityType) = intPreferencesKey("target_pace_${t.name}")
        fun intervals(t: ActivityType) = booleanPreferencesKey("intervals_${t.name}")
        fun program(t: ActivityType) = stringPreferencesKey("program_${t.name}")
        fun hold(p: Pose) = intPreferencesKey("bio_hold_${p.key}")
        fun rounds(s: BioSeries) = intPreferencesKey("bio_rounds_${s.key}")
    }

    companion object {
        /** Time to get into a pose, in seconds. */
        val READY_SEC = 5..60

        /**
         * The stored voice. Older versions had a voice "DIMITAR", and the oldest only "MALE" or
         * "FEMALE"; the voices of the phone's engine become the Bulgarian ones most like them
         * (see [VoicePreset.inLang]).
         */
        internal fun voiceOf(stored: String?, legacyGender: String?): VoicePreset = when {
            stored == "DIMITAR" -> VoicePreset.KALOYAN
            else -> stored?.let { runCatching { VoicePreset.valueOf(it) }.getOrNull() }
                ?: if (legacyGender == "MALE") VoicePreset.KALOYAN else VoicePreset.IVA
        }
    }

    private fun read(p: Preferences): AppSettings {
        val d = AppSettings()
        val common = voiceOf(p[K.voice], p[K.voiceGender])
        return AppSettings(
            voiceEnabled = p[K.voiceEnabled] ?: d.voiceEnabled,
            voices = ActivityType.entries.associateWith { t -> p[K.voice(t)]?.let { voiceOf(it, null) } ?: common },
            speechRate = p[K.speechRate] ?: d.speechRate,
            pitchAdjust = p[K.pitchAdjust] ?: d.pitchAdjust,
            ttsEngine = p[K.ttsEngine]?.takeIf { it.isNotBlank() },
            speech = SpeechContent(
                total = p[K.sayTotal] ?: d.speech.total,
                split = p[K.saySplit] ?: d.speech.split,
                pace = p[K.sayPace] ?: d.speech.pace,
                distance = p[K.sayDistance] ?: d.speech.distance,
                heartRate = p[K.sayHr] ?: d.speech.heartRate,
                steps = p[K.saySteps] ?: d.speech.steps,
                jumps = p[K.sayJumps] ?: d.speech.jumps,
            ),
            countdownSec = p[K.countdown] ?: d.countdownSec,
            chimes = p[K.chimes] ?: d.chimes,
            chimeVolume = p[K.chimeVolume] ?: d.chimeVolume,
            melody = p[K.melody]?.let { runCatching { Melody.valueOf(it) }.getOrNull() } ?: d.melody,
            vibrate = p[K.vibrate] ?: d.vibrate,
            autoPause = p[K.autoPause] ?: d.autoPause,
            autoPauseBike = p[K.autoPauseBike] ?: d.autoPauseBike,
            keepScreenOn = p[K.keepScreenOn] ?: d.keepScreenOn,
            jumpCounter = p[K.jumpCounter] ?: d.jumpCounter,
            jumpSensitivity = p[K.jumpSensitivity] ?: d.jumpSensitivity,
            paceToleranceSec = p[K.paceTolerance] ?: d.paceToleranceSec,
            lastActivity = p[K.lastActivity]?.let { runCatching { ActivityType.valueOf(it) }.getOrNull() } ?: d.lastActivity,
            announce = ActivityType.entries.associateWith { t ->
                val def = AnnounceSettings.defaultFor(t)
                AnnounceSettings(
                    timeEverySec = p[K.time(t)] ?: def.timeEverySec,
                    distanceEveryM = p[K.distance(t)] ?: def.distanceEveryM,
                    jumpsEvery = p[K.jumps(t)] ?: def.jumpsEvery,
                    targetPaceSec = p[K.pace(t)] ?: def.targetPaceSec,
                )
            },
            intervalsOn = ActivityType.entries.associateWith { t -> p[K.intervals(t)] ?: d.intervalsOn.getValue(t) },
            programId = ActivityType.entries.associateWith { t -> p[K.program(t)] ?: d.programId.getValue(t) },
            custom = IntervalProgram.custom(
                workSec = p[K.customWork] ?: d.custom.workSec,
                restSec = p[K.customRest] ?: d.custom.restSec,
                rounds = p[K.customRounds] ?: d.custom.rounds,
                warmupSec = p[K.customWarmup] ?: d.custom.warmupSec,
                cooldownSec = p[K.customCooldown] ?: d.custom.cooldownSec,
            ),
            breathTechnique = p[K.breathTechnique]?.let { runCatching { BreathTechnique.valueOf(it) }.getOrNull() } ?: d.breathTechnique,
            relax = BreathPattern.relax(cycles = p[K.relaxCycles] ?: d.relax.cycles, cleanseSec = p[K.relaxCleanse] ?: d.relax.cleanseSec),
            box = BreathPattern.box(sideSec = p[K.boxSide] ?: d.box.inhaleSec, cycles = p[K.boxCycles] ?: d.box.cycles),
            drain = BreathPattern.drain(
                inhaleSec = p[K.drainIn] ?: d.drain.inhaleSec,
                holdSec = p[K.drainHold] ?: d.drain.holdInSec,
                exhaleSec = p[K.drainOut] ?: d.drain.exhaleSec,
                cycles = p[K.drainCycles] ?: d.drain.cycles,
            ),
            ownBreath = BreathPattern.own(
                inhaleSec = p[K.ownIn] ?: d.ownBreath.inhaleSec,
                holdInSec = p[K.ownHoldIn] ?: d.ownBreath.holdInSec,
                exhaleSec = p[K.ownOut] ?: d.ownBreath.exhaleSec,
                holdOutSec = p[K.ownHoldOut] ?: d.ownBreath.holdOutSec,
                cycles = p[K.ownCycles] ?: d.ownBreath.cycles,
            ),
            breathCue = p[K.breathCue]?.let { runCatching { BreathCue.valueOf(it) }.getOrNull() } ?: d.breathCue,
            bioSeries = p[K.bioSeries]?.let { runCatching { BioSeries.valueOf(it) }.getOrNull() } ?: d.bioSeries,
            bioHold = Pose.entries.associateWith { (p[K.hold(it)] ?: it.defaultSec).coerceIn(Pose.MIN_SEC, Pose.MAX_SEC) },
            bioRounds = BioSeries.entries.associateWith { (p[K.rounds(it)] ?: 1).coerceIn(1, BioSession.MAX_ROUNDS) },
            bioOwn = p[K.bioOwn]?.mapNotNull(Pose::of)?.toSet() ?: d.bioOwn,
            bioGuide = p[K.bioGuide]?.let { runCatching { BioGuide.valueOf(it) }.getOrNull() } ?: d.bioGuide,
            bioReadySec = (p[K.bioReady] ?: d.bioReadySec).coerceIn(READY_SEC),
            weightKg = p[K.weight] ?: d.weightKg,
            age = p[K.age] ?: d.age,
            heightCm = p[K.height] ?: d.heightCm,
            sex = Sex.entries.firstOrNull { it.name == p[K.sex] },
            hrAddress = p[K.hrAddress]?.takeIf { it.isNotBlank() },
            hrName = p[K.hrName]?.takeIf { it.isNotBlank() },
            bikeAddress = p[K.bikeAddress]?.takeIf { it.isNotBlank() },
            bikeName = p[K.bikeName]?.takeIf { it.isNotBlank() },
            bikeMayAsk = p[K.bikeMayAsk] ?: d.bikeMayAsk,
            bikeMark = p[K.bikeMark],
            theme = p[K.theme]?.let { runCatching { ThemeMode.valueOf(it) }.getOrNull() } ?: d.theme,
            autoUpdate = p[K.autoUpdate] ?: d.autoUpdate,
            updateLater = p[K.updateLater]?.takeIf { it.isNotBlank() },
            updateLaterUntil = p[K.updateLaterUntil] ?: 0L,
            healthConnect = p[K.healthConnect] ?: d.healthConnect,
            batteryTipDismissed = p[K.batteryTip] ?: d.batteryTipDismissed,
            language = p[K.language]?.let { runCatching { AppLanguage.valueOf(it) }.getOrNull() } ?: d.language,
            intro = p[K.intro]?.let { runCatching { IntroStyle.valueOf(it) }.getOrNull() } ?: d.intro,
            onboardingDone = p[K.onboardingDone] ?: d.onboardingDone,
            tipsSeen = p[K.tipsSeen] ?: d.tipsSeen,
        )
    }

    val flow: StateFlow<AppSettings> = context.dataStore.data
        .map(::read)
        .stateIn(scope, SharingStarted.Eagerly, runBlocking { read(context.dataStore.data.first()) })

    val current: AppSettings get() = flow.value

    private suspend fun edit(block: (MutablePreferences) -> Unit) {
        context.dataStore.edit { block(it) }
    }

    suspend fun setVoiceEnabled(v: Boolean) = edit { it[K.voiceEnabled] = v }
    /**
     * [v] speaks in every activity. The pitch setting stays: it is the user's, on top of whichever
     * voice they pick.
     */
    suspend fun setVoice(v: VoicePreset) = edit { p ->
        p[K.voice] = v.name
        ActivityType.entries.forEach { p.remove(K.voice(it)) }
    }
    /** [v] speaks in [t] only. Whoever picks a voice for breathing or for the poses wants to hear it there. */
    suspend fun setVoice(t: ActivityType, v: VoicePreset) = edit { p ->
        p[K.voice(t)] = v.name
        if (t == ActivityType.BREATH) p[K.breathCue] = BreathCue.VOICE.name
        if (t == ActivityType.BIO && p[K.bioGuide] == BioGuide.TONES.name) p[K.bioGuide] = BioGuide.FULL.name
    }
    suspend fun setSpeechRate(v: Float) = edit { it[K.speechRate] = v }
    suspend fun setPitchAdjust(v: Float) = edit { it[K.pitchAdjust] = v }
    suspend fun setTtsEngine(v: String?) = edit { it[K.ttsEngine] = v.orEmpty() }
    suspend fun setSpeech(v: SpeechContent) = edit {
        it[K.sayTotal] = v.total; it[K.saySplit] = v.split; it[K.sayPace] = v.pace; it[K.sayDistance] = v.distance
        it[K.sayHr] = v.heartRate; it[K.saySteps] = v.steps; it[K.sayJumps] = v.jumps
    }
    suspend fun setCountdown(v: Int) = edit { it[K.countdown] = v }
    suspend fun setChimes(v: Boolean) = edit { it[K.chimes] = v }
    suspend fun setChimeVolume(v: Float) = edit { it[K.chimeVolume] = v }
    suspend fun setMelody(v: Melody) = edit { it[K.melody] = v.name }
    suspend fun setVibrate(v: Boolean) = edit { it[K.vibrate] = v }
    suspend fun setAutoPause(v: Boolean) = edit { it[K.autoPause] = v }
    suspend fun setAutoPauseBike(v: Boolean) = edit { it[K.autoPauseBike] = v }
    suspend fun setKeepScreenOn(v: Boolean) = edit { it[K.keepScreenOn] = v }
    suspend fun setJumpCounter(v: Boolean) = edit { it[K.jumpCounter] = v }
    suspend fun setJumpSensitivity(v: Int) = edit { it[K.jumpSensitivity] = v }
    suspend fun setPaceTolerance(v: Int) = edit { it[K.paceTolerance] = v }
    suspend fun setLastActivity(v: ActivityType) = edit { it[K.lastActivity] = v.name }
    suspend fun setAnnounce(t: ActivityType, v: AnnounceSettings) = edit {
        it[K.time(t)] = v.timeEverySec; it[K.distance(t)] = v.distanceEveryM; it[K.jumps(t)] = v.jumpsEvery
        it[K.pace(t)] = v.targetPaceSec
    }
    suspend fun setIntervalsOn(t: ActivityType, v: Boolean) = edit { it[K.intervals(t)] = v }
    suspend fun setProgram(t: ActivityType, id: String) = edit { it[K.program(t)] = id }
    suspend fun setCustom(p: IntervalProgram) = edit {
        it[K.customWork] = p.workSec; it[K.customRest] = p.restSec; it[K.customRounds] = p.rounds
        it[K.customWarmup] = p.warmupSec; it[K.customCooldown] = p.cooldownSec
    }
    suspend fun setBreathTechnique(v: BreathTechnique) = edit { it[K.breathTechnique] = v.name }
    suspend fun setBreathCue(v: BreathCue) = edit { it[K.breathCue] = v.name }
    /** Keeps [p] as the settings of its technique. */
    suspend fun setBreath(p: BreathPattern) = edit {
        when (p.technique) {
            BreathTechnique.RELAX -> { it[K.relaxCycles] = p.cycles; it[K.relaxCleanse] = p.cleanseSec }
            BreathTechnique.BOX -> { it[K.boxSide] = p.inhaleSec; it[K.boxCycles] = p.cycles }
            BreathTechnique.DRAIN -> { it[K.drainIn] = p.inhaleSec; it[K.drainHold] = p.holdInSec; it[K.drainOut] = p.exhaleSec; it[K.drainCycles] = p.cycles }
            BreathTechnique.OWN -> {
                it[K.ownIn] = p.inhaleSec; it[K.ownHoldIn] = p.holdInSec; it[K.ownOut] = p.exhaleSec
                it[K.ownHoldOut] = p.holdOutSec; it[K.ownCycles] = p.cycles
            }
        }
    }
    suspend fun setBioSeries(v: BioSeries) = edit { it[K.bioSeries] = v.name }
    suspend fun setBioGuide(v: BioGuide) = edit { it[K.bioGuide] = v.name }
    suspend fun setBioReady(v: Int) = edit { it[K.bioReady] = v.coerceIn(READY_SEC) }
    suspend fun setBioHold(pose: Pose, sec: Int) = edit { it[K.hold(pose)] = sec.coerceIn(Pose.MIN_SEC, Pose.MAX_SEC) }
    suspend fun setBioRounds(series: BioSeries, rounds: Int) = edit { it[K.rounds(series)] = rounds.coerceIn(1, BioSession.MAX_ROUNDS) }
    /** The poses of the user's own series; the last one can't be taken out. */
    suspend fun setBioOwn(poses: Set<Pose>) = edit { p -> if (poses.isNotEmpty()) p[K.bioOwn] = poses.map { it.key }.toSet() }
    suspend fun setBody(b: Body) = edit {
        it[K.weight] = b.weightKg; it[K.age] = b.age; it[K.height] = b.heightCm
        if (b.sex == null) it.remove(K.sex) else it[K.sex] = b.sex.name
    }
    suspend fun setHrDevice(address: String?, name: String?) = edit { it[K.hrAddress] = address.orEmpty(); it[K.hrName] = name.orEmpty() }
    suspend fun setBike(address: String?, name: String?) = edit {
        it[K.bikeAddress] = address.orEmpty()
        it[K.bikeName] = name.orEmpty()
        if (address == null) it.remove(K.bikeMayAsk)
    }
    suspend fun setBikeMayAsk(v: Boolean) = edit { it[K.bikeMayAsk] = v }
    suspend fun setBikeMark(v: String?) = edit { if (v == null) it.remove(K.bikeMark) else it[K.bikeMark] = v }
    suspend fun setTheme(v: ThemeMode) = edit { it[K.theme] = v.name }
    suspend fun setAutoUpdate(v: Boolean) = edit { it[K.autoUpdate] = v }
    suspend fun setUpdateLater(version: String?, until: Long) = edit { it[K.updateLater] = version.orEmpty(); it[K.updateLaterUntil] = until }
    suspend fun setHealthConnect(v: Boolean) = edit { it[K.healthConnect] = v }
    suspend fun dismissBatteryTip() = edit { it[K.batteryTip] = true }
    /** The phone has slept during a workout: the tip is worth reading again. */
    suspend fun showBatteryTip() = edit { it[K.batteryTip] = false }
    suspend fun setLanguage(v: AppLanguage) = edit { it[K.language] = v.name }
    suspend fun setIntro(v: IntroStyle) = edit { it[K.intro] = v.name }
    suspend fun setOnboardingDone(v: Boolean) = edit { it[K.onboardingDone] = v; if (!v) it[K.tipsSeen] = emptySet() }
    suspend fun markTipSeen(id: String) = edit { it[K.tipsSeen] = (it[K.tipsSeen] ?: emptySet()) + id }
    suspend fun resetAll() = edit { it.clear() }
}
