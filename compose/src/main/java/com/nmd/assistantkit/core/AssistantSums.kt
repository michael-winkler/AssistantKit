package com.nmd.assistantkit.core

import com.nmd.assistantkit.core.AssistantFacts.Fact
import java.math.BigDecimal
import java.math.MathContext
import java.math.RoundingMode

/** Sums, in figures and in words: "17 × 23", "zwölf plus dreißig", "15 percent of 80". See [AssistantFacts]. */
internal object AssistantSums {

    /** The sum [query] is made of, and nothing else but the words that ask for it. */
    fun of(query: String, language: String): Fact.Sum? {
        var rest = AssistantDates.normalize(query).trim().trimEnd('?', '!', '.', '=', ' ')
        val frame = FRAMES[language] ?: return null
        val isAsked = frame.find(rest)?.let { rest = rest.drop(it.value.length); it.value.isNotBlank() } == true
        rest = BEHIND.replace(rest, "").trim()
        if (rest.none(Char::isLetterOrDigit)) return null
        val sum = rest

        val parts = mutableListOf<Any>()
        var isRoot = false
        ROOT.find(rest)?.let { isRoot = true; rest = rest.drop(it.value.length) }
        while (rest.isNotBlank()) {
            rest = rest.trimStart()
            val needsNumber = parts.isEmpty() || parts.last() is Char
            if (needsNumber) {
                val (number, length) = number(rest, language) ?: return null
                parts += number
                rest = rest.drop(length)
            } else {
                val power = POWERS[language].orEmpty().firstNotNullOfOrNull { (power, said) -> said.find(rest)?.let { power to it.value.length } }
                if (power != null) {
                    parts += '^'
                    parts += power.first.toBigDecimal()
                    rest = rest.drop(power.second)
                    continue
                }
                val operator = OPERATORS.firstNotNullOfOrNull { (sign, said) -> said.find(rest)?.let { sign to it.value.length } } ?: return null
                parts += operator.first
                rest = rest.drop(operator.second)
            }
        }
        if (isRoot) return root(parts.singleOrNull() as? BigDecimal ?: return null)
        if (parts.size < 3 || parts.last() is Char) return null
        // "24/7", "3-4" and "12/24/2026" are no sums unless somebody asks.
        if (!isAsked && UNSURE.matches(sum)) return null
        val (result, isExact) = worked(parts) ?: return null
        return Fact.Sum(parts, result, isExact)
    }

    private fun root(of: BigDecimal): Fact.Sum? {
        if (of.signum() < 0) return null
        val exact = Math.sqrt(of.toDouble()).toBigDecimal()
        val rounded = exact.setScale(DECIMALS, RoundingMode.HALF_UP).stripTrailingZeros()
        return Fact.Sum(listOf(ROOT_SIGN, of), rounded, rounded.multiply(rounded).compareTo(of) == 0)
    }

    /** The number [text] begins with, and how many letters it takes. */
    fun number(text: String, language: String): Pair<BigDecimal, Int>? {
        DIGITS.find(text)?.let { match ->
            val plain = match.value.replace(" ", "")
            // "1.500" is one and a half in English and fifteen hundred in German - and "0.125" is less than one in both.
            val (groups, isGrouped) = if (language == "en") "," to GROUPED_BY_COMMAS.matches(plain) else "." to GROUPED_BY_DOTS.matches(plain)
            val number = (if (isGrouped) plain.replace(groups, "") else plain).replace(',', '.')
            return number.toBigDecimalOrNull()?.let { it to match.value.length }
        }
        // The longest run of words that is a number: "zwanzig", "twenty five", "two hundred and fifty".
        val words = WORD.findAll(text).take(MOST_NUMBER_WORDS).toList()
        for (count in words.size downTo 1) {
            val end = words[count - 1].range.last + 1
            val value = AssistantBigNumbers.of(text.take(end), language) ?: continue
            return value.toBigDecimal() to end
        }
        return null
    }

    /** [parts] worked out, points before dashes - or `null` where it cannot be: nothing is divided by nothing. */
    private fun worked(parts: List<Any>): Pair<BigDecimal, Boolean>? {
        val numbers = ArrayDeque<BigDecimal>()
        val signs = ArrayDeque<Char>()
        var isExact = true
        fun work(): Boolean {
            val sign = signs.removeLast()
            val right = numbers.removeLast()
            val left = numbers.removeLast()
            numbers += when (sign) {
                '+' -> left + right
                '−' -> left - right
                '×' -> left * right
                '%' -> (left * right).divide(HUNDRED)
                '^' -> {
                    val power = right.toBigIntegerExactOrNull()?.takeIf { it.bitLength() < Byte.SIZE_BITS && it.signum() >= 0 }?.toInt() ?: return false
                    if (left.precision() * power > MOST_DIGITS) return false
                    left.pow(power)
                }
                else -> {
                    if (right.signum() == 0) return false
                    val divided = left.divide(right, MathContext.DECIMAL64)
                    if (divided.setScale(DECIMALS, RoundingMode.HALF_UP).compareTo(divided) != 0) isExact = false
                    divided
                }
            }
            return true
        }
        parts.forEach { part ->
            if (part is BigDecimal) numbers += part
            else {
                while (signs.isNotEmpty() && BINDS.getValue(signs.last()) >= BINDS.getValue(part as Char)) if (!work()) return null
                signs += part as Char
            }
        }
        while (signs.isNotEmpty()) if (!work()) return null
        val result = numbers.single()
        if (result.precision() - result.scale() > MOST_DIGITS) return null
        val rounded = result.setScale(minOf(DECIMALS, maxOf(result.scale(), 0)), RoundingMode.HALF_UP)
        return rounded.stripTrailingZeros() to (isExact && rounded.compareTo(result) == 0)
    }

