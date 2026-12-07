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
import bg.evolution.ritam.core.IntervalProgram
import bg.evolution.ritam.core.SpeechContent
import bg.evolution.ritam.core.ThemeMode
import bg.evolution.ritam.core.VoicePreset
import bg.evolution.ritam.core.AppLanguage
import bg.evolution.ritam.core.IntroStyle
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
    val voice: VoicePreset = VoicePreset.MARIA,
    val speechRate: Float = 1.0f,
    /** Extra pitch on top of the voice's own (1.0 = none). */
    val pitchAdjust: Float = 1.0f,
    val ttsEngine: String? = null,
    val ttsVoice: String? = null,
    val speech: SpeechContent = SpeechContent(),
    // Workout
    val countdownSec: Int = 3,
    val chimes: Boolean = true,
    val vibrate: Boolean = true,
    val autoPause: Boolean = false,
    val keepScreenOn: Boolean = false,
    val jumpCounter: Boolean = true,
    val jumpSensitivity: Int = 1,
    /** How far from the target pace still counts as "on target", in seconds per km. */
    val paceToleranceSec: Int = 10,
    // Per activity
    val lastActivity: ActivityType = ActivityType.RUN,
    val announce: Map<ActivityType, AnnounceSettings> = ActivityType.entries.associateWith { AnnounceSettings.defaultFor(it) },
    val intervalsOn: Map<ActivityType, Boolean> = ActivityType.entries.associateWith { it == ActivityType.ROPE },
    val programId: Map<ActivityType, String> = ActivityType.entries.associateWith { if (it.usesGps) "run-2-1" else "rope-1-30" },
    val custom: IntervalProgram = IntervalProgram.custom(workSec = 45, restSec = 15, rounds = 10),
    // Profile
    val weightKg: Int = 0,
    val age: Int = 0,
    // Heart-rate sensor or watch over Bluetooth
    val hrAddress: String? = null,
    val hrName: String? = null,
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
    fun announceFor(type: ActivityType) = announce[type] ?: AnnounceSettings.defaultFor(type)

    /** The interval program for [type], or null when that activity runs as a plain stopwatch. */
    fun programFor(type: ActivityType): IntervalProgram? {
        if (intervalsOn[type] != true) return null
        val id = programId[type]
        return if (id == IntervalProgram.CUSTOM_ID) custom else IntervalProgram.PRESETS.firstOrNull { it.id == id } ?: custom
    }

    val maxHeartRate: Int get() = if (age in 10..100) 220 - age else 190
}

class SettingsRepository(private val context: Context, scope: CoroutineScope) {
    private object K {
        val voiceEnabled = booleanPreferencesKey("voice_enabled")
        /** Before 1.3 there were only two voices: "FEMALE" and "MALE". */
        val voiceGender = stringPreferencesKey("voice_gender")
        val voice = stringPreferencesKey("voice")
        val language = stringPreferencesKey("language")
        val intro = stringPreferencesKey("intro")
        val onboardingDone = booleanPreferencesKey("onboarding_done")
        val tipsSeen = stringSetPreferencesKey("tips_seen")
        val speechRate = floatPreferencesKey("speech_rate")
        val pitchAdjust = floatPreferencesKey("pitch_adjust")
        val ttsEngine = stringPreferencesKey("tts_engine")
        val ttsVoice = stringPreferencesKey("tts_voice")
        val sayTotal = booleanPreferencesKey("say_total")
        val saySplit = booleanPreferencesKey("say_split")
        val sayPace = booleanPreferencesKey("say_pace")
        val sayDistance = booleanPreferencesKey("say_distance")
        val sayHr = booleanPreferencesKey("say_hr")
        val saySteps = booleanPreferencesKey("say_steps")
        val sayJumps = booleanPreferencesKey("say_jumps")
        val countdown = intPreferencesKey("countdown")
        val chimes = booleanPreferencesKey("chimes")
        val vibrate = booleanPreferencesKey("vibrate")
        val autoPause = booleanPreferencesKey("auto_pause")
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
        val weight = intPreferencesKey("weight")
        val age = intPreferencesKey("age")
        val hrAddress = stringPreferencesKey("hr_address")
        val hrName = stringPreferencesKey("hr_name")
        val theme = stringPreferencesKey("theme")
        val autoUpdate = booleanPreferencesKey("auto_update")
        val updateLater = stringPreferencesKey("update_later")
        val updateLaterUntil = longPreferencesKey("update_later_until")
        val healthConnect = booleanPreferencesKey("health_connect")
        val batteryTip = booleanPreferencesKey("battery_tip_dismissed")
        fun time(t: ActivityType) = intPreferencesKey("announce_time_${t.name}")
        fun distance(t: ActivityType) = intPreferencesKey("announce_distance_${t.name}")
        fun jumps(t: ActivityType) = intPreferencesKey("announce_jumps_${t.name}")
        fun pace(t: ActivityType) = intPreferencesKey("target_pace_${t.name}")
        fun intervals(t: ActivityType) = booleanPreferencesKey("intervals_${t.name}")
        fun program(t: ActivityType) = stringPreferencesKey("program_${t.name}")
    }

