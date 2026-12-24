package com.nmd.assistantkit.core

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.TemporalAdjusters

/**
 * The days a sentence describes instead of writing them down: "der letzte Freitag im Monat", "heute
 * in zwei Wochen", "am ersten April", "Ende des Monats", "on the 15th".
 *
 * **How it works.** Each of them is written out as the date it is, and what reads dates
 * ([AssistantPeriods]) finds one like any other. Before that, "Freitag in zwei Wochen" was the
 * coming Friday - a day that was in the sentence and not the one that was meant, which is worse
 * than none.
 *
 * Expects the spelling of [AssistantPeriods.fold].
 */
internal object AssistantWordedDays {

    /** [text] with every day it describes written as "27.03.2026". */
    fun written(text: String, today: LocalDate): String {
        var lower = text
        shapes.forEach { wording ->
            if (wording.isIn(lower)) {
                lower = wording.shape.replace(lower) { match ->
                    val date = wording.day(match, today) ?: return@replace match.value
                    val day = " %02d.%02d.".format(java.util.Locale.ROOT, date.dayOfMonth, date.monthValue)
                    // Without its year where none was said: only then may the day be put into another one.
                    if (wording.isYearless(match)) "$day " else "$day%04d ".format(java.util.Locale.ROOT, date.year)
                }
            }
        }
        return lower
    }

    /** The words of [text] that describe such a day. */
    fun words(text: String, today: LocalDate): List<String> = shapes.filter { it.isIn(text) }.flatMap { wording ->
        wording.shape.findAll(text).filter { wording.day(it, today) != null }
            .flatMap { AssistantEngine.normalize(it.value).split(' ') }.filter { it.isNotBlank() }.toList()
    }

    /**
     * One wording.
     *
     * @property hint what has to be in a sentence for the longer [shape] to be tried at all.
     * @property unless what makes the same words mean something else.
     * @property isYearless whether the day and the month are said, and no year.
     */
    private class Shape(
        val hint: Regex,
        val shape: Regex,
        val unless: Regex? = null,
        val isYearless: (MatchResult) -> Boolean = { false },
        val read: (MatchResult, LocalDate) -> LocalDate?
    ) {
        fun isIn(text: String): Boolean = hint.containsMatchIn(text) && unless?.containsMatchIn(text) != true

        /** `null` as well for what the calendar does not have: the thirty-first of April. */
        fun day(match: MatchResult, today: LocalDate): LocalDate? = runCatching { read(match, today) }.getOrNull()
    }

    /** The day of a month a word counts: "fünfzehnten", "first". */
    internal fun ordinal(word: String): Int? = ORDINALS[word]

    /** Which one of a month: 1 to 5, or 0 for the last. */
    private fun place(word: String): Int? = when {
        LAST.any(word::startsWith) -> 0
        else -> ORDINALS[word]?.takeIf { it in 1..5 }
    }

    /** The first of the month [name] says, or of this one: "April", "des Monats", "nächsten Monats". */
    private fun month(next: String, name: String, today: LocalDate): LocalDate? {
        val first = today.withDayOfMonth(1)
        if (MONTH.matches(name)) return if (next.isNotEmpty()) first.plusMonths(1) else first
        val month = AssistantPeriods.monthOf(name) ?: return null
        return first.withMonth(month).let { if (it < first) it.plusYears(1) else it }
    }

    private const val DAY = """([a-z]+(?:tag|day|woch|abend)|mittwoch|poniedzial\w+|wtor\w+|srod\w+|czwart\w+|piat\w+|sobot\w|niedziel\w|""" +
        """pondel\w+|uter\w+|stred\w|ctvrt\w+|patek|patku|nedel\w)"""
    private const val OF = """(?:(?:im|des|of|in|w|v|ve|vom|dieses|diesen|this)\s+)?(?:(?:the|this|dieses|diesen|tego|tohoto)\s+)?"""
    private const val NEXT = """(naechst\w+\s+|kommend\w+\s+|next\s+|przyszl\w+\s+|nastepn\w+\s+|pristi\w*\s+)?"""
    private const val MONTH_WORD = """monate?s?|month|miesiac\w?|mesic\w?"""
    private val MONTH = Regex(MONTH_WORD)
    private val LAST = listOf("letzt", "last", "ostatni", "posledni")
    private const val COUNT = """(\d{1,2}|[a-z]+)"""

