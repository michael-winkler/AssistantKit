package com.nmd.assistantkit.core

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit

/**
 * How often something comes back: "jeden Montag", "alle zwei Wochen", "on weekdays".
 *
 * @property unit what is counted: days, weeks, months or years.
 * @property every how many of them lie between two times: 2 for "every other week".
 * @property weekdays the days of the week it falls on; empty where none was said.
 * @property daysOfMonth the days of the month: 1 and 15 for "am 1. und 15. jedes Monats", -1 for its last.
 * @property weeksOfMonth which ones of the month the [weekdays] are, -1 for the last: "jeden ersten Montag
 * im Monat". The working days are counted together: "am letzten Werktag im Monat".
 * @property until the last day it may fall on: "jeden Tag bis Freitag".
 * @property said the words that say it, as they were said - for a summary.
 */
data class AssistantRepeat(
    val unit: ChronoUnit,
    val every: Int = 1,
    val weekdays: Set<DayOfWeek> = emptySet(),
    val daysOfMonth: Set<Int> = emptySet(),
    val weeksOfMonth: Set<Int> = emptySet(),
    val until: LocalDate? = null,
    val said: String = ""
) {

    /** One out of all the working days, and not the last Monday, the last Tuesday and so on. */
    private val isWorkdayOfMonth get() = weeksOfMonth.isNotEmpty() && weekdays == WORKDAYS

    /**
     * The rule the way calendars write it (RFC 5545), without its name: "FREQ=WEEKLY;INTERVAL=2;BYDAY=MO".
     * Android's own calendar takes it as it is.
     */
    val rule: String
        get() = buildList {
            val days = weekdays.sorted().map { it.name.take(2) }
            val weeks = weeksOfMonth.inOrder()
            add("FREQ=" + FREQUENCIES.getValue(unit))
            if (every > 1) add("INTERVAL=$every")
            if (days.isNotEmpty()) add(
                "BYDAY=" + (if (weeks.isEmpty() || isWorkdayOfMonth) days else weeks.flatMap { week -> days.map { "$week$it" } }).joinToString(",")
            )
            if (isWorkdayOfMonth) add("BYSETPOS=" + weeks.joinToString(","))
            if (daysOfMonth.isNotEmpty()) add("BYMONTHDAY=" + daysOfMonth.inOrder().joinToString(","))
            until?.let { add("UNTIL=" + it.format(DateTimeFormatter.BASIC_ISO_DATE)) }
        }.joinToString(";")

    /** The first day it falls on, [from] included. */
    fun next(from: LocalDate): LocalDate {
        val months = generateSequence(from.withDayOfMonth(1)) { it.plusMonths(1) }.take(MONTHS_AHEAD)
        return when {
            daysOfMonth.isNotEmpty() -> months.flatMap { month ->
                daysOfMonth.inOrder().map { if (it < 0) month.lengthOfMonth() + 1 + it else it }
                    .filter { it in 1..month.lengthOfMonth() }.map(month::withDayOfMonth).asSequence()
            }
            weeksOfMonth.isNotEmpty() && weekdays.isNotEmpty() -> months.flatMap { month -> inMonth(month).sorted().asSequence() }
            weekdays.isNotEmpty() -> generateSequence(from) { it.plusDays(1) }.take(DAYS_IN_WEEK).filter { it.dayOfWeek in weekdays }
            else -> sequenceOf(from)
        }.firstOrNull { it >= from } ?: from
    }

    private fun inMonth(first: LocalDate): List<LocalDate> {
        val days = (1..first.lengthOfMonth()).map(first::withDayOfMonth).filter { it.dayOfWeek in weekdays }
        return (if (isWorkdayOfMonth) listOf(days) else days.groupBy { it.dayOfWeek }.values).flatMap { same ->
            weeksOfMonth.mapNotNull { if (it < 0) same.lastOrNull() else same.getOrNull(it - 1) }
        }
    }

    /** The last one behind all others: "am 15. und am Letzten". */
    private fun Set<Int>.inOrder(): List<Int> = sortedBy { if (it < 0) Int.MAX_VALUE else it }

    internal companion object {
        private const val MONTHS_AHEAD = 13
        private const val DAYS_IN_WEEK = 7
        private val FREQUENCIES = mapOf(
            ChronoUnit.DAYS to "DAILY", ChronoUnit.WEEKS to "WEEKLY", ChronoUnit.MONTHS to "MONTHLY", ChronoUnit.YEARS to "YEARLY"
        )
        val WORKDAYS = DayOfWeek.entries.filter { it < DayOfWeek.SATURDAY }.toSet()
    }
}

/**
 * Reads how often something is to come back, in the four languages.
 *
 * **Why this is read apart from the day.** "Erinnere mich jeden Montag um acht an den Müll" names a day
 * as well, and an app that only asks [AssistantDates] writes down one Monday. Nobody notices until the
 * second one has passed. Read together with [AssistantTimes] and [AssistantContents]:
 *
 * ```
 * val repeat = AssistantRepeats.of(text)                       // FREQ=WEEKLY;BYDAY=MO
 * val day = AssistantRepeats.first(text)                       // the coming Monday
 * val time = AssistantTimes.time(text)                         // 08:00
 * val what = AssistantContents.text(AssistantRepeats.without(text)) // "Müll"
 * ```
 *
 * "Dreimal täglich" is left alone, and "jeden zweiten Werktag" as well: the first is no rule of days and the
 * second none a calendar has. Half of it would be wrong, and nobody would notice.
 */
object AssistantRepeats {

    /**
     * How often [text] says something is to come back - or `null` where it says no such thing.
     *
     * @param today from where "bis Freitag" is counted.
     */
    fun of(text: String, today: LocalDate = Assistant.today()): AssistantRepeat? = found(text, today)?.repeat

    /** [text] without the words that say how often; as it is where none do. */
    fun without(text: String, today: LocalDate = Assistant.today()): String {
        val found = found(text, today) ?: return text
        return found.ranges.sortedByDescending { it.first }.fold(text) { left, range ->
            val (before, behind) = left.substring(0, range.first).trimEnd() to left.substring(range.last + 1).trimStart()
            when {
                before.isEmpty() -> behind.trimStart(',', ' ')
                behind.isEmpty() || behind.first() in MARKS -> before.trimEnd(',') + behind
                else -> "$before $behind"
            }
        }
    }

