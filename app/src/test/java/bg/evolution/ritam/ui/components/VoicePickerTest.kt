package bg.evolution.ritam.ui.components

import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import bg.evolution.ritam.core.I18n
import bg.evolution.ritam.core.Lang
import bg.evolution.ritam.core.VoicePreset
import bg.evolution.ritam.ui.theme.RitamTheme
import bg.evolution.ritam.voice.piper.DimitarModel
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Dimitar is asked for before the 63 MB download, and is picked like any voice once he is here. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class VoicePickerTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private var picked: VoicePreset? = null
    private var downloads = 0
    private var state by mutableStateOf<DimitarModel.State>(DimitarModel.State.Missing)

    private fun show(lang: Lang = Lang.BG) {
        I18n.lang = lang
        compose.setContent {
            RitamTheme { VoicePicker(VoicePreset.MARIA, null, { picked = it }, dimitar = state, onDownloadDimitar = { downloads++ }) }
        }
    }

    @After fun bulgarian() { I18n.lang = Lang.BG }

    @Test fun bulgarianHasDimitarInsteadOfTheReshapedMen() {
        show()
        compose.onAllNodesWithText("Димитър").assertCountEquals(1)
        compose.onAllNodesWithText("Петър").assertCountEquals(0)
        compose.onAllNodesWithText("Георги").assertCountEquals(0)
    }

    @Test fun englishKeepsItsFourVoices() {
        show(Lang.EN)
        compose.onAllNodesWithText("Dimitar").assertCountEquals(0)
        compose.onAllNodesWithText("Peter").assertCountEquals(1)
        compose.onAllNodesWithText("George").assertCountEquals(1)
    }

    @Test fun downloadIsAskedFirst() {
        show()
        compose.onNodeWithText("Димитър").performClick()
        compose.onNodeWithText("Не сега").performClick()
        assertEquals(0, downloads)
        compose.onNodeWithText("Димитър").performClick()
        compose.onNodeWithText("Изтегли").performClick()
        assertEquals(1, downloads)
        assertEquals(null, picked)
    }

    @Test fun aFailedDownloadIsTriedAgainOnTap() {
        state = DimitarModel.State.Failed(DimitarModel.Reason.NETWORK)
        show()
        compose.onNodeWithText("Не се изтегли", substring = true).assertExists()
        compose.onNodeWithText("Димитър").performClick()
        assertEquals(1, downloads)
    }

    @Test fun onceHereHeIsPicked() {
        state = DimitarModel.State.Ready
        show()
        compose.onNodeWithText("Димитър").performClick()
        assertEquals(VoicePreset.DIMITAR, picked)
        assertEquals(0, downloads)
    }
}
