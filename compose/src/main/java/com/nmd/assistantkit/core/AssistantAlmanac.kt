package com.nmd.assistantkit.core

import com.nmd.assistantkit.core.AssistantAlmanacWords.Role
import com.nmd.assistantkit.core.AssistantFacts.Fact
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import java.time.Period
import java.time.Year
import java.time.temporal.ChronoUnit
import java.time.temporal.IsoFields
import java.time.temporal.TemporalAdjusters

/**
 * What a calendar and a clock on the wall can be asked beyond the date and the time: in which week Easter is, how long
 * ago New Year was, how many days February has, what time it will be in an hour and a half, how old somebody is who was
 * born in 1984, when the clocks change.
 *
 * **How it reads.** Every day, week, month, hour and length of time that is named is put in the place of its words
 * ([Reader]). What is left are little words and those that say what is asked for ([AssistantAlmanacWords]): how much,
 * which date, since, until. How these go together is the same in every language, and is written once ([Question]).
 *
 * **Nothing is taken away from the app.** The words of the question have to be known here: "Wie lange ist mein Termin
 * am Freitag" has one too many. A single one may be left over where the app has no use for it either: "Wie viele Stunden
 * **Schlaf** sind das von 23 bis 7 Uhr?" Only what somebody tells before asking may be anything: "We are getting married
 * on the 12th of September, how many weeks is that?"
 */
internal object AssistantAlmanac {

    /**
     * What [query] asks of the calendar or the clock - or `null` where it asks for anything else.
     *
     * @param isOfTheApp whether the app has a word of its own in what it can do.
     */
    fun of(query: String, language: String, today: LocalDate, isOfTheApp: (String) -> Boolean = { true }): Fact? {
        val words = AssistantAlmanacWords.of(language) ?: return null
        val folded = words.plain(AssistantPeriods.fold(query))
        if (!mayAsk(folded, words)) return null
        val said = Reader(folded, words, today).said()

        for (most in 0..LEFT_OVER) {
            fun isRead(part: List<Token>) = part.filterNot { it.isKnown }.let { left -> left.size <= most && left.none { isOfTheApp(it.word) } }
            if (isRead(said) && (most == 0 || said.any { it.isQuestion })) Question(said, today).answer()?.let { return it }

            // First what it is about, and then the question.
            said.indices.filter { said[it].isBreak }.forEach { at ->
                val told = said.take(at)
                val asked = said.drop(at + 1)
                if (isRead(asked) && asked.any { it.asks } && asked.any { it.isQuestion } && told.any { it.thing != null }) {
                    Question(told.map { it.told() } + asked, today, asked).answer()?.let { return it }
                }
                // "What time is it when I arrive in two hours?"
                if (isRead(told) && told.any { it.asks } && told.any { it.isQuestion } && asked.firstOrNull()?.roles?.contains(Role.IF) == true) {
                    Question(told + asked.map { it.told() }, today, told).answer()?.let { return it }
                }
            }
        }
        return null
    }

    /** Whether it may be such a question at all. Asked first: most sentences are none, and there is much to look for. */
    private fun mayAsk(folded: String, words: AssistantAlmanacWords.Words): Boolean =
        WORD.findAll(folded).any { word -> words.isCounted(word.value) || words.roles(word.value)?.any { it in ASKING || it == Role.BORN } == true } || LENGTH_OF_A_MONTH.containsMatchIn(folded)

    // --- What is named ---

    private sealed interface Thing

    /**
     * @property inYear the same day in any year, where it comes every year and none was said.
     * @property isWeekday whether only its name was said: "Sonntag" is the last one or the coming one.
     */
    private class Day(val date: LocalDate, val inYear: ((Int) -> LocalDate?)? = null, val isWeekday: Boolean = false, val isToday: Boolean = false) : Thing

    private class Month(val number: Int, val year: Int? = null) : Thing

    /** @property isNamed whether it was said which, and not "nächstes Jahr". */
    private class AYear(val number: Int, val isNamed: Boolean = true) : Thing
    private class Week(val monday: LocalDate) : Thing
    private class NumberedWeek(val number: Int) : Thing

    /**
     * @property isEither whether it may be before noon or after it: "bis vier".
     * @property isLong whether it is said the way a clock with 24 hours shows it. Then the one beside it is as well: "von 8 bis 16 Uhr".
     */
    private class Hour(val time: LocalTime, val isEither: Boolean, val isLong: Boolean = false) : Thing {

        /** The same with the [part] of the day that is named beside it. */
        fun on(part: String): Hour = when {
            LATE.matches(part) && time.hour < HALF_DAY || NIGHT.matches(part) && time.hour in BEDTIME -> Hour(time.plusHours(HALF_DAY.toLong()), isEither = false)
            !LATE.matches(part) && time.hour == HALF_DAY -> Hour(time.minusHours(HALF_DAY.toLong()), isEither = false)
            else -> Hour(time, isEither = false)
        }
    }
    private class Length(val period: Period) : Thing
    private class Minutes(val count: Int) : Thing

    /** "30 oder 31", and the twenty-ninth of February without a year. */
    private data object Choice : Thing
    private data object LeapDay : Thing
    private class Number(val value: Int) : Thing

    /**
     * One word, or what stands in the place of some.
     *
     * @property roles what the word says of a question; `null` for a word nobody knows here.
     */
    private class Token(val word: String, val roles: Set<Role>?, val thing: Thing? = null, val unit: ChronoUnit? = null) {
        val isKnown get() = roles != null
        val isBreak get() = thing == null && (word.none(Char::isLetterOrDigit) || roles?.contains(Role.AND) == true)
        val asks get() = unit != null || roles.orEmpty().any(ASKING::contains)

        /** "Das kommt mir **viel** vor" is said, "**wie** viel ist das" is asked. */
        val isQuestion get() = roles.orEmpty().let { Role.QUERY in it || Role.WHAT in it || Role.WHEN in it }

        /** What it still says where it is only told, not asked: "**Seit** dem 3. Februar gehe ich joggen, wie viele Wochen macht das?" */
        fun told() = Token(word, roles.orEmpty().filter { it in KEPT }.toSet(), thing)
    }

    private val ASKING = setOf(
        Role.HOW, Role.LONG, Role.WHEN, Role.DATE, Role.THE_DATE, Role.TIME, Role.WEEK, Role.AGE, Role.LEAP, Role.CHANGE, Role.CLOCK, Role.SUMMER, Role.WINTER, Role.LOST, Role.GAINED, Role.PLUS
    )

    /** So many words of a question may be known to nobody. */
    private const val LEFT_OVER = 1
    private val KEPT = setOf(Role.SINCE, Role.AGO, Role.BORN, Role.OVER, Role.BEGIN, Role.END, Role.IF)

    // --- The reading ---

    private class Reader(folded: String, private val words: AssistantAlmanacWords.Words, private val today: LocalDate) {

        private val things = mutableListOf<Thing>()
        private var line = folded

        /** Puts what [shape] finds in the place of its words. */
        private fun take(shape: Regex, read: (MatchResult) -> Thing?) {
            line = shape.replace(line) { match -> read(match)?.let(::sign) ?: match.value }
        }
        private fun sign(thing: Thing): String = " ${FIRST_SIGN + things.apply { add(thing) }.lastIndex} "
        private fun thing(sign: String): Thing = things[sign[0] - FIRST_SIGN]