    private fun BigDecimal.toBigIntegerExactOrNull() = runCatching { toBigIntegerExact() }.getOrNull()

    /** How it is written between two numbers; the percent of something is a sign of its own here. */
    private val OPERATORS: List<Pair<Char, Regex>> = listOf(
        '%' to Regex("""^\s*(?:%|prozent|percent|per cent|procent|procenta)\s*(?:von|vom|of|z|ze)\s"""),
        '÷' to Regex("""^\s*(?:÷|/|(?:geteilt|dividiert)\s+durch\b|durch\b|divided\s+by\b|over\b|podziel(?:one|ic)\s+(?:przez|na)\b|przez\b|deleno\b)"""),
        '×' to Regex("""^\s*(?:×|\*|x(?=\s*\d)|mal\b|times\b|multiplied\s+by\b|multipliziert\s+mit\b|razy\b|pomnozone\s+przez\b|krat\b)"""),
        '+' to Regex("""^\s*(?:\+|plus\b|dodac\b)"""),
        '−' to Regex("""^\s*(?:-|−|–|minus\b|weniger\b|odjac\b)"""),
        '^' to Regex("""^\s*(?:\^|hoch\b|to\s+the\s+power\s+of\b|do\s+potegi\b)""")
    )

    /** A power that is said behind its number: "neun zum Quadrat", "pět na druhou". */
    private val POWERS: Map<String, List<Pair<Int, Regex>>> = mapOf(
        "de" to listOf(2 to Regex("""^\s*(?:²|(?:zum|im) quadrat\b)"""), 3 to Regex("""^\s*(?:³|zur dritten\b)""")),
        "en" to listOf(2 to Regex("""^\s*(?:²|squared\b)"""), 3 to Regex("""^\s*(?:³|cubed\b)""")),
        "pl" to listOf(2 to Regex("""^\s*(?:²|do kwadratu\b)"""), 3 to Regex("""^\s*(?:³|do szescianu\b)""")),
        "cs" to listOf(2 to Regex("""^\s*(?:²|na druhou\b)"""), 3 to Regex("""^\s*(?:³|na treti\b)"""))
    )
    private val GROUPED_BY_DOTS = Regex("""-?[1-9]\d{0,2}(?:\.\d{3})+(?:,\d+)?""")
    private val GROUPED_BY_COMMAS = Regex("""-?[1-9]\d{0,2}(?:,\d{3})+(?:\.\d+)?""")
    private val BINDS = mapOf('+' to 1, '−' to 1, '×' to 2, '÷' to 2, '%' to 3, '^' to 4)
    private val UNSURE = Regex("""[\d\s./−–-]+""")
    private val HUNDRED = BigDecimal(100)
    const val ROOT_SIGN = '√'

    /** What stands in front of a sum and asks for it. */
    private val FRAMES = mapOf(
        "de" to Regex(
            """^(?:(?:hey|ok|okay|also|bitte|mal|und|kannst du|koenntest du|sag mir|sagst du mir|weisst du|rechne|berechne|berechnen|ausrechnen|mir|aus|kurz|schnell|""" +
                """was|wie ?viel|wieviel|ist|sind|macht|machen|ergibt|ergeben|gibt)\b[\s,:]*)*"""
        ),
        "en" to Regex(
            """^(?:(?:hey|ok|okay|so|please|and|can you|could you|tell me|do you know|calculate|compute|work out|quickly|what s|whats|what's|what|how much|is|are|does|do|makes?)\b[\s,:]*)*"""
        ),
        "pl" to Regex("""^(?:(?:hej|ok|prosze|a|czy mozesz|mozesz|powiedz|mi|policz|oblicz|obliczyc|policzyc|ile|to|jest|daje|wynosi|bedzie|szybko)\b[\s,:]*)*"""),
        "cs" to Regex("""^(?:(?:hej|ok|prosim|a|muzes|mohl bys|rekni|mi|spocitej|spocitat|vypocitej|vypocitat|kolik|co|je|jsou|dela|bude|rychle)\b[\s,:]*)*""")
    )
    private val BEHIND = Regex("""[\s,=]*\b(?:bitte|please|prosze|prosim|gleich|equals|ergibt|macht|aus|rowna sie|se rovna)\s*$""")
    private val ROOT = Regex("""^(?:die |the )?(?:quadrat)?(?:wurzel (?:aus|von)|square root of|root of|pierwiastek (?:kwadratowy )?z|(?:druha )?odmocnina ze?|√)\s*""")
    private val DIGITS = Regex("""^-?\d+(?:[ .,]\d{3}(?!\d))*(?:[.,]\d+)?""")
    private val WORD = Regex("""[\p{L}-]+""")
    private const val MOST_NUMBER_WORDS = 7
    private const val MOST_DIGITS = 15
    private const val DECIMALS = 4
}