    /**
     * The first day of what [text] says is to come back, not before [today] or the day it is to begin:
     * "jeden Montag ab dem ersten April". `null` where nothing does.
     */
    fun first(text: String, today: LocalDate = Assistant.today()): LocalDate? {
        val found = found(text, today) ?: return null
        val begins = found.begins ?: AssistantDates.day(without(text, today), today, ahead = true)
            // "Jeden 24. Dezember" is all there is to say it with.
            ?: found.repeat.said.takeIf { found.repeat.unit == ChronoUnit.YEARS }?.let { AssistantDates.day(it, today, ahead = true) }
        return found.repeat.next(begins?.takeIf { it > today } ?: today)
    }

    /**
     * The same as [text] says, for [day]: "jeden zweiten Montag" is "jeden zweiten Dienstag" where that is a
     * Tuesday. [text] itself where it falls on that day anyway, `null` where it names several days or none.
     */
    internal fun moved(text: String, day: LocalDate, today: LocalDate = Assistant.today()): String? {
        val repeat = of(text, today) ?: return null
        if (repeat.next(day) == day) return text
        val words = wordsOf(text)
        fun with(word: Word, new: String) = text.replaceRange(word.range, new)
        if (repeat.weekdays.size == 1 && repeat.weeksOfMonth.isEmpty()) {
            val old = repeat.weekdays.single().ordinal
            val at = words.indexOfFirst { word -> NAMES.any { it.days[old] == word.plain } }.takeIf { it >= 0 } ?: return null
            val name = NAMES.first { it.days[old] == words[at].plain }
            val new = name.written[day.dayOfWeek.ordinal].let { if (words[at].text.first().isUpperCase()) it.replaceFirstChar(Char::uppercase) else it }
            val moved = with(words[at], new)
            // "Każdy wtorek" and "każdą środę".
            val every = words.getOrNull(at - 1)?.takeIf { name.every.isNotEmpty() && it.plain.startsWith("kazd") } ?: return moved
            return moved.replaceRange(every.range, name.every[day.dayOfWeek.ordinal])
        }
        val number = repeat.daysOfMonth.singleOrNull()?.takeIf { it > 0 } ?: return null
        val word = words.firstOrNull { DAY_NUMBER.find(it.plain)?.groupValues?.get(1)?.toInt() == number } ?: return null
        return with(word, if (word.plain.endsWith('.')) "${day.dayOfMonth}." else day.dayOfMonth.toString() + ending(day.dayOfMonth))
    }

    /** Whether [at] lies between the words of [text] that say how often: "montags **und** mittwochs". */
    internal fun isAcross(text: String, at: Int, today: LocalDate): Boolean = found(text, today)?.ranges.orEmpty().any { at in it.first + 1..it.last }

    private fun ending(number: Int): String = when {
        number in 11..13 -> "th"
        else -> listOf("th", "st", "nd", "rd").getOrElse(number % 10) { "th" }
    }

    /** @property begins the day it is not to come before, where one is said. */
    private class Found(val repeat: AssistantRepeat, val ranges: List<IntRange>, val begins: LocalDate?)

    private fun wordsOf(text: String): List<Word> {
        val short = AssistantShortDays.of(text).associate { it.range.first to it.day }
        return WORD.findAll(text).map { Word(short[it.range.first] ?: AssistantDates.normalize(it.value), it.value, it.range) }.toList()
    }

    private fun found(text: String, today: LocalDate): Found? {
        val words = wordsOf(text)
        val (repeat, said) = words.indices.firstNotNullOfOrNull { at ->
            Reading(words, text, today).at(at)?.takeUnless { (_, said) -> isWithinADay(words, said) || words.getOrNull(said.first - 1)?.plain in NOT }
        } ?: return null
        return Around(words, text, today, repeat, said).found()
    }

    /** "Dreimal täglich", "3 x a day". */
    private fun isWithinADay(words: List<Word>, said: IntRange): Boolean {
        fun word(at: Int) = words.getOrNull(at)?.plain.orEmpty()
        fun isSeveral(at: Int) = (AssistantNumbers.of(word(at)) ?: 0) > 1
        return SEVERAL_TIMES.matches(word(said.first - 1)) || SEVERAL_TIMES.matches(word(said.last + 1)) ||
            word(said.first - 1) in TIMES && isSeveral(said.first - 2) || word(said.last + 2) in TIMES && isSeveral(said.last + 1)
    }

    /**
     * What the rest of the sentence says about it: when it begins and ends, and which days are left out. That
     * stands anywhere: "jeden Tag um acht bis Freitag".
     */
    private class Around(val words: List<Word>, val text: String, val today: LocalDate, var repeat: AssistantRepeat, val said: IntRange) {

        private val ranges = mutableListOf(said)
        private var begins: LocalDate? = null

        fun found(): Found {
            var behind = 0
            for (at in words.indices) {
                if (at < behind || ranges.any { at in it }) continue
                when (words[at].plain) {
                    in UNTIL -> days(at + 1)?.takeIf { (days, _) -> days.endInclusive >= today && !days.isMonth() }?.let { (days, last) -> ends(days.endInclusive, at..last) }
                    in EXCEPT, in FROM, in STARTING -> {
                        val fewer = Reading(words, text, today).fewer(repeat, at)
                        val span = span(at + 1)
                        when {
                            fewer != null -> {
                                repeat = fewer.first
                                ranges += at until fewer.second
                            }
                            // "Außer im August" is nothing a rule can say, and is not to be read as "im August".
                            words[at].plain in EXCEPT -> break
                            span != null -> {
                                begins = span.first.start
                                ends(span.first.endInclusive, at..span.second)
                            }
                            else -> days(at + 1)?.let { (days, last) ->
                                begins = days.start
                                behind = last + 1
                            }
                        }
                    }
                    in WITHIN -> days(at + 1)?.takeIf { (days, _) -> days.isMonth() || repeat.unit == ChronoUnit.DAYS && days.start < days.endInclusive }?.let { (days, last) -> isWithin(days, at..last) }
                    else -> length(at) ?: days(at)?.takeIf { (days, last) -> days.start < days.endInclusive && (at == said.last + 1 || last == said.first - 1) }
                        ?.let { (days, last) -> isWithin(days, at..last) }
                }
            }
            val said = ranges.sortedBy { it.first }.map { words[it.first].range.first..words[it.last].range.last }
            return Found(repeat.copy(said = said.joinToString(" ") { text.substring(it) }), said, begins)
        }