        fun said(): List<Token> {
            // "6 am" is said to be the morning, and no clock that is written says that.
            if (words.language == "en") take(AM_PM) { match ->
                val (said, minute, half) = match.destructured
                val hour = said.toIntOrNull() ?: AssistantNumbers.of(said) ?: return@take null
                if (hour in 1..HALF_DAY) Hour(LocalTime.of(hour % HALF_DAY + if (half == "p") HALF_DAY else 0, minute.toIntOrNull() ?: 0), isEither = false) else null
            }
            line = " " + figures(AssistantTimes.clocked(line.replace(WITH_AN_H, "$1:$2 ").replace(HOURS_WITH_AN_H, "$1:00 ")).replace(APOSTROPHE, " "), words.language) + " "
            take(CHOICE) { Choice }
            take(LEAP_DAY) { match -> LeapDay.takeIf { match.groupValues.drop(1).firstOrNull { it.isNotEmpty() }?.let { Year.isLeap(it.toLong()) } != true } }
            take(NAMED_DAY) { match -> named(match.value) }
            line = AssistantWordedDays.written(line, today)
            minutes()
            lengths()
            dates()
            // "Freitag, der 13. März" is one day - and "Freitag, der 13." the next that is both.
            line = line.replace(WEEKDAY_AND_DATE) { match -> if (thing(match.groupValues[1]) is Day) " ${match.groupValues[1]} " else match.value }
            take(WEEKDAY_THE) { match -> weekdayThe(match.groupValues[1], match.groupValues[2]) }
            things.filterIsInstance<Day>().singleOrNull()?.let { day -> take(DAY_ALONE) { match -> sameMonth(day, match.groupValues[1].toInt(), isBehind = line.indexOfFirst { it in SIGNS } < match.range.first) } }
            hours()
            take(WEEK_NUMBER) { match -> match.groupValues.drop(1).firstNotNullOfOrNull(::number)?.takeIf { it in 1..MOST_WEEKS }?.let(::NumberedWeek) }
            take(WEEK_ORDINAL) { match -> (ordinal(match.groupValues[1] + " " + match.groupValues[2]) ?: ordinal(match.groupValues[2]))?.let(::NumberedWeek) }
            take(YEAR_OF_BIRTH) { match -> yearOf(match.value)?.let { AYear(it) } }
            take(YEAR) { match -> AYear(match.value.toInt()) }
            return tokens()
        }

        /** "Jahrgang 68", "rocznik siedemdziesiąty szósty". */
        private fun yearOf(short: String): Int? = (short.toIntOrNull() ?: AssistantAlmanacWords.ordinal(short) ?: AssistantAlmanacWords.ordinal(short.substringBefore(' ')))
            ?.takeIf { it in 1 until CENTURY }?.let { it + if (it > today.year % CENTURY) LAST_CENTURY else THIS_CENTURY }

        /** "Am 17. Juli hin und am 24. zurück": the month is said once. */
        private fun sameMonth(day: Day, number: Int, isBehind: Boolean): Day? =
            generateSequence(day.date) { if (isBehind) it.plusDays(1) else it.minusDays(1) }.take(LONGEST_MONTH + 1).firstOrNull { it.dayOfMonth == number }?.let { Day(it) }

        private fun number(said: String): Int? = said.toIntOrNull() ?: AssistantNumbers.of(said)

        /** "Freitag der 13." is the next that is both. */
        private fun weekdayThe(weekday: String, day: String): Day? {
            val name = AssistantPeriods.weekday(weekday) ?: return null
            val number = day.toIntOrNull() ?: AssistantWordedDays.ordinal(day) ?: return null
            return generateSequence(today) { it.plusDays(1) }.take(LONGEST_SEARCH).firstOrNull { it.dayOfWeek == name && it.dayOfMonth == number }?.let(::Day)
        }

        private fun named(name: String): Day? = AssistantNamedDays.day(name, today)?.let { Day(it, inYear = { year -> AssistantNamedDays.day(name, year) }) }

        private fun minutes() {
            AssistantDurations.spans(line).sortedByDescending { it.first.first }.forEach { (range, count) -> line = line.replaceRange(range, sign(Minutes(count))) }
            take(AN_HOUR) { match -> Minutes(HOUR + if (match.groupValues[1].isEmpty()) 0 else if (match.groupValues[1].startsWith("p")) HOUR / 2 else HOUR / 4) }
            // "Eine Stunde und zehn Minuten".
            join { first, second -> if (first is Minutes && second is Minutes) Minutes(first.count + second.count) else null }
        }

        private fun lengths() {
            take(HALF_YEAR) { Length(Period.ofMonths(MONTHS / 2)) }
            take(AND_A_HALF) { match -> (match.groupValues[1].ifEmpty { "1" }.let(::number) ?: 1).let { Length(Period.ofMonths(it * MONTHS + MONTHS / 2)) } }
            take(FORTNIGHT) { Length(Period.ofWeeks(2)) }
            take(COUNTED) { match ->
                val (said, unit) = match.destructured
                val count = said.toIntOrNull() ?: AssistantPeriods.count(said) ?: number(said) ?: return@take null
                // "Der 53. Tydzień" is one week, and has its number.
                if (count != 1 && unit in SINGULAR) null else Length(period(count, unit))
            }
            take(ONE_UNIT) { match -> Length(period(1, match.value.trim())) }
            join { first, second -> if (first is Length && second is Length) Length(first.period.plus(second.period)) else null }
        }

        private fun period(count: Int, unit: String): Period = when (AssistantAlmanacWords.unit(unit)) {
            ChronoUnit.WEEKS -> Period.ofWeeks(count)
            ChronoUnit.MONTHS -> Period.ofMonths(count)
            ChronoUnit.YEARS -> Period.ofYears(count)
            else -> Period.ofDays(count)
        }

        /** Two of what was found side by side are one. */
        private fun join(both: (Thing, Thing) -> Thing?) = take(SIDE_BY_SIDE) { match -> both(thing(match.groupValues[1]), thing(match.groupValues[2])) }

        private fun dates() {
            take(ISO) { match -> date(match.groupValues[3], match.groupValues[2], match.groupValues[1]) }
            take(DOTTED) { match -> date(match.groupValues[1], match.groupValues[2], match.groupValues[3]) }
            take(SLASHED) { match -> match.destructured.let { (first, second, year) -> if ((second.toIntOrNull() ?: 0) > MONTHS) date(second, first, year) else date(first, second, year) } }
            take(DAY_AND_MONTH) { match -> month(match.groupValues[2])?.let { date(match.groupValues[1], it.toString(), match.groupValues[3]) } }
            take(MONTH_AND_DAY) { match -> month(match.groupValues[1])?.let { date(match.groupValues[2], it.toString(), match.groupValues[3]) } }
        }

        private fun month(name: String): Int? = AssistantPeriods.monthOf(name) ?: AssistantPeriods.monthInShort(name)

