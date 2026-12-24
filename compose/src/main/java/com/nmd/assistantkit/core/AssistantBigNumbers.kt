package com.nmd.assistantkit.core

/**
 * Numbers in words beyond ninety-nine: "zweihundertfünfzig", "two hundred and fifty", "dwieście pięćdziesiąt",
 * "tisíc pět set". Only for sums - minutes and pieces are counted by [AssistantNumbers].
 */
internal object AssistantBigNumbers {

    /** What [said], in the spelling of [AssistantDates.normalize], counts - or `null`. */
    fun of(said: String, language: String): Int? {
        val plain = said.trim()
        if (plain in NOTHING) return 0
        AssistantNumbers.of(plain)?.takeIf { plain.any(Char::isLetter) }?.let { return it }
        val words = if (language == "de") split(plain) else plain.split(SPACES)
        var sum = 0
        var part = 0
        var isAny = false
        var at = 0
        while (at < words.size) {
            val word = words[at]
            when {
                word in AND && isAny && at < words.lastIndex -> Unit
                word in THOUSANDS -> { sum += maxOf(part, 1) * THOUSAND; part = 0 }
                word in HUNDREDS -> part = maxOf(part, 1) * HUNDRED
                word in WHOLE_HUNDREDS -> part += WHOLE_HUNDREDS.getValue(word)
                word in ONE && words.getOrNull(at + 1).let { it in HUNDREDS || it in THOUSANDS } -> part += 1
                else -> {
                    // "Twenty five" is one number of two words.
                    val two = words.getOrNull(at + 1)?.let { AssistantNumbers.of("$word $it") }
                    part += two?.also { at++ } ?: AssistantNumbers.of(word)?.takeIf { it < HUNDRED } ?: return null
                }
            }
            isAny = true
            at++
        }
        return (sum + part).takeIf { isAny }
    }

    /** "Zweihundertfuenfzig" in its words: German writes them as one. */
    private fun split(text: String): List<String> = text.replace(GERMAN_STEP, " $1 ").split(SPACES).filter { it.isNotBlank() }.map { it.removePrefix("und").ifEmpty { "und" } }

    private val GERMAN_STEP = Regex("(hundert|tausend)")
    private val SPACES = Regex("""\s+""")
    private const val HUNDRED = 100
    private const val THOUSAND = 1_000
    private val NOTHING = setOf("null", "zero", "nula")
    private val AND = setOf("und", "and")
    private val ONE = setOf("a", "one", "ein", "eine")
    private val HUNDREDS = setOf("hundert", "hundred", "sto", "set", "sta")
    private val THOUSANDS = setOf("tausend", "thousand", "tysiac", "tysiace", "tysiecy", "tisic", "tisice")
    private val WHOLE_HUNDREDS = mapOf(
        "dwiescie" to 200, "trzysta" to 300, "czterysta" to 400, "piecset" to 500, "szescset" to 600, "siedemset" to 700, "osiemset" to 800, "dziewiecset" to 900, "dveste" to 200
    )
}
