package bg.evolution.ritam.core

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.util.Locale

/** The language chosen in Settings; [AUTO] follows the phone. */
enum class AppLanguage { AUTO, BG, EN }

/** A language the app is written in. */
enum class Lang(val locale: Locale, val tag: String) {
    BG(Locale.forLanguageTag("bg-BG"), "bg"),
    EN(Locale.UK, "en"),
}

/**
 * The language the app speaks right now. It is Compose state, so every screen that reads a text
 * through [tr] is redrawn when the language changes in Settings.
 */
object I18n {
    var lang: Lang by mutableStateOf(Lang.BG)

    val locale: Locale get() = lang.locale

    /** The language for a setting: Bulgarian on a Bulgarian phone, English on any other. */
    fun resolve(setting: AppLanguage, system: Locale = Locale.getDefault()): Lang = when (setting) {
        AppLanguage.BG -> Lang.BG
        AppLanguage.EN -> Lang.EN
        AppLanguage.AUTO -> if (system.language == "bg") Lang.BG else Lang.EN
    }
}

/** The text in the current language: Bulgarian first, English second, set for the screen by [typeset]. */
fun tr(bg: String, en: String): String = typeset(if (I18n.lang == Lang.EN) en else bg)

private val typesetCache = java.util.concurrent.ConcurrentHashMap<String, String>()
private val shortWord = Regex("""(?<=^|[\s\u00A0(„“])([вВсСиИаАоОуУкКя]) """)
private val numberUnit = Regex("""(\d) (?=[^\d\s—–-])""")

/**
 * Keeps words that must not end a line with the word after them: one-letter Bulgarian words
 * ("в", "с", "и", "а") and numbers with their units ("5 км", "30 с").
 */
fun typeset(text: String): String {
    if (text.length < 4 || ' ' !in text) return text
    typesetCache[text]?.let { return it }
    val out = numberUnit.replace(shortWord.replace(text, "$1\u00A0"), "$1\u00A0")
    if (typesetCache.size > 4_000) typesetCache.clear()
    typesetCache[text] = out
    return out
}

/** Like [tr], for names that are stored or compared, without the typesetting. */
fun trPlain(bg: String, en: String): String = if (I18n.lang == Lang.EN) en else bg

val isEnglish: Boolean get() = I18n.lang == Lang.EN
