package com.nmd.assistantkit.core

import com.nmd.assistantkit.core.AssistantFacts.Fact
import java.math.BigDecimal
import java.math.MathContext
import java.math.RoundingMode

/**
 * Sums, in figures and in words: "17 × 23", "zwölf plus dreißig" - and the ways people come by one: "49 Euro plus 19
 * Prozent", "die Hälfte von 350", "20 percent off 80 dollars", "120 Euro durch vier Leute".
 *
 * Nothing but the sum and the words that ask for it may stand there, as with everything [AssistantFacts] answers:
 * "Kaffee für 3 Euro" is a purchase, and "10 Prozent mehr Zeit" no sum at all.
 */
internal object AssistantSums {

    /** The sum [query] is made of, and nothing else but the words that ask for it. */
    fun of(query: String, language: String): Fact.Sum? {
        val words = WORDS[language] ?: return null
        val whole = AssistantDates.normalize(query).trim().trimEnd('?', '!', '.', '=', ' ')
        val frame = words.frame.find(whole)?.value.orEmpty()
        val said = BEHIND.replace(whole.drop(frame.length), "").trim()
        if (said.none(Char::isLetterOrDigit)) return null
        return Reader(said, words, language).plain(isAsked = frame.isNotBlank())
            ?: Reader(said, words, language).changed()
            ?: Reader(said, words, language).partOf()
            ?: Reader(said, words, language).percentage()
            ?: Reader(said, words, language).shared()
    }

    /** Goes through what was said from the left. Each way to ask for a sum begins anew. */
    private class Reader(private var rest: String, private val words: Words, private val language: String) {

        private val isDone: Boolean get() = rest.isBlank()

        /** "17 mal 23 plus 4", "3 mal 4,50 Euro", "die Wurzel aus 144". */
        fun plain(isAsked: Boolean): Fact.Sum? {
            val all = rest
            if (takes(ROOT)) return number()?.takeIf { isDone }?.let(::root)
            val parts = mutableListOf(amount() ?: return null)
            while (!isDone) {
                val power = words.powers.firstOrNull { (_, said) -> takes(said) }?.first
                parts += if (power != null) '^' else OPERATORS.firstOrNull { (_, said) -> takes(said) }?.first ?: return null
                parts += power?.toBigDecimal() ?: amount() ?: return null
            }
            // "24/7", "3-4" and "12/24/2026" are no sums unless somebody asks.
            return if (parts.size < 3 || !isAsked && UNSURE.matches(all)) null else worked(parts)
        }

        /** "49 Euro plus 19 Prozent", "15 % Rabatt auf 60 Euro", "a 20 percent tip on 55 dollars". */
        fun changed(): Fact.Sum? {
            takes(words.article)
            // "Wie viel **Trinkgeld** sind 10 Prozent von 48 Euro".
            val before = more()
            takes(words.being)
            val from = rest
            percent()?.let { percent ->
                val isMore = before ?: more() ?: return null
                takes(words.of)
                val amount = amount() ?: return null
                return if (isDone) changed(amount, isMore, percent) else null
            }
            rest = from
            val amount = amount() ?: return null
            val signed = if (takes(PLUS)) true else if (takes(MINUS)) false else null
            takes(words.with)
            val said = more()
            val percent = percent() ?: return null
            val isMore = said ?: more() ?: signed ?: return null
            // "60 plus 15 % Rabatt" is anybody's guess.
            return if (isDone && signed != !isMore) changed(amount, isMore, percent) else null
        }

        private fun changed(amount: Any, isMore: Boolean, percent: BigDecimal): Fact.Sum? {
            val number = numberOf(amount)
            val part = (number * percent).divide(HUNDRED)
            val (result, isExact) = rounded(if (isMore) number + part else number - part, moneyOf(amount)) ?: return null
            val (share, isShareExact) = rounded(part, moneyOf(amount)) ?: return null
            return Fact.Sum(listOf(amount, if (isMore) '+' else '−', percent, PER_CENT), result, isExact && isShareExact, moneyOf(amount), share = share)
        }

        /** "Die Hälfte von 350", "drei Viertel von 80 Euro", "3/4 of 80", "das Doppelte von 17". */
        fun partOf(): Fact.Sum? {
            takes(words.article)
            val (times, by) = part() ?: return null
            takes(words.of)
            val parts = mutableListOf(amount() ?: return null)
            if (!isDone) return null
            if (times != BigDecimal.ONE) parts.addAll(listOf('×', times))
            if (by != BigDecimal.ONE) parts.addAll(listOf('÷', by))
            return if (parts.size < 3) null else worked(parts)
        }

