package bg.evolution.ritam.ui.components

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import bg.evolution.ritam.core.I18n
import bg.evolution.ritam.core.Lang
import bg.evolution.ritam.core.VoicePreset
import bg.evolution.ritam.ui.theme.RitamTheme
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Six recorded voices in Bulgarian, four of the phone's in English. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class VoicePickerTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private var picked: VoicePreset? = null

    private fun show(lang: Lang = Lang.BG) {
        I18n.lang = lang
        compose.setContent { RitamTheme { VoicePicker(VoicePreset.IVA, null, { picked = it }) } }
    }

    @After fun bulgarian() { I18n.lang = Lang.BG }

    @Test fun bulgarianHasThreeWomenAndThreeMen() {
        show()
        for (name in listOf("Ива", "Виктория", "Рая", "Борис", "Калоян", "Мартин")) compose.onAllNodesWithText(name).assertCountEquals(1)
        for (name in listOf("Мария", "Елена", "Димитър", "Петър", "Георги")) compose.onAllNodesWithText(name).assertCountEquals(0)
    }

    @Test fun englishKeepsItsFourVoices() {
        show(Lang.EN)
        for (name in listOf("Maria", "Elena", "Peter", "George")) compose.onAllNodesWithText(name).assertCountEquals(1)
        compose.onAllNodesWithText("Iva").assertCountEquals(0)
    }

    @Test fun aTapPicksTheVoice() {
        show()
        compose.onNodeWithText("Борис").performClick()
        assertEquals(VoicePreset.BORIS, picked)
    }
}