    /** Weeks and days, the two a day is counted on by. */
    private const val SPAN = """(tag(?:en?)?|wochen?|days?|weeks?|dni|tydzien|tygodni\w*|dny|dnu|tyden|tydn\w+)"""

    private fun later(from: LocalDate?, count: String, unit: String): LocalDate? {
        val many = count.toIntOrNull() ?: AssistantNumbers.of(count) ?: if (count == "a" || count == "an") 1 else return null
        return from?.plusDays(many.toLong() * if (isDays(unit)) 1 else DAYS_IN_WEEK)
    }

    private fun isDays(unit: String) = unit.startsWith("tag") || unit.startsWith("day") || unit.startsWith("dn")

    private fun base(word: String, today: LocalDate): LocalDate? = AssistantPeriods.days(word, today).singleOrNull()

    private val shapes: List<Shape> by lazy {
        val ordinals = ORDINALS.keys.sortedByDescending { it.length }.joinToString("|")
        val near = """(heute|morgen|uebermorgen|today|tomorrow|dzis|dzisiaj|jutro|dnes|zitra|$DAY)"""
        listOf(
            // "the day after tomorrow": one day in English, that every other language has a word for.
            Shape(Regex("after\\s+tomorrow|before\\s+yesterday"), Regex("""\b(?:the\s+)?day\s+(after\s+tomorrow|before\s+yesterday)\b""")) { match, today ->
                today.plusDays(if (match.groupValues[1].startsWith("after")) 2L else -2L)
            },
            // "der letzte Freitag im Monat", "the second Tuesday of May", "ostatni piątek miesiąca".
            Shape(
                Regex("monat|month|miesia|mesic|" + MONTH_NAMES),
                Regex("""\b($ordinals|(?:letzt|last|ostatni|posledni)\w*)\s+$DAY\s+$OF$NEXT([a-z]+)\b""")
            ) { match, today ->
                val place = place(match.groupValues[1]) ?: return@Shape null
                val day = weekday(match.groupValues[2], today) ?: return@Shape null
                val first = month(match.groupValues[3], match.groupValues[4], today) ?: return@Shape null
                fun of(first: LocalDate) = first.with(
                    if (place == 0) TemporalAdjusters.lastInMonth(day) else TemporalAdjusters.dayOfWeekInMonth(place, day)
                )
                // Of this month it is over already: the next one is meant.
                of(first).let { if (it < today && MONTH.matches(match.groupValues[4])) of(first.plusMonths(1)) else it }
            },
            // "heute in zwei Wochen", "Freitag in einer Woche".
            Shape(Regex("""\bin\s|\bza\s"""), Regex("""\b$near\s+(?:in|za)\s+$COUNT\s+$SPAN\b""")) { match, today ->
                later(base(match.groupValues[1], today), match.groupValues[3], match.groupValues[4])
            },
            // "in zwei Wochen am Montag" is the same Monday, "in zwei Tagen am Freitag" says it twice.
            Shape(Regex("""\bin\s|\bza\s"""), Regex("""\b(?:in|za)\s+$COUNT\s+$SPAN\s+(?:(?:am|den|on|w|we|v|ve)\s+)?$DAY\b""")) { match, today ->
                val (count, unit, day) = match.destructured
                base(day, today).let { if (isDays(unit)) it else later(it, count, unit) }
            },
            // "two weeks from today", "a week from Friday".
            Shape(Regex("from|after|od"), Regex("""\b$COUNT\s+$SPAN\s+(?:from|after|od|ode)\s+(?:next\s+)?$near\b""")) { match, today ->
                later(base(match.groupValues[3], today), match.groupValues[1], match.groupValues[2])
            },
            // "Ende des Monats", "end of April", "am Monatsende", "koniec miesiąca".
            Shape(
                Regex("ende|end|konec|koncem|konci|koniec|koncu"),
                Regex("""\b(?:(?:am\s+)?monatsende|(?:am\s+)?(?:ende|end|konec|koncem|konci|koniec|koncu)\s+$OF$NEXT([a-z]+))\b""")
            ) { match, today ->
                val name = match.groupValues[2].ifEmpty { "monat" }
                month(match.groupValues[1], name, today)?.with(TemporalAdjusters.lastDayOfMonth())
            },
            // "vom dritten bis siebten April": the month is said once and belongs to both.
            Shape(Regex(MONTH_NAMES), Regex("""\b($ordinals)(?=\s+(?:bis|to|till|until|do|az)\s+(?:zum\s+|the\s+)?(?:$ordinals)\s+(?:of\s+)?([a-z]+)\b)"""), isYearless = { true }) { match, today ->
                LocalDate.of(today.year, AssistantPeriods.monthOf(match.groupValues[2]) ?: return@Shape null, ORDINALS.getValue(match.groupValues[1]))
            },
            // "am ersten April", "the third of May", "pierwszego kwietnia" - with a year behind it.
            Shape(Regex(MONTH_NAMES), Regex("""\b($ordinals)\s+(?:of\s+)?([a-z]+)\b(?:\s+(\d{4})\b)?"""), isYearless = ::isYearLeftOut) { match, today ->
                val month = AssistantPeriods.monthOf(match.groupValues[2]) ?: return@Shape null
                LocalDate.of(match.groupValues[3].toIntOrNull() ?: today.year, month, ORDINALS.getValue(match.groupValues[1]))
            },
            // "The 25th of March": the same with a number.
            Shape(Regex(MONTH_NAMES), Regex("""\b(\d{1,2})(?:st|nd|rd|th)\s+of\s+([a-z]+)\b(?:\s+(\d{4})\b)?"""), isYearless = ::isYearLeftOut) { match, today ->
                val month = AssistantPeriods.monthOf(match.groupValues[2]) ?: return@Shape null
                val day = match.groupValues[1].toInt()
                val first = LocalDate.of(match.groupValues[3].toIntOrNull() ?: today.year, month, 1)
                first.takeIf { day in 1..it.lengthOfMonth() }?.withDayOfMonth(day)
            },
            Shape(Regex(MONTH_NAMES), Regex("""\b([a-z]+)\s+(?:the\s+)?($ordinals)\b(?!\s+[a-z]*(?:tag|day)\b)"""), isYearless = { true }) { match, today ->
                val month = AssistantPeriods.monthOf(match.groupValues[1])?.takeIf { match.groupValues[1].last() != 's' }
                LocalDate.of(today.year, month ?: return@Shape null, ORDINALS.getValue(match.groupValues[2]))
            },
            // "am 15.", "am Fünfzehnten", "on the 15th": the coming one. Not "am 3. Tag" and nothing
            // that has its month somewhere else in the sentence.
            Shape(
                Regex("""\bam\s|\bzum\s|\bden\s|\bthe\s|\bdne\s"""),
                Regex(
                    """(?<=\b(?:am|zum|fuer den|bis zum|on the|by the|for the|until the|till the|before the|dne)\s)(?:(\d{1,2})(?:\.(?!\d)|st\b|nd\b|rd\b|th\b)|($ordinals)\b)""" +
                        """(?!\s*(?:\d|[a-z]*tag|woche|monat|mal\b|stock|advent|weihnacht|versuch|platz|floor|time|day|week|month|try|bis\b|$DAY))"""
                ),
                unless = Regex("""\b(?:$MONTH_NAMES)""")
            ) { match, today ->
                val day = match.groupValues[1].toIntOrNull() ?: ORDINALS[match.groupValues[2]] ?: return@Shape null
                generateSequence(today.withDayOfMonth(1)) { it.plusMonths(1) }.take(MONTHS_IN_YEAR)
                    .firstNotNullOfOrNull { first ->
                        runCatching { first.withDayOfMonth(day) }.getOrNull()?.takeIf { it >= today }
                    }
            }
        )
    }

