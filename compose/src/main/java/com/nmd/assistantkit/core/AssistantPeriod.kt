package com.nmd.assistantkit.core

import com.nmd.assistantkit.R
import com.nmd.assistantkit.core.AssistantPeriods.day
import com.nmd.assistantkit.core.AssistantPeriods.dayOfMonthAt
import com.nmd.assistantkit.text.UiText
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.format.TextStyle
import java.time.temporal.TemporalAdjusters
import java.util.Locale

/**
 * A stretch of days named in a sentence.
 *
 * @property from First day, inclusive.
 * @property to Last day, inclusive.
 * @property label What to call it in an answer - "diese Woche", not "12.09. bis 18.09.".
 */
data class AssistantPeriod(
    val from: LocalDate,
    val to: LocalDate,
    val label: UiText
) {

    /**
     * The same stretch, trimmed to working days.
     *
     * "Trage mir Urlaub für diese Woche ein" means Monday to Friday. Nobody requests leave for a
     * Sunday, and a request that includes one is refused by the backend or silently swallows two
     * days of the allowance depending on the rules - either way not what was asked for.
     *
     * A period that falls **entirely** on a weekend is left alone: then the weekend really was
     * what was meant, and the backend is the right place to say no.
     */
    val workingDays: AssistantPeriod
        get() {
            val start = generateSequence(from) { it.plusDays(1) }
                .take(LENGTH_LIMIT)
                .firstOrNull { it <= to && !it.isWeekend }
                ?: return this

            val end = generateSequence(to) { it.minusDays(1) }
                .take(LENGTH_LIMIT)
                .firstOrNull { it >= start && !it.isWeekend }
                ?: return this

            return copy(from = start, to = end)
        }

    /** Whether a day falls inside. */
    operator fun contains(day: LocalDate): Boolean = day in from..to

    private val LocalDate.isWeekend: Boolean
        get() = dayOfWeek == DayOfWeek.SATURDAY || dayOfWeek == DayOfWeek.SUNDAY

    private companion object {

        /** A period is never longer than a year; the sequences stop well before that. */
        const val LENGTH_LIMIT = 400
    }
}

/**
 * One day as the sentence wrote it.
 *
 * @property date the day, in the current year where no year was written.
 * @property isYearless whether the year was left out - "21.12." rather than "21.12.2026". Only such
 * a day may be moved into another year by a reading that knows which one was meant.
 */
internal data class AssistantWrittenDay(val date: LocalDate, val isYearless: Boolean)

/**
 * Reads a period out of what the user said.
 *
 * **Why this is shared.** "Diese Woche" means the same thing whether it is asked about working
 * times or requested as leave. Written once, both understand every wording the other does, and a
 * new word added here reaches every skill at once. Written twice, the assistant would understand
 * "letzte Woche" in one place and not in the other, which reads to the user as the assistant
 * being unreliable rather than incomplete.
 *
 * **Why weeks start on Monday.** ISO, like the rest of the app - the week view of the working
 * times counts the same way, and an answer that disagreed with the screen it points at would be
 * worse than no answer.
 */
object AssistantPeriods {