        private fun part(): Pair<BigDecimal, BigDecimal>? {
            FRACTION.find(rest)?.let { written ->
                rest = rest.drop(written.value.length)
                val (times, by) = written.destructured
                return times.toBigDecimal() to by.toBigDecimal()
            }
            words.multiples.firstOrNull { (_, said) -> takes(said) }?.let { return it.first.toBigDecimal() to BigDecimal.ONE }
            val from = rest
            val times = number() ?: BigDecimal.ONE.also { rest = from }
            return words.parts.firstOrNull { (_, said) -> takes(said) }?.let { times to it.first.toBigDecimal() }
        }

        /** "Wie viel Prozent sind 20 von 80", "What percentage of 80 is 20", "20 von 80 in Prozent". */
        fun percentage(): Fact.Sum? {
            val isAsked = takes(PERCENT)
            takes(words.being)
            val isWholeFirst = isAsked && takes(words.of)
            val first = amount() ?: return null
            if (!(if (isWholeFirst) takes(words.being) else takes(words.of))) return null
            val second = amount() ?: return null
            if (!isAsked && !takes(words.inPercent) || !isDone) return null
            val (part, whole) = if (isWholeFirst) second to first else first to second
            if (numberOf(whole).signum() == 0 || moneyOf(part) != null && moneyOf(whole) != null && moneyOf(part) != moneyOf(whole)) return null
            val (result, isExact) = rounded((numberOf(part) * HUNDRED).divide(numberOf(whole), MathContext.DECIMAL64), money = null) ?: return null
            return Fact.Sum(listOf(part, '÷', whole), result, isExact, isPercent = true)
        }

        /** "120 Euro durch vier Leute", "Split 90 pounds between four": only where something is plainly shared out. */
        fun shared(): Fact.Sum? {
            val isAsked = takes(words.share)
            val amount = amount() ?: return null
            val isShared = takes(words.shared) || isAsked
            if (!takes(words.among) && !isShared) return null
            val count = number() ?: return null
            val arePeople = takes(words.people)
            return if ((takes(words.shared) || arePeople || isShared) && isDone) worked(listOf(amount, '÷', count)) else null
        }

        private fun takes(said: Regex): Boolean {
            val found = said.find(rest) ?: return false
            rest = rest.drop(found.value.length)
            return true
        }

        private fun number(): BigDecimal? {
            rest = rest.trimStart()
            val (number, length) = number(rest, language) ?: return null
            rest = rest.drop(length)
            return number
        }

        /** A number, with its money before it or behind it: "$55", "49 Euro", "4 Euro 50". */
        private fun amount(): Any? {
            val before = money()
            val number = number() ?: return null
            val money = before ?: money() ?: return number
            val cents = CENTS.find(rest)?.takeIf { before == null && number.stripTrailingZeros().scale() <= 0 } ?: return Fact.Money(number, money)
            rest = rest.drop(cents.value.length)
            return Fact.Money(number + cents.groupValues[1].toBigDecimal().divide(HUNDRED), money)
        }

        private fun money(): String? = MONEY.firstOrNull { (_, said) -> takes(said) }?.first

        private fun percent(): BigDecimal? = number()?.takeIf { takes(PERCENT) }

