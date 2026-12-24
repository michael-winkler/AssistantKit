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
        var lower = named(text, today)?.let { (match, date) -> text.replaceRange(match.range, figures(date)) } ?: text
        lower = twoDays(lower) { month, first, last -> "$first. $month - $last. $month" }
        shapes.forEach { wording ->
            if (wording.isIn(lower)) {
                lower = wording.shape.replace(lower) { match -> wording.day(match, today)?.let { figures(it, wording.isYearless(match)) } ?: match.value }
            }
        }
        return lower
    }

    /** Without its year where none was said: only then may the day be put into another one. */
    private fun figures(date: LocalDate, isYearless: Boolean = false): String {
        val day = " %02d.%02d.".format(java.util.Locale.ROOT, date.dayOfMonth, date.monthValue)
        return if (isYearless) "$day " else "$day%04d ".format(java.util.Locale.ROOT, date.year)
    }

    /** The words of [text] that describe such a day. */
    fun words(text: String, today: LocalDate): List<String> {
        val found = shapes.filter { it.isIn(text) }.flatMap { wording ->
            wording.shape.findAll(text).filter { wording.day(it, today) != null }.map { it.value }.toList()
        }.toMutableList()
        named(text, today)?.let { found += it.first.value }
        twoDays(text) { month, first, last -> "$month $first $last".also { found += it } }
        return found.flatMap { AssistantEngine.normalize(it).split(' ') }.filter { it.isNotBlank() }
    }

    /**
     * The day that is called by its name, "on Christmas Eve", "an Silvester" - where no other one is named beside
     * it: "Am Freitag für Weihnachten einkaufen" is about the Friday.
     */
    private fun named(text: String, today: LocalDate): Pair<MatchResult, LocalDate>? {
        if (!AssistantNamedDays.mayStandIn(text)) return null
        // "New Year's Eve" is not New Year.
        val match = NAMED_DAY.find(text.replace(APOSTROPHE, " ")) ?: return null
        val name = match.groupValues.drop(1).first { it.isNotEmpty() }
        // "Schreib an Nikolaus" is about somebody.
        if (name in ALSO_PEOPLE && text.take(match.range.first).endsWith("an ") && TO_SOMEBODY.containsMatchIn(text) || OTHER_DAY.containsMatchIn(text.removeRange(match.range))) return null
        return AssistantNamedDays.day(name, today)?.let { match to it }
    }

    private val APOSTROPHE = Regex("['’]")
    private val ALSO_PEOPLE = setOf("nikolaus", "silvester")
    private val TO_SOMEBODY = Regex("""\b(?:schreib|schick|send|mail|nachricht)""")

    private val NAMED_DAY by lazy {
        Regex(
            """(?:(?<=\b(?:an|am|zu|ab|bis|on|at|by|until|till|w|we|na|o)\s)(?:the\s+)?(${AssistantNamedDays.PATTERN})|""" +
                // Said by itself it can only be the day: "Heiligabend um sechs".
                """\b(${AssistantNamedDays.ALONE}))\b"""
        )
    }
    private val OTHER_DAY by lazy {
        Regex(
            // "Aunt May" is somebody.
            """\b(?!may\b)(?:$MONTH_NAMES)|\bmay\s+\d|\d\w*\s+(?:of\s+)?may\b|\d{1,2}\.\d{1,2}|\b(?:montag|dienstag|mittwoch|donnerstag|freitag|samstag|sonnabend|sonntag|(?:mon|tues|wednes|thurs|fri|satur|sun)day|""" +
                """poniedzial\w+|wtor\w+|srod\w+|czwart\w+|piat\w+|sobot\w|niedziel\w|pondel\w+|uter\w+|stred\w|ctvrt\w+|patek|patku|nedel\w|""" +
                """heute|morgen|uebermorgen|today|tomorrow|tonight|dzis|dzisiaj|jutro|pojutrze|dnes|dneska|zitra|pozitri|week|woche|tydzien|tygodni\w|tyden|tydn\w)\b"""
        )
    }

    /** "July 4 to 18": the month is said once, and before both. */
    private fun twoDays(text: String, write: (String, String, String) -> String): String =
        if (!FROM_MONTH_NAME.containsMatchIn(text)) text else TWO_DAYS.replace(text) { match ->
            val (month, first, last) = match.destructured
            if (AssistantPeriods.monthOf(month) == null || month.last() == 's') match.value else write(month, first, last)
        }

    private val FROM_MONTH_NAME by lazy { Regex(MONTH_NAMES) }
    private val TWO_DAYS = Regex(
        """\b([a-z]{3,})\s+(\d{1,2})(?:st|nd|rd|th)?\s*(?:to|till|until|through|-|–)\s*(?:the\s+)?(\d{1,2})(?:st|nd|rd|th)?\b(?!\s*(?:[:.]\d|am\b|pm\b|uhr|o'clock))"""
    )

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

    /** The day [weeks] after the coming [word]: "Friday week" is not this Friday, but the next. */
    private fun afterWeeks(word: String, weeks: String, today: LocalDate): LocalDate? =
        base(word, today)?.plusDays(if (weeks.startsWith("fort")) 2 * DAYS_IN_WEEK else DAYS_IN_WEEK)

    private val shapes: List<Shape> by lazy {
        val ordinals = ORDINALS.keys.sortedByDescending { it.length }.joinToString("|")
        // The longest there is, and never half of it: "dvacátého prvního" is the twenty-first, and no first month.
        val whole = "(?>$ordinals)"
        val months = ORDINALS.filterValues { it <= MONTHS_IN_YEAR }.keys.sortedByDescending { it.length }.joinToString("|")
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
            // "za tydzień w środę", "ve středu za týden": Czech and Polish leave the "one" out.
            Shape(Regex("""\bza\s"""), Regex("""\bza\s+(?:tydzien|tyden)\s+(?:(?:w|we|v|ve)\s+)?$DAY\b""")) { match, today ->
                afterWeeks(match.groupValues[1], "week", today)
            },
            Shape(Regex("""\bza\s"""), Regex("""\b$near\s+za\s+(?:tydzien|tyden)\b""")) { match, today -> afterWeeks(match.groupValues[1], "week", today) },
            // "A week on Tuesday", "a fortnight tomorrow", "Friday week" - and "the Friday week planning" is none.
            Shape(Regex("week|fortnight"), Regex("""\b(?:(?:a\s+)?(week|fortnight)\s+on|a\s+(week|fortnight))\s+$near\b""")) { match, today ->
                afterWeeks(match.groupValues[3], match.groupValues[1] + match.groupValues[2], today)
            },
            Shape(
                Regex("week|fortnight"),
                Regex("""\b$near\s+(week|fortnight)\b(?=\s*(?:$|[,.;!?]|\d|(?:at|from|by|for|in|i|we|until|till|around|about|noon|please)\b))""")
            ) { match, today -> afterWeeks(match.groupValues[1], match.groupValues[3], today) },
            Shape(Regex("fortnight"), Regex("""\b(?:in|within)\s+(?:a|one)\s+fortnight(?:'?s\s+time)?\b""")) { _, today -> today.plusDays(2 * DAYS_IN_WEEK) },
            // "In two weeks' time" is in two weeks.
            Shape(Regex("time"), Regex("""\bin\s+$COUNT\s+(days?|weeks?)(?:'s|s'|')?\s+time\b""")) { match, today ->
                later(today, match.groupValues[1], match.groupValues[2])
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
            // "from the 4th to the 18th of July", "od 4 do 18 lipca": the same in digits.
            Shape(
                Regex(MONTH_NAMES),
                Regex(
                    """(?<![\d.:,])\b(\d{1,2})(?:\.|st\b|nd\b|rd\b|th\b)?(?=\s*(?:bis|to|till|until|through|do|az|-|–|and|und|i|a)\s*(?:zum\s+|the\s+)?""" +
                        """\d{1,2}(?:\.|st|nd|rd|th)?\s*(?:of\s+)?([a-z]+)\b(?:\s+(\d{4})\b)?)"""
                ),
                isYearless = ::isYearLeftOut
            ) { match, today ->
                val month = AssistantPeriods.monthOf(match.groupValues[2]) ?: return@Shape null
                LocalDate.of(match.groupValues[3].toIntOrNull() ?: today.year, month, match.groupValues[1].toInt())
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
            // "Haircut 4/22": what cannot be a month is the day.
            Shape(Regex("\\d/\\d"), Regex("""(?<![\d/.])(\d{1,2})/(\d{1,2})(?:/(\d{4}))?(?![\d/])"""), isYearless = ::isYearLeftOut) { match, today ->
                val (first, second) = match.groupValues.drop(1).map { it.toIntOrNull() ?: 0 }
                val (day, month) = when {
                    second in MONTHS_IN_YEAR + 1..LONGEST_MONTH && first in 1..MONTHS_IN_YEAR -> second to first
                    first in MONTHS_IN_YEAR + 1..LONGEST_MONTH && second in 1..MONTHS_IN_YEAR -> first to second
                    else -> return@Shape null
                }
                LocalDate.of(match.groupValues[3].toIntOrNull() ?: today.year, month, day)
            },
            // "Am zwölften Fünften", "dvanáctého pátý": the month by its number as well.
            Shape(
                Regex("""\b(?:am|vom|zum|den|der|\p{L}+[eiy]ho|\p{L}+ego)\s"""),
                Regex("""(?:(?<=\b(?:am|vom|zum|den|der|bis)\s)|\b(?=\p{L}+(?:[eiy]ho|ego)\s))($whole)\s+($months)\b(?!\s+(?:[a-z]*tag|woche|monat|mal|dnia|dne|den|dzien|tydzien|tyden|$DAY)\b)"""),
                unless = Regex("""\b(?:$MONTH_NAMES)"""), isYearless = { true }
            ) { match, today -> LocalDate.of(today.year, ORDINALS.getValue(match.groupValues[2]), ORDINALS.getValue(match.groupValues[1])) },
            // "Siedemnastego przychodzi hydraulik", "Sedmnáctého přijede babička": by itself in front, the day of a month.
            Shape(
                Regex("""^\s*(?:(?:a|i|tak|no|to|na|od|kolem|okolo|dne|dnia)\s+)?\p{L}+(?:ego|[eiy]ho)\s"""),
                Regex("""(?:(?<=^\s{0,3}(?:(?:a|i|tak|no|to|na|od|kolem|okolo|dne|dnia)\s)?)|(?<=\b(?:do|az do)\s))($whole)(?=\s|$)(?!\s+(?:$ordinals|dnia|dne|razu|roku|wieku|stoleti|tygodnia|tydne|miesiaca|mesice|pietra|patra|dziecka|ditete)\b)"""),
                unless = Regex("""\b(?:$MONTH_NAMES)""")
            ) { match, today ->
                val day = ORDINALS.getValue(match.groupValues[1])
                comingDay(day, today)
            },
            // "am 15.", "am Fünfzehnten", "on the 15th": the coming one. Not "am 3. Tag" and nothing
            // that has its month somewhere else in the sentence.
            Shape(
                Regex("""\bam\s|\bvom\s|\bzum\s|\bden\s|\bthe\s|\bdne\s"""),
                Regex(
                    """(?<=\b(?:am|vom|zum|fuer den|bis zum|on the|by the|for the|from the|to the|until the|till the|before the|dne)\s)(?:(\d{1,2})(?:\.(?!\d)|st\b|nd\b|rd\b|th\b)|($ordinals)\b)""" +
                        """(?!\s*(?:\d|[a-z]*tag|woche|monat|mal\b|stock|advent|weihnacht|versuch|platz|floor|time|day|week|month|try|bis\b|$DAY))"""
                ),
                unless = Regex("""\b(?:$MONTH_NAMES)""")
            ) { match, today ->
                comingDay(match.groupValues[1].toIntOrNull() ?: ORDINALS[match.groupValues[2]] ?: return@Shape null, today)
            }
        )
    }

    /** The next [day] of a month from [today] on, in the first month that has one. */
    private fun comingDay(day: Int, today: LocalDate): LocalDate? =
        generateSequence(today.withDayOfMonth(1)) { it.plusMonths(1) }.take(MONTHS_IN_YEAR)
            .firstNotNullOfOrNull { first -> runCatching { first.withDayOfMonth(day) }.getOrNull()?.takeIf { it >= today } }

    /** The year stands in the third group of these. */
    private fun isYearLeftOut(match: MatchResult): Boolean = match.groupValues[3].isEmpty()

    private fun weekday(word: String, today: LocalDate): DayOfWeek? = base(word, today)?.dayOfWeek

    private const val DAYS_IN_WEEK = 7L
    private const val MONTHS_IN_YEAR = 12
    private const val LONGEST_MONTH = 31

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
            // "Dwudziesty czwarty grudnia", said the way it is counted.
            val counted = "pierwszy drugi trzeci czwarty piaty szosty siodmy osmy dziewiaty"
            all(1, "$counted dziesiaty jedenasty dwunasty trzynasty czternasty pietnasty szesnasty siedemnasty osiemnasty dziewietnasty dwudziesty")
            counted.split(' ').forEachIndexed { at, word -> put("dwudziesty $word", 21 + at) }
            put("trzydziesty", 30)
            put("trzydziesty pierwszy", 31)
            val czech = "prvniho druheho tretiho ctvrteho pateho sesteho sedmeho osmeho devateho"
            all(1, "$czech desateho jedenacteho dvanacteho trinacteho ctrnacteho patnacteho sestnacteho sedmnacteho osmnacteho devatenacteho dvacateho")
            czech.split(' ').forEachIndexed { at, word -> put("dvacateho $word", 21 + at) }
            put("tricateho", 30)
            put("tricateho prvniho", 31)
            // "Čtyřiadvacátého", the ones in front.
            "jedna dvaa tria ctyria peta sesta sedma osma deveta".split(' ').forEachIndexed { at, ones -> put(ones + "dvacateho", 21 + at) }
            listOf("jednatricateho", "jedenatricateho").forEach { put(it, 31) }
            // "Třináctýho", as it is said.
            keys.filter { it.endsWith("eho") }.forEach { word -> put(word.replace("eho", "yho"), getValue(word)) }
            // The first weekdays of a month, in the forms they are counted in.
            all(1, "pierwsza druga trzecia czwarta piata")
            all(1, "prvni druhy treti ctvrty paty sesty sedmy osmy devaty desaty jedenacty dvanacty")
            all(1, "prvni druhou treti ctvrtou patou")
        }
    }
}