        private fun date(day: String, month: String, year: String): Day? {
            fun of(year: Int) = runCatching { LocalDate.of(year, month.toInt(), day.toInt()) }.getOrNull()
            val written = year.toIntOrNull() ?: return (of(today.year) ?: of(LEAP))?.let { Day(it, ::of) }
            return of(if (written >= CENTURY) written else written + if (written > today.year % CENTURY + FAR_AHEAD) LAST_CENTURY else THIS_CENTURY)?.let(::Day)
        }

        private fun hours() {
            line = line.replace(TWO_HOURS, " $1:00 - $2:00 ")
            take(CLOCK) { match -> hour(match.groupValues[1], match.groupValues[2]) }
            take(OCLOCK) { match -> hour(match.groupValues[1]) }
            // "Osm večer", "od szóstej do czternastej", "nine to five".
            take(HOUR_ON_A_PART) { match -> hour(match.groupValues[1]) }
            line = line.replace(HOUR_TO_HOUR) { match -> listOf(match.groupValues[1], match.groupValues[2]).map { hour(it) }.let { if (null in it) match.value else it.joinToString(" - ") { hour -> sign(hour!!) } } }
            // "Na ten dlouhý přelet": what is ten in one language is a little word in another.
            take(HOUR_BEHIND_LEAD) { match -> match.groupValues[1].takeIf { words.roles(it) == null }?.let { hour(it) } }
            take(HOUR_AT_THE_END) { match -> hour(match.groupValues[1]) }
            // "Twelve thirty", "piętnasta trzydzieści".
            line = line.replace(MINUTES_BEHIND) { match ->
                val (sign, said) = match.destructured
                val hour = thing(sign) as? Hour
                val minute = number(said)?.takeIf { it in FEWEST_SPOKEN until HOUR }
                if (hour == null || hour.time.minute != 0 || minute == null) match.value else sign(Hour(hour.time.plusMinutes(minute.toLong()), hour.isEither, hour.isLong))
            }
            line = line.replace(PART_BEHIND) { match ->
                val (sign, day, part) = match.destructured
                (thing(sign) as? Hour)?.let { sign(it.on(part)) + day } ?: match.value
            }
            take(PART_BEFORE) { match -> (thing(match.groupValues[2]) as? Hour)?.on(match.groupValues[1]) }
            take(NOON) { Hour(LocalTime.NOON, isEither = false) }
            take(MIDNIGHT) { Hour(LocalTime.MIDNIGHT, isEither = false) }
        }

        private fun hour(said: String, minute: String = ""): Hour? {
            val hour = (said.toIntOrNull() ?: AssistantTimes.hourNamed(said))?.takeIf { it <= DAY } ?: return null
            val time = runCatching { LocalTime.of(hour % DAY, minute.toIntOrNull() ?: 0) }.getOrNull() ?: return null
            val isLong = said.startsWith('0') || hour !in 1..HALF_DAY
            return Hour(time, isEither = !isLong, isLong)
        }

        private fun ordinal(said: String): Int? = AssistantAlmanacWords.ordinal(said)?.takeIf { it in 1..MOST_WEEKS }

        /** What is left, word by word - and the days and months that are one. */
        private fun tokens(): List<Token> {
            val found = TOKEN.findAll(line).map { it.value }.toList()
            var isTaken = false
            return found.mapIndexedNotNull { at, word ->
                if (isTaken) return@mapIndexedNotNull null.also { isTaken = false }
                if (word[0] in SIGNS) return@mapIndexedNotNull Token(word, emptySet(), things[word[0] - FIRST_SIGN])
                if (!word[0].isLetterOrDigit()) return@mapIndexedNotNull Token(word, emptySet())
                word.toIntOrNull()?.let { return@mapIndexedNotNull Token(word, emptySet(), Number(it)) }
                val before = found.getOrNull(at - 1)
                val (next, behind) = found.getOrNull(at + 1) to found.getOrNull(at + 2)
                val shift = words.shift(before) ?: if (words.isAfterNext(next, behind)) 2 else if (words.isBeforeLast(next, behind)) -2 else null
                val thing = calendar(word, shift, before)
                if (thing != null && shift != null && words.shift(before) == null) isTaken = true
                when {
                    thing != null -> Token(word, words.roles(word).orEmpty().filter { it == Role.DATE || it == Role.WEEK && thing is Day }.toSet(), thing)
                    else -> words.roles(word)?.let { Token(word, it, unit = words.unit(word, found.take(at))) }
                        ?: (if (word in DAYS_WORDS) null else dayCalled(word, before))?.let { Token(word, emptySet(), it) }
                        ?: Token(word, null)
                }
            }
        }

        /** "Nächste Woche", "this month", "w przyszłym roku", "letos". */
        private fun calendar(word: String, shift: Int?, before: String?): Thing? {
            words.yearOf(word)?.let { return AYear(today.year + it, isNamed = false) }
            AssistantPeriods.monthOf(word)?.takeIf { word != "may" || before in MAY_LEADS || before == null }?.let { return Month(it) }
            if (shift == null) return null
            val monday = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
            return when (AssistantAlmanacWords.whole(word)) {
                ChronoUnit.WEEKS -> Week(monday.plusWeeks(shift.toLong()))
                ChronoUnit.MONTHS -> today.withDayOfMonth(1).plusMonths(shift.toLong()).let { Month(it.monthValue, it.year) }
                ChronoUnit.YEARS -> AYear(today.year + shift, isNamed = false)
                else -> null
            }
        }

        private fun dayCalled(word: String, before: String?): Day? {
            val weekday = AssistantPeriods.weekday(word)
            val lead = before?.takeIf { weekday != null && words.shift(it) != null }
            if (weekday != null && (words.shift(lead) ?: 0) < 0) return Day(today.with(TemporalAdjusters.previous(weekday)))
            val day = AssistantPeriods.writtenDays(listOfNotNull(lead, word).joinToString(" "), today).singleOrNull()?.date ?: return null
            return Day(day, isWeekday = weekday != null && lead == null, isToday = weekday == null && day == today)
        }
    }

    // --- What is asked ---

    /**
     * @param said everything that is known of the sentence.
     * @param asked the part of it that asks, where the rest was told before.
     */
    private class Question(said: List<Token>, private val today: LocalDate, private val asked: List<Token> = said) {

        private val roles = said.flatMap { it.roles.orEmpty() }.toSet()
        private val units = said.mapNotNull { it.unit }.toSet()
        private val isAboutMe = asked.any { it.roles?.contains(Role.ME) == true }
        private val things = said.mapNotNull { it.thing }
        private val now = things.filterIsInstance<Day>().filter { it.isToday }
        private val days = things.filterIsInstance<Day>().filterNot { it.isToday }
        private val months = things.filterIsInstance<Month>()
        private val namedYears = things.filterIsInstance<AYear>()
        private val years = namedYears.map { it.number }
        private val weeks = things.filterIsInstance<Week>()
        private val numberedWeeks = things.filterIsInstance<NumberedWeek>()
        private val lengths = things.filterIsInstance<Length>().map { it.period }
        private val minutes = things.filterIsInstance<Minutes>().map { it.count }