    companion object {
        /** The stored voice; before there were four voices, only "MALE" or "FEMALE" was stored. */
        internal fun voiceOf(stored: String?, legacyGender: String?): VoicePreset =
            stored?.let { runCatching { VoicePreset.valueOf(it) }.getOrNull() }
                ?: if (legacyGender == "MALE") VoicePreset.PETAR else AppSettings().voice
    }

    private fun read(p: Preferences): AppSettings {
        val d = AppSettings()
        return AppSettings(
            voiceEnabled = p[K.voiceEnabled] ?: d.voiceEnabled,
            voice = voiceOf(p[K.voice], p[K.voiceGender]),
            speechRate = p[K.speechRate] ?: d.speechRate,
            pitchAdjust = p[K.pitchAdjust] ?: d.pitchAdjust,
            ttsEngine = p[K.ttsEngine]?.takeIf { it.isNotBlank() },
            ttsVoice = p[K.ttsVoice]?.takeIf { it.isNotBlank() },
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
            vibrate = p[K.vibrate] ?: d.vibrate,
            autoPause = p[K.autoPause] ?: d.autoPause,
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
            weightKg = p[K.weight] ?: d.weightKg,
            age = p[K.age] ?: d.age,
            hrAddress = p[K.hrAddress]?.takeIf { it.isNotBlank() },
            hrName = p[K.hrName]?.takeIf { it.isNotBlank() },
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
    /** The pitch setting stays: it is the user's, on top of whichever voice they pick. */
    suspend fun setVoice(v: VoicePreset) = edit { it[K.voice] = v.name }
    suspend fun setSpeechRate(v: Float) = edit { it[K.speechRate] = v }
    suspend fun setPitchAdjust(v: Float) = edit { it[K.pitchAdjust] = v }
    suspend fun setTtsEngine(v: String?) = edit { it[K.ttsEngine] = v.orEmpty(); it[K.ttsVoice] = "" }
    suspend fun setTtsVoice(v: String?) = edit { it[K.ttsVoice] = v.orEmpty() }
    suspend fun setSpeech(v: SpeechContent) = edit {
        it[K.sayTotal] = v.total; it[K.saySplit] = v.split; it[K.sayPace] = v.pace; it[K.sayDistance] = v.distance
        it[K.sayHr] = v.heartRate; it[K.saySteps] = v.steps; it[K.sayJumps] = v.jumps
    }
    suspend fun setCountdown(v: Int) = edit { it[K.countdown] = v }
    suspend fun setChimes(v: Boolean) = edit { it[K.chimes] = v }
    suspend fun setVibrate(v: Boolean) = edit { it[K.vibrate] = v }
    suspend fun setAutoPause(v: Boolean) = edit { it[K.autoPause] = v }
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
    suspend fun setProfile(weightKg: Int, age: Int) = edit { it[K.weight] = weightKg; it[K.age] = age }
    suspend fun setHrDevice(address: String?, name: String?) = edit { it[K.hrAddress] = address.orEmpty(); it[K.hrName] = name.orEmpty() }
    suspend fun setTheme(v: ThemeMode) = edit { it[K.theme] = v.name }
    suspend fun setAutoUpdate(v: Boolean) = edit { it[K.autoUpdate] = v }
    suspend fun setUpdateLater(version: String?, until: Long) = edit { it[K.updateLater] = version.orEmpty(); it[K.updateLaterUntil] = until }
    suspend fun setHealthConnect(v: Boolean) = edit { it[K.healthConnect] = v }
    suspend fun dismissBatteryTip() = edit { it[K.batteryTip] = true }
    suspend fun setLanguage(v: AppLanguage) = edit { it[K.language] = v.name }
    suspend fun setIntro(v: IntroStyle) = edit { it[K.intro] = v.name }
    suspend fun setOnboardingDone(v: Boolean) = edit { it[K.onboardingDone] = v; if (!v) it[K.tipsSeen] = emptySet() }
    suspend fun markTipSeen(id: String) = edit { it[K.tipsSeen] = (it[K.tipsSeen] ?: emptySet()) + id }
    suspend fun resetAll() = edit { it.clear() }
}
