package com.nmd.assistantkit.core

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import java.time.temporal.TemporalAdjusters

/**
 * How often something comes back: "jeden Montag", "alle zwei Wochen", "on weekdays".
 *
 * @property unit what is counted: days, weeks, months or years.
 * @property every how many of them lie between two times: 2 for "every other week".
 * @property weekdays the days of the week it falls on; empty where none was said.
 * @property dayOfMonth the day of the month: 15 for "am 15. jedes Monats".
 * @property weekOfMonth which one of the month the weekday is, -1 for the last: "jeden ersten Montag im
 * Monat".
 * @property said the words that say it, as they were said - for a summary.
 */
data class AssistantRepeat(
    val unit: ChronoUnit,
    val every: Int = 1,
    val weekdays: Set<DayOfWeek> = emptySet(),
    val dayOfMonth: Int? = null,
    val weekOfMonth: Int? = null,
    val said: String = ""
) {

    /**
     * The rule the way calendars write it (RFC 5545), without its name: "FREQ=WEEKLY;INTERVAL=2;BYDAY=MO".
     * Android's own calendar takes it as it is.
     */
    val rule: String
        get() = buildList {
            add("FREQ=" + FREQUENCIES.getValue(unit))
            if (every > 1) add("INTERVAL=$every")
            if (weekdays.isNotEmpty()) add("BYDAY=" + weekdays.sorted().joinToString(",") { (weekOfMonth?.toString() ?: "") + it.name.take(2) })
            dayOfMonth?.let { add("BYMONTHDAY=$it") }
        }.joinToString(";")

    /** The first day it falls on, [from] included. */
    fun next(from: LocalDate): LocalDate {
        val months = generateSequence(from.withDayOfMonth(1)) { it.plusMonths(1) }.take(MONTHS_AHEAD)
        val week = weekOfMonth
        return when {
            dayOfMonth != null -> months.filter { dayOfMonth <= it.lengthOfMonth() }.map { it.withDayOfMonth(dayOfMonth) }
            week != null && weekdays.isNotEmpty() -> months.flatMap { month ->
                weekdays.sorted().asSequence().map { day ->
                    month.with(if (week < 0) TemporalAdjusters.lastInMonth(day) else TemporalAdjusters.dayOfWeekInMonth(week, day))
                }
            }
            weekdays.isNotEmpty() -> generateSequence(from) { it.plusDays(1) }.take(DAYS_IN_WEEK).filter { it.dayOfWeek in weekdays }
            else -> sequenceOf(from)
        }.firstOrNull { it >= from } ?: from
    }

    private companion object {
        const val MONTHS_AHEAD = 13
        const val DAYS_IN_WEEK = 7
        val FREQUENCIES = mapOf(
            ChronoUnit.DAYS to "DAILY", ChronoUnit.WEEKS to "WEEKLY", ChronoUnit.MONTHS to "MONTHLY", ChronoUnit.YEARS to "YEARLY"
        )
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
 * "Dreimal täglich" is left alone: how often within a day is no rule of days, and half of it would be
 * wrong.
 */
object AssistantRepeats {

    /** How often [text] says something is to come back - or `null` where it says no such thing. */
    fun of(text: String): AssistantRepeat? = found(text)?.repeat

    /** [text] without the words that say how often; as it is where none do. */
    fun without(text: String): String {
        val found = found(text) ?: return text
        val (before, behind) = text.substring(0, found.range.first).trimEnd() to text.substring(found.range.last + 1).trimStart()
        return when {
            before.isEmpty() -> behind.trimStart(',', ' ')
            behind.isEmpty() || behind.first() in MARKS -> before + behind
            else -> "$before $behind"
        }
    }

    /**
     * The first day of what [text] says is to come back, not before [today] or the day it is to begin:
     * "jeden Montag ab dem ersten April". `null` where nothing does.
     */
    fun first(text: String, today: LocalDate = Assistant.today()): LocalDate? =
        of(text)?.next(AssistantDates.day(without(text), today)?.takeIf { it > today } ?: today)

    private class Found(val repeat: AssistantRepeat, val range: IntRange)

    private fun found(text: String): Found? {
        val words = WORD.findAll(text).map { Word(AssistantDates.normalize(it.value), it.range) }.toList()
        val (repeat, said) = words.indices.firstNotNullOfOrNull { Reading(words).at(it) } ?: return null
        // "Dreimal täglich".
        if (listOf(said.first - 1, said.last + 1).any { words.getOrNull(it)?.plain in SEVERAL_TIMES }) return null
        val range = words[said.first].range.first..words[said.last].range.last
        return Found(repeat.copy(said = text.substring(range)), range)
    }

    private class Word(val plain: String, val range: IntRange)

    /** One sentence, read from left to right. What is read moves [end] behind it. */
    private class Reading(val words: List<Word>) {

        private var start = 0
        private var end = 0

        private fun word(at: Int) = words.getOrNull(at)?.plain.orEmpty()
        private fun isOneOf(set: Set<String>, at: Int = end) = word(at) in set

        fun at(at: Int): Pair<AssistantRepeat, IntRange>? {
            start = at
            end = at
            val repeat = always() ?: once() ?: adverb() ?: every() ?: plural() ?: return null
            val whole = (if (repeat.unit == ChronoUnit.WEEKS) ofWeek(repeat) else if (repeat.unit == ChronoUnit.MONTHS) ofMonth(repeat) else repeat)
            // "Immer freitags", "on Mondays".
            while (start > 0 && word(start - 1) in (if (whole.weekdays.isEmpty()) ALWAYS else ALWAYS + ON)) start--
            return whole to (start until end)
        }

        /** "Immer am Montag", "jeweils Dienstag und Freitag". */
        private fun always(): AssistantRepeat? {
            if (!isOneOf(ALWAYS)) return null
            var next = end + 1
            if (word(next) in ON) next++
            return weekdays(next)?.let { AssistantRepeat(ChronoUnit.WEEKS, weekdays = it) }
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
            DURING_THE_WEEK.firstOrNull { said -> said.indices.all { word(end + it) == said[it] } }?.let {
                end += it.size
                return AssistantRepeat(ChronoUnit.WEEKS, weekdays = WORKDAYS)
            }
            return adverbs[word(end)]?.also { end++ }
        }

        private fun every(): AssistantRepeat? {
            val languages = EVERY[word(end)] ?: return null
            var next = end + 1
            fun unit(at: Int) = units[word(at)]?.takeIf { (_, language) -> language in languages }?.first
            // "Alle zwei Wochen", "every 3 days", "co dwa tygodnie".
            AssistantNumbers.of(word(next))?.takeIf { it in 1..MOST }?.let { count ->
                unit(next + 1)?.let { end = next + 2; return AssistantRepeat(it, count) }
            }
            if (word(end) == ONLY_COUNTED) return null
            // "Every single day".
            if (word(next) in JUST) next++
            val which = ordinal(next)
            if (which != null) next++
            val isOfMonth = which == LAST || which == 1

            unit(next)?.let { unit ->
                end = next + 1
                return AssistantRepeat(unit, which?.takeIf { it > 0 } ?: 1)
            }
            weekdays(next)?.let { days ->
                val inMonth = ofTheMonth()
                return if (inMonth || isOfMonth) AssistantRepeat(ChronoUnit.MONTHS, weekdays = days, weekOfMonth = which ?: return null)
                else AssistantRepeat(ChronoUnit.WEEKS, which ?: 1, days)
            }
            GROUPS[word(next)]?.let { days ->
                end = next + 1
                return AssistantRepeat(ChronoUnit.WEEKS, which ?: 1, days)
            }
            // "Dzień roboczy", "všední den", "working day".
            if (word(next) in WORKING && unit(next + 1) == ChronoUnit.DAYS || unit(next) == ChronoUnit.DAYS && word(next + 1) in WORKING) {
                end = next + 2
                return AssistantRepeat(ChronoUnit.WEEKS, weekdays = WORKDAYS)
            }
            if (word(next) in DAY_PARTS) {
                end = next + 1
                return AssistantRepeat(ChronoUnit.DAYS, which?.takeIf { it > 0 } ?: 1)
            }
            // "Jeden 15.", "every 15th", "jeden Ersten".
            return dayOfMonth(end + 1)?.let { (day, behind) ->
                end = behind
                ofTheMonth()
                AssistantRepeat(ChronoUnit.MONTHS, dayOfMonth = day)
            }
        }

        /** "Montags und mittwochs", "Mondays", "w poniedziałki", "montags bis freitags". */
        private fun plural(): AssistantRepeat? {
            // "On weekdays", "at weekends".
            GROUPS[word(end)]?.takeIf { word(end).endsWith('s') }?.let { end++; return AssistantRepeat(ChronoUnit.WEEKS, weekdays = it) }
            if (!isPlural(end)) return null
            return weekdays(end)?.let { AssistantRepeat(ChronoUnit.WEEKS, weekdays = it) }
        }

        private fun isPlural(at: Int): Boolean = word(at) in PLURALS && (word(at) !in SLAVIC_PLURALS || at > 0 && word(at - 1) in SLAVIC_IN)

        /** The days that are named from [at] on, one or a list or a span of them; [end] lies behind the last. */
        private fun weekdays(at: Int): Set<DayOfWeek>? {
            val first = day(at) ?: return null
            val days = linkedSetOf(first)
            var next = at + 1
            while (true) {
                val isSpan = word(next) in TO
                val from = next + if (isSpan || word(next) in AND) 1 else 0
                val day = day(from + if (word(from) in ON && day(from + 1) != null) 1 else 0) ?: break
                if (isSpan) generateSequence(days.last()) { it.plus(1) }.take(DayOfWeek.entries.size).takeWhile { it != day }.forEach { days += it }
                days += day
                next = from + (if (word(from) in ON) 2 else 1)
            }
            end = next
            return days
        }

        private fun day(at: Int): DayOfWeek? = PLURALS[word(at)] ?: AssistantPeriods.weekday(word(at).trimEnd('.'))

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

        /** "Jeden Monat am 15.", and "am 15. jedes Monats" with what stands before it. */
        private fun ofMonth(repeat: AssistantRepeat): AssistantRepeat {
            if (repeat.dayOfMonth != null || repeat.weekOfMonth != null) return repeat
            val from = end + (if (word(end) in ON) 1 else 0) + (if (word(end + 1) == THE) 1 else 0)
            val which = ordinal(from)
            if (from > end && which != null) weekdays(from + 1)?.let { return repeat.copy(weekdays = it, weekOfMonth = which) }
            if (from > end) dayOfMonth(from)?.let { (day, behind) ->
                end = behind
                return repeat.copy(dayOfMonth = day)
            }

            val last = start - 1 - (if (word(start - 1) in OF) 1 else 0)
            val behind = end
            for (at in last downTo maxOf(0, last - 1)) {
                val days = if (ordinal(at) != null && day(at + 1) != null && at + 1 == last) weekdays(at + 1) else null
                end = behind
                val day = if (days == null) dayOfMonth(at)?.takeIf { it.second == last + 1 }?.first else null
                if (days == null && day == null) continue
                start = at
                while (start > 0 && (word(start - 1) in ON || word(start - 1) == THE)) start--
                return if (days != null) repeat.copy(weekdays = days, weekOfMonth = ordinal(at)) else repeat.copy(dayOfMonth = day)
            }
            return repeat
        }

        /** The day of a month at [at], written "15." or "15th" or as a word, and the word behind it. */
        private fun dayOfMonth(at: Int): Pair<Int, Int>? {
            val day = DAY_NUMBER.find(word(at))?.groupValues?.get(1)?.toInt() ?: AssistantWordedDays.ordinal(word(at)) ?: return null
            return (day to at + 1).takeIf { day in 1..MOST_DAY }
        }

        /** Takes the "im Monat" of "jeden ersten Montag im Monat"; whether it was there. */
        private fun ofTheMonth(): Boolean {
            val at = (end..end + 2).firstOrNull { units[word(it)]?.first == ChronoUnit.MONTHS } ?: return false
            if ((end until at).any { word(it) !in OF && word(it) !in EVERY && word(it) != THE }) return false
            end = at + 1
            return true
        }

        private fun ordinal(at: Int): Int? = ORDINALS.firstOrNull { (stem, _) -> stem.matches(word(at)) }?.second
    }

    private fun words(list: String) = list.split(' ').toSet()

    private val WORD = Regex("""[\p{L}\p{N}]+(?:[-'’][\p{L}\p{N}]+)*(?:\.(?=\s|$))?""")
    private val MARKS = charArrayOf(',', '.', '!', '?', ';', ':')
    private val DAY_NUMBER = Regex("""^(\d{1,2})(?:\.|st|nd|rd|th)$""")

    private const val MOST = 99
    private const val MOST_DAY = 31
    private const val LAST = -1
    private const val THE = "the"

    /** "Alle Termine" are many and no rule: it takes a number. */
    private const val ONLY_COUNTED = "alle"

    /** What says "every", and in which languages: the Polish "jeden" is a one. */
    private val EVERY: Map<String, String> =
        words("jeden jede jedes jeder jedem alle").associateWith { "de" } + words("every each").associateWith { "en" } +
            words("co kazde kazda kazdego kazdej").associateWith { "pl" } + words("kazdou kazdeho kazdych").associateWith { "cs" } +
            words("kazdy kazde kazda").associateWith { "pl cs" }

    /** What is counted, and the language it is said in. */
    private val units: Map<String, Pair<ChronoUnit, String>> by lazy {
        fun of(language: String, days: String, weeks: String, months: String, years: String) =
            listOf(ChronoUnit.DAYS to days, ChronoUnit.WEEKS to weeks, ChronoUnit.MONTHS to months, ChronoUnit.YEARS to years)
                .flatMap { (unit, forms) -> forms.split(' ').map { it to (unit to language) } }
        (of("de", "tag tage tagen", "woche wochen", "monat monate monaten monats", "jahr jahre jahren jahres") +
            of("en", "day days", "week weeks", "month months", "year years") +
            of("pl", "dzien dni dnia", "tydzien tygodnie tygodni tygodniu tygodnia", "miesiac miesiace miesiecy miesiacu miesiaca", "rok lata lat roku") +
            of("cs", "den dny dni dnu", "tyden tydny tydnu tydne", "mesic mesice mesicu", "rok roky roku let")).toMap()
    }

    /** One word that says it all. */
    private val adverbs: Map<String, AssistantRepeat> by lazy {
        fun of(unit: ChronoUnit, every: Int, words: String) = words.split(' ').map { it to AssistantRepeat(unit, every) }
        (of(ChronoUnit.DAYS, 1, "taeglich tagtaeglich alltaeglich daily nightly codziennie codzien denne") +
            of(ChronoUnit.WEEKS, 1, "woechentlich allwoechentlich weekly cotygodniowo tydne") +
            of(ChronoUnit.WEEKS, 2, "zweiwoechentlich vierzehntaegig vierzehntaeglich 14-taegig biweekly fortnightly") +
            of(ChronoUnit.MONTHS, 1, "monatlich allmonatlich monthly miesiecznie mesicne") +
            of(ChronoUnit.MONTHS, 3, "vierteljaehrlich quartalsweise quarterly kwartalnie ctvrtletne") +
            of(ChronoUnit.MONTHS, 6, "halbjaehrlich polrocznie pololetne") +
            of(ChronoUnit.YEARS, 1, "jaehrlich alljaehrlich yearly annually rocznie corocznie rocne kazdorocne") +
            words("werktags wochentags").map { it to AssistantRepeat(ChronoUnit.WEEKS, weekdays = WORKDAYS) }).toMap()
    }

    private val WORKDAYS = DayOfWeek.entries.filter { it < DayOfWeek.SATURDAY }.toSet()
    private val DURING_THE_WEEK = listOf("unter der woche", "during the week", "w dni robocze", "ve vsedni dny", "w tygodniu").map { it.split(' ') }
    private val WEEKEND = setOf(DayOfWeek.SATURDAY, DayOfWeek.SUNDAY)
    private val GROUPS: Map<String, Set<DayOfWeek>> =
        words("werktag wochentag weekday weekdays workday workdays").associateWith { WORKDAYS } + words("wochenende weekend weekends vikend").associateWith { WEEKEND }
    private val WORKING = words("working business roboczy powszedni vsedni pracovni")

    /** The days said as days that come back: "montags", "Mondays". And several of them at once. */
    private val PLURALS: Map<String, DayOfWeek> = listOf(
        "montags mondays poniedzialki pondelky", "dienstags tuesdays wtorki uterky", "mittwochs wednesdays srody stredy",
        "donnerstags thursdays czwartki ctvrtky", "freitags fridays piatki patky", "samstags sonnabends saturdays soboty",
        "sonntags sundays niedziele nedele"
    ).flatMapIndexed { at, forms -> forms.split(' ').map { it to DayOfWeek.of(at + 1) } }.toMap()

    /** Those of them that mean one day as well, unless something stands before them. */
    private val SLAVIC_PLURALS = words(
        "poniedzialki wtorki srody czwartki piatki soboty niedziele pondelky uterky stredy ctvrtky patky nedele"
    )
    private val SLAVIC_IN = words("w we")
    private val DAY_PARTS = words(
        "morgen vormittag mittag nachmittag abend nacht morning noon afternoon evening night ranek ranka rano wieczor wieczora vecer noc"
    )

    private val ALWAYS = words("immer jeweils stets always zawsze vzdy")
    private val ON = words("am an on at w we v ve")
    private val AND = words("und and i a oraz sowie")
    private val TO = words("bis to through till until do az")
    private val OF = words("im in des eines of w v ve")
    private val JUST = words("single einzelnen einzelne")
    private val ONCE = words("einmal once raz jednou")
    private val PER = words("pro die im am per a in w na za do")
    private val SEVERAL_TIMES = words("zweimal dreimal viermal mehrmals twice times razy dvakrat trikrat ctyrikrat")

    /** Which one, by its beginning; with "every" the second is every other one. */
    private val ORDINALS: List<Pair<Regex, Int>> = listOf(
        "erste[nrs]?|1\\.|1st|first|pierwsz\\w+|prvni" to 1, "zweite[nrs]?|andere[nrs]?|2\\.|2nd|second|other|drug\\w+|druh\\w+" to 2,
        "dritte[nrs]?|3\\.|3rd|third|trzeci\\w*|treti" to 3, "vierte[nrs]?|4\\.|4th|fourth|czwart[yae]\\w*|ctvrt[yae]\\w*" to 4,
        "fuenfte[nrs]?|5\\.|5th|fifth" to 5, "letzte[nrs]?|last|ostatni\\w*|posledni" to LAST
    ).map { (stem, which) -> Regex(stem) to which }
}