        private fun ends(day: LocalDate, where: IntRange) {
            repeat = repeat.copy(until = day)
            ranges += where
        }

        /** "Jeden Freitag im April" ends with it, "jedes Jahr im April" only begins there. */
        private fun isWithin(days: ClosedRange<LocalDate>, where: IntRange) {
            // Without its year a month that is over is the coming one.
            val isOver = days.endInclusive < today
            if (isOver && !days.isMonth()) return
            begins = if (isOver) days.start.plusYears(1) else days.start
            if (repeat.unit == ChronoUnit.DAYS || repeat.unit == ChronoUnit.WEEKS) {
                ends(if (isOver) days.start.plusYears(1).plusMonths(1).minusDays(1) else days.endInclusive, where)
            }
        }

        private fun ClosedRange<LocalDate>.isMonth() = start.dayOfMonth == 1 && endInclusive == start.plusMonths(1).minusDays(1)

        /** "Zwei Wochen lang", "for the next ten days": the last of them ends it. Whether it says such a thing. */
        private fun length(at: Int): Unit? {
            fun word(at: Int) = words.getOrNull(at)?.plain.orEmpty()
            var from = at
            while (word(from) in FOR || word(from) in NEXT || word(from) in ARTICLES) from++
            val number = AssistantNumbers.of(word(from))
            val unit = units[word(if (number != null) from + 1 else from)]?.first ?: return null
            val behind = from + (if (number != null) 2 else 1)
            val isLong = word(behind) in LONG
            val isSaid = isLong || (at until from).any { word(it) in FOR || number != null && word(it) in NEXT }
            if (!isSaid || number == null && word(from) !in ONE_OF_THEM) return null
            val end = (begins?.takeIf { it > today } ?: today).plus((number ?: 1).toLong(), unit)
            // "Jeden Sonntag für drei Tage kochen" is about the food: it does not even come back once.
            if (end < today.plus(2L * repeat.every, repeat.unit)) return null
            return ends(end.minusDays(1), (if (word(at - 1) in WITHIN) at - 1 else at)..(if (isLong) behind else behind - 1))
        }

        /** What is said from the word at [at] on, the longest first, with its last word. */
        private fun said(at: Int, most: Int): Sequence<Pair<String, Int>> = (minOf(words.lastIndex, at + most) downTo at).asSequence()
            .filter { last -> ranges.none { at <= it.last && last >= it.first } }
            .map { last -> text.substring(words[at].range.first, words[last].range.last + 1) to last }

        /** The days that are said from the word at [at] on, with nothing else beside them - and their last word. */
        private fun days(at: Int): Pair<ClosedRange<LocalDate>, Int>? = said(at, MOST_SAID).firstNotNullOfOrNull { (phrase, last) ->
            val named = AssistantNamedDays.day(AssistantEngine.normalize(phrase).trim().replace(TO_THE, ""), today)
            val day = named ?: if (isOnlyDays(phrase)) AssistantDates.day(phrase, today, ahead = true) else return@firstNotNullOfOrNull null
            (day?.let { it..it } ?: AssistantPeriods.read(AssistantDates.normalize(phrase), today)?.let { it.from..it.to })?.let { it to last }
        }

        /** "Heute bis Freitag", "April 1 to April 5": both ends are said. */
        private fun span(at: Int): Pair<ClosedRange<LocalDate>, Int>? = said(at, 2 * MOST_SAID).firstNotNullOfOrNull { (phrase, last) ->
            if (!isOnlyDays(phrase) || AssistantDates.days(phrase, today).size != 2) null
            else AssistantDates.range(phrase, today, ahead = true)?.let { it to last }
        }

        /** "Freitag um acht" is about more than the day. */
        private fun isOnlyDays(phrase: String) = AssistantWhen.isWhen(phrase, today) && AssistantTimes.times(phrase).isEmpty()
    }

    private class Word(val plain: String, val text: String, val range: IntRange)

    /** One sentence, read from left to right. What is read moves [end] behind it. */
    private class Reading(val words: List<Word>, val text: String, val today: LocalDate) {

        private var start = 0
        private var end = 0

        /** The days as they are shortened in the language that is spoken: "so" is a Sunday or a Saturday. */
        private var short: Map<String, DayOfWeek> = emptyMap()

        private fun word(at: Int) = words.getOrNull(at)?.plain.orEmpty()
        private fun isOneOf(set: Set<String>, at: Int = end) = word(at) in set
        private fun said(from: Int, to: Int) = if (to > words.lastIndex) "" else text.substring(words[from].range.first, words[to].range.last + 1)

        fun at(at: Int): Pair<AssistantRepeat, IntRange>? {
            start = at
            end = at
            val repeat = always() ?: once() ?: adverb() ?: every() ?: plural() ?: return null
            val whole = when (repeat.unit) {
                ChronoUnit.WEEKS -> ofWeek(repeat)
                ChronoUnit.MONTHS -> ofMonth(repeat)
                else -> repeat
            }.let(::narrowed)
            // "Immer freitags", "only on Mondays".
            while (start > 0 && word(start - 1) in (if (whole.weekdays.isEmpty()) ALWAYS else ALWAYS + ON + ONLY)) start--
            return whole to (start until end)
        }

