package bg.evolution.ritam.core

/** Grammatical gender of the noun a numeral agrees with ("един километър", "една минута"). */
enum class Gender { MASCULINE, FEMININE, NEUTER }

/** A countable noun with its singular and its count form after numerals ("два километра"). */
enum class Noun(val gender: Gender, val one: String, val many: String) {
    HOUR(Gender.MASCULINE, "час", "часа"),
    MINUTE(Gender.FEMININE, "минута", "минути"),
    SECOND(Gender.FEMININE, "секунда", "секунди"),
    KILOMETER(Gender.MASCULINE, "километър", "километра"),
    METER(Gender.MASCULINE, "метър", "метра"),
    STEP(Gender.FEMININE, "крачка", "крачки"),
    JUMP(Gender.MASCULINE, "скок", "скока"),
    ROUND(Gender.MASCULINE, "кръг", "кръга"),
    CYCLE(Gender.MASCULINE, "цикъл", "цикъла"),
    LAP(Gender.FEMININE, "обиколка", "обиколки"),
    KCAL(Gender.FEMININE, "килокалория", "килокалории"),
    WATT(Gender.MASCULINE, "ват", "вата"),
    PERCENT(Gender.MASCULINE, "процент", "процента"),
}

/**
 * Bulgarian numbers written out in words, so that the speech engine always says them with the
 * right gender ("една минута", "два километра", "двадесет и една секунди") instead of guessing
 * from digits.
 */
object BgNumbers {
    private val teens = arrayOf(
        "десет", "единадесет", "дванадесет", "тринадесет", "четиринадесет",
        "петнадесет", "шестнадесет", "седемнадесет", "осемнадесет", "деветнадесет",
    )
    private val tens = arrayOf(
        "", "", "двадесет", "тридесет", "четиридесет", "петдесет",
        "шестдесет", "седемдесет", "осемдесет", "деветдесет",
    )
    private val hundreds = arrayOf(
        "", "сто", "двеста", "триста", "четиристотин", "петстотин",
        "шестстотин", "седемстотин", "осемстотин", "деветстотин",
    )
    private val ordinalUnits = arrayOf(
        "", "първи", "втори", "трети", "четвърти", "пети", "шести", "седми", "осми", "девети",
    )

    private fun unit(n: Int, gender: Gender): String = when (n) {
        1 -> when (gender) {
            Gender.MASCULINE -> "един"
            Gender.FEMININE -> "една"
            Gender.NEUTER -> "едно"
        }
        2 -> if (gender == Gender.MASCULINE) "два" else "две"
        3 -> "три"
        4 -> "четири"
        5 -> "пет"
        6 -> "шест"
        7 -> "седем"
        8 -> "осем"
        9 -> "девет"
        else -> error("not a unit: $n")
    }

    /** The words of 1..999, as separate parts; "и" goes before the last part of the whole number. */
    private fun parts(n: Int, gender: Gender): List<String> {
        val out = ArrayList<String>(3)
        val h = n / 100
        val tu = n % 100
        if (h > 0) out += hundreds[h]
        when {
            tu == 0 -> Unit
            tu < 10 -> out += unit(tu, gender)
            tu < 20 -> out += teens[tu - 10]
            else -> {
                out += tens[tu / 10]
                if (tu % 10 != 0) out += unit(tu % 10, gender)
            }
        }
        return out
    }

    private fun joinWithAnd(parts: List<String>): String = when (parts.size) {
        0 -> ""
        1 -> parts[0]
        else -> parts.dropLast(1).joinToString(" ") + " и " + parts.last()
    }

    /** 0..999 999 in words, agreeing with [gender]: words(21, FEMININE) = "двадесет и една". */
    fun words(n: Int, gender: Gender = Gender.NEUTER): String {
        require(n >= 0) { "negative: $n" }
        if (n == 0) return "нула"
        if (n >= 1_000_000) return n.toString()
        val thousands = n / 1000
        val rest = n % 1000
        val all = ArrayList<String>(4)
        when {
            thousands == 1 -> all += "хиляда"
            thousands > 1 -> all += joinWithAnd(parts(thousands, Gender.FEMININE)) + " хиляди"
        }
        all += parts(rest, gender)
        return joinWithAnd(all)
    }

    /** "една минута", "два километра", "нула секунди". */
    fun count(n: Int, noun: Noun): String = words(n, noun.gender) + " " + if (n == 1) noun.one else noun.many

    /** Masculine ordinal 1..99 ("първи", "двадесет и трети"); larger numbers stay as digits. */
    fun ordinal(n: Int, gender: Gender = Gender.MASCULINE): String {
        val masc = when {
            n <= 0 || n >= 100 -> return n.toString()
            n < 10 -> ordinalUnits[n]
            n < 20 -> teens[n - 10] + "и"
            n % 10 == 0 -> tens[n / 10] + "и"
            else -> tens[n / 10] + " и " + ordinalUnits[n % 10]
        }
        return when (gender) {
            Gender.MASCULINE -> masc
            Gender.FEMININE -> masc.dropLast(1) + "а"
            Gender.NEUTER -> masc.dropLast(1) + "о"
        }
    }
}

fun String.capitalizeFirst(): String = if (isEmpty()) this else this[0].uppercaseChar() + substring(1)
