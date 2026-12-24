package com.nmd.assistantkit.core

import java.text.Normalizer
import java.time.LocalDate
import java.time.temporal.ChronoUnit

/**
 * The two ends of an instruction that moves something from one day to another.
 *
 * @property from the day it starts at, or is taken from.
 * @property to the day it ends at, or is put onto.
 */
data class AssistantDayRoles(val from: LocalDate?, val to: LocalDate?) {

    /** Whether both ends are settled. */
    val isComplete: Boolean
        get() = from != null && to != null
}

/**
 * The dates named in a sentence.
 *
 * **Why this is in the module.** [AssistantPeriods] already knows the day words of all four
 * languages, but it expects them spelled the way the lists are written. What the user types is
 * neither lowercase nor free of accents, and a single day is not the same question as a stretch
 * of days. Every host app would otherwise write these thirty lines again - and the first one to
 * forget the accents would understand "zítra" in one skill and not in the next.
 *
 * **What stays outside.** Which skill asks for a date, and what it does with the answer, is the
 * app's business. This object reads dates and nothing else: intent recognition and parameter
 * reading are deliberately separate, so a flow can ask again without the sentence being matched
 * a second time.
 */
object AssistantDates {

    /**
     * The one day [text] names - or `null` when it names none or several.
     *
     * **Two ways a text names a day.** It writes one down ("morgen", "12.09.") - that is what
     * [days] reads - or it describes one that has to be worked out ("in zwei Wochen"). The second
     * kind is only asked about when the first found **nothing**: a sentence with two written dates
     * in it names two days, and picking one of them because a period reader happened to match would
     * be a guess dressed up as a reading.
     *
     * @param ahead whether only a day still to come can be meant, as in a reminder: "am 5. Januar", said in
     * December, is the coming one then and not the last. A written year stays as it is.
     */
    fun day(text: String, today: LocalDate = Assistant.today(), ahead: Boolean = false): LocalDate? {
        val written = days(text, today, ahead)

        if (written.isNotEmpty()) return written.singleOrNull()

        return AssistantPeriods.computed(normalize(text), today)
            ?.takeIf { it.from == it.to }
            ?.from
    }

    /** Every day [text] names, in the order they appear. For [ahead] see [day]. */
    fun days(text: String, today: LocalDate = Assistant.today(), ahead: Boolean = false): List<LocalDate> =
        AssistantPeriods.writtenDays(normalize(text), today)
            .map { if (ahead && it.isYearless && it.date < today) it.date.plusYears(1) else it.date }

    /**
     * Which day is meant as the start and which as the end.
     *
     * **Why the order of appearance is not enough.** "Kopiere die Arbeitszeit von gestern auf
     * morgen" and "Kopiere auf morgen die Arbeitszeit von gestern" are the same instruction and
     * used to be read as opposite ones: [days] returns the days in the order they stand, and the
     * second sentence puts them the other way round. A booking landing in the wrong week is the
     * kind of mistake that is noticed a month later, by somebody else.
     *
     * **What decides instead is the word in front of the date.** German marks the two ends: "von",
     * "vom", "ab", "seit" open a span, "auf", "bis", "nach" close it. The same in the other three
     * languages. A date with no word in front of it fills whichever end is still free, in the order
     * it stands - which is exactly the old behaviour, and it is right whenever nobody said
     * otherwise.
     *
     * @return the start and the end; either can be `null` when the text names only one day.
     */
    fun roles(text: String, today: LocalDate = Assistant.today()): AssistantDayRoles {
        val normalized = AssistantPeriods.fold(text)
        val words = normalized.split(WHITESPACE).filter { it.isNotBlank() }

        var start: LocalDate? = null
        var end: LocalDate? = null
        val loose = mutableListOf<LocalDate>()

        words.forEachIndexed { at, word ->
            val day = days(word, today).singleOrNull() ?: return@forEachIndexed
            val before = words.getOrNull(at - 1).orEmpty()

            when (before) {
                in OPENS if start == null -> start = day
                in CLOSES if end == null -> end = day
                else -> loose += day
            }
        }

        loose.forEach { day ->
            when {
                start == null -> start = day
                end == null -> end = day
            }
        }

        return AssistantDayRoles(from = start, to = end)
    }

    /** The words that open a span - the date behind them is the start. */
    private val OPENS = setOf("von", "vom", "ab", "seit", "from", "since", "od", "ze")

    /** And the words that close one. */
    private val CLOSES = setOf("auf", "bis", "nach", "to", "until", "till", "do", "na")

    /** Both kinds together - the words a span is written with, and nothing but a span. */
    internal val CONNECTORS: Set<String> = OPENS + CLOSES

    private val WHITESPACE = Regex("""\s+""")