        /** "Kolik hodin do dvaceti?": where hours are counted, a number alone is one of them. */
        private val hours = things.filterIsInstance<Hour>().ifEmpty {
            things.filterIsInstance<Number>().takeIf { things.size == 1 && units.any { unit -> unit < ChronoUnit.HALF_DAYS } }.orEmpty().filter { it.value in 1..DAY }
                .map { Hour(LocalTime.of(it.value % DAY, 0), isEither = it.value <= HALF_DAY, isLong = it.value > HALF_DAY) }
        }
        private val season = said.lastOrNull { it.roles.orEmpty().any { role -> role == Role.SUMMER || role == Role.WINTER } }?.roles

        private fun has(vararg any: Role): Boolean = any.any(roles::contains)

        /** Whether every word of the question is known. One that is not may well say what it is about, where little else does. */
        private val isComplete = asked.all { it.isKnown }
        private fun isAskedOf(thing: (Thing) -> Boolean): Boolean = asked.any { it.thing?.let(thing) == true }

        /**
         * Whether it is asked how long something is. "Ile jeszcze do świąt?" leaves out what is counted - and "How many
         * miles did I run from Monday to Sunday?" counts something else.
         */
        private val isAmount = units.isNotEmpty() || has(Role.LONG) || has(Role.HOW) && has(Role.UNTIL, Role.LEFT, Role.SINCE) && isComplete

        /** "Ile dni dzieli nas od wakacji?" is how long it is until then, though "od" is since. */
        private val isOver = has(Role.OVER, Role.AGO) || has(Role.SINCE) && !has(Role.BETWEEN)

        fun answer(): Fact? = if (has(Role.PART)) null
        else change() ?: leapYear() ?: age() ?: week() ?: arrival() ?: timeIn() ?: span() ?: untilTime() ?: length() ?: dayIn() ?: between() ?: distance() ?: day()

        /** "Wann stellen wir auf Sommerzeit um?", "In welcher Nacht fehlt uns eine Stunde?" */
        private fun change(): Fact? {
            if (minutes.any { it != HOUR } || hours.isNotEmpty()) return null
            val isAnHour = minutes.isNotEmpty() || has(Role.AN_HOUR)
            if (things.any { it is Number || it is Day }) return null
            val isAsked = isComplete && (has(Role.CHANGE) && has(Role.CLOCK, Role.OF_TIME) || season != null && has(Role.CLOCK, Role.OF_TIME, Role.CHANGE) ||
                has(Role.CLOCK) && (has(Role.WHEN, Role.WHAT) && has(Role.FORWARD, Role.BACK) || has(Role.FORWARD) && has(Role.BACK))) ||
                has(Role.LOST, Role.GAINED) && isAnHour && has(Role.WHEN, Role.DATE, Role.CLOCK, Role.CHANGE, Role.SPRING, Role.AUTUMN)
            if (!isAsked) return null
            val isEnd = has(Role.END) || has(Role.UNTIL) && has(Role.WHEN)
            val month = months.singleOrNull()?.number
            val toSummer = when {
                season != null -> (Role.SUMMER in season) != isEnd
                has(Role.AUTUMN) || month in AUTUMN -> false
                has(Role.SPRING) || month in SPRING -> true
                has(Role.LOST) != has(Role.GAINED) -> has(Role.LOST)
                has(Role.FORWARD) != has(Role.BACK) -> has(Role.FORWARD)
                else -> null
            }
            return Fact.ClockChange(toSummer, years.singleOrNull(), isOver = has(Role.OVER))
        }

        private fun leapYear(): Fact? {
            val isDay = LeapDay in things || months.singleOrNull()?.number == 2 && lengths.singleOrNull() == Period.ofDays(LEAP_DAYS) && has(Role.WHEN, Role.NEXT)
            if (!has(Role.LEAP) && !(isDay && !isAboutMe && !has(Role.BORN) && has(Role.HAVE, Role.WHEN, Role.NEXT))) return null
            // How many there were since somebody was born is another question.
            if (!isComplete || has(Role.HOW) && units.isEmpty()) return null
            fun next() = generateSequence(today.year) { it + 1 }.first { Year.isLeap(it.toLong()) && (it > today.year || today <= LocalDate.of(it, 2, LEAP_DAYS)) }
            // "Kiedy następny rok przestępny?": what is next there is not the year.
            val year = namedYears.lastOrNull { it.isNamed || !has(Role.WHEN) }?.number
            return when {
                year != null -> if (isDay && Year.isLeap(year.toLong()) && has(Role.WHEN)) leapDay(year) else Fact.LeapYear(year, Year.isLeap(year.toLong()), next(), isAskedFor = false)
                has(Role.LEAP) && ChronoUnit.DAYS in units -> Fact.HowLong(next(), null, Year.of(next()).length(), ChronoUnit.DAYS)
                // Whoever waits for the 29th of February wants to know the day.
                isDay -> leapDay(next())
                has(Role.WHEN, Role.NEXT, Role.DATE) || ChronoUnit.YEARS in units -> Fact.LeapYear(next(), true, next(), isAskedFor = true)
                else -> Fact.LeapYear(today.year, Year.isLeap(today.year.toLong()), next(), isAskedFor = false)
            }
        }

        private fun leapDay(year: Int) = LocalDate.of(year, 2, LEAP_DAYS).let { Fact.Day(it, isToday = it == today) }

        private fun age(): Fact? {
            val isAsked = has(Role.AGE) || ChronoUnit.YEARS in units && !has(Role.UNTIL, Role.SINCE, Role.LEFT, Role.AGO) || has(Role.BORN) && (has(Role.HOW, Role.LONG) || lengths.any { it.years > 0 } || things.any { it is Number })
            if (!isAsked) return null
            val dates = days.filter { it.inYear == null && !it.isWeekday }.map { it.date }
            val born = dates.minOrNull()
            // "Wie alt wird Oma nächstes Jahr?" does not say since when.
            val year = born?.year ?: years.minOrNull()?.takeIf { has(Role.BORN) || it < today.year } ?: return null
            // "How old will I be in 2040?"
            val then = (dates.map { it.year } + years).maxOrNull()?.takeIf { it > year }
            if (year > (then ?: today.year) || (born ?: today) > today) return null
            return Fact.Age(born, year, then)
        }

        /** In which week a day is, and from when to when a week goes. */
        private fun week(): Fact? {
            val numbered = numberedWeeks.firstOrNull()
            val day = days.singleOrNull()
            // "Welches Datum hat der Freitag in KW 30?"
            if (numbered != null && day?.isWeekday == true && has(Role.DATE, Role.WHEN, Role.WHAT)) {
                return Fact.Day(monday(numbered.number).plusDays(day.date.dayOfWeek.value - 1L), isToday = false)
            }
            return when {
                day != null && (has(Role.WEEK) || numbered != null) && !isAmount -> weekOf(meant(day))
                has(Role.WEEK) && lengths.size == 1 && !isAmount -> weekOf(moved(today, lengths[0]))
                numbered != null -> if (has(Role.WHEN, Role.DATE, Role.BEGIN, Role.END) || ChronoUnit.DAYS in units) Fact.Week(numbered.number, monday(numbered.number)) else null
                weeks.size == 1 && !isAboutMe && isComplete && (has(Role.WEEK, Role.NUMBER) || has(Role.WHAT, Role.WHEN, Role.QUERY) && (has(Role.WHEN, Role.DATE, Role.BEGIN, Role.END) || ChronoUnit.DAYS in units) && !has(Role.UNTIL, Role.LEFT) || has(Role.THE_DATE)) ->
                    weekOf(weeks[0].monday)
                has(Role.WEEK) && has(Role.EVEN) && things.isEmpty() -> weekOf(today)
                else -> null
            }
        }

