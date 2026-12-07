package bg.evolution.ritam.core

import com.google.common.truth.Truth.assertThat
import org.junit.After
import org.junit.Test
import java.util.Locale

class I18nTest {
    @After fun reset() { I18n.lang = Lang.BG }

    @Test fun shortWordsStayWithTheNextWord() {
        assertThat(typeset("Тичаш в парка и слушаш гласа")).isEqualTo("Тичаш в парка и слушаш гласа")
        assertThat(typeset("С гласа е по-лесно")).isEqualTo("С гласа е по-лесно")
        assertThat(typeset("Бягане (с GPS)")).isEqualTo("Бягане (с GPS)")
    }

    @Test fun numbersStayWithTheirUnits() {
        assertThat(typeset("Всеки 5 км и 30 с")).isEqualTo("Всеки 5 км и 30 с")
        assertThat(typeset("Every 2 minutes")).isEqualTo("Every 2 minutes")
        // A dash after a number is not a unit.
        assertThat(typeset("от 3 – 5 пъти")).isEqualTo("от 3 – 5 пъти")
    }

    @Test fun longWordsAreLeftAlone() {
        assertThat(typeset("Темпо на километър")).isEqualTo("Темпо на километър")
        assertThat(typeset("Go")).isEqualTo("Go")
    }

    @Test fun trFollowsTheLanguage() {
        I18n.lang = Lang.BG
        assertThat(tr("Пауза", "Pause")).isEqualTo("Пауза")
        assertThat(isEnglish).isFalse()
        I18n.lang = Lang.EN
        assertThat(tr("Пауза", "Pause")).isEqualTo("Pause")
        assertThat(trPlain("Моя програма", "My program")).isEqualTo("My program")
        assertThat(isEnglish).isTrue()
    }

    @Test fun autoFollowsThePhone() {
        assertThat(I18n.resolve(AppLanguage.AUTO, Locale.forLanguageTag("bg-BG"))).isEqualTo(Lang.BG)
        assertThat(I18n.resolve(AppLanguage.AUTO, Locale.GERMANY)).isEqualTo(Lang.EN)
        assertThat(I18n.resolve(AppLanguage.BG, Locale.US)).isEqualTo(Lang.BG)
        assertThat(I18n.resolve(AppLanguage.EN, Locale.forLanguageTag("bg"))).isEqualTo(Lang.EN)
    }

    @Test fun phrasesFollowTheLanguage() {
        I18n.lang = Lang.EN
        assertThat(Phrases).isSameInstanceAs(EnPhrases)
        I18n.lang = Lang.BG
        assertThat(Phrases).isSameInstanceAs(BgPhrases)
    }

    @Test fun storedProgramNamesShowInEitherLanguage() {
        I18n.lang = Lang.BG
        val bgName = IntervalProgram.custom(20, 10, 8).name
        I18n.lang = Lang.EN
        assertThat(IntervalProgram.displayName(bgName)).isEqualTo("My program")
        I18n.lang = Lang.BG
        assertThat(IntervalProgram.displayName("My program")).isEqualTo(bgName)
        assertThat(IntervalProgram.displayName("Моят сплит")).isEqualTo("Моят сплит")
    }
}