        /** Whether a percentage is put on top, as a tip is, or taken off, as a discount - or `null`. */
        private fun more(): Boolean? = if (takes(words.on)) true else if (takes(words.off)) false else null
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
    private fun worked(parts: List<Any>): Fact.Sum? {
        val values = ArrayDeque<Any>()
        val signs = ArrayDeque<Char>()
        var isExact = true
        fun work(): Boolean {
            val sign = signs.removeAt(signs.lastIndex)
            val right = values.removeAt(values.lastIndex)
            val left = values.removeAt(values.lastIndex)
            val number = worked(numberOf(left), sign, numberOf(right)) ?: return false
            if (sign == '÷' && number.setScale(DECIMALS, RoundingMode.HALF_UP).compareTo(number) != 0) isExact = false
            val from = moneyOf(left)
            val with = moneyOf(right)
            val money = when (sign) {
                // "Drei plus vier Euro" are seven of them, and dollars do not add up with pounds.
                '+', '−' -> if (from != null && with != null && from != with) return false else from ?: with
                '×', '%' -> if (from != null && with != null) return false else from ?: with
                '÷' -> if (with == null) from else if (from == with) null else return false
                else -> if (from != null || with != null) return false else null
            }
            values += if (money == null) number else Fact.Money(number, money)
            return true
        }
        parts.forEach { part ->
            if (part !is Char) values += part
            else {
                while (signs.isNotEmpty() && BINDS.getValue(signs.last()) >= BINDS.getValue(part)) if (!work()) return null
                signs += part
            }
        }
        while (signs.isNotEmpty()) if (!work()) return null
        val value = values.single()
        val (result, isWhole) = rounded(numberOf(value), moneyOf(value)) ?: return null
        return Fact.Sum(parts, result, isExact && isWhole, moneyOf(value))
    }

    private fun worked(left: BigDecimal, sign: Char, right: BigDecimal): BigDecimal? = when (sign) {
        '+' -> left + right
        '−' -> left - right
        '×' -> left * right
        '%' -> (left * right).divide(HUNDRED)
        '^' -> right.toBigIntegerExactOrNull()?.takeIf { it.bitLength() < Byte.SIZE_BITS && it.signum() >= 0 }?.toInt()
            ?.takeIf { left.precision() * it <= MOST_DIGITS }?.let(left::pow)
        else -> if (right.signum() == 0) null else left.divide(right, MathContext.DECIMAL64)
    }

    /** [exact] with as many decimals as anybody reads, and whether it is still the same. `null` where it is too long. */
    private fun rounded(exact: BigDecimal, money: String?): Pair<BigDecimal, Boolean>? {
        if (exact.precision() - exact.scale() > MOST_DIGITS) return null
        val rounded = exact.setScale(minOf(if (money == null) DECIMALS else CENT_DECIMALS, maxOf(exact.scale(), 0)), RoundingMode.HALF_UP)
        return rounded.stripTrailingZeros() to (rounded.compareTo(exact) == 0)
    }

    private fun numberOf(value: Any): BigDecimal = if (value is Fact.Money) value.number else value as BigDecimal
    private fun moneyOf(value: Any): String? = (value as? Fact.Money)?.currency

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

    private val GROUPED_BY_DOTS = Regex("""-?[1-9]\d{0,2}(?:\.\d{3})+(?:,\d+)?""")
    private val GROUPED_BY_COMMAS = Regex("""-?[1-9]\d{0,2}(?:,\d{3})+(?:\.\d+)?""")
    private val BINDS = mapOf('+' to 1, '−' to 1, '×' to 2, '÷' to 2, '%' to 3, '^' to 4)
    private val UNSURE = Regex("""[\d\s./−–-]+""")
    private val HUNDRED = BigDecimal(100)
    const val ROOT_SIGN = '√'

    /** Behind the number it belongs to: "+ 19 %". Not the one of "15 % von 80", which stands between two. */
    const val PER_CENT = '‰'

    private val BEHIND = Regex("""[\s,=]*\b(?:bitte|please|prosze|prosim|gleich|equals|ergibt|macht|aus|rowna sie|se rovna)\s*$""")
    private val ROOT = Regex("""^(?:die |the )?(?:quadrat)?(?:wurzel (?:aus|von)|square root of|root of|pierwiastek (?:kwadratowy )?ze?|(?:druha )?odmocnina ze?|√)\s*""")
    private val DIGITS = Regex("""^-?\d+(?:[ .,]\d{3}(?!\d))*(?:[.,]\d+)?""")
    private val WORD = Regex("""[\p{L}-]+""")
    private val FRACTION = Regex("""^\s*(\d{1,3})\s*/\s*([1-9]\d{0,2})(?=\s+\p{L})""")

    // --- Percentages and money ---

    private val PERCENT = Regex("""^\s*(?:%|(?:prozent|percent|percentage|per cent|procent|procenta)\b)""")
    private val PLUS = Regex("""^\s*(?:\+|(?:plus|zuzueglich)\b)""")
    private val MINUS = Regex("""^\s*(?:-|−|–|(?:minus|abzueglich|weniger|less)\b)""")