        private fun weekOf(day: LocalDate) = Fact.Week(day.get(IsoFields.WEEK_OF_WEEK_BASED_YEAR), day.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)))

        private fun monday(week: Int): LocalDate =
            LocalDate.of(years.firstOrNull() ?: today.year, 1, FIRST_WEEK_HAS).with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)).plusWeeks(week - 1L)

        /** "Der Film geht um 20:15 los und dauert zwei Stunden, wann ist er zu Ende?" - and the other way round, when to leave. */
        private fun arrival(): Fact? {
            val count = minutes.singleOrNull() ?: return null
            val isTold = asked.none { it.thing is Minutes || it.thing is Hour }
            if (!isTold || isAmount || days.isNotEmpty() || hours.size > 1 || !has(Role.WHEN, Role.TIME)) return null
            val isBack = asked.any { it.roles?.contains(Role.LEAVE) == true }
            if (!isBack && asked.none { it.roles.orEmpty().any { role -> role == Role.THERE || role == Role.END } }) return null
            val start = hours.singleOrNull()?.time
            // When to leave can only be said of the time one has to be there.
            if (start == null && isBack) return null
            return Fact.TimeIn(if (isBack) -count else count, start)
        }

        /** "Wie spät ist es in anderthalb Stunden?" */
        private fun timeIn(): Fact? {
            val count = minutes.singleOrNull() ?: return null
            if (!isComplete || hours.isNotEmpty() || days.isNotEmpty() || ChronoUnit.MINUTES in units) return null
            // "Kolik bude za hodinu?" leaves the hours out.
            val isTime = has(Role.TIME) || has(Role.HOW_LATE) && has(Role.HAVE, Role.OVER) && !isAmount
            // "Der Kuchen braucht noch 50 Minuten, wie spät ist es dann?"
            val isAsked = if (isAskedOf { it is Minutes }) isTime || has(Role.PLUS) else isTime && has(Role.THAT, Role.IF)
            if (!isAsked) return null
            return Fact.TimeIn(if (has(Role.AGO)) -count else count)
        }

        /** The shorter of what it may be: from nine to five are eight hours, and from eleven in the evening to seven as well. */
        private fun span(): Fact? {
            if (hours.size != 2 || !isAmount && !(has(Role.HOW) && isComplete) || isAboutMe && isAskedOf { it is Hour }) return null
            val (first, second) = hours
            fun either(hour: Hour, other: Hour) = if (hour.isEither && !other.isLong) listOf(hour.time, hour.time.plusHours(HALF_DAY.toLong())) else listOf(hour.time)
            val (from, to) = either(first, second).flatMap { from -> either(second, first).map { from to it } }.minBy { (from, to) -> Fact.FromTo(from, to, false).minutes }
            return Fact.FromTo(from, to, inMinutes = units.singleOrNull() == ChronoUnit.MINUTES)
        }

        private fun untilTime(): Fact? {
            val isInHours = ChronoUnit.HOURS in units || ChronoUnit.MINUTES in units
            val inMinutes = units.singleOrNull() == ChronoUnit.MINUTES
            val day = days.singleOrNull()?.let { meant(it) }
            val hour = hours.singleOrNull()
            return when {
                hour != null -> if (isAmount && has(Role.UNTIL, Role.LEFT, Role.AHEAD, Role.THAT, Role.BETWEEN) && (!has(Role.SINCE) || has(Role.BETWEEN))) Fact.UntilTime(day, hour.time, hour.isEither, inMinutes) else null
                hours.isNotEmpty() || !isInHours || !has(Role.UNTIL, Role.LEFT, Role.AHEAD) || minutes.isNotEmpty() || lengths.isNotEmpty() -> null
                // "Wie viele Stunden hat der Tag noch?"
                day == null -> if (now.isNotEmpty() || has(Role.END) && has(Role.DATE)) Fact.UntilTime(null, LocalTime.MIDNIGHT, false, inMinutes) else null
                else -> Fact.UntilTime(day, LocalTime.MIDNIGHT, false, inMinutes).takeIf { day > today }
            }
        }

        /** How many days a month has, and how many weeks a year. */
        private fun length(): Fact? {
            if (days.isNotEmpty() || hours.isNotEmpty() || minutes.isNotEmpty() || has(Role.SINCE, Role.AGO) || isAboutMe || !isComplete) return null
            val month = months.singleOrNull()
            val year = month?.year ?: years.singleOrNull() ?: today.year
            if (month == null && years.size != 1) return null
            val isWeeks = ChronoUnit.WEEKS in units || lengths.singleOrNull()?.days?.let { it / WEEK in LONGEST_YEARS } == true
            val isDays = ChronoUnit.DAYS in units || month != null && has(Role.LONG) && units.isEmpty() && asked.any { it.thing == month } || lengths.singleOrNull()?.days in SHORTEST_MONTH..LONGEST_MONTH
            val isEither = Choice in things
            if (!isWeeks && !isDays && !isEither || has(Role.UNTIL) && !isEither) return null
            val last = if (month == null) LocalDate.of(year, MONTHS, LONGEST_MONTH) else LocalDate.of(year, month.number, 1).with(TemporalAdjusters.lastDayOfMonth())
            return when {
                // "Wie viele Tage bleiben von diesem Monat?"
                has(Role.LEFT) -> if (last >= today) until(last) else null
                month != null -> Fact.HowLong(year, month.number, last.dayOfMonth, ChronoUnit.DAYS)
                isWeeks -> Fact.HowLong(year, null, IsoFields.WEEK_OF_WEEK_BASED_YEAR.rangeRefinedBy(LocalDate.of(year, 1, FIRST_WEEK_HAS)).maximum.toInt(), ChronoUnit.WEEKS)
                else -> Fact.HowLong(year, null, Year.of(year).length(), ChronoUnit.DAYS)
            }
        }

        /** "Welcher Tag ist in 100 Tagen?", "What was the date three weeks ago?" */
        private fun dayIn(): Fact? {
            val length = lengths.singleOrNull() ?: return null
            // "The doctor prescribed it for ten days, add it" adds no days, and "An diesem Tag vor zwei Jahren" asks for none.
            val isHere = isAskedOf { it is Length }
            val isAsked = has(Role.THE_DATE, Role.WHEN) || has(Role.DATE) && has(Role.WHAT, Role.QUERY) || has(Role.PLUS) && isHere
            if (!isAsked || !isHere && !isComplete || has(Role.HOW, Role.LONG) || hours.isNotEmpty() || days.size > 1) return null
            return Fact.Day(moved(days.singleOrNull()?.let(::meant) ?: today, length), isToday = false)
        }

        private fun moved(day: LocalDate, by: Period): LocalDate = if (has(Role.AGO)) day.minus(by) else day.plus(by)

        private fun between(): Fact? {
            if (!isAmount || isAboutMe && !has(Role.UNTIL) || hours.isNotEmpty() || units.any { it < ChronoUnit.DAYS }) return null
            val both = things.filterIsInstance<Day>()
            if (both.size != 2 || lengths.isNotEmpty()) return null
            val (first, second) = both
            val from = if (second.isToday) last(first) else first.inYear?.invoke(years.singleOrNull() ?: today.year) ?: first.date
            var to = if (second.inYear == null) second.date else generateSequence(from.year) { it + 1 }.take(MOST_YEARS_ON).firstNotNullOfOrNull { year -> second.inYear.invoke(year)?.takeIf { it >= from } } ?: return null
            // "From Monday to Friday" ends behind where it starts.
            if (second.isWeekday && to < from) to = to.with(TemporalAdjusters.next(to.dayOfWeek))
            return when {
                from == today -> until(to)
                to == today -> since(from)
                from <= to -> Fact.Between(from, to, unit())
                else -> Fact.Between(to, from, unit())
            }
        }

        /** How long it is until a day or since it. */
        private fun distance(): Fact? {
            val isSaid = has(Role.UNTIL, Role.LEFT, Role.SINCE, Role.AGO)
            if (!isAmount || !isSaid && (isAboutMe || !isComplete || !has(Role.AHEAD, Role.THAT, Role.BETWEEN)) || hours.isNotEmpty() || lengths.isNotEmpty() || units.any { it < ChronoUnit.DAYS }) return null
            // "Morgen will sie wissen, wie weit wir seit Februar sind": what is asked of comes first.
            val days = asked.mapNotNull { it.thing as? Day }.filterNot { it.isToday }.ifEmpty { if (isAskedOf { it is Month || it is AYear }) emptyList() else this.days }
            // A whole month or year is as far as its first day.
            val month = months.singleOrNull()?.takeIf { isSaid }?.let { month -> Day(LocalDate.of(month.year ?: today.year, month.number, 1), if (month.year != null) null else { year -> LocalDate.of(year, month.number, 1) }) }
            val day = days.singleOrNull() ?: month ?: years.singleOrNull()?.takeIf { isSaid && days.isEmpty() && it > today.year }?.let { Day(LocalDate.of(it, 1, 1)) } ?: return null
            val date = when {
                day.inYear == null && !day.isWeekday -> day.date
                years.size == 1 && day.inYear != null -> day.inYear.invoke(years[0]) ?: return null
                isOver && !has(Role.LEFT) -> last(day)
                has(Role.UNTIL, Role.LEFT, Role.AHEAD, Role.BETWEEN) -> next(day)
                else -> listOf(last(day), next(day)).minBy { ChronoUnit.DAYS.between(it, today).let(Math::abs) }
            }
            // Of what is over nothing is left, and nothing is since what is still to come.
            return if (date >= today) until(date).takeIf { !isOver || has(Role.UNTIL, Role.LEFT) } else since(date).takeIf { !has(Role.LEFT) }
        }

        private fun until(date: LocalDate) = Fact.Until(date, ChronoUnit.DAYS.between(today, date).toInt(), unit())
        private fun since(date: LocalDate) = Fact.Since(date, ChronoUnit.DAYS.between(date, today).toInt(), unit())
        private fun unit(): ChronoUnit = units.firstOrNull { it >= ChronoUnit.DAYS } ?: ChronoUnit.DAYS

        /** What day another is: "Was für ein Tag war der 9. November 1989?" */
        private fun day(): Fact? {
            val day = days.singleOrNull() ?: return null
            val isAsked = isComplete && has(Role.DATE) && has(Role.WHAT, Role.QUERY) && isAskedOf { it == day } && !isAmount && things.size == 1 + now.size && !day.isWeekday && day.inYear == null
            return if (isAsked && (!isAboutMe || has(Role.IF))) Fact.Day(day.date, isToday = day.date == today) else null
        }

        /** The day of every year that is spoken of: that of the year named beside it, else the last one or the coming one. */
        private fun meant(day: Day): LocalDate = when {
            day.inYear != null && years.size == 1 -> day.inYear.invoke(years[0]) ?: day.date
            has(Role.OVER) -> last(day)
            else -> next(day)
        }

        private fun last(day: Day): LocalDate = when {
            day.isWeekday -> if (day.date >= today) day.date.minusWeeks(1) else day.date
            day.inYear == null -> day.date
            else -> generateSequence(today.year) { it - 1 }.take(MOST_YEARS_ON).firstNotNullOfOrNull { year -> day.inYear.invoke(year)?.takeIf { it <= today } } ?: day.date
        }

        private fun next(day: Day): LocalDate = if (day.inYear == null) day.date
        else generateSequence(today.year) { it + 1 }.take(MOST_YEARS_ON).firstNotNullOfOrNull { year -> day.inYear.invoke(year)?.takeIf { it >= today } } ?: day.date
    }

    // --- The shapes ---

    private const val SPACE = ' '
    private const val HOUR = 60
    private const val DAY = 24
    private const val HALF_DAY = 12
    private const val WEEK = 7
    private const val MONTHS = 12
    private const val MOST_WEEKS = 53
    private const val CENTURY = 100
    private const val LAST_CENTURY = 1900
    private const val THIS_CENTURY = 2000
    private const val LEAP = 2000
    private const val LEAP_DAYS = 29
    private const val SHORTEST_MONTH = 28
    private const val LONGEST_MONTH = 31
    private val LONGEST_YEARS = 52..53
    private val SPRING = 2..4
    private val AUTUMN = 9..11

    /** The first week of a year is the one this day of January is in. */
    private const val FIRST_WEEK_HAS = 4

    /** "'31" is still to come, "'79" is not. */
    private const val FAR_AHEAD = 20

    /** Friday the 13th comes every year, the 29th of February on a Monday only now and then. */
    private const val LONGEST_SEARCH = 11_000
    private const val MOST_YEARS_ON = 9

    /** What stands in the place of the words: letters nobody writes with. */
    private const val FIRST_SIGN = '\uE000'
    private val SIGNS = '\uE000'..'\uE0FF'
    private const val SIGN = "[\uE000-\uE0FF]"

    private val WORD = Regex("[a-z]+")
    private val TOKEN = Regex("$SIGN|[a-z]+|\\d+|[,;:.!?]|(?<=\\s)[-–—](?=\\s)")
    private val APOSTROPHE = Regex("['’`´]")
    private val SIDE_BY_SIDE = Regex("($SIGN)\\s*(?:(?:und|and|i|a|,)\\s+)?($SIGN)")

    /** "Mi" and "do" may be days, and are not by themselves. */
    private val DAYS_WORDS = setOf("mo", "di", "mi", "do", "fr", "sa", "so")

    /** "May" is asked with in English, unless one of these is before it. */
    private val MAY_LEADS = setOf("in", "of", "until", "till", "to", "does", "is", "the", "this", "next", "for", "since", "has", "did", "im", "der", "ist", "bis", "hat")

    private const val EARLY = """morgens|am\s+morgen|(?:in\s+der\s+)?frueh|(?:am\s+)?vormittags?|(?:(?:in\s+the|this)\s+)?morning|nad\s+ranem|przed\s+poludniem|rano|dopoledne"""
    private const val LATER = """(?:am\s+)?nachmittags?|(?:am\s+)?abends?|mittags|(?:(?:in\s+the|this)\s+)?(?:afternoon|evening)|tonight|po\s+poludniu|wieczor(?:em)?|odpoledne|(?:pod)?vecer"""
    private const val NIGHTS = """nachts|in\s+der\s+nacht|(?:(?:at|in\s+the)\s+)?night|w\s+nocy|v\s+noci"""
    private val LATE = Regex(LATER)
    private val NIGHT = Regex(NIGHTS)

    /** Ten at night is before midnight, and two at night behind it. */
    private val BEDTIME = 6..11
    private val PART_BEHIND = Regex("""($SIGN)\s*(?:uhr\s+)?((?:(?:heute|today|dzis|dzisiaj|dnes|dneska)\s+)?)($EARLY|$LATER|$NIGHTS)\b""")
    private val PART_BEFORE = Regex("""\b($EARLY|$LATER|$NIGHTS)\s+(?:(?:um|gegen|at|around|o|v|ve)\s+)?($SIGN)""")
    private val NOON = Regex("""\b(?:mittags?|noon|midday|(?<!\b(?:po|przed)\s)poludni(?:e|a|em|u)|poledn(?:e|i|em))\b""")
    private val MIDNIGHT = Regex("""\b(?:mitternachts?|midnight|polnoc[ay]?|pulnoc[ie]?)\b""")

    private const val CHOICES = "(?:28|29|30|31|52|53|365|366)"
    private val CHOICE = Regex("""\b$CHOICES\.?\s*(?:,\s*)?(?:or|oder|czy|nebo|anebo|lub|and|und)\s+(?:(?:bis|zum|do|w|v|ve|we|to|up)\s+)*$CHOICES\b\.?(?!\d)""")

    private val LENGTH_OF_A_MONTH = Regex("""(?<!\d)(?:29|30|31)(?!\d)""")
    private val LEAP_DAY = Regex(
        """\b29(?:\.|th)?\s*(?:of\s+)?(?:februar|february|feb|unora?|unoru|lutego|luty)\b(?:,?\s+(\d{4})\b)?|\b(?:february|feb|februar)\s+(?:the\s+)?29(?:th)?\b(?:,?\s+(\d{4})\b)?|\b29\.\s?0?2\.(?!\s?\d)|""" +
            """\b(?:neunundzwanzigste\w?|twenty[\s-]ninth\s+of|dwudziest\w+\s+dziewiat\w+|dvacat\w+\s+devat\w+|devetadvacat\w+)\s+(?:februar|february|lutego|unora)\b"""
    )
    private val WEEKDAY by lazy { AssistantPeriods.weekdayNames.joinToString("|") }
    private val WEEKDAY_THE by lazy { Regex("""\b($WEEKDAY)\s*,?\s+(?:(?:der|den|dem|the)\s+)?(\d{1,2}|[a-z]+)\b\.?(?!\s*(?:[:\d]|uhr|$HOUR_LEAD))""") }
    private val WEEKDAY_AND_DATE by lazy { Regex("""\b(?:$WEEKDAY)\s*,?\s*(?:(?:der|den|dem|the)\s+)?($SIGN)""") }

    private val NAMED_DAY by lazy { Regex("""\b(?:${AssistantNamedDays.PATTERN})\b""") }

    private const val ONE_HOUR = "godzine|godzina|godzinke|hodinu|hodinou|hodinka|hodinku"
    private val AN_HOUR = Regex("""\b(?:(?<=\b(?:pred|przed|za|na|o)\s)(?:$ONE_HOUR)|(?:$ONE_HOUR)(?=\s+(?:temu|wstecz|zpet|zpatky|od\s+teraz|ode\s+ted|nazpet)))\b(?:\s+(?:a|i)\s+(pul|pol|ctvrt|kwadrans)\b)?""")

    private const val UNITS = """(tag(?:en?)?|days?|dzien|dni|dniach|dniami|dny|dnu|dnech|dnama|den|dnem|wochen?|weeks?|wks?|tydzien|tygodni\w*|tyg|tyden|tydn\w+|monat(?:en?)?|months?|mths?|miesiac\w*|miesiec[yu]|mies|""" +
        """mesic\w*|jahr(?:en?)?|years?|yrs?|rok|roky|roku|lata?|latach|latami|let|lety)"""
    private val COUNTED by lazy { Regex("""\b(\d{1,5}|${AssistantPeriods.countWords.joinToString("|")}|${AssistantNumbers.WORDS})\s*$UNITS\b""") }

    /** Behind any other number than one these are not counted, but have their number: "42 tydzień". */
    private val SINGULAR = setOf("tag", "day", "dzien", "den", "woche", "week", "wk", "tydzien", "tyden", "monat", "month", "miesiac", "mesic", "jahr", "year", "rok", "tygodniu", "tygodnia", "tydne", "roku")

    /** "Za tydzień", "miesiąc temu": Czech and Polish leave the "one" out. */
    private const val ONE = "tydzien|tygodniem|tyden|tydnem|miesiac|miesiacem|mesic|mesicem|rok|rokiem|rokem"
    private val ONE_UNIT = Regex("""\b(?:(?<=\b(?:za|przed|pred)\s)(?:$ONE)|(?:$ONE)(?=\s+(?:temu|wstecz|zpet|zpatky|od\s+(?:teraz|dzis|dzisiaj)|ode\s+dnes\w*)))\b(?!\s*\d)""")
    private val HALF_YEAR = Regex("""\b(?:(?:ein(?:em|en|es)?\s+)?halbe[ns]?\s+jahr(?:e[ns]?)?|half\s+a\s+year|(?:a\s+)?half\s+year|pol\s+roku|pul\s+roku|pulroku|polrocze)\b""")
    private val AND_A_HALF = Regex(
        """\b(?:(?:anderthalb|eineinhalb|einundeinhalb)\s+jahren?|([a-z]{3,}?)einhalb\s+jahren?|(?:one|a)\s+and\s+a\s+half\s+years?|a\s+year\s+and\s+a\s+half|poltora\s+roku|rok\s+a\s+pul|pul\s+druheho\s+roku)\b"""
    )
    private val FORTNIGHT = Regex("""\b(?:(?:a|one)\s+)?fortnight(?:\s+s\s+time)?\b""")

    private val ISO = Regex("""(?<!\d)(\d{4})-(\d{1,2})-(\d{1,2})(?!\d)""")
    private val DOTTED = Regex("""(?<![\d.:])(\d{1,2})\.\s?(\d{1,2})(?:\.\s?(\d{4}|\d{2}(?![\d.:]))|\.|(?=\s|$|[,?!]))(?!\d)""")
    private val SLASHED = Regex("""(?<![\d/])(\d{1,2})/(\d{1,2})(?:/(\d{4}|\d{2}))?(?![\d/])""")
    private val DAY_AND_MONTH = Regex("""(?<![\d.:])(\d{1,2})(?:\.|st|nd|rd|th|s?te[nrs]?|\s?-?(?:go|ego|teho))?\s*(?:of\s+)?([a-z]{3,})\b\.?(?:\s*,?\s*(\d{4})\b(?!:))?""")

    /** "... und komme am 24. zurück". */
    private val DAY_ALONE = Regex("""(?<![\d.:])(\d{1,2})(?:\.(?!\s?[a-z\d])|(?:st|nd|rd|th)\b(?!\s+(?:week|month|year|day)))""")
    private val MONTH_AND_DAY = Regex("""\b([a-z]{3,})\.?\s+(?:the\s+)?(\d{1,2})(?:st|nd|rd|th)?\b(?![:.]\d|\s*(?:uhr|o\s?clock|$CHOICES))(?:\s*,?\s*(\d{4})\b(?!:))?""")

    private const val HOUR_WORD = """(?:\s*(?:uhr|o\s?clock|hodin\w*|godz\w*|h\b))?"""
    private val AM_PM = Regex("""(?<![\d:.])\b(\d{1,2}|one|two|three|four|five|six|seven|eight|nine|ten|eleven|twelve)(?:[:.](\d{2}))?\s?([ap])\.?\s?m\b\.?""")

    /** "Od 7.20 h do 8.05 h", "bis 18 h". */
    private val WITH_AN_H = Regex("""(?<![\d.:])(\d{1,2})[.:](\d{2})\s?h\b\.?""")
    private val HOURS_WITH_AN_H = Regex("""(?<=\b(?:um|bis|von|ab|do|od|v|o|na|po)\s)(\d{1,2})\s?h\b\.?""")
    private val CLOCK = Regex("""(?<![\d:])(\d{1,2}):(\d{2})(?![\d:])$HOUR_WORD""")
    private val OCLOCK = Regex("""(?<![\d:.])(\d{1,2})\s*(?:uhr|o\s?clock)\b""")
    private val TWO_HOURS = Regex("""(?<![\d.:])(\d{1,2})\s?[-–]\s?(\d{1,2})(?![\d.:])""")
    private const val HOUR_LEAD = "um|bis|von|ab|gegen|zwischen|at|until|till|til|to|from|before|by|between|o|do|od|v|ve|na|po|przed|pred|miedzy|pomiedzy|mezi|az"
    private val HOUR_BEHIND_LEAD = Regex("""(?<=\b(?:$HOUR_LEAD)\s{1,3})(\d{1,2}|[a-z]{3,})\b(?![\d.:]|\s*(?:\.|tag|woche|kw|week|tyd|tyg))""")
    private val HOUR_AT_THE_END = Regex("""(?<=$SIGN\s{1,3}(?:und|and|to|bis|do|a|i|-|–)\s{1,2})(\d{1,2}|[a-z]{3,})\b(?![\d.:])""")
    private val HOUR_ON_A_PART = Regex("""(?<![\d.:])\b(\d{1,2}|[a-z]{3,})(?=\s+(?:$EARLY|$LATER|$NIGHTS)\b)""")
    private val HOUR_TO_HOUR = Regex("""(?<=(?:^|[,:;])\s{0,2})([a-z]{3,}|\d{1,2})\s+(?:to|till|until|bis|do|az)\s+([a-z]{3,}|\d{1,2})\b(?![\d.:])""")
    private const val FEWEST_SPOKEN = 10
    private val MINUTES_BEHIND by lazy { Regex("""($SIGN)\s{1,3}(\d{2}|${AssistantNumbers.WORDS})\b(?![\d.:])""") }

    private const val NUMBER_MARK = """(?:\s*(?:nr|no|nummer|number|numer|cislo|c)\b\.?)?"""
    private const val WEEK_WORD = "kw|cw|wk|kt|week|woche|kalenderwoche|tydzien|tygodniu|tygodnia|tydz|tyden|tydnu|tydne|tydnem|tygodniem"
    private val WEEK_NUMBER by lazy {
        Regex(
            """\b(?:$WEEK_WORD)\.?$NUMBER_MARK\s*(\d{1,2}|${AssistantNumbers.WORDS})\b(?![:.]\d|\s*(?:$UNITS)\b)|""" +
                """(?<![\d.:])(\d{1,2})(?:\.|st|nd|rd|th|\s?-?(?:ty|go|ego|tym))?\s*(?:(?:iso|calendar|kalendarzow\w+|kalendarn\w+)\s+)?(?:$WEEK_WORD)\b"""
        )
    }
    private val WEEK_ORDINAL = Regex("""\b(?:([a-z]+)\s+)?([a-z]+)\s+(?:(?:iso|calendar|kalendarzow\w+|kalendarn\w+)\s+)?(?:$WEEK_WORD)\b""")
    private val YEAR_OF_BIRTH = Regex(
        """(?<=\b(?:jahrgang|baujahr|roczniku?a?|rocniku?)\s{1,3})(\d{2})(?!\d)|""" +
            """(?<=\b(?:urodzil\w{0,3}|urodzon\w|narodil\w?|narozen\w?|born)\s{1,2}(?:sie\s|se\s)?(?:w\s|v\s|in\s)(?:roku\s|roce\s)?)(\d{2}(?!\d)|[a-z]+(?:\s[a-z]+)?)"""
    )
    private val YEAR = Regex("""(?<!\d)(?:1[6-9]|20|21)\d\d(?![\d:])""")

    /** The numbers in words that have more than two digits, in figures: "hundert Tage", "rok dwa tysiące czterdziesty". */
    private fun figures(text: String, language: String): String = if (!BIG.containsMatchIn(text)) text else {
        val words = text.replace(MARK, " $0").split(' ')
        val out = mutableListOf<String>()
        var at = 0
        while (at < words.size) {
            val longest = (minOf(words.size, at + MOST_NUMBER_WORDS) downTo at + 1).firstOrNull { end ->
                val said = words.subList(at, end)
                BIG.containsMatchIn(said.joinToString(" ")) && said.first() !in JOINING && said.last() !in JOINING && big(said, language) != null
            }
            if (longest == null) out += words[at++] else {
                out += big(words.subList(at, longest), language).toString()
                at = longest
            }
        }
        out.joinToString(" ")
    }

    private fun big(said: List<String>, language: String): Int? {
        val plain = said.joinToString(" ")
        AssistantBigNumbers.of(plain, language)?.let { return it }
        // "Rok dwa tysiące czterdziesty czwarty": the end is counted like a day.
        return (1..2).firstNotNullOfOrNull { last ->
            if (said.size <= last) return@firstNotNullOfOrNull null
            val end = AssistantAlmanacWords.ordinal(said.takeLast(last).joinToString(" ")) ?: return@firstNotNullOfOrNull null
            AssistantBigNumbers.of(said.dropLast(last).joinToString(" "), language)?.let { it + end }
        }
    }

    private val MARK = Regex("[,.;:!?](?=\\s|$)")
    private val BIG = Regex("""hundert|tausend|\bhundred|\bthousand|\bsto\b|\bset\b|\bsta\b|\bste\b|dwiescie|trzysta|czterysta|piecset|tysiac|tysiace|tysiecy|\btisic""")
    private val JOINING = setOf("und", "and", "a", "i")
    private const val MOST_NUMBER_WORDS = 7
}