        /** "Immer am Montag", "jeweils Dienstag und Freitag", "immer am 15.". */
        private fun always(): AssistantRepeat? {
            if (!isOneOf(ALWAYS)) return null
            var next = end + 1
            if (word(next) in DAILY_PARTS) {
                end = next + 1
                return AssistantRepeat(ChronoUnit.DAYS)
            }
            if (word(next) in ON) next++
            weekdays(next)?.let { return AssistantRepeat(ChronoUnit.WEEKS, weekdays = it) }
            val (found, behind) = withinMonth(next) ?: return null
            end = behind
            // "Immer am Ende" needs the month beside it, and "immer am Monatsende" has it in it.
            if (word(next) !in MONTH_EDGES && !ofTheMonth() && (word(next) in EDGES || !leadsOn(behind))) return null
            return found
        }

        /** "Einmal die Woche", "once a month", "raz w tygodniu". */
        private fun once(): AssistantRepeat? {
            if (!isOneOf(ONCE)) return null
            adverbs[word(end + 1)]?.let { end += 2; return it }
            if (!isOneOf(PER, end + 1)) return null
            val number = AssistantNumbers.of(word(end + 2))?.takeIf { units[word(end + 3)] != null }
            val unit = units[word(end + if (number != null) 3 else 2)] ?: return null
            end += if (number != null) 4 else 3
            return AssistantRepeat(unit.first, number ?: 1)
        }

        /** "Täglich", "werktags", "weekly" - and "unter der Woche", which says the same as the second. */
        private fun adverb(): AssistantRepeat? {
            SAYINGS.firstOrNull { (said, _) -> said.indices.all { word(end + it) == said[it] } }?.let { (said, days) ->
                end += said.size
                return AssistantRepeat(ChronoUnit.WEEKS, weekdays = days)
            }
            itself()?.let { return it }
            val found = adverbs[word(end)] ?: return null
            // "Send the monthly report", "ans Daily": what the thing is called says nothing of the reminder.
            if (word(end - 1) in DESCRIBING || (word(end) == EVERYDAY || end > 0 && word(end).endsWith("ly")) && !leadsOn(end + 1)) return null
            // Without its accents the Czech "of the week" looks the same as "weekly".
            if (word(end) == WEEKLY_OR_OF_WEEK && !words[end].text.endsWith('ě') &&
                (words[end].text.lowercase() != WEEKLY_OR_OF_WEEK || word(end - 1) in PART_OF_WEEK)) return null
            end++
            return found
        }

        /** "A daily reminder", "ein wöchentlicher Termin": the thing itself is to come back, and not only called so. */
        private fun itself(): AssistantRepeat? {
            if (word(end + 1) !in ITSELF) return null
            val found = adverbs[word(end)] ?: ADJECTIVE.find(word(end))?.let { adverbs[it.groupValues[1]] } ?: adjectives[word(end)] ?: return null
            // "A weekly reminder on Mondays" says more further on.
            if (found.unit == ChronoUnit.WEEKS && (end + 2..words.lastIndex).any(::isPlural)) return null
            end++
            return found
        }

        private fun every(): AssistantRepeat? {
            val languages = EVERY[word(end)] ?: return null
            var next = end + 1
            fun unit(at: Int) = units[word(at)]?.takeIf { (_, spoken) -> spoken.any(languages::contains) }?.first
            // "Alle zwei Wochen", "every 3 days", "co dwa tygodnie".
            AssistantNumbers.of(word(next))?.takeIf { it in 1..MOST }?.let { count ->
                unit(next + 1)?.let { end = next + 2; return AssistantRepeat(it, count) }
            }
            if (word(end) == ONLY_COUNTED) return null
            // "Every single day".
            if (word(next) in JUST) next++
            short = languages.mapNotNull(SHORT::get).flatMap { it.entries }.associate { it.toPair() }
            val isHalf = word(next) in HALF
            // "Jedes halbe Jahr", "every quarter".
            (LONGER[word(next)]?.also { end = next + 1 } ?: HALF_A_YEAR.takeIf { isHalf && unit(next + 1) == ChronoUnit.YEARS }?.also { end = next + 2 })
                ?.let { return AssistantRepeat(ChronoUnit.MONTHS, it) }
            MONTH_EDGES[word(next)]?.let { end = next + 1; return AssistantRepeat(ChronoUnit.MONTHS, daysOfMonth = setOf(it)) }
            // "Jeden 24. Dezember", "every 4th of July".
            if ((next..next + 1).any { DATE_NUMBER.matches(word(it)) }) (next + 2 downTo next + 1).firstOrNull { AssistantWhen.isDay(said(next, it), today) }?.let {
                end = it + 1
                return AssistantRepeat(ChronoUnit.YEARS)
            }
            val (which, from) = ordinals(next) ?: (emptyList<Int>() to next)
            next = from
            /** Every first and every last one there is only within something: "jeden ersten Montag". */
            val isOfMonth = which.size > 1 || which.any { it == LAST || it == 1 }

            workday(next)?.let { behind ->
                end = behind
                val inMonth = ofTheMonth()
                return when {
                    which.isEmpty() -> AssistantRepeat(ChronoUnit.WEEKS, weekdays = WORKDAYS)
                    inMonth || isOfMonth -> AssistantRepeat(ChronoUnit.MONTHS, weekdays = WORKDAYS, weeksOfMonth = which.toSet())
                    // Every second working day is no rule a calendar has.
                    else -> null
                }
            }
            unit(next)?.let { unit ->
                end = next + 1
                val inMonth = unit == ChronoUnit.DAYS && which.isNotEmpty() && ofTheMonth()
                return when {
                    which.isEmpty() -> AssistantRepeat(unit)
                    inMonth -> AssistantRepeat(ChronoUnit.MONTHS, daysOfMonth = which.toSet())
                    isOfMonth -> null
                    else -> AssistantRepeat(unit, which.single())
                }
            }
            weekdays(next)?.let { days ->
                val inMonth = ofTheMonth()
                return when {
                    which.isEmpty() -> AssistantRepeat(ChronoUnit.WEEKS, weekdays = days)
                    inMonth || isOfMonth -> AssistantRepeat(ChronoUnit.MONTHS, weekdays = days, weeksOfMonth = which.toSet())
                    else -> AssistantRepeat(ChronoUnit.WEEKS, which.single(), days)
                }
            }
            if (word(next) in WEEKENDS) {
                end = next + 1
                val inMonth = ofTheMonth()
                return when {
                    which.isEmpty() -> AssistantRepeat(ChronoUnit.WEEKS, weekdays = WEEKEND)
                    // The first weekend begins with the first Saturday.
                    inMonth || isOfMonth -> AssistantRepeat(ChronoUnit.MONTHS, weekdays = setOf(DayOfWeek.SATURDAY), weeksOfMonth = which.toSet())
                    else -> AssistantRepeat(ChronoUnit.WEEKS, which.single(), WEEKEND)
                }
            }
            if (word(next) in DAY_PARTS) {
                end = next + 1
                return AssistantRepeat(ChronoUnit.DAYS, if (which.isEmpty()) 1 else which.singleOrNull()?.takeIf { it > 1 } ?: return null)
            }
            // "Jeden 15.", "every 1st and 15th" - and not "jeden zweiten Kunden".
            if (which.isEmpty()) return null
            end = next
            val inMonth = ofTheMonth()
            if (!inMonth && !leadsOn(next) && which.none { it > MOST_IN_A_ROW }) return null
            return AssistantRepeat(ChronoUnit.MONTHS, daysOfMonth = which.toSet())
        }