    /** What is written behind the euros: "4 Euro **50**". Not a number that has a business of its own. */
    private val CENTS = Regex("""^\s(\d\d)(?=\s*(?:$|[+*/−-]|plus\b|minus\b|mal\b|times\b|razy\b|krat\b|durch\b))""")

    /** What money is called here, by its code. A pound is taken for money: what it weighs is no sum. */
    private val MONEY: List<Pair<String, Regex>> = listOf(
        "EUR" to """€|(?:euros?|eur)\b""",
        "USD" to """\$|(?:dollars?|usd|bucks|dolar(?:y|ow|u|em|i)?)\b""",
        "GBP" to """£|(?:pounds?|quid|gbp|pfund|funt(?:y|ow)?|liber|libr[ay])\b""",
        "CHF" to """(?:franken|chf|frank(?:i|ow|u)?)\b""",
        "PLN" to """(?:zl|zloty|zlote|zlotych|pln)\b""",
        "CZK" to """(?:kc|korun[ay]?|czk)\b"""
    ).map { (code, said) -> code to Regex("""^\s*(?:$said)""") }

    /**
     * What one language says around the numbers.
     *
     * @property frame what stands in front of a sum and asks for it.
     * @property on what a percentage is put on top for, and [off] what it is taken off for.
     * @property parts what is divided by how much - "Hälfte", "third" - and [multiples] the other way round.
     * @property share what asks for something to be shared out, and [shared] the same behind it.
     */
    private class Words(
        frame: String,
        on: String,
        off: String,
        of: String,
        being: String,
        with: String,
        article: String,
        inPercent: String,
        share: String,
        shared: String,
        among: String,
        people: String,
        parts: List<Pair<Int, String>>,
        multiples: List<Pair<Int, String>>,
        powers: List<Pair<Int, String>>
    ) {
        val frame = Regex("""^(?:(?:$frame)\b[\s,:]*)*""")
        val on = said(on)
        val off = said(off)
        val of = said(of)
        val being = said(being)
        val with = said(with)
        val article = said(article)
        val inPercent = said(inPercent)
        val share = said(share)
        val shared = said(shared)
        val among = said(among)
        val people = said(people)
        val parts = parts.map { (by, said) -> by to said(said) }
        val multiples = multiples.map { (times, said) -> times to said(said) }

        /** A power that is said behind its number: "neun zum Quadrat", "pět na druhou". */
        val powers = powers.map { (power, said) -> power to Regex("""^\s*(?:$said)""") }

        private fun said(words: String) = Regex("""^\s*(?:$words)(?![\p{L}\d])""")
    }