    /**
     * The period named in [text] - or `null` when none is.
     *
     * The order runs from the most specific wording to the least: "vorletzte Woche" contains
     * "letzte Woche", and "übermorgen" contains "morgen". Whoever matches first wins, so the
     * longer phrase has to be asked about first.
     *
     * @param today The day everything is counted from; a parameter so a test does not have to
     * wait for tomorrow.
     */
    fun read(text: String, today: LocalDate = Assistant.today()): AssistantPeriod? {
        val lower = fold(text)

        val monday = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))

        // The two computed wordings first: both name a week or a day outright, and a "Woche"
        // inside them would otherwise be read as "diese Woche".
        computed(lower, today)?.let { return it }

        // "Nächste Woche Dienstag" is one day of that week and not the whole of it.
        val shift = weekShift(lower)
        if (shift != null) {
            weekdays(lower, today).singleOrNull()?.let { named ->
                return AssistantPeriod(from = named.date, to = named.date, label = named.label)
            }
        }

        return when {
            shift != null -> week(monday.plusWeeks(shift.toLong()), shift)

            names(lower, WORD_LAST_MONTH) -> month(
                today.minusMonths(1),
                R.string.assistant_period_last_month
            )

            names(lower, WORD_THIS_MONTH) -> month(
                today,
                R.string.assistant_period_this_month
            )

            names(lower, WORD_NEXT_MONTH) -> wholeMonth(today.plusMonths(1).withDayOfMonth(1))

            names(lower, WORD_AFTER_TOMORROW) -> day(
                today.plusDays(2),
                R.string.assistant_date_after_tomorrow
            )

            names(lower, WORD_BEFORE_YESTERDAY) -> day(
                today.minusDays(2),
                R.string.assistant_date_before_yesterday
            )

            // The whole word: "morgens" is a time of day.
            names(lower, WORD_TOMORROW, whole = true) || names(lower, WORD_OF_TOMORROW) -> day(
                today.plusDays(1),
                R.string.assistant_date_tomorrow
            )

            names(lower, WORD_YESTERDAY) -> day(
                today.minusDays(1),
                R.string.assistant_date_yesterday
            )

            names(lower, WORD_TODAY) || TONIGHT.containsMatchIn(lower) -> day(
                today,
                R.string.assistant_date_today
            )

            // Last, because every other wording is more specific: "naechste Woche" is a week and
            // not the Monday in it, and "morgen" is a day of its own however many weekday words
            // stand around it.
            else -> weekdays(lower, today).firstOrNull()?.let { named ->
                AssistantPeriod(from = named.date, to = named.date, label = named.label)
            } ?: namedMonth(lower, today)
        }
    }

    /**
     * The spelling every reading here works on: lowercase, umlauts spelled out, Czech and Polish
     * accents dropped, a clock time with a dot written with a colon ("8.10 Uhr" is no date) - and
     * "heute Morgen" with its morning named as one.
     *
     * **"Morgen" is two words.** Behind "heute", "gestern", "guten", "am" or a weekday it is the
     * morning and not the day after: "Guten Morgen, was steht heute an" asked about tomorrow.
     */
    internal fun fold(text: String): String = folded[text]
    private val folded by lazy { AssistantMemo<String, String>(MOST_TEXTS, ::spelled) }
    private fun spelled(text: String): String = AssistantDayTypos.repairedIn(AssistantTimes.colons(AssistantDates.normalize(AssistantShortDays.spelledOut(text))))
        .replace(MORNING, "$1 frueh").replace(THIS_PART, "today $1")

    private val THIS_PART = Regex("""\bthis\s+(morning|afternoon|evening)\b""")

    private val MORNING = Regex(
        """\b(heute|gestern|vorgestern|guten|am|jeden|diesen|montag|dienstag|mittwoch|donnerstag|""" +
                """freitag|samstag|sonnabend|sonntag)\s+morgen\b(?!\s+uebermorgen)"""
    )

    /**
     * Whether one of [phrases] stands in [text] as a word of its own - "übernächste Woche" does not
     * name the next one. An ending may follow ("heutige"), unless the [whole] word is asked for.
     */
    private fun names(text: String, phrases: List<String>, whole: Boolean = false): Boolean =
        phrases.any { phrase ->
            generateSequence(text.indexOf(phrase)) { text.indexOf(phrase, it + 1) }
                .takeWhile { it >= 0 }
                .any { at ->
                    val end = at + phrase.length
                    (at == 0 || !text[at - 1].isLetter()) &&
                            (!whole || end == text.length || !text[end].isLetter())
                }
        }

    /** How many weeks from this one the week named in [text] lies - `null` when it names none. */
    private fun weekShift(text: String): Int? = when {
        names(text, WORD_WEEK_BEFORE_LAST) -> -2
        names(text, WORD_WEEK_AFTER_NEXT) -> 2
        names(text, WORD_LAST_WEEK) -> -1
        names(text, WORD_NEXT_WEEK) -> 1
        names(text, WORD_THIS_WEEK) -> 0
        else -> null
    }

    /**
     * A month named on its own - "im September" - as the whole of that month in the running year.
     *
     * Asked on the phone: "Und im September?" after the hours of this week was taken as a
     * follow-up (the month is a period word) and then answered for today, because only "dieser"
     * and "letzter Monat" were read as months. A number in front makes it a day ("21. September"),
     * which is not this; and the short names ("Mai", "may", "maj") count only behind "im", "in",
     * "w" or "v" - "may I" and "Mail" name no month.
     */
    private fun namedMonth(lower: String, today: LocalDate): AssistantPeriod? {
        val tokens = lower.split(TOKEN_SEPARATORS).filter { it.isNotBlank() }

        tokens.forEachIndexed { at, token ->
            val month = monthOf(token) ?: return@forEachIndexed
            val before = tokens.getOrNull(at - 1)
            if (before != null && plainNumber(before) != null) return@forEachIndexed
            if (token.length < LONG_MONTH && before !in MONTH_LEADS) return@forEachIndexed

            // "Im Dezember 2025" says which one.
            val year = yearAt(tokens, at + 1) ?: today.year
            return wholeMonth(LocalDate.of(year, month, 1))
        }

        return null
    }

    /** The month that begins on [first], called by its name and year. */
    private fun wholeMonth(first: LocalDate) = AssistantPeriod(
        from = first,
        to = first.with(TemporalAdjusters.lastDayOfMonth()),
        label = UiText.StringResource(
            R.string.assistant_period_named_month,
            UiText.DynamicString(
                first.month.getDisplayName(TextStyle.FULL_STANDALONE, Locale.getDefault())
            ),
            first.year
        )
    )

    /** The token at [at] as a written year - "2026" and nothing shorter. */
    private fun yearAt(tokens: List<String>, at: Int): Int? = tokens.getOrNull(at)
        ?.trimEnd(DOT_CHARACTER)
        ?.takeIf { it.length == YEAR_DIGITS }
        ?.toIntOrNull()
        ?.takeIf { it in YEARS }

    private const val YEAR_DIGITS = 4
    private val YEARS = 1900..2199

    /** Shorter month keys than this are ordinary words too ("mai", "may") and need a lead. */
    private const val LONG_MONTH = 4

    /** The words a bare month stands behind. */
    private val MONTH_LEADS = setOf("im", "in", "w", "v", "ve")

    /** The month names that are an everyday word as well - "may I", never a date by themselves. */
    private val WORDS_TOO = setOf("may")

    /**
     * The wordings that have to be **worked out** rather than looked up: "in zwei Wochen", "KW 42".
     *
     * Kept apart from [read] so that a caller can ask for exactly these. [read] matches its day
     * words with `contains`, which is right for a period inside a sentence and far too loose for a
     * single day: "morgens" is a time of day and contains "morgen".
     */
    fun computed(text: String, today: LocalDate = Assistant.today()): AssistantPeriod? {
        val lower = fold(text)

        return calendarWeek(lower, today) ?: ahead(lower, today) ?: ago(lower, today)
            ?: lastDays(lower, today) ?: weekend(lower, today)
    }

    /**
     * "Am Wochenende", "next weekend" - Saturday and Sunday of the week meant.
     *
     * "Nächstes" counts by the week like [weekdays] does; "kommendes" is the one ahead.
     */
    private fun weekend(text: String, today: LocalDate): AssistantPeriod? {
        val which = WEEKEND_NAMED.find(text)?.groupValues?.get(1) ?: return null
        val shift = when {
            which.startsWith("kommend") -> 0L
            WORD_NEXT.any { which.startsWith(it) } -> 1L
            WORD_LAST.any { which.startsWith(it) } -> -1L
            else -> 0L
        }
        val saturday = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
            .plusWeeks(shift).with(TemporalAdjusters.next(DayOfWeek.SATURDAY))

        return span(saturday, saturday.plusDays(1))
    }

    /** A stretch without a name of its own, called by its two days. */
    private fun span(from: LocalDate, to: LocalDate) = AssistantPeriod(
        from = from,
        to = to,
        label = UiText.DynamicString(written(from) + SPAN_DASH + written(to))
    )

    /**
     * "Die letzten drei Arbeitstage", "the last 5 days" - the days just behind [today].
     *
     * Today is not one of them: "die letzten drei Tage" are the ones that are over. Working days
     * skip Saturday and Sunday and nothing else - the public holidays of the region are the
     * backend's, and a reader of words does not know them.
     */
    private fun lastDays(text: String, today: LocalDate): AssistantPeriod? {
        val match = LAST_DAYS.find(text) ?: return null
        val count = count(match.groupValues[1]) ?: return null
        val working = WORKING_UNITS.any { match.groupValues[2].startsWith(it) }

        val days = generateSequence(today.minusDays(1)) { it.minusDays(1) }
            .filter { !working || it.dayOfWeek !in WEEKEND }
            .take(count)
            .toList()

        return span(days.last(), days.first())
    }

    /**
     * "Ab Montag für drei Tage" - the stretch that starts on the day named and lasts N **working**
     * days.
     *
     * **Working days, not calendar days.** "Ab Donnerstag für drei Tage" is Thursday, Friday and
     * Monday to somebody taking leave or booking hours, never Thursday to Saturday. The range runs
     * to the last of those days; the operation's own check counts the days off again.
     *
     * @return `null` when the sentence has no "für N Tage" or names no single start day.
     */
    internal fun forDays(text: String, today: LocalDate): ClosedRange<LocalDate>? {
        val match = FOR_DAYS.find(text) ?: return null
        val count = count(match.groupValues[1]) ?: return null
        val rest = text.removeRange(match.range)

        val start = writtenDays(rest, today).singleOrNull()?.date
            ?: read(rest, today)?.takeIf { it.from == it.to }?.from
            ?: return null

        val end = generateSequence(start) { it.plusDays(1) }
            .filter { it.dayOfWeek !in WEEKEND }
            .take(count)
            .last()

        return start..end
    }

    /** A written or spoken count, 1 to [MAX_AHEAD]. */
    internal fun count(written: String): Int? =
        (written.toIntOrNull() ?: NUMBERS[written] ?: AssistantNumbers.of(written))?.takeIf { it in 1..MAX_AHEAD }

    /**
     * "KW 42" - one calendar week of the running year.
     *
     * ISO, like everything else here: the week starts on Monday and week one is the one holding the
     * first Thursday. A number outside 1..53 is not a calendar week and is left alone.
     */
    private fun calendarWeek(text: String, today: LocalDate): AssistantPeriod? {
        val week = CALENDAR_WEEK.find(text)?.groupValues?.get(1)?.toIntOrNull() ?: return null
        if (week !in 1..MAX_WEEK) return null

        val start = LocalDate.of(today.year, 1, 4)
            .with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
            .plusWeeks((week - 1).toLong())

        return AssistantPeriod(
            from = start,
            to = start.plusDays(DAYS_IN_WEEK - 1),
            label = UiText.DynamicString(CALENDAR_WEEK_LABEL + week)
        )
    }

    /**
     * "In zwei Wochen", "in 3 Tagen", "in einem Monat".
     *
     * **Why the number words are written out.** People say "in zwei Wochen" far more often than
     * "in 2 Wochen", and speech recognition writes what it hears.
     *
     * A week named this way is **one day** and not a stretch: "in zwei Wochen" points at a day two
     * weeks out, and turning it into a seven-day span would book six days nobody asked for.
     */
    private fun ahead(text: String, today: LocalDate): AssistantPeriod? {
        HALF_YEAR.find(text)?.let { return single(today.plusMonths(MONTHS_IN_HALF_YEAR)) }
        val match = AHEAD.find(text) ?: return null

        // "Za týden", "za tydzień" - Czech and Polish leave the "one" out.
        val one = match.groupValues[3]
        val count = if (one.isNotEmpty()) 1 else count(match.groupValues[1]) ?: return null

        return single(shifted(today, count.toLong(), one.ifEmpty { match.groupValues[2] }))
    }

    /** "Vor drei Tagen", "two weeks ago", "3 dni temu", "před týdnem" - the same way back. */
    private fun ago(text: String, today: LocalDate): AssistantPeriod? {
        AGO.find(text)?.let { match ->
            val one = match.groupValues[3]
            val count = if (one.isNotEmpty()) 1 else count(match.groupValues[1])
            if (count != null) {
                return single(shifted(today, -count.toLong(), one.ifEmpty { match.groupValues[2] }))
            }
        }

        val match = if ("ago" in text || "temu" in text) AGO_BEHIND.find(text) ?: return null else return null
        val one = match.groupValues[3]
        val count = if (one.isNotEmpty()) 1 else count(match.groupValues[1]) ?: return null
        return single(shifted(today, -count.toLong(), one.ifEmpty { match.groupValues[2] }))
    }

    /** [today] moved by [count] of the [unit] as it was written. */
    private fun shifted(today: LocalDate, count: Long, unit: String): LocalDate = when {
        DAY_UNITS.any { unit.startsWith(it) } -> today.plusDays(count)
        WEEK_UNITS.any { unit.startsWith(it) } -> today.plusWeeks(count)
        YEAR_UNITS.any { unit.startsWith(it) } -> today.plusYears(count)
        else -> today.plusMonths(count)
    }

    private fun single(day: LocalDate) =
        AssistantPeriod(from = day, to = day, label = UiText.DynamicString(written(day)))

    /** A date in the device's own writing - the module spells no month out itself. */
    private fun written(day: LocalDate): String = day.format(
        java.time.format.DateTimeFormatter
            .ofLocalizedDate(java.time.format.FormatStyle.MEDIUM)
            .withLocale(Locale.getDefault())
    )

    /**
     * The weekdays a sentence names, in their order, each with the word to call it by.
     *
     * **Which Monday.** A bare "am Montag" is the **coming** one, today included - that is what
     * somebody standing on a Monday morning means by it. "Naechsten Montag" and "kommenden Montag"
     * are the Monday of the week **after** this one, because German counts a coming weekday by the
     * week and not by seven days - a request that landed a week out would be noticed at the
     * earliest when it came back approved. "Letzten Montag" is the other way round and not
     * symmetrical: it is the Monday that has just been, which is how anybody says it.
     *
     * A week named beside it settles the matter: "nächste Woche Freitag" is the Friday of that
     * week, and so are both ends of "Montag bis Mittwoch nächste Woche".
     */
    private fun weekdays(text: String, today: LocalDate): List<NamedDay> {
        val words = text.split(TOKEN_SEPARATORS).map { it.trimEnd(DOT_CHARACTER) }
            .filter { it.isNotBlank() }
        val shift = weekShift(text)

        return words.mapIndexedNotNull { at, word ->
            weekdayOf(word)?.let { day ->
                NamedDay(
                    weekdayDate(day, words.getOrNull(at - 1).orEmpty(), shift, today),
                    UiText.StringResource(LABELS.getValue(day))
                )
            }
        }
    }

    /** Which [day] is meant - by the word [before] it and the week the sentence names ([shift]). */
    private fun weekdayDate(day: DayOfWeek, before: String, shift: Int?, today: LocalDate): LocalDate {
        val monday = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))

        return when {
            before.startsWith(AFTER_NEXT) -> monday.plusWeeks(2).with(TemporalAdjusters.nextOrSame(day))

            WORD_NEXT.any { before.startsWith(it) } ->
                monday.plusWeeks(1).with(TemporalAdjusters.nextOrSame(day))

            // "Letzten Montag" is the Monday that has just been, not the one of the week
            // before: the past is counted backwards from today, the way it is spoken.
            WORD_LAST.any { before.startsWith(it) } -> today.with(TemporalAdjusters.previous(day))

            shift != null ->
                monday.plusWeeks(shift.toLong()).with(TemporalAdjusters.nextOrSame(day))

            else -> today.with(TemporalAdjusters.nextOrSame(day))
        }
    }

    /** One day with the name to call it by - [weekdays] answers with both. */
    private data class NamedDay(val date: LocalDate, val label: UiText)

    /**
     * The weekday this word is - `null` for every other word.
     *
     * An ending is allowed - "montags" is Monday - and so is a part of the day ("Freitagabend"). A
     * second noun is not: "Montagezuschlag" is an assembly bonus and has nothing to do with the
     * day, but it begins with the same six letters. Two characters is the line, the same one the
     * matcher draws for German endings. The Czech and Polish forms are written out: "środek" is
     * the middle and one letter from a Wednesday.
     */
    private fun weekdayOf(word: String): DayOfWeek? = weekdayNamed(word)
        ?: WEEKDAYS.entries.firstOrNull { (name, _) ->
            word.startsWith(name) && word.length - name.length <= WEEKDAY_ENDING
        }?.value

    /** The day [word] names, normalised as [fold] does, with a part of the day behind it or not. */
    internal fun weekday(word: String): DayOfWeek? = weekdayNamed(word)

    /** The same for one certain day only: "montags" is every Monday and not the coming one. */
    private fun weekdayNamed(word: String): DayOfWeek? = WEEKDAYS[word] ?: SLAVIC_WEEKDAYS[word]
        ?: WEEKDAYS.entries.firstOrNull { (name, _) ->
            word.startsWith(name) && word.removePrefix(name) in DAY_PARTS
        }?.value

    /** Every name of a day of the week. */
    internal val weekdayNames: Set<String> get() = WEEKDAYS.keys + SLAVIC_WEEKDAYS.keys

    /** What German glues behind a weekday to name a part of it. */
    private val DAY_PARTS =
        setOf("morgen", "frueh", "vormittag", "mittag", "nachmittag", "abend", "nacht")

    /**
     * Every single day [text] names, in the order they appear.
     *
     * "Kopiere meinen Arbeitseintrag von heute auf morgen" names two, and which is which follows
     * from the order and from nothing else - so the order is what is returned. Periods are
     * deliberately **not** expanded here: a week is seven days, and a caller that wanted two dates
     * would silently get the wrong pair.
     *
     * Recognised are the same day words [read] knows, plus "12.09.", "12.09.2026", "2026-09-12"
     * and a number written out with its month: "23. September", "23 September", "September 23",
     * "September 23rd". On its own a bare number is **not** a date - without a month beside it
     * "20" would become the twentieth of some month and a booking would land in the wrong week.
     * See [dayOfMonthAt] for how close the month has to stand.
     *
     * A date written without its year ("21.12.", "2. Januar") is read in the **current** year, and
     * that is all this function decides: whether such a day means the coming or the past one
     * depends on the question, and only a reading of a whole span can tell (see
     * [AssistantDates.range]).
     */
    fun days(text: String, today: LocalDate = Assistant.today()): List<LocalDate> =
        writtenDays(text, today).map { it.date }

    /**
     * The same days as [days], each with whether its year was left out.
     *
     * Only a day and month without a year is loose: "heute", "Montag" and "21.12.2026" say
     * exactly which day they are, so no reading may move them.
     */
    internal fun writtenDays(text: String, today: LocalDate = Assistant.today()): List<AssistantWrittenDay> = written[text to today]
    private val written by lazy { AssistantMemo<Pair<String, LocalDate>, List<AssistantWrittenDay>>(MOST_TEXTS) { findDays(it.first, it.second) } }

    private fun findDays(text: String, today: LocalDate): List<AssistantWrittenDay> {
        val lower = AssistantWordedDays.written(fold(text), today)
        val shift = weekShift(lower)
        val tokens = lower
            // ISO first, into the notation with dots. The tokeniser keeps the dot and drops every
            // other separator - so `2026-09-12` would otherwise fall apart into three numbers and
            // be read as no date at all. Rewriting it here rather than teaching the tokeniser the
            // hyphen keeps a range like `10.06.-12.06.` two dates instead of one.
            .replace(ISO_DATE) { match ->
                match.groupValues[3] + "." + match.groupValues[2] + "." + match.groupValues[1]
            }
            .split(TOKEN_SEPARATORS)
            .map { it.trim() }
            .filter { it.isNotBlank() }

        var before: LocalDate? = null
        return tokens.mapIndexedNotNull { at, raw ->
            // A full stop belongs to a date and to nothing else. "Morgen." is the word with the
            // sentence's punctuation still on it, and it used to be read as no day at all - which
            // is exactly how somebody answers a question of one word.
            val token = if (raw.any { it.isLetter() }) raw.trimEnd(DOT_CHARACTER) else raw

            val named = weekdayNamed(token)

            when {
                named != null -> AssistantWrittenDay(
                    weekdayDate(named, tokens.getOrNull(at - 1).orEmpty(), shift, today).let { day ->
                        // "Montag bis Mittwoch", said on a Wednesday: the end is the one behind the start.
                        val start = before?.takeIf { tokens.getOrNull(at - 1) in UNTIL && it > day }
                        start?.with(TemporalAdjusters.next(named)) ?: day
                    },
                    isYearless = false
                )

                // A number that belongs to a month named beside it - see [dayOfMonthAt].
                else -> dayOfMonthAt(tokens, at)?.let { (dayOfMonth, month, year) ->
                    runCatching { LocalDate.of(year ?: today.year, month, dayOfMonth) }.getOrNull()
                        ?.let { AssistantWrittenDay(it, isYearless = year == null) }
                } ?: day(token, today)?.let { AssistantWrittenDay(it, isYearless(token)) }
            }?.also { before = it.date }
        }
    }

    /** What stands between the two ends of a span. */
    private val UNTIL = setOf("bis", "to", "till", "until", "through", "do", "az")

    /**
     * Whether a token is a day and a month with no year behind it - "21.12." and not "21.12.26".
     */
    private fun isYearless(token: String): Boolean {
        val parts = token.split(DOT_CHARACTER).filter { it.isNotBlank() }

        return parts.size == 2 && parts.all { part -> part.all { it.isDigit() } }
    }

    /**
     * The words a text spends on saying **when**.
     *
     * **What it is for.** A reading that knows which words were a date also knows which words were
     * not, and that difference is what separates a follow-up question from a change of subject:
     * "Und letzte Woche?" is nothing but a period, "Wie ist das Wetter morgen" carries a word the
     * assistant has never heard of. The first may inherit the topic of the last answer, the second
     * may not - see [AssistantContextResolver].
     *
     * Returned normalised the way [AssistantEngine.tokenize] writes words, so that a caller can
     * compare them with the input's own words without normalising twice.
     */
    fun words(text: String, today: LocalDate = Assistant.today()): Set<String> = found[text to today]

    /** One sentence is asked about a dozen times on its way through; the last few are enough. */
    private val found by lazy { AssistantMemo<Pair<String, LocalDate>, Set<String>>(MOST_TEXTS) { find(it.first, it.second) } }
    private const val MOST_TEXTS = 64

    private fun find(text: String, today: LocalDate): Set<String> {
        val written = AssistantEngine.normalize(AssistantShortDays.spelledOut(text))
        // "Donerstag" says when as "Donnerstag" does, and is still the word that stands there. So is the "Fr" of "Fr 14 Uhr".
        val typos = written.split(TOKEN_SEPARATORS).mapNotNull { word -> AssistantDayTypos.repaired(word)?.let { it to word } } +
            AssistantShortDays.of(text).map { it.day to it.word }
        val normalized = if (typos.isEmpty()) written else written.split(SPACE).joinToString(SPACE) { AssistantDayTypos.repaired(it) ?: it }
        val tokens = normalized.split(TOKEN_SEPARATORS).filter { it.isNotBlank() }
        val found = AssistantWordedDays.words(fold(text), today).toMutableSet()

        // The wordings that are worked out: "in zwei Wochen" is three words and one date, and the
        // "Wochen" in it is no more a subject than the "letzte" in "letzte Woche".
        // Only a year ago stays one as well: whoever names it wants to look back, and there are skills for just that.
        listOf(HALF_YEAR, AHEAD, AGO, AGO_BEHIND, CALENDAR_WEEK, WEEKEND_WHEN).forEach { wording ->
            wording.find(normalized)
                ?.takeUnless { (wording === AGO || wording === AGO_BEHIND) && A_YEAR.containsMatchIn(it.value) }
                ?.let { found += it.value.split(SPACE).filter { w -> w.isNotBlank() } }
        }

        // The wordings made of several words first - "letzte woche" is one date and two words, and
        // neither of them is one on its own.
        PERIOD_PHRASES.forEach { phrase ->
            val spelled = AssistantEngine.normalize(phrase)
            if (spelled.isNotBlank() && names(normalized, listOf(spelled))) {
                found += spelled.split(SPACE).filter { it.isNotBlank() }
            }
        }

        tokens.forEachIndexed { at, token ->
            val next = tokens.getOrNull(at + 1).orEmpty()

            when {
                weekdayOf(token) != null -> found += token

                // "May I see my notes" asks for permission and names no month.
                monthOf(token) != null && (token !in WORDS_TOO ||
                        tokens.getOrNull(at - 1) in MONTH_LEADS ||
                        listOf(at - 1, at + 1).any { tokens.getOrNull(it)?.let(::plainNumber) != null }) -> found += token

                token in MONTHS_SHORT && tokens.getOrNull(at - 1)?.let(::plainNumber) != null ->
                    found += token

                // "Naechsten" is a date word in front of a weekday and nothing at all on its own.
                (WORD_NEXT + WORD_LAST + AFTER_NEXT).any { token.startsWith(AssistantEngine.normalize(it)) } &&
                        weekdayOf(next) != null -> found += token

                day(token, today) != null -> found += token

                // The bare day of a date named with its month: "vom 21. bis 23. September", "23
                // September". The same rule the reading uses - a word that was a date there must
                // be one here, or the number counts as a subject the assistant has never heard of
                // and a follow-up answer turns into a change of subject.
                dayOfMonthAt(tokens, at) != null -> found += token

                else -> Unit
            }
        }

        typos.forEach { (right, wrong) -> if (right in found) found += wrong }
        return found
    }

    /**
     * The number at [at] read as the day of a month named beside it - the day and the month.
     *
     * **A number and a month name are one date written in two words.** "Für welchen Tag?" - "23
     * September": the assistant answered that it could do nothing with it, because a bare number
     * was a date only with its full stop behind it, and hardly anybody types that full stop. The
     * dot is a German spelling convention, not the thing that makes the answer a date; what makes
     * it one is the month standing next to it.
     *
     * **How close the month has to stand depends on the dot**, because the dot is what keeps a
     * number apart from the other numbers of a sentence:
     *
     * - With it ("21."), the month may stand anywhere in the sentence. "Vom 21. bis 23. September"
     *   writes it behind the second day only, the way anybody would say it.
     * - Without it, the month has to stand **immediately after** the number ("23 September"), or
     *   immediately before it when the number ends the text ("September 23", the English order).
     *   Any looser and "trag 8 Stunden am 23. September ein" would book the eighth of September as
     *   well: every number in a sentence with a month in it would become a date.
     *
     * The month that counts is the nearest one, forwards first. That is what tells the two ends of
     * "vom 21. September bis 3. Oktober" apart - one month for the whole sentence read the third
     * of *September*, a fortnight before the day that was asked for.
     *
     * A year written behind the month belongs to the date ("3. Januar 2027"); without one the
     * current year is taken, exactly as "21.09." has always been read.
     *
     * @return the day of the month, the month and the written year, or `null` when the token is no
     * such number.
     */
    private fun dayOfMonthAt(tokens: List<String>, at: Int): Triple<Int, Int, Int?>? {
        val token = tokens.getOrNull(at) ?: return null

        // "23.September" without the space after the dot is a single token - the tokeniser keeps
        // the dot, because a date needs it, and the month is then stuck to the number.
        val glued = token.split(DOT_CHARACTER)

        if (glued.size == 2) {
            val day = plainNumber(glued[0])?.takeIf { it in 1..MAX_DAY_OF_MONTH }
            val month = monthOf(glued[1])

            if (day != null && month != null) return Triple(day, month, yearAt(tokens, at + 1))
        }

        val dayOfMonth = plainNumber(token)?.takeIf { it in 1..MAX_DAY_OF_MONTH } ?: return null

        // "21. Sept" - a short form is a month only right behind the number.
        val behind = monthOf(tokens.getOrNull(at + 1))
            ?: MONTHS_SHORT[tokens.getOrNull(at + 1)?.trimEnd(DOT_CHARACTER)]
        val place = when {
            behind != null -> at + 1
            token.endsWith(DOT) -> nearestMonth(tokens, at)
            at == tokens.lastIndex && monthOf(tokens.getOrNull(at - 1)) != null -> at - 1
            else -> null
        } ?: return null
        val month = behind ?: monthOf(tokens[place]) ?: return null

        return Triple(dayOfMonth, month, yearAt(tokens, place + 1))
    }

    /** Where the month nearest to [at] stands - forwards before backwards, `null` when none does. */
    private fun nearestMonth(tokens: List<String>, at: Int): Int? =
        (1..tokens.size).asSequence().flatMap { sequenceOf(at + it, at - it) }
            .firstOrNull { monthOf(tokens.getOrNull(it)) != null }

    /**
     * The month a word names - in one of the forms it is written in, and only then. By the
     * beginning alone "3 Mails" was the third of May and every July in Czech a June.
     */
    internal fun monthOf(token: String?): Int? = token?.trimEnd(DOT_CHARACTER)
        ?.let { MONTHS[it] ?: MONTHS[it.removeSuffix("s")]?.takeIf { _ -> it.length > LONG_MONTH } }

    /** The month [token] is short for. Many of these are words of their own: only beside a number it is one. */
    internal fun monthInShort(token: String): Int? = MONTHS_SHORT[token]

    /**
     * The number a token writes down - `null` for everything else, "12.09." included.
     *
     * The German full stop of an ordinal comes off, and so does the English ending: "23rd" and
     * "23." are the same twenty-third.
     */
    private fun plainNumber(token: String): Int? = ENGLISH_ORDINAL_SUFFIXES
        .fold(token.removeSuffix(DOT)) { word, suffix -> word.removeSuffix(suffix) }
        .toIntOrNull()

    /** How English writes an ordinal out. */
    private val ENGLISH_ORDINAL_SUFFIXES = listOf("st", "nd", "rd", "th")

    /** No month has more days than this; beyond it a number is a number. */
    private const val MAX_DAY_OF_MONTH = 31

    /** One token as a day - or `null` when it is not one. */
    private fun day(token: String, today: LocalDate): LocalDate? {
        // The two-day words first: "vorgestern" and "uebermorgen" contain the one-day ones.
        if (WORD_BEFORE_YESTERDAY.any { token.startsWith(it) }) return today.minusDays(2)
        // Whole word, not a prefix: "morgens" means in the morning and is not a day.
        if (WORD_AFTER_TOMORROW.any { token == it }) return today.plusDays(2)
        if (WORD_TOMORROW.any { token == it } || WORD_OF_TOMORROW.any { token.startsWith(it) }) return today.plusDays(1)
        if (WORD_TODAY.any { token.startsWith(it) } || token == "heut" || token == "tonight") return today
        if (WORD_YESTERDAY.any { token.startsWith(it) }) return today.minusDays(1)

        runCatching { LocalDate.parse(token) }.getOrNull()?.let { return it }

        if (!token.contains(".")) return null

        val parts = token.split(".").map { it.trim() }.filter { it.isNotBlank() }
        val dayOfMonth = parts.getOrNull(0)?.toIntOrNull() ?: return null
        val month = parts.getOrNull(1)?.toIntOrNull() ?: return null
        val year = parts.getOrNull(2)?.toIntOrNull() ?: today.year

        return runCatching {
            LocalDate.of(if (year < CENTURY) year + MILLENNIUM else year, month, dayOfMonth)
        }.getOrNull()
    }

    private fun day(date: LocalDate, labelRes: Int) =
        AssistantPeriod(from = date, to = date, label = UiText.StringResource(labelRes))

    /** The week beginning on [monday], [shift] weeks from this one, with the name it goes by. */
    private fun week(monday: LocalDate, shift: Int): AssistantPeriod {
        val sunday = monday.plusDays(DAYS_IN_WEEK - 1)
        val label = when (shift) {
            -2 -> R.string.assistant_period_week_before_last
            -1 -> R.string.assistant_period_last_week
            0 -> R.string.assistant_period_this_week
            1 -> R.string.assistant_period_next_week
            else -> return span(monday, sunday)
        }

        return AssistantPeriod(from = monday, to = sunday, label = UiText.StringResource(label))
    }

    private fun month(inside: LocalDate, labelRes: Int) = AssistantPeriod(
        from = inside.withDayOfMonth(1),
        to = inside.with(TemporalAdjusters.lastDayOfMonth()),
        label = UiText.StringResource(labelRes)
    )

    private const val DAYS_IN_WEEK = 7L

    /** A written-out ISO date, as the date picker and every flow hand it on. */
    private val ISO_DATE = Regex("""(\d{4})-(\d{2})-(\d{2})""")

    /** Where a sentence falls apart into words. Dots stay in, because a date needs them. */
    private val TOKEN_SEPARATORS = Regex("[^0-9a-z\u00e4\u00f6\u00fc\u00df.]+")

    /** Two-digit years ("12.09.26") mean this century. */
    private const val CENTURY = 100
    private const val MILLENNIUM = 2000

    // The words, in every language the app ships. Written out rather than derived: "letzte Woche"
    // and "vergangene Woche" mean the same thing and neither follows from the other.
    // All of them the way [fold] spells them.
    private val WORD_THIS_WEEK = listOf(
        "diese woche", "dieser woche", "this week", "tento tyden", "tomto tydnu", "ten tydzien",
        "tym tygodniu", "tohoto tydne", "tego tygodnia", "aktuelle woche", "aktuellen woche", "laufende woche", "laufenden woche"
    )
    private val WORD_LAST_WEEK = listOf(
        "letzte woche", "letzter woche", "letzten woche", "vergangene woche",
        "vergangenen woche", "vorige woche", "vorigen woche", "last week",
        "minuly tyden", "minulem tydnu", "minuleho tydne", "zeszly tydzien", "zeszlym tygodniu", "zeszlego tygodnia",
        "ubiegly tydzien", "ubieglym tygodniu", "ubieglego tygodnia"
    )
    private val WORD_WEEK_BEFORE_LAST =
        listOf("vorletzte woche", "vorletzter woche", "vorletzten woche", "week before last")
    private val WORD_NEXT_WEEK = listOf(
        "naechste woche", "naechster woche", "naechsten woche", "kommende woche",
        "kommenden woche", "next week", "pristi tyden", "pristim tydnu", "pristiho tydne", "nastepny tydzien",
        "nastepnym tygodniu", "nastepnego tygodnia", "przyszly tydzien", "przyszlym tygodniu", "przyszlego tygodnia"
    )
    private val WORD_WEEK_AFTER_NEXT = listOf(
        "uebernaechste woche", "uebernaechster woche", "uebernaechsten woche", "week after next"
    )
    private val WORD_THIS_MONTH = listOf(
        "diesen monat", "dieser monat", "diesem monat", "this month", "tento mesic",
        "tomto mesici", "tohoto mesice", "tym miesiacu", "ten miesiac", "tego miesiaca"
    )
    private val WORD_LAST_MONTH = listOf(
        "letzten monat", "letzter monat", "letzte monat", "vergangenen monat", "vergangene monat",
        "vorigen monat", "last month", "minuly mesic", "minulem mesici", "minuleho mesice",
        "zeszly miesiac", "zeszlym miesiacu", "zeszlego miesiaca", "ubieglym miesiacu", "ubieglego miesiaca"
    )
    private val WORD_NEXT_MONTH = listOf(
        "naechsten monat", "naechster monat", "naechstem monat", "kommenden monat", "next month",
        "pristi mesic", "pristim mesici", "pristiho mesice", "przyszly miesiac", "przyszlym miesiacu", "przyszlego miesiaca",
        "nastepnym miesiacu", "nastepnego miesiaca"
    )
    private val WORD_TODAY = listOf("heute", "heutig", "today", "dnes", "dzis")
    private val WORD_YESTERDAY = listOf("gestern", "gestrig", "yesterday", "vcera", "vcerejs", "wczoraj")
    private val WORD_BEFORE_YESTERDAY = listOf("vorgestern", "predevcirem", "przedwczoraj")
    private val WORD_TOMORROW = listOf("morgen", "tomorrow", "zitra", "zitrek", "zitrka", "zitrku", "jutro", "jutra")
    private val WORD_AFTER_TOMORROW = listOf("uebermorgen", "pozitri", "pojutrze")

    /** What is tomorrow's: "der morgige Termin", "jutrzejszy plan". */
    private val WORD_OF_TOMORROW = listOf("morgig", "zitrejs", "jutrzejsz")

    /** What puts a weekday into the week after this one, or the one before. */
    private val WORD_NEXT = listOf("naechst", "kommend", "next", "pristi", "nastepn", "przyszl")
    private val WORD_LAST = listOf("letzt", "vergangen", "vorig", "last", "minul", "zeszl", "ubiegl")
    private const val AFTER_NEXT = "uebernaechst"

    /** The rest of today, which English does not call by its day: "tonight", "this evening". */
    private val TONIGHT = Regex("""\b(?:heut|tonight|this\s+(?:morning|afternoon|evening))\b""")

    /**
     * The weekdays, in every language the app ships.
     *
     * Matched as a word **start**, because German declines them ("montags", "montagabend") and the
     * day is the same day either way. Written out rather than taken from the locale: the device may
     * well stand on a different language from the one the person is typing, and a day of the week
     * is not something to get wrong on a leave request.
     */
    private val WEEKDAYS: Map<String, DayOfWeek> = mapOf(
        "montag" to DayOfWeek.MONDAY, "monday" to DayOfWeek.MONDAY,
        "dienstag" to DayOfWeek.TUESDAY, "tuesday" to DayOfWeek.TUESDAY,
        "mittwoch" to DayOfWeek.WEDNESDAY, "wednesday" to DayOfWeek.WEDNESDAY,
        "donnerstag" to DayOfWeek.THURSDAY, "thursday" to DayOfWeek.THURSDAY,
        "freitag" to DayOfWeek.FRIDAY, "friday" to DayOfWeek.FRIDAY,
        "samstag" to DayOfWeek.SATURDAY, "sonnabend" to DayOfWeek.SATURDAY,
        "saturday" to DayOfWeek.SATURDAY,
        "sonntag" to DayOfWeek.SUNDAY, "sunday" to DayOfWeek.SUNDAY
    )

    /** The Czech and Polish ones, in the cases a day is named in - "ve středu", "w sobotę". */
    private val SLAVIC_WEEKDAYS: Map<String, DayOfWeek> = listOf(
        DayOfWeek.MONDAY to "poniedzialek poniedzialku pondeli pondelek pondelka pondelku",
        DayOfWeek.TUESDAY to "wtorek wtorku utery uterek uterka uterku",
        DayOfWeek.WEDNESDAY to "sroda srode srody streda stredu stredy",
        DayOfWeek.THURSDAY to "czwartek czwartku ctvrtek ctvrtka ctvrtku",
        DayOfWeek.FRIDAY to "piatek piatku patek patku",
        DayOfWeek.SATURDAY to "sobota sobote soboty sobotu",
        DayOfWeek.SUNDAY to "niedziela niedziele niedzieli nedele nedeli"
    ).flatMap { (day, forms) -> forms.split(' ').map { it to day } }.toMap()

    /** What to call a weekday in an answer. */
    private val LABELS: Map<DayOfWeek, Int> = mapOf(
        DayOfWeek.MONDAY to R.string.assistant_weekday_monday,
        DayOfWeek.TUESDAY to R.string.assistant_weekday_tuesday,
        DayOfWeek.WEDNESDAY to R.string.assistant_weekday_wednesday,
        DayOfWeek.THURSDAY to R.string.assistant_weekday_thursday,
        DayOfWeek.FRIDAY to R.string.assistant_weekday_friday,
        DayOfWeek.SATURDAY to R.string.assistant_weekday_saturday,
        DayOfWeek.SUNDAY to R.string.assistant_weekday_sunday
    )

    /**
     * The months by name.
     *
     * Only what a date needs: "21. September" is a date, and without the name it is a number. A
     * date stands in the genitive in Czech and Polish ("5. července", "3 marca"), so the forms are
     * written out, the way [fold] spells them.
     */
    private val MONTHS: Map<String, Int> = listOf(
        "januar jaenner january leden ledna lednu lednem styczen stycznia styczniu styczniem",
        "februar february unor unora unoru unorem luty lutego lutym",
        "maerz march brezen brezna breznu breznem marzec marca marcu marcem",
        "april duben dubna dubnu dubnem kwiecien kwietnia kwietniu kwietniem",
        "mai may kveten kvetna kvetnu kvetnem maj maja maju majem",
        "juni june cerven cervna cervnu cervnem czerwiec czerwca czerwcu czerwcem",
        "juli july cervenec cervence cervenci cervencem lipiec lipca lipcu lipcem",
        "august srpen srpna srpnu srpnem sierpien sierpnia sierpniu sierpniem",
        "september zari zarim wrzesien wrzesnia wrzesniu wrzesniem",
        "oktober october rijen rijna rijnu rijnem pazdziernik pazdziernika pazdzierniku pazdziernikiem",
        "november listopad listopadu listopada listopadzie listopadem",
        "dezember december prosinec prosince prosinci prosincem grudzien grudnia grudniu grudniem"
    ).flatMapIndexed { at, forms -> forms.split(' ').map { it to at + 1 } }.toMap()

    /** How the months are shortened - read only right behind a number, see [dayOfMonthAt]. */
    private val MONTHS_SHORT: Map<String, Int> = mapOf(
        "jan" to 1, "feb" to 2, "apr" to 4, "jun" to 6, "jul" to 7, "aug" to 8, "sep" to 9,
        "sept" to 9, "okt" to 10, "oct" to 10, "nov" to 11, "dez" to 12, "dec" to 12
    )

    /** How much may follow a weekday and still be the same word - an ending, not a noun. */
    private const val WEEKDAY_ENDING = 2

    /** "KW 42", "kw42", "kalenderwoche 42". */
    private val CALENDAR_WEEK = Regex("""\b(?:kw|kalenderwoche|week)\s*(\d{1,2})\b""")

    /** A week number never goes past this. */
    private const val MAX_WEEK = 53

    /** A day, a week, a month or a year as the unit of a count, in the four languages. */
    private const val UNIT =
        """(tag(?:en?)?|wochen?|monat(?:en?)?|jahr(?:en?)?|days?|weeks?|months?|years?|dzien|den|dn\w*|""" +
                """tyd\w*|tyg\w*|miesiac\w*|miesiec[yu]|mesic\w*|rok\w*|lat[ay]?|latami|let[ay]?)\b"""

    /** Only a number counts: "za abonamenty miesięcznie" is a price and no date. */
    private val COUNT by lazy { """(\d{1,3}|""" + NUMBERS.keys.joinToString("|") + "|" + AssistantNumbers.WORDS + ")" }

    /** The one unit Czech and Polish name without a number: "za týden", "před měsícem". */
    private const val ONE_UNIT = """(tydzien|tygodniem|tyden|tydnem|miesiac|miesiacem|mesic|mesicem|rok|rokiem|rokem)\b"""

    /** "in einem halben Jahr", "in half a year", "za pół roku". */
    private val HALF_YEAR = Regex("""\b(?:in\s+(?:einem\s+)?halben\s+jahr|in\s+(?:half\s+a|a\s+half)\s+year|za\s+p[ou]l\s*roku)\b""")
    private const val MONTHS_IN_HALF_YEAR = 6L

    /** "in zwei Wochen", "in 3 Tagen", "za dva týdny" - the unit is kept, the reading follows from it. */
    private val AHEAD by lazy { Regex("""\b(?:(?:in|za)\s+$COUNT\s+$UNIT|za\s+$ONE_UNIT)""") }

    /** "vor drei Tagen", "před týdnem". */
    private val AGO by lazy {
        Regex("""\b(?:(?:vor|pred|przed)\s+$COUNT\s+$UNIT|(?:pred|przed)\s+$ONE_UNIT)""")
    }

    private val A_YEAR = Regex("""\b(?:jahr\w*|years?|rok\w*|lat\w*|let)\b""")

    /** "two weeks ago", "3 dni temu", "rok temu". */
    private val AGO_BEHIND by lazy { Regex("""\b(?:$COUNT\s+$UNIT|$ONE_UNIT)\s+(?:ago|temu)\b""") }

    private val DAY_UNITS = listOf("tag", "day", "dn", "dzien", "den")
    private val WEEK_UNITS = listOf("woch", "week", "tyd", "tyg")
    private val YEAR_UNITS = listOf("jahr", "year", "rok", "lat", "let")

    /** "am Wochenende", "next weekend", "w weekend", "o víkendu", with the word before it. */
    private val WEEKEND_NAMED = Regex(
        """\b(?:(naechst\w*|kommend\w*|next|letzt\w*|vergangen\w*|last|przyszly|zeszly|pristi|minuly)\s+)?""" +
                """(?:wochenende|weekend|weekendu|vikend|vikendu)\b"""
    )

    /**
     * The weekend as a time and not as a title: "New trip weekend in Prague" is called that, and
     * the word says what the trip is.
     */
    private val WEEKEND_WHEN = Regex(
        """(?:^|\b(?:am|dieses|the|this|na|ten|o|tento|naechst\w*|kommend\w*|next|letzt\w*|vergangen\w*|""" +
                """last|przyszly|zeszly|pristi|minuly)\s+)(?:wochenende|weekend|weekendu|vikend|vikendu)\b"""
    )

    /** "die letzten drei Arbeitstage", "the last 5 days", "ostatnie 3 dni", "posledni 3 dny". */
    private val LAST_DAYS = Regex(
        """\b(?:letzten|last|past|ostatnie|ostatnich|posledni|poslednich)\s+(\d{1,2}|[a-z]+)\s+""" +
                """(arbeitstag\w*|werktag\w*|working|workday\w*|tag\w*|day\w*|dni\w*|dn\w*)"""
    )

    /** "fuer drei Tage", "for 3 days", "na 3 dni", "na tri dny". */
    private val FOR_DAYS = Regex(
        """\b(?:fuer|for|na)\s+(\d{1,2}|[a-z]+)\s+""" +
                """(arbeitstag\w*|werktag\w*|working days?|workdays?|tag\w*|days?|dni\w*|dn\w*)"""
    )

    /** The units of [LAST_DAYS] that count working days only. */
    private val WORKING_UNITS = listOf("arbeitstag", "werktag", "working", "workday")

    private val WEEKEND = setOf(DayOfWeek.SATURDAY, DayOfWeek.SUNDAY)

    private const val SPAN_DASH = " – "

    /** How far ahead a relative wording may point before it stops being one. */
    private const val MAX_AHEAD = 366

    /**
     * The numbers people say instead of writing, in the forms they have behind "in", "vor" and "před" -
     * [AssistantNumbers] knows the others.
     */
    private val NUMBERS: Map<String, Int> = mapOf(
        "einem" to 1, "einer" to 1, "eine" to 1, "ein" to 1, "zwei" to 2, "drei" to 3,
        "vier" to 4, "fuenf" to 5, "sechs" to 6, "sieben" to 7, "acht" to 8, "neun" to 9,
        "zehn" to 10, "elf" to 11, "zwoelf" to 12,
        "one" to 1, "two" to 2, "three" to 3, "four" to 4, "five" to 5, "six" to 6,
        "seven" to 7, "eight" to 8, "nine" to 9, "ten" to 10, "eleven" to 11, "twelve" to 12,
        "a" to 1, "an" to 1,
        "jeden" to 1, "dwa" to 2, "trzy" to 3, "cztery" to 4, "piec" to 5,
        "jednom" to 1, "dva" to 2, "tri" to 3, "ctyri" to 4, "pet" to 5,
        "dwie" to 2, "szesc" to 6, "siedem" to 7, "osiem" to 8, "dziewiec" to 9, "dziesiec" to 10,
        "dve" to 2, "sest" to 6, "sedm" to 7, "osm" to 8, "devet" to 9, "deset" to 10,
        "dvema" to 2, "tremi" to 3, "ctyrmi" to 4, "peti" to 5, "sesti" to 6, "sedmi" to 7, "osmi" to 8, "deviti" to 9, "deseti" to 10,
        "ctrnacti" to 14, "patnacti" to 15, "dvaceti" to 20, "triceti" to 30,
        "dwoma" to 2, "dwiema" to 2, "trzema" to 3, "czterema" to 4, "piecioma" to 5, "szescioma" to 6, "dziesiecioma" to 10, "czternastoma" to 14
    )

    /** The words [count] knows. */
    internal val countWords: Set<String> get() = NUMBERS.keys

    /** What a calendar week is called in an answer. */
    private const val CALENDAR_WEEK_LABEL = "KW "

    /**
     * Every wording of several words that names a stretch of days.
     *
     * Built from the lists rather than written a second time: a wording added above is a wording
     * [words] knows the same day.
     */
    private val PERIOD_PHRASES: List<String> by lazy {
        (WORD_WEEK_BEFORE_LAST + WORD_LAST_WEEK + WORD_NEXT_WEEK + WORD_THIS_WEEK +
                WORD_LAST_MONTH + WORD_THIS_MONTH + WORD_NEXT_MONTH + WORD_WEEK_AFTER_NEXT).filter { SPACE in it }
    }

    private const val DOT = "."

    private const val DOT_CHARACTER = '.'
    private const val SPACE = " "
}