        /** "Montags und mittwochs", "Mondays", "w poniedziałki", "montags bis freitags". */
        private fun plural(): AssistantRepeat? {
            // "On weekdays", "at weekends".
            GROUPS[word(end)]?.let { end++; return AssistantRepeat(ChronoUnit.WEEKS, weekdays = it) }
            if (!isPlural(end)) return null
            return weekdays(end)?.let { AssistantRepeat(ChronoUnit.WEEKS, weekdays = it) }
        }

        private fun isPlural(at: Int): Boolean = when {
            word(at) !in PLURALS -> AssistantPeriods.weekday(word(at)) == null && day(at) != null && word(at) !in short
            word(at) !in SLAVIC_PLURALS -> true
            word(at - 1) !in SLAVIC_IN -> false
            // "W niedzielę" is one Sunday, "w niedziele" are all of them. Whoever types no accents means the first.
            word(at) == SUNDAYS_OR_SUNDAY -> !words[at].text.endsWith('ę') && text.any { it.lowercaseChar() in POLISH }
            else -> true
        }

        /** The days that are named from [at] on, one or a list or a span of them; [end] lies behind the last. */
        private fun weekdays(at: Int): Set<DayOfWeek>? {
            val first = day(at) ?: return null
            val days = linkedSetOf(first)
            var next = at + 1
            while (true) {
                val isSpan = word(next) in TO
                var from = next + if (isSpan || word(next) in AND) 1 else 0
                // "Jeden Montag und jeden Donnerstag", "w każdy wtorek i w każdy piątek".
                if (word(from) in ON) from++
                if (word(from) in EVERY) from++
                val day = day(from) ?: break
                if (isSpan) generateSequence(days.last()) { it.plus(1) }.take(DayOfWeek.entries.size).takeWhile { it != day }.forEach { days += it }
                days += day
                next = from + 1
            }
            end = next
            return days
        }

        /** "Montags", "Montag", "Dienstagabends" - and "Mo" behind an "every". */
        private fun day(at: Int): DayOfWeek? = PLURALS[word(at)] ?: AssistantPeriods.weekday(word(at)) ?: short[word(at)] ?:
            word(at).takeIf { it.endsWith('s') }?.let { AssistantPeriods.weekday(it.dropLast(1)) }

        /** The word behind "Werktag", "dzień roboczy", "všední den", "working day" at [at]. */
        private fun workday(at: Int): Int? = when {
            word(at) in WORKDAY -> at + 1
            word(at) in WORKING && units[word(at + 1)]?.first == ChronoUnit.DAYS -> at + 2
            units[word(at)]?.first == ChronoUnit.DAYS && word(at + 1) in WORKING -> at + 2
            else -> null
        }

        /** "Jede Woche am Montag", "every two weeks on Friday" - and "montags alle zwei Wochen". */
        private fun ofWeek(repeat: AssistantRepeat): AssistantRepeat {
            if (repeat.weekdays.isEmpty()) {
                val from = end + (if (word(end) in ALWAYS) 1 else 0)
                val behind = end
                val days = weekdays(from + if (word(from) in ON) 1 else 0)
                if (days == null) end = behind
                return repeat.copy(weekdays = days.orEmpty())
            }
            val behind = end
            val more = every()?.takeIf { it.unit == ChronoUnit.WEEKS && it.weekdays.isEmpty() }
            if (more == null) end = behind
            return repeat.copy(every = more?.every ?: repeat.every)
        }

        /** "Jeden Monat am 15.", and "am 1. und 15. jedes Monats" with what stands before it. */
        private fun ofMonth(repeat: AssistantRepeat): AssistantRepeat {
            if (repeat.daysOfMonth.isNotEmpty() || repeat.weeksOfMonth.isNotEmpty()) return repeat
            val on = end + (if (word(end) in ON) 1 else 0)
            val from = on + (if (word(on) == THE) 1 else 0)
            // "Každý měsíc 5." needs no word before the day, and elsewhere nothing may stand behind it.
            val isBare = DAY_NUMBER.matches(word(end)) && (units[word(end - 1)]?.second.orEmpty().any(SLAVIC::contains) || leadsOn(end + 1))
            if (from > end || isBare) withinMonth(from)?.let { (found, behind) ->
                end = behind
                return found.copy(every = repeat.every)
            }

            val last = start - 1 - (if (word(start - 1) in OF) 1 else 0)
            for (at in maxOf(0, last - MOST_BEFORE)..last) {
                val (found, behind) = withinMonth(at) ?: continue
                if (behind != last + 1) continue
                start = at
                while (start > 0 && (word(start - 1) in ON || word(start - 1) == THE || word(start - 1) == SLAVIC_AT)) start--
                return found.copy(every = repeat.every)
            }
            return repeat
        }

