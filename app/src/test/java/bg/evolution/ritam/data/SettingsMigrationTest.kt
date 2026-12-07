package bg.evolution.ritam.data

import bg.evolution.ritam.core.VoicePreset
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class SettingsMigrationTest {
    @Test fun aMaleVoiceFromBeforeBecomesPetar() {
        assertThat(SettingsRepository.voiceOf(null, "MALE")).isEqualTo(VoicePreset.PETAR)
        assertThat(SettingsRepository.voiceOf(null, "FEMALE")).isEqualTo(VoicePreset.MARIA)
        assertThat(SettingsRepository.voiceOf(null, null)).isEqualTo(VoicePreset.MARIA)
    }

    @Test fun theChosenVoiceWins() {
        assertThat(SettingsRepository.voiceOf("GEORGI", "FEMALE")).isEqualTo(VoicePreset.GEORGI)
        assertThat(SettingsRepository.voiceOf("ELENA", "MALE")).isEqualTo(VoicePreset.ELENA)
        assertThat(SettingsRepository.voiceOf("SOMEONE", "MALE")).isEqualTo(VoicePreset.PETAR)
    }
}
