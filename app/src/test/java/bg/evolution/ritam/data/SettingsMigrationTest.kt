package bg.evolution.ritam.data

import bg.evolution.ritam.core.Lang
import bg.evolution.ritam.core.VoicePreset
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class SettingsMigrationTest {
    @Test fun aVoiceFromBeforeBecomesOneOfTheNewOnes() {
        assertThat(SettingsRepository.voiceOf(null, "MALE")).isEqualTo(VoicePreset.KALOYAN)
        assertThat(SettingsRepository.voiceOf(null, "FEMALE")).isEqualTo(VoicePreset.IVA)
        assertThat(SettingsRepository.voiceOf(null, null)).isEqualTo(VoicePreset.IVA)
        // The man who used to be downloaded.
        assertThat(SettingsRepository.voiceOf("DIMITAR", null)).isEqualTo(VoicePreset.KALOYAN)
    }

    /** Whoever had a voice of the phone's engine hears the recorded voice most like it. */
    @Test fun theOldBulgarianVoicesHaveSuccessors() {
        fun now(stored: String) = SettingsRepository.voiceOf(stored, null).inLang(Lang.BG)
        assertThat(now("MARIA")).isEqualTo(VoicePreset.IVA)
        assertThat(now("ELENA")).isEqualTo(VoicePreset.RAYA)
        assertThat(now("GEORGI")).isEqualTo(VoicePreset.BORIS)
        // In English nothing changes.
        assertThat(SettingsRepository.voiceOf("ELENA", null).inLang(Lang.EN)).isEqualTo(VoicePreset.ELENA)
    }

    @Test fun everyVoiceHasOneInTheOtherLanguage() {
        for (v in VoicePreset.entries) for (lang in Lang.entries) {
            val there = v.inLang(lang)
            assertThat(there.lang).isEqualTo(lang)
            assertThat(there.male).isEqualTo(v.male)
            assertThat(there.recordings != null).isEqualTo(lang == Lang.BG)
            assertThat(VoicePreset.choices(lang)).contains(there)
        }
    }

    @Test fun theChosenVoiceWins() {
        assertThat(SettingsRepository.voiceOf("GEORGI", "FEMALE")).isEqualTo(VoicePreset.GEORGI)
        assertThat(SettingsRepository.voiceOf("ELENA", "MALE")).isEqualTo(VoicePreset.ELENA)
        assertThat(SettingsRepository.voiceOf("SOMEONE", "MALE")).isEqualTo(VoicePreset.KALOYAN)
    }
}