    /**
     * The stretch of days [text] asks for - or `null` when it has to be asked about.
     *
     * Explicit endpoints take precedence over a relative word occurring inside the range: "vom
     * 12.09. bis 20.09." names both ends itself, and a "diese Woche" somewhere in the same
     * sentence must not overrule them.
     *
     * A named period is trimmed to its working days, because "Urlaub für nächste Woche" means
     * Monday to Friday (see [AssistantPeriod.workingDays]). Anything left open stays `null`: a
     * question back is better than a range that ends on a day nobody named.
     *
     * **Dates without a year.** [days] reads "21.12." in the current year, and so does this - until
     * the span would run backwards. "Vom 21.12. bis 02.01." crosses New Year, it does not end
     * before it starts:
     *
     * - One end has its year written, the other has not: the loose end moves next to the fixed one
     *   ("vom 21.12.2026 bis 02.01." ends on 02.01.2027). A written year is never changed.
     * - Both are loose: of the two spans that fit - the one around the last New Year and the one
     *   around the next - the one nearer to [today] is taken, or with [ahead] the first one that
     *   has not ended yet.
     * - Both years are written and still backwards: that is a mistake, not a New Year, and it stays
     *   a question.
     *
     * @param ahead whether the question can only be about days still to come - "Reicht mein Urlaub
     * vom 02.01. bis 05.01.?" asked in September means the coming January; a report of hours means
     * the one it always meant. With it, a span whose dates are all loose and which is already over
     * moves into the next year. Written years stay as written.
     */
    fun range(
        text: String,
        today: LocalDate = Assistant.today(),
        ahead: Boolean = false
    ): ClosedRange<LocalDate>? {
        // "Ab Montag für drei Tage": one day and a length are a span as well as two days are.
        AssistantPeriods.forDays(normalize(text), today)?.let { return it }

        val written = AssistantPeriods.writtenDays(normalize(text), today)
        if (written.size >= 2) {
            return if (written.size == 2) span(written[0], written[1], today, ahead) else null
        }

        val period = AssistantPeriods.read(normalize(text), today) ?: return null
        // "Morgens" is a time of day; "ab morgen" still lacks its other endpoint.
        if (period.from == period.to &&
            (written.isEmpty() || AssistantEngine.tokenize(text).any { it in OPEN_RANGE })
        ) return null
        return period.workingDays.let { it.from..it.to }
    }

    /** Two written days as a span - see [range] for how a missing year is filled in. */
    private fun span(
        first: AssistantWrittenDay,
        second: AssistantWrittenDay,
        today: LocalDate,
        ahead: Boolean
    ): ClosedRange<LocalDate>? {
        var from = first.date
        var to = second.date

        if (first.isYearless && second.isYearless) {
            if (to < from) {
                // Across New Year: the last one or the next one.
                val last = from.minusYears(1)..to
                val next = from..to.plusYears(1)

                return when {
                    ahead -> if (last.endInclusive >= today) last else next
                    distance(last, today) < distance(next, today) -> last
                    else -> next
                }
            }

            return if (ahead && to < today) from.plusYears(1)..to.plusYears(1) else from..to
        }

        if (to < from) {
            when {
                second.isYearless -> to = to.withYear(from.year)
                    .let { if (it < from) it.plusYears(1) else it }

                first.isYearless -> from = from.withYear(to.year)
                    .let { if (it > to) it.minusYears(1) else it }
            }
        }

        return if (from <= to) from..to else null
    }

    /** How many days lie between [today] and the span - none when it contains [today]. */
    private fun distance(span: ClosedRange<LocalDate>, today: LocalDate): Long = when {
        today < span.start -> ChronoUnit.DAYS.between(today, span.start)
        today > span.endInclusive -> ChronoUnit.DAYS.between(span.endInclusive, today)
        else -> 0L
    }

    /**
     * What the period lists expect to see.
     *
     * Umlauts are spelled out the way [AssistantEngine.normalize] does it, and Czech and Polish
     * accents are dropped - "zítra" and "zitra" are the same day. Punctuation is kept: a date
     * needs its dots, and without them "12.09." would fall apart into two numbers.
     */
    internal fun normalize(text: String): String = Normalizer.normalize(
        text.lowercase().replace("ä", "ae").replace("ö", "oe").replace("ü", "ue")
            .replace("ß", "ss")
            // The Polish l with a stroke is a letter of its own and does not decompose.
            .replace("ł", "l"),
        Normalizer.Form.NFD
    ).replace(DIACRITICS, "")

    private val DIACRITICS = Regex("\\p{M}+")

    /** Words that name one end of a range and leave the other one open. */
    private val OPEN_RANGE = setOf("ab", "bis", "seit", "from", "until", "since", "od", "do")
}