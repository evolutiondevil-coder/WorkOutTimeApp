package bg.evolution.ritam.voice.piper

import bg.evolution.ritam.core.BgNumbers
import bg.evolution.ritam.core.Gender
import org.json.JSONObject
import java.text.Normalizer
import java.util.Locale

/**
 * Reads Bulgarian sentences the way the Dimitar voice was trained to hear them: as espeak-ng
 * phonemes, turned into the voice's phoneme ids.
 *
 * espeak-ng itself is not in the app. Everything the coach says is built from a few hundred
 * words, so tools/voice/build_lexicon.py reads each of them with espeak-ng once and stores the
 * result in assets/voice/dimitar-lexicon.tsv. Sentences are then put together from the table:
 *
 * - "на", "с" and "за" are said together with the word after them ("за пет" → "zˈapet");
 * - a word ending in an "i" sound runs into a stressed vowel after it with a glide (ʲ);
 * - a comma, colon or semicolon ends a clause, and ". ! ?" a sentence.
 *
 * The test data built with espeak-ng checks that this reads the coach's sentences exactly as
 * espeak-ng does.
 */
class PiperText(
    private val lexicon: Map<String, String>,
    private val idMap: Map<String, IntArray>,
    clusters: List<String>,
) {
    private val clusters = clusters.sortedByDescending { it.length }
    private val pad = idMap.getValue(PAD)
    private val bos = idMap.getValue(BOS)
    private val eos = idMap.getValue(EOS)

    /** Words the table does not have, read by the spelling rules instead (should stay empty). */
    val unknown = LinkedHashSet<String>()

    /** Each sentence of [text] in phonemes, e.g. "ˈednɐ minˈutɐ." */
    fun phonemes(text: String): List<String> {
        val spelled = DIGITS.replace(text) { m -> m.value.toIntOrNull()?.let { BgNumbers.words(it, Gender.MASCULINE) } ?: m.value }
        val sentences = ArrayList<String>()
        val cur = StringBuilder()
        for ((clause, end) in clauses(spelled)) {
            val lower = clause.lowercase(BG)
            val words: List<String> = lexicon[lower]?.let { listOf(it) } ?: units(lower.split(' ').filter { it.isNotEmpty() }).map { read(it) }
            val phs = words.toMutableList()
            for (i in 0 until phs.size - 1) {
                if (GLIDE_END.containsMatchIn(phs[i]) && startsStressedVowel(phs[i + 1])) phs[i] = phs[i] + "ʲ"
            }
            cur.append(phs.joinToString(" ")).append(end)
            if (end == "," || end == ":" || end == ";") cur.append(' ')
            if (end == "." || end == "!" || end == "?" || end.isEmpty()) {
                if (cur.isNotBlank()) sentences += cur.toString()
                cur.setLength(0)
            }
        }
        if (cur.isNotBlank()) sentences += cur.toString()
        return sentences
    }

    /** The voice's input for one sentence of phonemes, as Piper builds it. */
    fun ids(sentence: String): LongArray {
        val out = ArrayList<Int>(sentence.length * 2 + 4)
        bos.forEach { out += it }
        pad.forEach { out += it }
        for (p in split(sentence)) {
            val id = idMap[p] ?: continue
            id.forEach { out += it }
            pad.forEach { out += it }
        }
        eos.forEach { out += it }
        return LongArray(out.size) { out[it].toLong() }
    }

    /** Phonemes one by one: accents apart (NFD), known vowel pairs together. */
    internal fun split(sentence: String): List<String> {
        val nfd = Normalizer.normalize(sentence, Normalizer.Form.NFD)
        val cps = ArrayList<String>()
        var i = 0
        while (i < nfd.length) {
            val cp = nfd.codePointAt(i)
            cps += String(Character.toChars(cp))
            i += Character.charCount(cp)
        }
        if (clusters.isEmpty()) return cps
        val out = ArrayList<String>(cps.size)
        var k = 0
        while (k < cps.size) {
            val joined = clusters.firstOrNull { c ->
                var len = 0
                var n = 0
                while (len < c.length && k + n < cps.size && c.startsWith(cps[k + n], len)) { len += cps[k + n].length; n++ }
                len == c.length && n > 1
            }
            if (joined != null) {
                out += joined
                var len = 0
                while (len < joined.length) { len += cps[k].length; k++ }
            } else {
                out += cps[k]; k++
            }
        }
        return out
    }

    private fun read(unit: String): String = lexicon[unit] ?: run {
        val parts = unit.split(' ')
        if (parts.size == 2 && parts[0] in CLITICS) {
            // A clitic before a word the table doesn't pair it with: said together.
            return (lexicon[parts[0]] ?: spell(parts[0])) + (lexicon[parts[1]] ?: spell(parts[1]).also { unknown += parts[1] })
        }
        unknown += unit
        spell(unit)
    }

    companion object {
        private const val PAD = "_"
        private const val BOS = "^"
        private const val EOS = "$"
        private val BG = Locale.forLanguageTag("bg")
        private val DIGITS = Regex("\\d+")
        private val GLIDE_END = Regex("iː?$")
        private val CLITICS = setOf("на", "с", "за")
        private const val VOWELS = "aeiouɐəɛɔɤ"
        private const val STRESS = "ˈˌ"

        private fun startsStressedVowel(p: String) = p.length > 1 && p[0] in STRESS && p[1] in VOWELS

        /** Splits at punctuation: (clause, the mark that ends it or ""). */
        internal fun clauses(text: String): List<Pair<String, String>> {
            val out = ArrayList<Pair<String, String>>()
            val cur = StringBuilder()
            for (ch in text) {
                if (ch in ".,!?:;") {
                    out += cur.toString().trim() to ch.toString()
                    cur.setLength(0)
                } else {
                    cur.append(ch)
                }
            }
            if (cur.isNotBlank()) out += cur.toString().trim() to ""
            return out
        }

        /** A clitic and the word after it make one unit. */
        private fun units(words: List<String>): List<String> {
            val out = ArrayList<String>(words.size)
            var i = 0
            while (i < words.size) {
                if (words[i] in CLITICS && i + 1 < words.size) {
                    out += words[i] + " " + words[i + 1]; i += 2
                } else {
                    out += words[i]; i++
                }
            }
            return out
        }

        /** A word outside the table, read letter by letter (no stress). */
        internal fun spell(word: String): String = buildString {
            for ((i, ch) in word.withIndex()) {
                val next = word.getOrNull(i + 1)
                append(
                    when (ch) {
                        'а' -> "a"; 'б' -> "b"; 'в' -> "v"; 'г' -> "ɡ"; 'д' -> "d"; 'е' -> "e"; 'ж' -> "ʒ"; 'з' -> "z"
                        'и' -> "i"; 'й' -> "j"; 'к' -> "k"
                        'л' -> if (next != null && next in "еиьюя") "l" else "ɫ"
                        'м' -> "m"; 'н' -> "n"; 'о' -> "o"; 'п' -> "p"; 'р' -> "r"; 'с' -> "s"; 'т' -> "t"; 'у' -> "u"
                        'ф' -> "f"; 'х' -> "x"; 'ц' -> "ts"; 'ч' -> "tʃ"; 'ш' -> "ʃ"; 'щ' -> "ʃt"; 'ъ' -> "ə"; 'ь' -> "ʲ"
                        'ю' -> "ju"; 'я' -> "ja"; '-' -> ""
                        else -> if (ch.isLetter()) ch.lowercase() else ""
                    },
                )
            }
        }

        /** Reads the table (word TAB phonemes) and the voice's config (its .onnx.json). */
        fun load(lexiconTsv: String, configJson: String): PiperText {
            val lexicon = HashMap<String, String>()
            for (line in lexiconTsv.lineSequence()) {
                if (line.isBlank() || line.startsWith("#")) continue
                val tab = line.indexOf('\t')
                if (tab > 0) lexicon[line.substring(0, tab)] = line.substring(tab + 1)
            }
            val config = JSONObject(configJson)
            val map = config.getJSONObject("phoneme_id_map")
            val ids = HashMap<String, IntArray>()
            for (key in map.keys()) {
                val arr = map.getJSONArray(key)
                ids[key] = IntArray(arr.length()) { arr.getInt(it) }
            }
            val clusters = ArrayList<String>()
            config.optJSONArray("vowel_clusters")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val c = arr.getJSONArray(i)
                    clusters += (0 until c.length()).joinToString("") { c.getString(it) }
                }
            }
            return PiperText(lexicon, ids, clusters)
        }
    }
}