        /** What lies in a month at [at] - "15.", "ersten Montag", "last day", "letzten Werktag" - and the word behind it. */
        private fun withinMonth(at: Int): Pair<AssistantRepeat, Int>? {
            val once = AssistantRepeat(ChronoUnit.MONTHS)
            (MONTH_EDGES[word(at)] ?: EDGES[word(at)])?.let { return once.copy(daysOfMonth = setOf(it)) to at + 1 }
            val (which, next) = ordinals(at) ?: return null
            workday(next)?.let { return once.copy(weekdays = WORKDAYS, weeksOfMonth = which.toSet()) to it }
            if (units[word(next)]?.first == ChronoUnit.DAYS) return once.copy(daysOfMonth = which.toSet()) to next + 1
            val behind = end
            val days = weekdays(next)
            val last = end
            end = behind
            if (days != null) return (once.copy(weekdays = days, weeksOfMonth = which.toSet()) to last).takeIf { which.all { it <= MOST_IN_A_ROW } }
            if (word(next) in WEEKENDS) return once.copy(weekdays = setOf(DayOfWeek.SATURDAY), weeksOfMonth = which.toSet()) to next + 1
            return once.copy(daysOfMonth = which.toSet()) to next
        }

        private fun narrowed(repeat: AssistantRepeat): AssistantRepeat {
            val behind = end
            val (fewer, last) = fewer(repeat, end) ?: (repeat to behind)
            end = last
            return fewer
        }

        /** "Jeden Tag außer Sonntag", "every day from Monday to Friday": fewer days, and the word behind those at [at]. */
        fun fewer(repeat: AssistantRepeat, at: Int): Pair<AssistantRepeat, Int>? {
            val all = when {
                repeat.unit == ChronoUnit.DAYS && repeat.every == 1 -> DayOfWeek.entries.toSet()
                repeat.unit == ChronoUnit.WEEKS && repeat.weekdays.isNotEmpty() -> repeat.weekdays
                else -> return null
            }
            if (word(at) in EXCEPT) {
                var next = at + 1
                while (word(next) in ON || word(next) == THE) next++
                val without = weekdays(next) ?: (GROUPS[word(next)] ?: WEEKEND.takeIf { word(next) in WEEKENDS })?.also { end = next + 1 } ?: return null
                return (repeat.copy(unit = ChronoUnit.WEEKS, weekdays = all - without) to end).takeIf { !without.containsAll(all) }
            }
            if (repeat.unit != ChronoUnit.DAYS) return null
            val days = weekdays(at + if (word(at) in FROM) 1 else 0)?.takeIf { it.size > 1 } ?: return null
            return repeat.copy(unit = ChronoUnit.WEEKS, weekdays = days) to end
        }

        /** Takes the "im Monat" of "jeden ersten Montag im Monat"; whether it was there. */
        private fun ofTheMonth(): Boolean {
            val at = (end..end + 2).firstOrNull { units[word(it)]?.first == ChronoUnit.MONTHS } ?: return false
            if ((end until at).any { word(it) !in OF && word(it) !in EVERY && word(it) != THE }) return false
            end = at + 1
            return true
        }

        /** Whether the word at [at] goes on with the sentence: it is no thing the word before it describes. */
        private fun leadsOn(at: Int): Boolean {
            val word = words.getOrNull(at) ?: return true
            return text.substring(words[at - 1].range.last + 1, word.range.first).isNotBlank() || word.plain in LEADING || word.plain.first().isDigit()
        }

        /** Which ones, from [at] on, and the word behind: "ersten", "1. und 15.", "first and third". */
        private fun ordinals(at: Int): Pair<List<Int>, Int>? {
            val which = mutableListOf(ordinal(at) ?: return null)
            var next = at + 1
            while (true) {
                var from = next + if (word(next) in AND) 1 else 0
                if (from == next && !isListed(next)) break
                if (word(from) in ON) from++
                if (word(from) in EVERY || word(from) == THE) from++
                which += ordinal(from) ?: break
                next = from + 1
            }
            return which.distinct() to next
        }

        /** Whether a comma stands before the word at [at]. */
        private fun isListed(at: Int): Boolean = at in 1..words.lastIndex && ',' in text.substring(words[at - 1].range.last + 1, words[at].range.first)

        /** "Každý čtvrtý" is every fourth one, "každý čtvrtek" a Thursday. */
        private fun ordinal(at: Int): Int? = if (AssistantPeriods.weekday(word(at)) != null) null else ORDINALS.firstOrNull { (stem, _) -> stem.matches(word(at)) }?.second
            ?: (DAY_NUMBER.find(word(at))?.groupValues?.get(1)?.toInt() ?: AssistantWordedDays.ordinal(word(at)))?.takeIf { it in 1..MOST_DAY }
    }

    private fun words(list: String) = list.split(' ').toSet()

    /** A full stop belongs to a number, "15.", and otherwise to the sentence. */
    private val WORD = Regex("""[\p{L}\p{N}]+(?:[-'’][\p{L}\p{N}]+)*(?:(?<=\d)\.(?=\s|,|$))?""")
    private val MARKS = charArrayOf(',', '.', '!', '?', ';', ':')
    private val DATE_NUMBER = Regex("""^\d{1,2}(?:\.|st|nd|rd|th)?$""")
    private val DAY_NUMBER = Regex("""^(\d{1,2})(?:\.|st|nd|rd|th)$""")

    private const val MOST = 99
    private const val MOST_DAY = 31
    private const val LAST = -1
    private const val THE = "the"

    /** "Na koniec miesiąca", "na konci měsíce". */
    private const val SLAVIC_AT = "na"

    /** How many of one weekday a month has, and up to where a number counts things as well: "jeden zweiten Kunden". */
    private const val MOST_IN_A_ROW = 5

    /** How many words before "jedes Monats" may say which day: "1., 10. und am 20.". */
    private const val MOST_BEFORE = 6

    /** How many words a day or a stretch of days takes at the most, less one: "zum Ende des nächsten Monats". */
    private const val MOST_SAID = 5

