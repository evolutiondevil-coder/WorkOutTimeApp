package bg.evolution.ritam.voice.piper

import bg.evolution.ritam.core.I18n
import bg.evolution.ritam.core.Lang
import bg.evolution.ritam.voice.VoiceCorpusTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/** Dimitar must hear the coach's sentences exactly as espeak-ng would read them to him. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class PiperTextTest {
    private val text = PiperText.load(
        File("src/main/assets/voice/dimitar-lexicon.tsv").readText(),
        File("src/main/assets/voice/dimitar.onnx.json").readText(),
    )

    private fun data(name: String) = javaClass.getResource("/voice/$name")!!.readText().lines().filter { it.isNotBlank() }.map { it.split('\t') }

    @Test fun readsLikeEspeak() {
        val rows = data("dimitar-truth.tsv")
        assertTrue(rows.size > 1000)
        val wrong = rows.filter { (sentence, phonemes) -> text.phonemes(sentence).joinToString(" | ") != phonemes }
        assertEquals("first: ${wrong.firstOrNull()?.let { it[0] + " → " + text.phonemes(it[0]) + " / " + it[1] }}", 0, wrong.size)
    }

    @Test fun idsLikePiper() {
        for ((sentence, ids) in data("dimitar-ids.tsv")) {
            val mine = text.phonemes(sentence).joinToString(" | ") { s -> text.ids(s).joinToString(",") }
            assertEquals(sentence, ids, mine)
        }
    }

    @Test fun everyWordTheCoachSaysIsInTheTable() {
        I18n.lang = Lang.BG
        for (line in VoiceCorpusTest.corpus()) text.phonemes(line)
        assertEquals(emptySet<String>(), text.unknown)
    }

    @Test fun numbersAreReadAsWords() {
        assertEquals(text.phonemes("Сто и петдесет."), text.phonemes("150."))
    }

    @Test fun unknownWordsAreStillSaid() {
        val p = text.phonemes("Здравей, Ритъм!")
        assertEquals(1, p.size)
        assertTrue(p[0], p[0].contains("ritəm"))
        assertEquals(setOf("ритъм"), text.unknown)
    }
}