    private val WORDS = mapOf(
        "de" to Words(
            frame = "hey|ok|okay|also|bitte|mal|und|kannst du|koenntest du|sag mir|sagst du mir|weisst du|rechne|berechne|berechnen|ausrechnen|mir|aus|kurz|schnell|" +
                "was|wie ?viel|wieviel|ist|sind|macht|machen|ergibt|ergeben|gibt",
            on = "trinkgeld|mehrwertsteuer|mwst|umsatzsteuer|steuern?|aufschlag|zuschlag|zinsen|mehr|teurer",
            off = "rabatt|preisnachlass|nachlass|skonto|abzug|ermaessigung|reduziert|weniger|guenstiger|billiger",
            of = "von|vom|auf|aus|fuer|bei|als",
            being = "sind|ist|waeren|waere|machen|macht|ergeben|ergibt",
            with = "mit|um|inklusive|inkl|und",
            article = "die|der|das|den|ein|eine|einen",
            inPercent = "(?:in|als) (?:prozent|%)",
            share = "(?:teile?|verteile?)(?: die rechnung(?: von| ueber)?)?",
            shared = "geteilt|aufgeteilt|verteilt|teilen|aufteilen|verteilen",
            among = "durch|auf|unter|zwischen",
            people = "(?:leuten?|personen|freunden?|kollegen|koepfen?|teile)(?: auf)?",
            parts = listOf(2 to "haelfte", 3 to "drittel", 4 to "viertel", 5 to "fuenftel", 6 to "sechstel", 8 to "achtel", 10 to "zehntel"),
            multiples = listOf(2 to "doppelte|zweifache|doppelt so ?viel wie", 3 to "dreifache", 4 to "vierfache", 5 to "fuenffache", 10 to "zehnfache"),
            powers = listOf(2 to """²|(?:zum|im) quadrat\b""", 3 to """³|zur dritten\b""")
        ),
        "en" to Words(
            frame = "hey|ok|okay|so|please|and|can you|could you|tell me|do you know|calculate|compute|work out|quickly|what s|whats|what's|what|how much|is|are|does|do|makes?",
            on = "tip|gratuity|vat|sales tax|tax|surcharge|service charge|interest|more|on top",
            off = "off|discount|less|cheaper|reduction",
            of = "of|on|for|from|than",
            being = "is|are|would be|makes?",
            with = "with|at|after|and|by|including",
            article = "an?|the",
            inPercent = "(?:in|as)(?: an?)? (?:percent|percentage|per cent)",
            share = "(?:split|divide|share)(?: (?:the|a) bill of)?",
            shared = "split|divided|shared",
            among = "(?:between|among|amongst|by|into|across)(?: the)?",
            people = "people|persons|ways|friends|of us|parts",
            parts = listOf(2 to "half", 3 to "thirds?", 4 to "quarters?", 5 to "fifths?", 6 to "sixths?", 8 to "eighths?", 10 to "tenths?"),
            multiples = listOf(2 to "double|twice", 3 to "triple", 4 to "quadruple"),
            powers = listOf(2 to """²|squared\b""", 3 to """³|cubed\b""")
        ),
        "pl" to Words(
            frame = "hej|ok|prosze|a|czy mozesz|mozesz|powiedz|mi|policz|oblicz|obliczyc|policzyc|ile|to|jest|daje|wynosi|bedzie|szybko",
            on = "napiwku|napiwek|vatu?|podatku|podatek|odsetek|wiecej|drozej",
            off = "rabatu?|rabatem|znizki|znizka|upustu|taniej|mniej",
            of = "ze?|od|na|do|niz",
            being = "to|jest|wynosi|bedzie",
            with = "ze?|po|o|i",
            article = "ta|to",
            inPercent = "w procentach",
            share = "(?:podziel|rozdziel)(?: rachunek(?: na)?)?",
            shared = "podzielone|podzielic|rozdzielone",
            among = "na|przez|miedzy|pomiedzy",
            people = "osoby|osob|ludzi|czesci|znajomych|przyjaciol",
            parts = listOf(
                2 to "polow[aey]", 3 to "trzeci(?:a|e|ch)(?: czesc| czesci)?", 4 to "cwierc|cwiartka|czwart(?:a|e|ych)(?: czesc| czesci)?",
                5 to "piat(?:a|e|ych)(?: czesc| czesci)?", 10 to "dziesiat(?:a|e|ych)(?: czesc| czesci)?"
            ),
            multiples = listOf(2 to "dwukrotnosc|podwojna wartosc", 3 to "trzykrotnosc"),
            powers = listOf(2 to """²|do kwadratu\b""", 3 to """³|do szescianu\b""")
        ),
        "cs" to Words(
            frame = "hej|ok|prosim|a|muzes|mohl bys|rekni|mi|spocitej|spocitat|vypocitej|vypocitat|kolik|co|je|jsou|dela|bude|rychle",
            on = "spropitne|spropitneho|spropitnym|dph|dane|uroku?|vic|vice|draz",
            off = "slev[auy]|slevou|levneji|min|mene",
            of = "ze?|od|na|nez",
            being = "je|jsou|dela|bude",
            with = "se?|po|o|vcetne|a",
            article = "ta|to",
            inPercent = "v procentech",
            share = "(?:rozdel|vydel)(?: ucet(?: za)?)?",
            shared = "rozdeleno|rozdelit|rozdelene",
            among = "mezi|na|pro",
            people = "lidi|osob|osoby|dily|dilu|kamarady|pratele?",
            parts = listOf(2 to "polovin[aeyu]|pulk[auy]", 3 to "tretin[aeyu]", 4 to "ctvrtin[aeyu]", 5 to "petin[aeyu]", 10 to "desetin[aeyu]"),
            multiples = listOf(2 to "dvojnasobek", 3 to "trojnasobek", 4 to "ctyrnasobek"),
            powers = listOf(2 to """²|na druhou\b""", 3 to """³|na treti\b""")
        )
    )

    private const val MOST_NUMBER_WORDS = 7
    private const val MOST_DIGITS = 15
    private const val DECIMALS = 4
    private const val CENT_DECIMALS = 2
}