    /** "Alle Termine" are many and no rule: it takes a number. */
    private const val ONLY_COUNTED = "alle"

    /** What says "every", and in which languages: the Polish "jeden" is a one. */
    private val EVERY: Map<String, Set<String>> =
        words("jeden jede jedes jeder jedem alle").associateWith { setOf("de") } + words("every each").associateWith { setOf("en") } +
            words("co kazdego kazdej").associateWith { setOf("pl") } + words("kazdou kazdeho kazdych").associateWith { setOf("cs") } +
            words("kazdy kazde kazda").associateWith { setOf("pl", "cs") }

    /** What is counted, and the languages it is said in: "rok" is a year in two of them. */
    private val units: Map<String, Pair<ChronoUnit, Set<String>>> by lazy {
        fun of(language: String, days: String, weeks: String, months: String, years: String) =
            listOf(ChronoUnit.DAYS to days, ChronoUnit.WEEKS to weeks, ChronoUnit.MONTHS to months, ChronoUnit.YEARS to years)
                .flatMap { (unit, forms) -> forms.split(' ').map { Triple(it, unit, language) } }
        (of("de", "tag tage tagen", "woche wochen", "monat monate monaten monats", "jahr jahre jahren jahres") +
            of("en", "day days", "week weeks", "month months", "year years") +
            of("pl", "dzien dni dnia", "tydzien tygodnie tygodni tygodniu tygodnia", "miesiac miesiace miesiecy miesiacu miesiaca", "rok lata lat roku") +
            of("cs", "den dny dni dnu", "tyden tydny tydnu tydne", "mesic mesice mesicu mesici", "rok roky roku let roce"))
            .groupBy { it.first }.mapValues { (_, all) -> all.first().second to all.map { it.third }.toSet() }
    }

    /** One word that says it all. */
    private val adverbs: Map<String, AssistantRepeat> by lazy {
        fun of(unit: ChronoUnit, every: Int, words: String) = words.split(' ').map { it to AssistantRepeat(unit, every) }
        (of(ChronoUnit.DAYS, 1, "taeglich tagtaeglich alltaeglich daily nightly $EVERYDAY codziennie codzien dziennie denne") +
            of(ChronoUnit.DAYS, 2, "obden") +
            of(ChronoUnit.WEEKS, 1, "woechentlich allwoechentlich weekly cotygodniowo tygodniowo tydne") +
            of(ChronoUnit.WEEKS, 2, "zweiwoechentlich vierzehntaegig vierzehntaeglich 14-taegig biweekly fortnightly") +
            of(ChronoUnit.MONTHS, 1, "monatlich allmonatlich monthly miesiecznie mesicne") +
            of(ChronoUnit.MONTHS, 3, "vierteljaehrlich quartalsweise quarterly kwartalnie ctvrtletne") +
            of(ChronoUnit.MONTHS, 6, "halbjaehrlich polrocznie pololetne") +
            of(ChronoUnit.YEARS, 1, "jaehrlich alljaehrlich yearly annually rocznie corocznie rocne kazdorocne") +
            words("werktags wochentags").map { it to AssistantRepeat(ChronoUnit.WEEKS, weekdays = WORKDAYS) }).toMap()
    }

    private const val EVERYDAY = "everyday"

    /** The same as a word before a thing, and the things that come back themselves. */
    private val ADJECTIVE = Regex("""^(\p{L}+(?:lich|taegig))e[nrsm]?$""")
    private val adjectives: Map<String, AssistantRepeat> by lazy {
        fun of(unit: ChronoUnit, words: String) = words.split(' ').map { it to AssistantRepeat(unit) }
        (of(ChronoUnit.DAYS, "codzienny codzienne codzienna denni kazdodenni") + of(ChronoUnit.WEEKS, "cotygodniowy cotygodniowe cotygodniowa tydenni") +
            of(ChronoUnit.MONTHS, "comiesieczny comiesieczne comiesieczna mesicni") + of(ChronoUnit.YEARS, "annual coroczny coroczne coroczna rocni kazdorocni")).toMap()
    }
    private val ITSELF = words(
        "erinnerung wecker alarm termin eintrag reminder appointment event entry przypomnienie budzik wydarzenie pripominka pripominku budik schuzka schuzku udalost"
    )

    private val WORKDAYS = AssistantRepeat.WORKDAYS
    private val WEEKEND = setOf(DayOfWeek.SATURDAY, DayOfWeek.SUNDAY)
    private val WEEKENDS = words("wochenende wochenenden weekend weekendu weekendem vikend vikendu vikendem")
    private val SAYINGS: List<Pair<List<String>, Set<DayOfWeek>>> =
        listOf("unter der woche", "during the week", "w dni robocze", "ve vsedni dny").map { it.split(' ') to WORKDAYS } + (listOf("o", "vikendech") to WEEKEND)
    private val WORKDAY = words("werktag wochentag arbeitstag weekday workday")
    private val GROUPS: Map<String, Set<DayOfWeek>> =
        words("werktagen wochentagen arbeitstagen weekdays workdays").associateWith { WORKDAYS } + words("wochenenden weekends weekendy vikendy").associateWith { WEEKEND }
    private val WORKING = words("working business roboczy roboczego powszedni vsedni pracovni")

    /** The days said as days that come back: "montags", "Mondays". And several of them at once. */
    private val PLURALS: Map<String, DayOfWeek> = listOf(
        "montags mondays poniedzialki pondelky", "dienstags tuesdays wtorki uterky", "mittwochs wednesdays srody stredy",
        "donnerstags thursdays czwartki ctvrtky", "freitags fridays piatki patky", "samstags sonnabends saturdays soboty",
        "sonntags sundays niedziele nedele"
    ).flatMapIndexed { at, forms -> forms.split(' ').map { it to DayOfWeek.of(at + 1) } }.toMap()

    private val SHORT: Map<String, Map<String, DayOfWeek>> = mapOf(
        "de" to "mo di mi do fr sa so", "en" to "mon tue wed thu fri sat sun", "pl" to "pon wt sr czw pt sob ndz", "cs" to "po ut st ct pa so ne"
    ).mapValues { (_, days) -> days.split(' ').mapIndexed { at, day -> day to DayOfWeek.of(at + 1) }.toMap() }

