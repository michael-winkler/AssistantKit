package com.nmd.assistantkit.core

import com.nmd.assistantkit.R
import com.nmd.assistantkit.core.AssistantPeriods.day
import com.nmd.assistantkit.core.AssistantPeriods.dayOfMonthAt
import com.nmd.assistantkit.core.AssistantPeriods.weekday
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
        val lower = text.lowercase()

        val monday = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))

        // The two computed wordings first: both name a week or a day outright, and a "Woche"
        // inside them would otherwise be read as "diese Woche".
        computed(lower, today)?.let { return it }

        return when {
            WORD_WEEK_BEFORE_LAST.any { lower.contains(it) } -> week(
                monday.minusWeeks(2),
                R.string.assistant_period_week_before_last
            )

            WORD_LAST_WEEK.any { lower.contains(it) } -> week(
                monday.minusWeeks(1),
                R.string.assistant_period_last_week
            )

            WORD_NEXT_WEEK.any { lower.contains(it) } -> week(
                monday.plusWeeks(1),
                R.string.assistant_period_next_week
            )

            WORD_THIS_WEEK.any { lower.contains(it) } -> week(
                monday,
                R.string.assistant_period_this_week
            )

            WORD_LAST_MONTH.any { lower.contains(it) } -> month(
                today.minusMonths(1),
                R.string.assistant_period_last_month
            )

            WORD_THIS_MONTH.any { lower.contains(it) } -> month(
                today,
                R.string.assistant_period_this_month
            )

            WORD_AFTER_TOMORROW.any { lower.contains(it) } -> day(
                today.plusDays(2),
                R.string.assistant_date_after_tomorrow
            )

            WORD_BEFORE_YESTERDAY.any { lower.contains(it) } -> day(
                today.minusDays(2),
                R.string.assistant_date_before_yesterday
            )

            WORD_TOMORROW.any { lower.contains(it) } -> day(
                today.plusDays(1),
                R.string.assistant_date_tomorrow
            )

            WORD_YESTERDAY.any { lower.contains(it) } -> day(
                today.minusDays(1),
                R.string.assistant_date_yesterday
            )

            WORD_TODAY.any { lower.contains(it) } -> day(
                today,
                R.string.assistant_date_today
            )

            // Last, because every other wording is more specific: "naechste Woche" is a week and
            // not the Monday in it, and "morgen" is a day of its own however many weekday words
            // stand around it.
            else -> weekday(lower, today)?.let { named ->
                AssistantPeriod(from = named.date, to = named.date, label = named.label)
            } ?: namedMonth(lower, today)
        }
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
            val key = MONTHS.keys.firstOrNull { token.startsWith(it) } ?: return@forEachIndexed
            val before = tokens.getOrNull(at - 1)
            if (before != null && plainNumber(before) != null) return@forEachIndexed
            if (key.length < LONG_MONTH && before !in MONTH_LEADS) return@forEachIndexed

            val first = today.withMonth(MONTHS.getValue(key)).withDayOfMonth(1)
            return AssistantPeriod(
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
        }

        return null
    }

    /** Shorter month keys than this are ordinary words too ("mai", "may") and need a lead. */
    private const val LONG_MONTH = 4

    /** The words a bare month stands behind. */
    private val MONTH_LEADS = setOf("im", "in", "w", "v", "ve")

    /**
     * The wordings that have to be **worked out** rather than looked up: "in zwei Wochen", "KW 42".
     *
     * Kept apart from [read] so that a caller can ask for exactly these. [read] matches its day
     * words with `contains`, which is right for a period inside a sentence and far too loose for a
     * single day: "morgens" is a time of day and contains "morgen".
     */
    fun computed(text: String, today: LocalDate = Assistant.today()): AssistantPeriod? {
        val lower = text.lowercase()

        return calendarWeek(lower, today) ?: ahead(lower, today) ?: lastDays(lower, today)
    }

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

        return AssistantPeriod(
            from = days.last(),
            to = days.first(),
            label = UiText.DynamicString(written(days.last()) + SPAN_DASH + written(days.first()))
        )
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
    private fun count(written: String): Int? =
        (written.toIntOrNull() ?: NUMBERS[written])?.takeIf { it in 1..MAX_AHEAD }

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
     * "in 2 Wochen", and speech recognition writes what it hears. Up to twelve, which is as far as
     * anybody counts before switching to a date.
     *
     * A week named this way is **one day** and not a stretch: "in zwei Wochen" points at a day two
     * weeks out, and turning it into a seven-day span would book six days nobody asked for.
     */
    private fun ahead(text: String, today: LocalDate): AssistantPeriod? {
        val match = AHEAD.find(text) ?: return null

        val written = match.groupValues[1]
        val count = written.toIntOrNull() ?: NUMBERS[written] ?: return null
        if (count !in 1..MAX_AHEAD) return null

        val unit = match.groupValues[2]

        val day = when {
            unit.startsWith("tag") || unit.startsWith("day") || unit.startsWith("dn") ||
                    unit.startsWith("dni") -> today.plusDays(count.toLong())

            unit.startsWith("woch") || unit.startsWith("week") || unit.startsWith("tyd") ||
                    unit.startsWith("tyg") -> today.plusWeeks(count.toLong())

            else -> today.plusMonths(count.toLong())
        }

        return AssistantPeriod(from = day, to = day, label = UiText.DynamicString(written(day)))
    }

    /** A date in the device's own writing - the module spells no month out itself. */
    private fun written(day: LocalDate): String = day.format(
        java.time.format.DateTimeFormatter
            .ofLocalizedDate(java.time.format.FormatStyle.MEDIUM)
            .withLocale(Locale.getDefault())
    )

    /**
     * The weekday a sentence names, with the word it was named by.
     *
     * **Which Monday.** A bare "am Montag" is the **coming** one, today included - that is what
     * somebody standing on a Monday morning means by it. "Naechsten Montag" and "kommenden Montag"
     * are the Monday of the week **after** this one, because German counts a coming weekday by the
     * week and not by seven days - a request that landed a week out would be noticed at the
     * earliest when it came back approved. "Letzten Montag" is the other way round and not
     * symmetrical: it is the Monday that has just been, which is how anybody says it.
     */
    private fun weekday(text: String, today: LocalDate): NamedDay? {
        val words = text.split(TOKEN_SEPARATORS).filter { it.isNotBlank() }

        words.forEachIndexed { at, word ->
            val entry = WEEKDAYS.entries.firstOrNull { isWeekday(word, it.key) }
                ?: return@forEachIndexed
            val before = words.getOrNull(at - 1).orEmpty()
            val monday = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))

            val date = when {
                WORD_NEXT.any { before.startsWith(it) } ->
                    monday.plusWeeks(1).with(TemporalAdjusters.nextOrSame(entry.value))

                // "Letzten Montag" is the Monday that has just been, not the one of the week
                // before: the past is counted backwards from today, the way it is spoken.
                WORD_LAST.any { before.startsWith(it) } ->
                    today.with(TemporalAdjusters.previous(entry.value))

                else -> today.with(TemporalAdjusters.nextOrSame(entry.value))
            }

            return NamedDay(date, UiText.StringResource(LABELS.getValue(entry.value)))
        }

        return null
    }

    /** One day with the name to call it by - [weekday] answers with both. */
    private data class NamedDay(val date: LocalDate, val label: UiText)

    /**
     * Whether this word is that weekday.
     *
     * An ending is allowed - "montags" is Monday - and a second noun is not: "Montagezuschlag" is
     * an assembly bonus and has nothing to do with the day, but it begins with the same six
     * letters. Two characters is the line, the same one the matcher draws for German endings.
     */
    private fun isWeekday(word: String, name: String): Boolean =
        word.startsWith(name) && word.length - name.length <= WEEKDAY_ENDING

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
    internal fun writtenDays(
        text: String,
        today: LocalDate = Assistant.today()
    ): List<AssistantWrittenDay> {
        val tokens = text.lowercase()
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

        return tokens.mapIndexedNotNull { at, raw ->
            // A full stop belongs to a date and to nothing else. "Morgen." is the word with the
            // sentence's punctuation still on it, and it used to be read as no day at all - which
            // is exactly how somebody answers a question of one word.
            val token = if (raw.any { it.isLetter() }) raw.trimEnd(DOT_CHARACTER) else raw

            when {
                token in WEEKDAY_WORDS ->
                    weekday(
                        listOfNotNull(tokens.getOrNull(at - 1), token).joinToString(SPACE),
                        today
                    )
                        ?.date
                        ?.let { AssistantWrittenDay(it, isYearless = false) }

                // A number that belongs to a month named beside it - see [dayOfMonthAt].
                else -> dayOfMonthAt(tokens, at)?.let { (dayOfMonth, month) ->
                    runCatching { LocalDate.of(today.year, month, dayOfMonth) }.getOrNull()
                        ?.let { AssistantWrittenDay(it, isYearless = true) }
                } ?: day(token, today)?.let { AssistantWrittenDay(it, isYearless(token)) }
            }
        }
    }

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
    fun words(text: String, today: LocalDate = Assistant.today()): Set<String> {
        val normalized = AssistantEngine.normalize(text)
        val tokens = normalized.split(TOKEN_SEPARATORS).filter { it.isNotBlank() }
        val found = mutableSetOf<String>()

        // The wordings that are worked out: "in zwei Wochen" is three words and one date, and the
        // "Wochen" in it is no more a subject than the "letzte" in "letzte Woche".
        AHEAD.find(normalized)
            ?.let { found += it.value.split(SPACE).filter { w -> w.isNotBlank() } }
        CALENDAR_WEEK.find(normalized)
            ?.let { found += it.value.split(SPACE).filter { w -> w.isNotBlank() } }

        // The wordings made of several words first - "letzte woche" is one date and two words, and
        // neither of them is one on its own.
        PERIOD_PHRASES.forEach { phrase ->
            val spelled = AssistantEngine.normalize(phrase)
            if (spelled.isNotBlank() && normalized.contains(spelled)) {
                found += spelled.split(SPACE).filter { it.isNotBlank() }
            }
        }

        tokens.forEachIndexed { at, token ->
            val next = tokens.getOrNull(at + 1).orEmpty()

            when {
                WEEKDAYS.keys.any { isWeekday(token, it) } -> found += token

                MONTHS.keys.any { token.startsWith(AssistantEngine.normalize(it)) } -> found += token

                // "Naechsten" is a date word in front of a weekday and nothing at all on its own.
                (WORD_NEXT + WORD_LAST).any { token.startsWith(AssistantEngine.normalize(it)) } &&
                        WEEKDAYS.keys.any { isWeekday(next, it) } -> found += token

                day(token, today) != null -> found += token

                // The bare day of a date named with its month: "vom 21. bis 23. September", "23
                // September". The same rule the reading uses - a word that was a date there must
                // be one here, or the number counts as a subject the assistant has never heard of
                // and a follow-up answer turns into a change of subject.
                dayOfMonthAt(tokens, at) != null -> found += token

                else -> Unit
            }
        }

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
     * The year is not read: the current one is taken, exactly as "21.09." has always been read.
     *
     * @return the day of the month and the month, or `null` when the token is no such number.
     */
    private fun dayOfMonthAt(tokens: List<String>, at: Int): Pair<Int, Int>? {
        val token = tokens.getOrNull(at) ?: return null

        // "23.September" without the space after the dot is a single token - the tokeniser keeps
        // the dot, because a date needs it, and the month is then stuck to the number.
        val glued = token.split(DOT_CHARACTER)

        if (glued.size == 2) {
            val day = plainNumber(glued[0])?.takeIf { it in 1..MAX_DAY_OF_MONTH }
            val month = monthOf(glued[1])

            if (day != null && month != null) return day to month
        }

        val dayOfMonth = plainNumber(token)?.takeIf { it in 1..MAX_DAY_OF_MONTH } ?: return null

        val month = if (token.endsWith(DOT)) {
            nearestMonth(tokens, at)
        } else {
            monthOf(tokens.getOrNull(at + 1))
                ?: monthOf(tokens.getOrNull(at - 1)).takeIf { at == tokens.lastIndex }
        }

        return month?.let { dayOfMonth to it }
    }

    /** The month named nearest to [at] - forwards before backwards, and `null` when none is. */
    private fun nearestMonth(tokens: List<String>, at: Int): Int? {
        for (distance in 1..tokens.size) {
            monthOf(tokens.getOrNull(at + distance))?.let { return it }
            monthOf(tokens.getOrNull(at - distance))?.let { return it }
        }

        return null
    }

    /** The month a word names - it may carry an ending ("septembra"), it may not lose its start. */
    private fun monthOf(token: String?): Int? = token
        ?.let { word -> MONTHS.entries.firstOrNull { word.startsWith(it.key) }?.value }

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
        if (WORD_TOMORROW.any { token == it }) return today.plusDays(1)
        if (WORD_TODAY.any { token.startsWith(it) }) return today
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

    private fun week(monday: LocalDate, labelRes: Int) = AssistantPeriod(
        from = monday,
        to = monday.plusDays(DAYS_IN_WEEK - 1),
        label = UiText.StringResource(labelRes)
    )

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
    private val WORD_THIS_WEEK = listOf(
        "diese woche", "dieser woche", "this week", "tento tyden", "tento týden", "ten tydzien",
        "tym tygodniu", "aktuelle woche", "aktuellen woche", "laufende woche", "laufenden woche"
    )
    private val WORD_LAST_WEEK = listOf(
        "letzte woche", "letzter woche", "letzten woche", "vergangene woche",
        "vergangenen woche", "vorige woche", "vorigen woche", "last week",
        "minuly tyden", "minulý týden", "zeszly tydzien", "zeszłym tygodniu"
    )
    private val WORD_WEEK_BEFORE_LAST =
        listOf("vorletzte woche", "vorletzter woche", "vorletzten woche")
    private val WORD_NEXT_WEEK = listOf(
        "naechste woche", "nächste woche", "naechster woche", "nächster woche",
        "naechsten woche", "nächsten woche", "kommende woche", "kommenden woche",
        "next week", "pristi tyden", "příští týden", "nastepny tydzien", "następnym tygodniu"
    )
    private val WORD_THIS_MONTH = listOf(
        "diesen monat", "dieser monat", "diesem monat", "this month", "tento mesic",
        "tento měsíc", "tym miesiacu", "tym miesiącu"
    )
    private val WORD_LAST_MONTH = listOf(
        "letzten monat", "letzter monat", "letzte monat", "vergangenen monat", "vergangene monat",
        "vorigen monat", "last month", "minuly mesic",
        "minulý měsíc", "zeszly miesiac", "zeszłym miesiącu"
    )
    private val WORD_TODAY = listOf("heute", "today", "dnes", "dzis", "dziś")
    private val WORD_YESTERDAY = listOf("gestern", "yesterday", "vcera", "včera", "wczoraj")
    private val WORD_BEFORE_YESTERDAY = listOf("vorgestern", "predevcirem", "przedwczoraj")
    private val WORD_TOMORROW = listOf("morgen", "tomorrow", "zitra", "zítra", "jutro")
    private val WORD_AFTER_TOMORROW = listOf(
        "uebermorgen", "übermorgen", "pozitri", "pozítří", "pojutrze"
    )

    /** What puts a weekday into the week after this one, or the one before. */
    private val WORD_NEXT = listOf(
        "naechst", "nächst", "kommend", "next", "pristi", "příští", "nastepn", "następn"
    )
    private val WORD_LAST = listOf(
        "letzt", "vergangen", "vorig", "last", "minul", "zeszl", "zeszł"
    )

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
        "poniedzialek" to DayOfWeek.MONDAY, "pondeli" to DayOfWeek.MONDAY,
        "dienstag" to DayOfWeek.TUESDAY, "tuesday" to DayOfWeek.TUESDAY,
        "wtorek" to DayOfWeek.TUESDAY, "utery" to DayOfWeek.TUESDAY,
        "mittwoch" to DayOfWeek.WEDNESDAY, "wednesday" to DayOfWeek.WEDNESDAY,
        "sroda" to DayOfWeek.WEDNESDAY, "streda" to DayOfWeek.WEDNESDAY,
        "donnerstag" to DayOfWeek.THURSDAY, "thursday" to DayOfWeek.THURSDAY,
        "czwartek" to DayOfWeek.THURSDAY, "ctvrtek" to DayOfWeek.THURSDAY,
        "freitag" to DayOfWeek.FRIDAY, "friday" to DayOfWeek.FRIDAY,
        "piatek" to DayOfWeek.FRIDAY, "patek" to DayOfWeek.FRIDAY,
        "samstag" to DayOfWeek.SATURDAY, "sonnabend" to DayOfWeek.SATURDAY,
        "saturday" to DayOfWeek.SATURDAY, "sobota" to DayOfWeek.SATURDAY,
        "sonntag" to DayOfWeek.SUNDAY, "sunday" to DayOfWeek.SUNDAY,
        "niedziela" to DayOfWeek.SUNDAY, "nedele" to DayOfWeek.SUNDAY
    )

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

    /** Only the exact words, for the token pass in [days]. */
    private val WEEKDAY_WORDS: Set<String> = WEEKDAYS.keys

    /**
     * The months by name.
     *
     * Only what a date needs: "21. September" is a date, and without the name it is a number. The
     * year is not asked about - the current one is taken, exactly as "21.09." has always been read
     * (see [day]).
     */
    private val MONTHS: Map<String, Int> = mapOf(
        "januar" to 1, "january" to 1, "leden" to 1, "stycz" to 1,
        "februar" to 2, "february" to 2, "unor" to 2, "luty" to 2,
        "maerz" to 3, "märz" to 3, "march" to 3, "brezen" to 3, "marzec" to 3,
        "april" to 4, "duben" to 4, "kwiec" to 4,
        "mai" to 5, "may" to 5, "kveten" to 5, "maj" to 5,
        "juni" to 6, "june" to 6, "cerven" to 6, "czerwiec" to 6,
        "juli" to 7, "july" to 7, "cervenec" to 7, "lipiec" to 7,
        "august" to 8, "srpen" to 8, "sierp" to 8,
        "september" to 9, "zari" to 9, "wrzes" to 9,
        "oktober" to 10, "october" to 10, "rijen" to 10, "pazdzier" to 10,
        "november" to 11, "listopad" to 11,
        "dezember" to 12, "december" to 12, "prosinec" to 12, "grudzien" to 12
    )

    /** How much may follow a weekday and still be the same word - an ending, not a noun. */
    private const val WEEKDAY_ENDING = 2

    /** "KW 42", "kw42", "kalenderwoche 42". */
    private val CALENDAR_WEEK = Regex("""\b(?:kw|kalenderwoche|week)\s*(\d{1,2})\b""")

    /** A week number never goes past this. */
    private const val MAX_WEEK = 53

    /** "in zwei Wochen", "in 3 Tagen" - the unit is kept, the reading follows from it. */
    private val AHEAD = Regex(
        """\bin\s+(\d{1,2}|[a-z]+)\s+""" +
                """(tag\w*|woch\w*|monat\w*|day\w*|week\w*|month\w*|dn\w*|tyd\w*|tyg\w*|mies\w*|mesic\w*)"""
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
    private const val MAX_AHEAD = 52

    /**
     * The numbers people say instead of writing.
     *
     * Up to twelve, in the four languages the app ships. Beyond that everybody switches to a date,
     * and a list that went further would only add words for a matcher to trip over.
     */
    private val NUMBERS: Map<String, Int> = mapOf(
        "einem" to 1, "einer" to 1, "eine" to 1, "ein" to 1, "zwei" to 2, "drei" to 3,
        "vier" to 4, "fuenf" to 5, "sechs" to 6, "sieben" to 7, "acht" to 8, "neun" to 9,
        "zehn" to 10, "elf" to 11, "zwoelf" to 12,
        "one" to 1, "two" to 2, "three" to 3, "four" to 4, "five" to 5, "six" to 6,
        "seven" to 7, "eight" to 8, "nine" to 9, "ten" to 10, "eleven" to 11, "twelve" to 12,
        "jeden" to 1, "dwa" to 2, "trzy" to 3, "cztery" to 4, "piec" to 5,
        "jednom" to 1, "dva" to 2, "tri" to 3, "ctyri" to 4, "pet" to 5
    )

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
                WORD_LAST_MONTH + WORD_THIS_MONTH).filter { SPACE in it }
    }

    private const val DOT = "."

    private const val DOT_CHARACTER = '.'
    private const val SPACE = " "
}