    /** The year stands in the third group of these. */
    private fun isYearLeftOut(match: MatchResult): Boolean = match.groupValues[3].isEmpty()

    private fun weekday(word: String, today: LocalDate): DayOfWeek? = base(word, today)?.dayOfWeek

    private const val DAYS_IN_WEEK = 7L
    private const val MONTHS_IN_YEAR = 12

    /** What a month begins with, in every language, to look for one before anything else is done. */
    private const val MONTH_NAMES =
        "januar|jaenner|january|leden|ledna|styczen|styczni|februar|unor|luty|lutego|maerz|march|brezen|brezna|marzec|marca|april|" +
            "duben|dubna|kwiecien|kwietni|mai|may|kveten|kvetna|maj|juni|june|cerven|cervna|czerwiec|czerwca|juli|july|cervenec|cervence|" +
            "lipiec|lipca|august|srpen|srpna|sierpien|sierpni|september|zari|wrzesien|wrzesni|oktober|october|rijen|rijna|pazdziernik|" +
            "november|listopad|dezember|december|prosinec|prosince|grudzien|grudni"

    /** First to thirty-first, in the forms a date is said in. */
    private val ORDINALS: Map<String, Int> by lazy {
        buildMap {
            fun all(from: Int, words: String) = words.split(' ').forEachIndexed { at, word -> put(word, from + at) }
            listOf("n", "").forEach { end ->
                all(1, "erste zweite dritte vierte fuenfte sechste siebte achte neunte zehnte elfte zwoelfte".split(' ').joinToString(" ") { it + end })
                put("siebente$end", 7)
                val german = "drei vier fuenf sech sieb acht neun".split(' ')
                german.forEachIndexed { at, word -> put(word + "zehnte$end", 13 + at) }
                put("zwanzigste$end", 20)
                put("dreissigste$end", 30)
                "ein zwei drei vier fuenf sechs sieben acht neun".split(' ').forEachIndexed { at, word -> put(word + "undzwanzigste$end", 21 + at) }
                put("einunddreissigste$end", 31)
            }
            all(1, "first second third fourth fifth sixth seventh eighth ninth tenth eleventh twelfth thirteenth fourteenth fifteenth sixteenth seventeenth eighteenth nineteenth twentieth")
            "first second third fourth fifth sixth seventh eighth ninth".split(' ').forEachIndexed { at, word ->
                put("twenty $word", 21 + at)
                put("twenty-$word", 21 + at)
            }
            put("thirtieth", 30)
            put("thirty first", 31)
            put("thirty-first", 31)
            val polish = "pierwszego drugiego trzeciego czwartego piatego szostego siodmego osmego dziewiatego"
            all(1, "$polish dziesiatego jedenastego dwunastego trzynastego czternastego pietnastego szesnastego siedemnastego osiemnastego dziewietnastego dwudziestego")
            polish.split(' ').forEachIndexed { at, word -> put("dwudziestego $word", 21 + at) }
            put("trzydziestego", 30)
            put("trzydziestego pierwszego", 31)
            val czech = "prvniho druheho tretiho ctvrteho pateho sesteho sedmeho osmeho devateho"
            all(1, "$czech desateho jedenacteho dvanacteho trinacteho ctrnacteho patnacteho sestnacteho sedmnacteho osmnacteho devatenacteho dvacateho")
            czech.split(' ').forEachIndexed { at, word -> put("dvacateho $word", 21 + at) }
            put("tricateho", 30)
            put("tricateho prvniho", 31)
            // The first weekdays of a month, in the forms they are counted in.
            all(1, "pierwszy drugi trzeci czwarty piaty")
            all(1, "pierwsza druga trzecia czwarta piata")
            all(1, "prvni druhy treti ctvrty paty")
            all(1, "prvni druhou treti ctvrtou patou")
        }
    }
}