    /** Those of them that mean one day as well, unless something stands before them. */
    private val SLAVIC_PLURALS = words(
        "poniedzialki wtorki srody czwartki piatki soboty niedziele pondelky uterky stredy ctvrtky patky nedele"
    )
    private val SLAVIC = setOf("pl", "cs")
    private val SLAVIC_IN = words("w we v ve")
    private const val SUNDAYS_OR_SUNDAY = "niedziele"
    private const val POLISH = "ąćęłńóśźż"
    private const val WEEKLY_OR_OF_WEEK = "tydne"
    private val PART_OF_WEEK = words("konce koncem konec behem zacatkem zacatku prubehu pristiho tohoto minuleho do od")

    /** The days by name, as they are put in the place of another - see [moved]. */
    private class Names(written: String, val every: List<String> = emptyList()) {
        val written: List<String> = written.split(' ')
        val days: List<String> = this.written.map(AssistantDates::normalize)
    }

    private val NAMES by lazy {
        val polish = listOf("każdy", "każdy", "każdą", "każdy", "każdy", "każdą", "każdą")
        val czech = listOf("každé", "každé", "každou", "každý", "každý", "každou", "každou")
        listOf(
            Names("montag dienstag mittwoch donnerstag freitag samstag sonntag"), Names("montags dienstags mittwochs donnerstags freitags samstags sonntags"),
            Names("monday tuesday wednesday thursday friday saturday sunday"), Names("mondays tuesdays wednesdays thursdays fridays saturdays sundays"),
            Names("poniedziałek wtorek środę czwartek piątek sobotę niedzielę", polish), Names("poniedziałki wtorki środy czwartki piątki soboty niedziele", polish),
            Names("pondělí úterý středu čtvrtek pátek sobotu neděli", czech), Names("pondělky úterky středy čtvrtky pátky soboty neděle", czech)
        )
    }
    private val DAY_PARTS = words(
        "morgen vormittag mittag nachmittag abend nacht morning noon afternoon evening night ranek ranka rano wieczor wieczora vecer noc"
    )

    private val DAILY_PARTS = words("morgens vormittags mittags nachmittags abends nachts")

    /** How many months these are. */
    private val LONGER = words("quartal quarter kwartal ctvrtleti").associateWith { 3 } + words("halbjahr polrocze pololeti pulrok").associateWith { 6 }
    private val HALF = words("halbe halbes half pol pul")
    private const val HALF_A_YEAR = 6

    /** The first and the last day of a month, with its name and without. */
    private val MONTH_EDGES = words("monatsersten monatsanfang").associateWith { 1 } + words("monatsletzten monatsende").associateWith { LAST }
    private val EDGES = words("anfang beginning start poczatek poczatku zacatek zacatku").associateWith { 1 } + words("ende end koniec konca konec konci").associateWith { LAST }

    private val NOT = words("nicht not nie ne")
    private val ALWAYS = words("immer jeweils stets always zawsze vzdy")
    private val ONLY = words("nur only just tylko jen pouze")
    private val ON = words("am an zum on at w we v ve")
    private val AND = words("und and i a oraz sowie")
    private val TO = words("bis to through till until do az")
    private val UNTIL = words("bis until till do az")
    private val FROM = words("von vom from od")
    private val TO_THE = Regex("""^(?:zum|zur|dem|den|the)\s+""")
    private val STARTING = words("ab beginnend starting beginning pocinaje poczawszy")
    private val WITHIN = words("im in w we v ve")

    /** Before and behind how long it goes on, and a single one of what is counted: "przez tydzień". */
    private val FOR = words("fuer for przez po")
    private val NEXT = words("next naechsten kommenden najblizsze najblizszy dobu pristi pristich")
    private val ARTICLES = words("die den the a an ein eine einen")
    private val LONG = words("lang long dlugo dlouho")
    private val ONE_OF_THEM = words("tag woche monat jahr day week month year tydzien miesiac rok tyden mesic")
    private val EXCEPT = words("ausser except oprocz poza krome")
    private val OF = words("im in des eines of w v ve")
    private val JUST = words("single einzelnen einzelne")
    private val ONCE = words("einmal once raz jednou")
    private val PER = words("pro die im am per a in w na za do")
    private val SEVERAL_TIMES = Regex("""\d+-?(?:x|mal)|(?:zwei|drei|vier|fuenf|sechs|mehr)mals?|twice|thrice|times|razy|\w+krat""")
    private val TIMES = words("x mal times razy krat")

    /** What stands before the name of a thing: "the monthly report", "ans Daily". */
    private val DESCRIBING = words(
        "the a an my your our his her their this that about for of with next last ans am im zum beim vom das dem den der die ein eine einen einem mein meine meinen unser unsere"
    )

    /** What may follow how often something comes back, and names nothing. */
    private val LEADING = words(
        "an am um ab bis zum zur die das den der daran dran ein einen eine mein meine meinen und oder gegen mit fuer bitte mich uns mir " +
            "at on in to about of for from starting until till by the my our a an me us and or please except ausser o w we do na za v ve od mi nam i oraz"
    )

    /** Which one, by its beginning; with "every" the second is every other one. */
    private val ORDINALS: List<Pair<Regex, Int>> = listOf(
        "erste[nrs]?|1\\.|1st|first|pierwsz\\w+|prvni\\w*" to 1, "zweite[nrs]?|andere[nrs]?|2\\.|2nd|second|other|drug\\w+|druh\\w+" to 2,
        "dritte[nrs]?|3\\.|3rd|third|trzeci\\w*|treti\\w*" to 3, "vierte[nrs]?|4\\.|4th|fourth|czwart[yae]\\w*|ctvrt[yae]\\w*" to 4,
        "fuenfte[nrs]?|5\\.|5th|fifth" to 5, "letzte[nrs]?|last|ostatni\\w*|posledni\\w*" to LAST
    ).map { (stem, which) -> Regex(stem) to which }
}
