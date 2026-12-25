package com.nmd.assistantkit.core

import com.nmd.assistantkit.core.AssistantDurations.minutes
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * A value read out of a sentence.
 *
 * **What this is for.** The intent says *what* is meant, the entity says *with what* - and the two
 * are read apart on purpose (see [AssistantEngine]). "Oeffne den Urlaub" and "Urlaub fuer morgen"
 * mean the same capability; only the second one carries a value, and a value must never be what
 * decides the capability.
 *
 * @property raw the words the value was read from, as they stand in the sentence.
 */
sealed interface AssistantEntity {

    val raw: String

    /** One day. */
    data class Day(override val raw: String, val date: LocalDate) : AssistantEntity

    /** A stretch of days, both ends inclusive. */
    data class Period(
        override val raw: String,
        val from: LocalDate,
        val to: LocalDate
    ) : AssistantEntity

    /** A time of day, as `HH:mm`. */
    data class Time(override val raw: String, val value: String) : AssistantEntity

    /** A plain number - an amount of minutes, a cost unit, a quantity. */
    data class Amount(override val raw: String, val value: Int) : AssistantEntity

    /**
     * A length of time, in minutes.
     *
     * Not a time of day: "16 Uhr" is a point, "16 Stunden" is a span, and the two are different
     * answers to different questions. What makes it a span is the word beside the number.
     */
    data class Duration(override val raw: String, val minutes: Int) : AssistantEntity
}

/**
 * One kind of value, read out of a sentence.
 *
 * Deliberately one interface with several small implementations rather than one reader that knows
 * everything: a host app that needs a value of its own writes twenty lines and adds them to its
 * own list, and nothing in here has to be touched for it.
 */
fun interface AssistantEntityExtractor {

    /** Every value of this kind the text names, in the order they appear. */
    fun extract(text: String, today: LocalDate): List<AssistantEntity>
}

/**
 * The days a sentence names - see [AssistantDates].
 *
 * A single day and a stretch of days are two different answers, and both are offered: a flow that
 * asks "from when" wants the first, one that books a period wants the second.
 */
object AssistantDayExtractor : AssistantEntityExtractor {

    override fun extract(text: String, today: LocalDate): List<AssistantEntity> {
        val range = AssistantDates.range(text, today)
        val days = AssistantDates.days(text, today)

        return when {
            range != null && range.start != range.endInclusive ->
                listOf(AssistantEntity.Period(text, range.start, range.endInclusive))

            days.isNotEmpty() -> days.map { AssistantEntity.Day(text, it) }

            range != null -> listOf(AssistantEntity.Day(text, range.start))

            else -> emptyList()
        }
    }
}

/** The lengths of time a sentence names - see [AssistantDurations]. */
object AssistantDurationExtractor : AssistantEntityExtractor {

    override fun extract(text: String, today: LocalDate): List<AssistantEntity> =
        listOfNotNull(AssistantDurations.target(text)?.let { AssistantEntity.Duration(text, it) })
}

/** The times of day a sentence names - see [AssistantTimes]. */
object AssistantTimeExtractor : AssistantEntityExtractor {

    override fun extract(text: String, today: LocalDate): List<AssistantEntity> =
        AssistantTimes.times(text).map { AssistantEntity.Time(text, it) }
}

/**
 * The plain numbers a sentence names.
 *
 * Everything that belongs to a date is taken out first: "12.09.2026" is one value and not three,
 * and a year read as a quantity is the kind of mistake nobody notices until a booking is wrong.
 */
object AssistantNumberExtractor : AssistantEntityExtractor {

    override fun extract(text: String, today: LocalDate): List<AssistantEntity> = text
        .replace(DATE_SHAPE, SPACE)
        .split(SEPARATORS)
        .mapNotNull { token -> token.toIntOrNull()?.let { AssistantEntity.Amount(token, it) } }

    /** Anything that reads as a date, in either notation - it is not a quantity. */
    private val DATE_SHAPE = Regex("""\d{1,4}[.\-/]\d{1,2}([.\-/]\d{0,4})?""")

    private val SEPARATORS = Regex("""[^0-9]+""")

    private const val SPACE = " "
}

/**
 * Times of day, in the shapes people write them.
 *
 * **Why this is in the module and not in the flow that needs it.** "von 7 bis 16" is a property of
 * the language, not of working times: a flow for on-call hours or for a delivery window reads the
 * very same sentence. It lived in `WorkTimeCreateFlow` while that was the only caller, and the
 * second caller would have copied it - which is how two readings of the same words start to
 * disagree.
 */
object AssistantTimes {

    /** What looks like a time: "7", "16", "7:30". */
    val SHAPE = Regex("""^([01]?[0-9]|2[0-3])(:[0-5][0-9])?$""")

    /**
     * "von 7 bis 16", "7 bis 16 uhr", "from 7 to 16", "7 - 16".
     *
     * The dash needs a space on both sides. Without that rule the middle of an ISO date
     * ("2026-09-12") reads as a range, and a booking for the twelfth would start at nine.
     */
    val RANGE = Regex(
        """\b(?:von\s+|from\s+)?(\d{1,2}(?::\d{2})?)\s*(?:uhr)?""" +
                """(?:\s*(?:bis|to|until)\s*|\s+[-–]\s+)""" +
                """(\d{1,2}(?::\d{2})?)\s*(?:uhr)?"""
    )

    /**
     * One token as a time - or `null` when it is not one.
     *
     * Digits only, and what they mean follows from how many there are: "7" is seven o'clock, "730"
     * and "7:30" are half past seven, "0730" likewise. Anything the clock does not have (25, 1370)
     * comes back `null` rather than being bent into a value nobody said.
     *
     * The spoken shapes come first: "halb acht", "Viertel nach 7", "3 pm", "8 abends".
     */
    fun time(text: String): String? {
        // Among words a number has to be a time to count: put together, the digits of "im Dezember
        // 2025" were twenty-five past eight. "0730 Uhr" is the one shape without its colon.
        val digits = if (text.any { it.isLetter() } || CLOCK.containsMatchIn(clock(text))) {
            times(text).singleOrNull()?.let { return it }
            // "Zehn", to the question for the time.
            if (isTime(text) && text.trim().lowercase() != "ein") times("um $text").singleOrNull()?.let { return it }
            BARE.matchEntire(text.trim().lowercase())?.groupValues?.get(1) ?: return null
        } else {
            text.filter { it.isDigit() }
        }
        if (digits.isEmpty()) return null

        val (hour, minute) = when (digits.length) {
            1, 2 -> digits.toInt() to 0
            3 -> digits.take(1).toInt() to digits.drop(1).toInt()
            else -> digits.take(2).toInt() to digits.substring(2, 4).toInt()
        }

        return runCatching {
            LocalTime.of(hour, minute).format(DateTimeFormatter.ofPattern(PATTERN))
        }.getOrNull()
    }

    /** The two ends of an explicit range - or `null` when the sentence names none. */
    fun range(text: String): Pair<String, String>? {
        val lower = clock(text).replace(DATE_SHAPE, GAP)
        val match = RANGE.find(lower) ?: return null
        // "2 bis 3 Tage" is an amount, and "3 bis 6 Mai" are days.
        if (UNIT_BEHIND.matchesAt(lower, match.range.last + 1) || isBeforeMonth(lower, match.range.last + 1)) return null
        val from = time(match.groupValues[1]) ?: return null
        val to = time(match.groupValues[2]) ?: return null

        return inOneDay(from, to, text)
    }

    /**
     * Every time of day the text names, in the order they appear.
     *
     * An explicit range answers first, because it says which of the two is the start; two loose
     * times in a sentence do not. Next comes what is said to be a time - "um 9", "19.30 Uhr",
     * "halb acht", "3 pm" - and only without any of it a bare number counts, unless it belongs to
     * a date or an amount: "am 12.09. um 9 Uhr" began at twelve, "in 3 Tagen" at three, and whoever was to
     * be reminded of "3 Pakete" was woken at that hour.
     *
     * **"Um drei" is the afternoon.** From one to five nobody has an appointment at night, so what is
     * said to be such a time counts from noon - unless the sentence says otherwise ("nachts um drei",
     * "3 am", "03:00") or is about getting up ("Weck mich um fünf"). A bare number is left as it is.
     */
    fun times(text: String): List<String> {
        range(text)?.let { return listOf(it.first, it.second) }

        val lower = clock(text)
        val said = CLOCK.findAll(lower).mapNotNull(::clockTime).toList()
        val found = said.ifEmpty { bare(lower).mapNotNull(::time) }

        return found.singleOrNull()?.let { listOf(afterNoon(it, text, isSaid = said.isNotEmpty())) } ?: found
    }

    /** The hour [text] names with a number and nothing else, "morgen 8 Zahnarzt" - or `null` where it says a time otherwise or none. */
    internal fun bareHour(text: String): Int? {
        val lower = clock(text)
        return if (CLOCK.containsMatchIn(lower) || range(text) != null) null else bare(lower).singleOrNull()?.toIntOrNull()
    }

    /** Whether the number between [before] and [behind] is one of things that are spoken of: "o **3** paczkach". */
    internal fun isSpokenOf(before: String?, behind: String?): Boolean = before in ABOUT_OR_AT && behind != null && SEVERAL_BEHIND.matches(" $behind")

    private fun bare(lower: String): List<String> {
        val plain = lower.replace(DATE_SHAPE, GAP).replace(AMOUNT_RANGE, GAP)
        return LOOSE.findAll(plain)
            .filterNot { UNIT_BEHIND.matchesAt(plain, it.range.last + 1) || isDayOfMonth(plain, it) || isCounting(plain, it) }
            .map { it.value }.filter { it.matches(SHAPE) }.toList()
    }

    /**
     * Whether the bare number says how many there are of what stands behind it: "3 Pakete", "6 beers". Right behind
     * the day it is the time, "morgen 8 Zahnarzt" - and three at night is none anybody means without a word more.
     */
    private fun isCounting(plain: String, number: MatchResult): Boolean {
        val next = NEXT_WORD.find(plain, number.range.last + 1)?.takeIf { it.range.first == number.range.last + 1 }?.groupValues?.get(1) ?: return false
        if (next in BEHIND_A_TIME || AssistantPeriods.weekday(next) != null) return false
        return number.value.toInt() in SMALL_HOURS || !ANY_DAY_BEFORE.containsMatchIn(plain.substring(0, number.range.first))
    }

    /**
     * The two ends of a span the way they lie in a day: "von neun bis drei" ends in the afternoon, and
     * "von zwei bis vier" begins there. "Von 22 bis 6" goes through the night, as it says.
     */
    private fun inOneDay(from: String, to: String, text: String): Pair<String, String> {
        val (start, end) = LocalTime.parse(from) to LocalTime.parse(to)
        val plain = AssistantDates.normalize(text)
        if (EARLY.containsMatchIn(plain) || start.hour !in 1..HALF_DAY) return from to to
        // "From six to eight in the evening": the part of the day is said of both ends.
        val isLate = LATE.containsMatchIn(plain) && start.hour < HALF_DAY && end.hour in 1 until HALF_DAY
        val isBehindNoon = start < end && (isLate || start.hour in SMALL_HOURS && end.hour in SMALL_HOURS && !isWritten(text, from))
        fun late(time: LocalTime) = time.plusHours(HALF_DAY.toLong()).format(DateTimeFormatter.ofPattern(PATTERN))
        return when {
            isBehindNoon -> late(start) to late(end)
            end < start && end.hour in 1 until HALF_DAY && !isWritten(text, to) -> from to late(end)
            else -> from to to
        }
    }

    /** Whether [time] stands in [text] the way a clock shows it: "03:00", "3:30". Then it is meant like that. */
    private fun isWritten(text: String, time: String): Boolean =
        Regex("""(?<![\d:])0?${time.removePrefix("0").replace(":", "[:.]?")}(?!\d)""").containsMatchIn(text)

    private fun isBeforeMonth(text: String, at: Int): Boolean =
        AssistantPeriods.monthOf(WORD.find(text, at)?.takeIf { text.substring(at, it.range.first).isBlank() }?.value) != null

    /** Whether the number belongs to a month beside it - "21. September", "September 21". */
    private fun isDayOfMonth(text: String, number: MatchResult): Boolean {
        val behind = text.substring(number.range.last + 1)
        // "Od 3 do 6 maja", "from 3 to 6 May": the month is said once and belongs to both.
        if (ORDINAL_BEHIND.matchesAt(behind, 0) || AssistantPeriods.monthOf(SPAN_OF_DAYS.find(behind)?.groupValues?.get(1)) != null) return true
        val next = WORD.find(behind.removePrefix("."))?.value
        val before = WORD.findAll(text.substring(0, number.range.first)).lastOrNull()?.value
        return AssistantPeriods.monthOf(next) != null || AssistantPeriods.monthOf(before) != null
    }

    private fun clockTime(match: MatchResult): String? = runCatching {
        LocalTime.of(match.groupValues[1].toInt(), match.groupValues[2].toInt())
            .format(DateTimeFormatter.ofPattern(PATTERN))
    }.getOrNull()

    /** "Heute Abend um 8" is twenty hundred: the part of the day named beside one time settles it. */
    private fun afterNoon(time: String, text: String, isSaid: Boolean): String {
        val clock = LocalTime.parse(time)
        val plain = AssistantDayTypos.repairedIn(AssistantDates.normalize(text))
        val isSmall = isSaid && clock.hour in SMALL_HOURS && !isWritten(text, time) && !EARLY.containsMatchIn(plain)
        // "Every night at ten" is before midnight, "every night at three" behind it.
        val isLate = LATE.containsMatchIn(plain) || clock.hour in BEDTIME && NIGHTLY.containsMatchIn(plain) ||
            isSaid && clock.hour in EVENING && !isWritten(text, time) && !EARLY.containsMatchIn(plain) && IN_THE_EVENING.containsMatchIn(plain)
        if (clock.hour !in 1..11 || !isSmall && !isLate) return time
        return clock.plusHours(HALF_DAY.toLong()).format(DateTimeFormatter.ofPattern(PATTERN))
    }

    /**
     * A clock time with a dot written with a colon - "um 8.10", "19.30 Uhr", "von 8.30 bis 16.15".
     *
     * The dot is also what a date is written with, so it only counts where nothing else is
     * possible: beside "Uhr" or "um", or with minutes no month has. Expects [AssistantDates.normalize].
     */
    internal fun colons(text: String): String = text
        .replace(DOTTED_RANGE, "$1:$2 $3 $4:$5 uhr")
        .replace(DOTTED_UHR, "$1:$2")
        .replace(DOTTED_AT, "$1 $2:$3")
        .replace(DOTTED_MINUTES, "$1:$2")

    /** [text] with every spoken or marked time of day written as "7:30". One sentence is asked about a dozen times on its way through. */
    private fun clock(text: String): String = clocks[text]
    private val clocks by lazy { AssistantMemo<String, String>(MOST_TEXTS, ::written) }
    private const val MOST_TEXTS = 64

    /** Whether [lower] has a digit or the name of an hour in it: most sentences have neither, and the shapes of a time are many. */
    private fun mayNameTime(lower: String): Boolean = lower.any { it.isDigit() } || WORD.findAll(lower).any { it.value in TIME_WORDS }

    private fun written(text: String): String {
        val plain = AssistantDates.normalize(text)
        if (!mayNameTime(plain)) return plain
        var lower = colons(plain).replace(TIGHT_RANGE, "$1 - $2").replace(EXACTLY, "$1 ").replace(ISH, "$1")
        if (!POINTS.containsMatchIn(lower)) lower = lower.replace(ON_THE_DOT, "um ")

        fun rewrite(shape: Regex, time: (MatchResult) -> Pair<Int, Int>?) {
            lower = shape.replace(lower) { match ->
                val (hour, minute) = time(match) ?: return@replace match.value
                "%d:%02d".format(Locale.ROOT, hour, minute)
            }
        }

        val isMoved = MOVED.containsMatchIn(lower)
        lower = SHORT_HOURS.replace(lower) { match ->
            val (at, hour, minute) = match.destructured
            val isAmount = at in BY && (isMoved || hour.toInt() <= SMALL_HOURS.last)
            if (isAmount || hour(hour) == null) match.value else "$at $hour:${minute.ifEmpty { "00" }}"
        }
        val isTimetable = TIMETABLE.containsMatchIn(lower) && !CLOCK.containsMatchIn(lower)
        rewrite(FOUR_DIGITS) { m ->
            val (hour, minute, mark) = m.destructured
            val before = lower.substring(0, m.range.first)
            val isSaid = mark.isNotEmpty() || isTimetable || hour.startsWith('0') && (AT_BEFORE.containsMatchIn(before) || ANY_DAY_BEFORE.containsMatchIn(before))
            if (isSaid) hour.toInt() to minute.toInt() else null
        }
        rewrite(JUST_OFF) { m -> hour(m.groupValues[2])?.let { if (m.groupValues[1].isNotEmpty()) before(it) to 60 - A_LITTLE else it to A_LITTLE } }

        lower = LATE_HOURS.replace(lower) { match -> (LATE_HOUR + ONES.getValue(match.groupValues[1].ifEmpty { match.groupValues[2] })).toString() }

        // "2 to 2.45 pm": the half of the day is said once and belongs to both.
        lower = WRITTEN_SPAN_OF_DAY.replace(lower) { match ->
            val (from, past, to, late, half) = match.destructured
            val (start, end) = listOf(from, to).map { hour(it)?.takeIf { hour -> hour in 1..HALF_DAY } ?: return@replace match.value }
            val (first, last) = listOf(past, late).map { it.toIntOrNull() ?: 0 }
            val isAcrossNoon = start % HALF_DAY * MINUTES_PER_HOUR + first > end % HALF_DAY * MINUTES_PER_HOUR + last
            if (isAcrossNoon && past.isEmpty() && late.isEmpty()) return@replace match.value
            val isMorning = half == "a" || isAcrossNoon
            fun at(hour: Int, minute: Int, isMorning: Boolean) = "%d:%02d".format(Locale.ROOT, hour % HALF_DAY + if (isMorning) 0 else HALF_DAY, minute)
            "${at(start, first, isMorning)} - ${at(end, last, half == "a")}"
        }
        // "From two to four pm": what is said of the end is said of both.
        lower = SPAN_OF_DAY.replace(lower) { match ->
            val (from, to, half) = match.destructured
            val (start, end) = listOf(from, to).map { hour(it)?.takeIf { hour -> hour in 1..HALF_DAY } ?: return@replace match.value }
            // "From eleven to one pm" begins in the morning.
            val isMorning = half == "a" || start % HALF_DAY > end % HALF_DAY
            fun at(hour: Int, isMorning: Boolean) = "${hour % HALF_DAY + if (isMorning) 0 else HALF_DAY}:00"
            "${at(start, isMorning)} - ${at(end, half == "a")}"
        }
        rewrite(AM_PM) { m ->
            val hour = hour(m.groupValues[1])?.takeIf { it in 1..HALF_DAY } ?: return@rewrite null
            (hour % HALF_DAY + if (m.groupValues[3] == "p") HALF_DAY else 0) to
                    (m.groupValues[2].toIntOrNull() ?: 0)
        }
        rewrite(PART_OF_DAY_BEHIND) { m -> hour(m.groupValues[1])?.let { it to 0 } }
        rewrite(OFF_HALF) { m ->
            val minutes = minutes(m.groupValues[1])?.takeIf { it < 30 } ?: return@rewrite null
            hour(m.groupValues[3])?.let { before(it) to if (m.groupValues[2] in BEFORE) 30 - minutes else 30 + minutes }
        }
        rewrite(HALF_TO) { m -> hour(m.groupValues[1])?.let { before(it) to 30 } }
        rewrite(HALF_PAST) { m -> hour(m.groupValues[1])?.let { it to 30 } }
        rewrite(THREE_QUARTERS_TO) { m -> hour(m.groupValues[1])?.let { before(it) to 45 } }
        rewrite(MINUTES_OFF) { m ->
            val minutes = minutes(m.groupValues[1]) ?: return@rewrite null
            val hour = hour(m.groupValues[3]) ?: return@rewrite null
            if (m.groupValues[2] in BEFORE) before(hour) to 60 - minutes else hour to minutes
        }
        rewrite(MINUTES_TO) { m ->
            val minutes = minutes(m.groupValues[1]) ?: return@rewrite null
            hour(m.groupValues[2])?.let { before(it) to 60 - minutes }
        }
        rewrite(TWENTY_TO) { m ->
            hour(m.groupValues[2])?.takeIf { it in 1..HALF_DAY }?.let { before(it) to 60 - (AssistantNumbers.of(m.groupValues[1]) ?: return@rewrite null) }
        }
        rewrite(QUARTER_TO) { m -> hour(m.groupValues[1])?.let { before(it) to 15 } }
        rewrite(NOMINATIVE_MINUTES) { m ->
            val minutes = AssistantNumbers.of(m.groupValues[2])?.takeIf { it in 10..59 } ?: return@rewrite null
            hour(m.groupValues[1])?.let { it to minutes }
        }
        rewrite(NOMINATIVE_ALONE) { m -> hour(m.groupValues[1])?.let { it to 0 } }
        rewrite(HOUR_MINUTES) { m ->
            val minutes = AssistantNumbers.of(m.groupValues[2])?.takeIf { it in 10..59 } ?: return@rewrite null
            hour(m.groupValues[1])?.let { it to minutes }
        }
        rewrite(OCLOCK) { m ->
            hour(m.groupValues[1])?.let { it to (m.groupValues[2].takeIf(String::isNotEmpty)?.let(AssistantNumbers::of) ?: 0) }
        }
        lower = CZECH_OCLOCK.replace(lower) { match ->
            val (at, word) = match.destructured
            val isTime = at != "na" && (at != "a" || SPAN_BEFORE.containsMatchIn(lower.substring(0, match.range.first))) || at == "na" && WAKING.containsMatchIn(lower)
            hour(word)?.takeIf { isTime }?.let { "$at $it:00" } ?: match.value
        }
        rewrite(NAMED) { m -> (if (m.value in NOON) HALF_DAY else 0) to 0 }
        // "von neun bis elf", "between nine and half past ten": both ends are hours, whatever stands behind them.
        lower = SPAN.replace(lower) { match ->
            if (isBeforeMonth(lower, match.range.last + 1)) return@replace match.value
            val (from, to) = listOf(match.groupValues[1], match.groupValues[2]).map { end ->
                if (':' in end) end else hour(end)?.let { "$it:00" } ?: return@replace match.value
            }
            "$from - $to"
        }
        lower = AT.replace(lower) { match ->
            val word = match.groupValues[2]
            val hour = hour(word)
            val behind = match.range.last + 1
            // "O drugiej notatce" is about the second note: a spoken hour ends what it stands in. So does the one of
            // "budzik na siódmą" and "ab zehn hab ich ..." - "ab zehn Personen" does not.
            val ends = if (match.groupValues[1] in FROM_OR_FOR) isEndOfHour(lower, match.range.first, behind, word)
            // "O 3 paczkach" is about three parcels.
            else word.all { it.isDigit() } && !(match.groupValues[1] in ABOUT_OR_AT && SEVERAL_BEHIND.matchesAt(lower, behind)) || word in PLAIN_HOURS || SPOKEN_END.matchesAt(lower, behind) ||
                match.groupValues[1] in CZECH_AT && word in CZECH_HOURS ||
                // Nothing one speaks of is counted that far, and nobody says "o szesnastej notatce".
                hour != null && hour >= FIRST_BEHIND_NOON ||
                // "O siódmej wyłącz piekarnik": what is counted there would end like "notatce".
                word.endsWith(POLISH_AT) && NOT_COUNTED_BEHIND.matchesAt(lower, behind) ||
                // "Jutro o dziewiątej dentysta": right behind the day it is the time.
                DAY_BEFORE.containsMatchIn(lower.substring(0, match.range.first))
            if (hour == null || !ends) match.value else "${match.groupValues[1]} $hour:00"
        }
        // "Samstag Mittag" is twelve, unless an hour is said as well: "mittags um eins".
        if (!CLOCK.containsMatchIn(lower)) lower = lower.replace(MIDDAY, "$HALF_DAY:00")
        // "7 und 16 Uhr": the mark behind the second counts for both.
        return lower.replace(JOINED, "$1:00 $2")
    }

    /**
     * Whether the hour [word] behind "ab" and "na" is one, and does not count what stands behind it: "ab zehn Personen",
     * "na osiemnastą rocznicę". Behind the day it is one, "na jutro na dziewiątą wizyta", and so it is before a length:
     * "ab zehn eine Stunde".
     */
    private fun isEndOfHour(lower: String, at: Int, behind: Int, word: String): Boolean = when {
        // "Budík na pět", "na osm večer": the same word counts people as well.
        word in CZECH_HOURS -> PART_BEHIND.matchesAt(lower, behind) || WAKING.containsMatchIn(lower) && SPOKEN_END.matchesAt(lower, behind)
        COUNTED_BEHIND.matchesAt(lower, behind) -> false
        else -> SPOKEN_END.matchesAt(lower, behind) || CLAUSE_BEHIND.matchesAt(lower, behind) || LENGTH_BEHIND.matchesAt(lower, behind) ||
            ANY_DAY_BEFORE.containsMatchIn(lower.substring(0, at)) || word in SLAVIC_AFTER_NOON ||
            // "Nicht vor neun anrufen", "erst nach acht klingeln".
            NOT_YET.containsMatchIn(lower.substring(0, at)) && VERB_AT_END.matchesAt(lower, behind)
    }

    /** An hour in digits or as a word. */
    private fun hour(word: String): Int? = (word.toIntOrNull() ?: HOURS[word])?.takeIf { it in 0..23 }

    /** [text] as [clock] writes it. */
    internal fun clocked(text: String): String = clock(text)

    /** Whether [text] is one time of day and nothing else: "halb acht", "zehn vor sechs", "3 pm". */
    internal fun isTime(text: String): Boolean =
        listOf(text, "um $text").any { ONE_TIME.matches(clock(it).trim()) }

    private val ONE_TIME = Regex("""(?:um\s+)?\d{1,2}:\d{2}(?:\s*uhr)?""")

    /** Whether [word] is the name of an hour - "acht", "nine", "ósmej" once its accents are gone. */
    internal fun isHour(word: String): Boolean = word in HOURS

    /** Which hour [word] names. */
    internal fun hourNamed(word: String): Int? = HOURS[word]

    /** The minutes before or after an hour: "Viertel", "zwanzig", "10". */
    private fun minutes(word: String): Int? = if (word in QUARTERS) 15 else AssistantNumbers.of(word)?.takeIf { it in 1..59 }

    /** The hour before - "halb eins" is half past twelve. */
    private fun before(hour: Int): Int = when (hour) {
        0 -> 23
        1 -> HALF_DAY
        else -> hour - 1
    }

    private const val HALF_DAY = 12
    private const val FIRST_BEHIND_NOON = 13

    private val DOTTED_RANGE =
        Regex("""(?<![\d.])(\d{1,2})\.(\d{2})\s*(bis|-|–|to)\s*(\d{1,2})\.(\d{2})\s*uhr""")
    private val DOTTED_UHR = Regex("""(?<![\d.])(\d{1,2})\.(\d{2})(?=\s*uhr)""")
    private val DOTTED_AT = Regex("""\b(um|gegen|at|o|ve|v|kolem|okolo)\s+(\d{1,2})\.(\d{2})(?!\.?\d|\s*(?:zl|kc|euro?|eur|€|\$|%|proc|kg|km))""")
    private val DOTTED_MINUTES = Regex(
        """(?<![\d.,])([01]?\d|2[0-3])\.(1[3-9]|[2-5]\d)(?!\.?\d)""" +
                """(?!\s*(?:euro?|eur|€|\$|%|h\b|std|stunde|hour|kg|km|zl|kc|prozent))"""
    )

    /** "3 pm", "7:30 a.m." - but not the German "um 7 am Montag", "um 7 am 12.". */
    private val AM_PM = Regex(
        """(?<!\bum )\b(\d{1,2}|one|two|three|four|five|six|seven|eight|nine|ten|eleven|twelve)(?:[:.](\d{2}))?\s*""" +
                """(?!am\s+(?:montag|dienstag|mittwoch|donnerstag|freitag|samstag|sonnabend|sonntag|\d{1,2}\.|""" +
                """morgen|frueh|abend|nachmittag|vormittag|wochenende|ende|anfang))([ap])\.?m\b\.?"""
    )

    /** "Um genau elf", "at about six", "gegen circa acht": how exact an hour is meant does not change it. */
    private val EXACTLY = Regex(
        """\b(um|gegen|at|by|ab|v|ve|o|na|kolem)\s+(?:punkt|genau|exakt|puenktlich|spaetestens|fruehestens|ungefaehr|circa|ca\.?|etwa|about|around|exactly|precisely|roughly|""" +
            """approximately|rowno|rownej|dokladnie|okolo|mniej\s+wiecej|presne|zhruba|priblizne|nejpozdeji|najpozniej)\s+(?=[\da-z])"""
    )
    private val ISH = Regex("""\b(\d{1,2}(?::\d{2})?|$ENGLISH_HOURS)\s?-?ish\b""")

    /** "Punkt sechs wecken" - and "Punkt drei der Liste" is something else. */
    private val ON_THE_DOT = Regex(
        """\b(?:punkt|schlag)\s+(?=(?:\d{1,2}|eins|zwei|drei|vier|fuenf|sechs|sieben|acht|neun|zehn|elf|zwoelf)\b(?!\s+(?:der|des|von|vom|auf|aus|ist|sind|war|im|in)\b))"""
    )
    private val POINTS = Regex("""\b(?:loesch|streich|hak|abgehak|erledig|aender|entfern|ergaenz|lies|les|liste|tagesordnung|agenda|kapitel)\w*""")

    /** "Um 19h", "ve 20h", "ab 18h30". */
    private val SHORT_HOURS = Regex("""\b(um|gegen|ab|von|bis|at|from|until|till|by|v|ve|od|do|o|kolem|okolo)\s+(\d{1,2})\s?h(?:\s?([0-5]\d))?\b""")

    /** What says by how much as well as when: "um 2h verschieben", "bis 2h". */
    private val BY = setOf("um", "o", "by", "bis", "do", "until", "till")
    private val MOVED = Regex(
        """\b(?:verschieb|verschoben|verleg|verlaenger|kuerz|spaeter|frueher|przesun|przeloz|wydluz|skroc|pozniej|wczesniej|posun|prodluz|zkrat|pozdeji|postpone|delay|extend|push|""" +
            """move|later|earlier)\w*"""
    )

    /** "Alarm 0640", "train at 1430", "1545 Uhr": the way a timetable writes them. Where nothing says so it is a number like any other. */
    private val FOUR_DIGITS = Regex(
        """(?<![\d.,:/#-])(?!20[23]\d)([01]\d|2[0-3])([0-5]\d)(?![\d.,:/-]|\s*(?:euro|eur|€|\$|zl|kc|m\b|km|kg|g\b|punkt|schritt|steps|krok))(?:\s*(uhr|hrs|hours)\b)?"""
    )
    private val TIMETABLE = Regex(
        """\b(?:alarm|wake\w*|wecker|weck\w*|train|bus|ferry|leaves?|departs?|departure|arrives?|arrival|lands|boarding|zug|abfahrt|abflug|ankunft|budzik\w*|obudz\w*|pociag\w*|""" +
            """autobus\w*|odjazd|odlot|budik\w*|vzbud\w*|vlak\w*|odjezd|odlet)\b"""
    )
    private val AT_BEFORE = Regex("""\b(?:um|gegen|ab|bis|von|at|by|from|until|till|o|v|ve|od|do)\s$""")

    /** "Kurz vor acht", "shortly after nine": a few minutes off, and not the hour itself. */
    private val JUST_OFF by lazy {
        Regex(
            """\b(?:(kurz\s+vor|(?:just|shortly)\s+before|tuz\s+przed|krotko\s+przed|tesne\s+pred|kratce\s+pred)|(?:kurz\s+nach|(?:just|shortly)\s+after|tuz\s+po|krotko\s+po|tesne\s+po|kratce\s+po))""" +
                """\s+$HOUR(?!\s*$UNIT)"""
        )
    }
    private const val A_LITTLE = 5

    /** "O dwudziestej pierwszej", "ve dvacet dva": the three hours of the evening that take two words. */
    private val LATE_HOURS = Regex("""\b(?:dwudziest(?:ej|a)\s+(pierwszej|drugiej|trzeciej|pierwsza|druga|trzecia)|(?<=\bv[e]?\s)dvacet\s+(jedna|jednu|dva|dve|tri))\b""")
    private const val LATE_HOUR = 20
    private val ONES = mapOf(
        "pierwszej" to 1, "drugiej" to 2, "trzeciej" to 3, "pierwsza" to 1, "druga" to 2, "trzecia" to 3, "jedna" to 1, "jednu" to 1, "dva" to 2, "dve" to 2, "tri" to 3
    )

    /** The hours by name: what "um" and "at" take, and the forms Czech and Polish decline. */
    private val PLAIN_HOURS: Map<String, Int> = listOf(
        "eins", "zwei two", "drei three", "vier four", "fuenf five", "sechs six", "sieben seven",
        "acht eight", "neun nine", "zehn ten", "elf eleven", "zwoelf twelve"
    ).flatMapIndexed { at, names -> names.split(' ').map { it to at + 1 } }.toMap()
    private val HOURS: Map<String, Int> = PLAIN_HOURS + listOf(
        "ein one jedna jednu jedne pierwszej pierwsza", "dve druhe drugiej druga", "tri treti trzeciej trzecia",
        "ctyri ctvrte czwartej czwarta", "pet pate piatej piata", "sest seste szostej szosta", "sedm sedme siodmej siodma",
        "osm osme osmej osma", "devet devate dziewiatej dziewiata", "deset desate dziesiatej dziesiata",
        "jedenact jedenacte jedenastej jedenasta", "dvanact dvanacte dwunastej dwunasta"
    ).flatMapIndexed { at, names -> names.split(' ').map { it to at + 1 } }.toMap() + listOf(
        "dreizehn trzynastej trzynasta trinact", "vierzehn czternastej czternasta ctrnact", "fuenfzehn pietnastej pietnasta patnact",
        "sechzehn szesnastej szesnasta sestnact", "siebzehn siedemnastej siedemnasta sedmnact",
        "achtzehn osiemnastej osiemnasta osmnact", "neunzehn dziewietnastej dziewietnasta devatenact",
        "zwanzig dwudziestej dwudziesta dvacet", "einundzwanzig jednadvacet", "zweiundzwanzig dvaadvacet", "dreiundzwanzig triadvacet"
    ).flatMapIndexed { at, names -> names.split(' ').map { it to at + FIRST_BEHIND_NOON } } + listOf(
        // "Od devíti do jedenácti": Czech counts the ends of a span in the genitive.
        "jedne", "dvou", "tri", "ctyr", "peti", "sesti", "sedmi", "osmi", "deviti", "deseti", "jedenacti", "dvanacti", "trinacti", "ctrnacti", "patnacti",
        "sestnacti", "sedmnacti", "osmnacti", "devatenacti", "dvaceti"
    ).mapIndexed { at, name -> name to at + 1 } + listOf(
        // "Mezi osmou a desátou".
        "prvni", "druhou", "treti", "ctvrtou", "patou", "sestou", "sedmou", "osmou", "devatou", "desatou", "jedenactou", "dvanactou"
    ).mapIndexed { at, name -> name to at + 1 }

    private val TIME_WORDS: Set<String> by lazy {
        HOURS.keys + ENGLISH_HOURS.split('|').map { it + "ish" } + "mittag mittags midday mitternacht midnight noon poludnie poledne polnocy pulnoci".split(' ')
    }

    /** The hours behind noon, as Polish says what something is set for: nothing else is counted that far. */
    private val SLAVIC_AFTER_NOON = HOURS.filterValues { it >= FIRST_BEHIND_NOON }.keys.filter { it.endsWith("sta") }.toSet()

    /** The hours in the form Polish tells the time in, "piętnasta" - which is also the fifteenth of something. */
    private const val POLISH_HOURS = "pierwsza|druga|trzecia|czwarta|piata|szosta|siodma|osma|dziewiata|dziesiata|jedenasta|dwunasta|trzynasta|czternasta|pietnasta|" +
        "szesnasta|siedemnasta|osiemnasta|dziewietnasta|dwudziesta"

    /** "Basen w czwartek, osiemnasta trzydzieści". */
    private val NOMINATIVE_MINUTES by lazy { Regex("""(?<!\bza\s)\b($POLISH_HOURS|2[0-3])\s+(${AssistantNumbers.WORDS})(?!\s*$UNIT)""") }

    /** "Fryzjer we wtorek, piętnasta", "jutro dwunasta: obiad": between the day and the next mark. */
    private val NOMINATIVE_ALONE = Regex(
        """(?<=^|[,;:]\s|\b(?:jutro|pojutrze|dzis|dzisiaj|poniedzialek|wtorek|sroda|srode|czwartek|piatek|sobota|sobote|niedziela|niedziele)\s)($POLISH_HOURS)(?=\s*(?:$|[,.;:!?]))"""
    )

    /** What makes the number before it an amount or a date and not an hour. */
    private const val UNIT =
        """(?:tag|woche|monat|jahr|stunde|std|minute|min\b|h\b|day|week|month|year|hour|dn[iyu]|""" +
                """dzien|tyg|tyd|mies|mesic|hodin|godzin|minut|euro|eur\b|€|%|prozent|kg|km|mal\b|times\b|""" +
                """punkt|zeile|person|leute|platz|stueck|[.,]\d)"""
    private val UNIT_BEHIND = Regex("""\s*$UNIT""")
    private const val HOUR = """(\d{1,2}|[a-z]+)\b(?!:?\d)"""

    /** "halb acht", "v půl osmé", "wpół do ósmej" - half an hour before the hour named. */
    private val HALF_TO = Regex("""\b(?:halb|pul|wpol\s+do)\s+$HOUR(?!\s*$UNIT)""")

    /** "half past six" - and the British "at half six", which is the same and no German "halb sechs". */
    private val HALF_PAST = Regex(
        """\b(?:half\s+past|(?<=\b(?:at|by|around|about|till|until|before|after|from|to|tonight|tomorrow|today|morning|evening|afternoon|[a-z]{3,6}day)\s)half|""" +
            """^half(?=\s+(?:$ENGLISH_HOURS)\b))\s+$HOUR(?!\s*$UNIT)"""
    )

    private const val ENGLISH_HOURS = "one|two|three|four|five|six|seven|eight|nine|ten|eleven|twelve"

    /** "Alarm for five in the morning" - and "take one in the morning" counts pills. */
    private val PART_OF_DAY_BEHIND = Regex(
        """(?<!\b(?:take|takes|eat|drink|have|give|get|and|only|just|half|past|to)\s)(?<![\d:.])\b(\d{1,2}|$ENGLISH_HOURS)(?=\s+(?:o'?clock\s+)?(?:in\s+the\s+(?:morning|afternoon|evening)|at\s+night)\b)"""
    )

    /** "Friday, twenty to ten": from the bigger number to the smaller one nothing goes, so it needs no "at" before it. */
    private val TWENTY_TO = Regex("""\b(twenty(?:[\s-]five)?)(?:\s+minutes)?\s+to\s+($ENGLISH_HOURS)\b(?!\s*$UNIT)""")

    /** The words between a verb and the time in English: "ten to six" alone may be a range. */
    private const val AT_TIME = """(?<=\b(?:at|by|around|about|till|until|before|after)\s)"""
    private const val MINUTE_WORD = """(?:\s+(?:minuten?|minutes?|minut[ay]?))?"""

    /** "fünf nach halb acht", "10 vor halb 9". */
    private val OFF_HALF by lazy { Regex("""\b(${AssistantNumbers.PATTERN})$MINUTE_WORD\s+(vor|nach)\s+halb\s+$HOUR(?!\s*$UNIT)""") }

    /** "drei viertel acht", "ve tři čtvrtě na sedm". */
    private val THREE_QUARTERS_TO = Regex("""\b(?:drei\s?viertel|tri\s?ctvrte\s+na)\s+$HOUR(?!\s*$UNIT)""")

    /** "viertel acht" as it is said in the south and the east, "ve čtvrt na sedm". */
    private val QUARTER_TO = Regex("""\b(?:viertel|ctvrt\s+na)\s+$HOUR(?!\s*$UNIT)""")

    /** "Viertel nach 7", "zehn vor acht", "quarter to nine", "kwadrans po ósmej". */
    private val MINUTES_OFF by lazy {
        Regex(
            """\b(?:a\s+)?(viertel|quarter|kwadrans|ctvrt(?=\s+hodiny)|${AssistantNumbers.PATTERN})(?:\s+hodiny)?""" +
                """$MINUTE_WORD\s+(vor|nach|past|after|before|po|przed|pred|(?<=quarter\s)to)\s+$HOUR(?!\s*$UNIT)"""
        )
    }

    /** "at ten to six", "za piętnaście siódma", "za pět minut sedm". */
    private val MINUTES_TO by lazy {
        Regex("""(?:$AT_TIME(?=\S+(?:\s\S+){0,2}\sto\s)|\bza\s+(?!\S+\s+to\s))(kwadrans|${AssistantNumbers.PATTERN})$MINUTE_WORD(?:\s+to)?\s+$HOUR(?!\s*$UNIT)""")
    }

    /** "at six forty-five", "o siódmej piętnaście", "v sedm třicet". */
    private val HOUR_MINUTES by lazy {
        Regex("""(?<=\b(?:um|auf|at|by|around|for|o|na|v|ve)\s)(\d{1,2}|[a-z]+)\s+(${AssistantNumbers.WORDS})(?!\s*$UNIT)""")
    }
    private val QUARTERS = setOf("viertel", "quarter", "kwadrans", "ctvrt")
    private val BEFORE = setOf("vor", "to", "before", "przed", "pred")

    /** "9 Uhr", "neun Uhr", "9 Uhr 15", "acht Uhr dreißig den Zahnarzt", "v 14 hodin". */
    private val OCLOCK by lazy {
        Regex(
            """(?<![:\d.])\b(\d{1,2}|[a-z]+)\s*(?:uhr\b|o'?clock\b)(?:\s*([0-5]\d|${AssistantNumbers.WORDS})\b""" +
                // What goes on there is no thing that is counted, and no German plural ends in "t": "neun Uhr zehn kommt ...".
                """(?:(?!\s*[:.a-z])|(?=\s+(?:den|die|das|der|dem|ein|eine|einen|an|ans|am|mit|zum|zur|beim|bei|im|in|fuer|auf|und|bis|""" +
                """ich|wir|er|sie|es|du|ihr|man|mein\w*|unser\w*|muss|muessen|soll|sollen|kann|koennen|darf|will|wollen|wird|werden|sind|haben|habe|hab|bin|""" +
                """kommen|fahren|gehen|treffen|noch|bitte|dann|los|ab|nach|vor|von|wegen|(?!(?:blatt|bund|paket|brot)\b)[a-z]+t)\b)))?"""
        )
    }
    private val NAMED = Regex("""\b(?:mitternacht|midnight|noon|(?<=\bw\s)poludnie|(?<=\bv\s)poledne|(?<=\bo\s)(?:polnocy|pulnoci))\b""")
    private val NOON = setOf("noon", "poludnie", "poledne")
    private val MIDDAY = Regex("""\b(?:mittags|(?<=\b(?:am|heute|morgen|gegen|mittwoch|\w{2,7}tag)\s)mittag|midday)\b""")

    /** Two ends in words or already written as times, which [RANGE] reads only in digits. */
    private val SPAN = Regex(
        """\b(?:von|zwischen|from|between|od|miedzy|mezi)\s+(\d{1,2}(?::\d{2})?|[a-z]+)\s*(?:uhr\s+)?""" +
            """(?:bis|to|till|until|und|and|do|a|i)\s+(\d{1,2}(?::\d{2})?|[a-z]+)\b(?!:?\d|\.\d)(?!\s*$UNIT)"""
    )
    private val WRITTEN_SPAN_OF_DAY =
        Regex("""(?<![\d:.])(\d{1,2})(?:[:.](\d{2}))?\s*(?:to|till|until|-|–)\s*(\d{1,2})(?:[:.](\d{2}))?\s*([ap])\.?m\b\.?""")
    private const val MINUTES_PER_HOUR = 60
    private val SPAN_OF_DAY = Regex(
        """\b(?:from|between)\s+(\d{1,2}|[a-z]+)\s+(?:to|till|until|and)\s+(\d{1,2}|[a-z]+)\s*([ap])\.?m\b\.?"""
    )
    private val CZECH_AT = setOf("v", "ve", "kolem", "okolo")
    private const val CZECH_NUMBERS = "jednu|jedne|dve|tri|ctyri|pet|sest|sedm|osm|devet|deset|jedenact|dvanact"
    private val CZECH_HOURS = CZECH_NUMBERS.split('|').toSet()

    /** "um 9", "at nine", "o 9", "v 9 hodin", "ab zehn", "by five". */
    private val AT by lazy {
        val hours = HOURS.keys.sortedByDescending { it.length }.joinToString("|")
        val counting = FROM_OR_FOR.minus(listOf("ab", "na")).joinToString("|")
        Regex(
            """\b(um|gegen|at|around|o\s+godzinie|o\s+godz\.?|kolem|okolo|o|ve|v|ab(?=\s+[a-z])|na(?=\s+(?:$SLAVIC_HOURS|$CZECH_NUMBERS)\b)|(?:$counting)(?=\s+(?:$hours)\b))\s+""" +
                """(\d{1,2}|[a-z]+)\b(?!:?\d|\.\d)(?!\.?\s*$UNIT)"""
        )
    }

    /** What stands before an hour and before an amount alike: "ab zehn", "by five", "do ósmej". */
    private val FROM_OR_FOR = setOf("ab", "na", "bis", "vor", "nach", "by", "until", "till", "before", "after", "do", "po", "przed", "pred", "od")

    /** "V patnáct hodin", "od 8 do 10 hodin": behind these Czech tells the time with the word for hours - and the alarm "na sedm hodin". */
    private val CZECH_OCLOCK = Regex("""\b(v|ve|kolem|okolo|od|do|az|a|na)\s+(\d{1,2}|[a-z]+)\s+hodin(?:u|y|ou)?\b""")

    /** The hours something is set for, "budzik na siódmą", "budík na sedmou". */
    private const val SLAVIC_HOURS = "pierwsza|druga|trzecia|czwarta|piata|szosta|siodma|osma|dziewiata|dziesiata|jedenasta|dwunasta|trzynasta|czternasta|pietnasta|" +
        "szesnasta|siedemnasta|osiemnasta|dziewietnasta|dwudziesta|jednu|druhou|treti|ctvrtou|patou|sestou|sedmou|osmou|devatou|desatou|jedenactou|dvanactou"
    private val CLAUSE_BEHIND = Regex(
        """\s+(?:hab|habe|haben|bin|ist|sind|kommt|kommen|geht|gibt|steht|muss|muessen|soll|sollen|kann|darf|will|wird|werde|bis|im|in|am|an|auf|beim|bei|zum|zur|mit|ich|wir|und|frei|der|die|das|""" +
            """heute|morgen|zu\s+hause|fertig|daheim|nicht|today|tomorrow|tonight|on|at|please|and|or|i|we|the|if|is|are|will|should|musi|musze|muszy|bude|budu|musim|musi)\b"""
    )

    private val NOT_YET = Regex("""\b(?:nicht|erst|nie|niemals)\s+$""")
    private val VERB_AT_END = Regex("""\s+[a-z]+(?:en|eln|ern)\s*(?:$|[,.;!?])""")

    /** The end of an hour behind "o", and of what goes on there as no feminine noun does: "o siódmej trening", "o ósmej zebranie", "o dwunastej przyjdzie kurier". */
    private const val POLISH_AT = "ej"
    private val NOT_COUNTED_BEHIND = Regex(
        """\s+(?:[a-z]{2,}[a-df-hj-xz]|(?!(?:zmian|scian|scen|cen)ie\b)[a-z]+[ae]nie|przyjdzie|przyjedzie|przychodzi|przyjezdza|bedzie|jedzie|jade|jedziemy|idzie|ide|idziemy|musze|musimy|""" +
            """chce|chcemy|moge|mozemy|konczy|wychodze|wychodzimy|leci|gramy|dzwoni|spotykamy|zaczynamy|spotkajmy)\b"""
    )
    private val SPAN_BEFORE = Regex("""\bmezi\s+\S+\s$""")
    private val SPOKEN_END =
        Regex("""\s*(?:$|[,.?!:]|(?:rano|po|wieczorem|vecer|odpoledne|jutro|dzis|zitra|dnes|w|v|ve|o|z|ze|zeby|na|do)\b|(?:i|oraz|a|lub|nebo)\s+(?:o|v|ve|na)\b)""")

    /** "Ab neun zwei Stunden Garten": the hour ends where a length begins. */
    private val LENGTH_BEHIND = Regex("""\s+(?:fuer\s+)?(?:\d{1,3}|[a-z]+(?:\s+(?:halbe|viertel|dreiviertel))?)\s*(?:stunden?|std|minuten?|min|viertelstunde|dreiviertelstunde)\b""")
    private val PART_BEHIND = Regex("""\s+(?:rano|vecer|odpoledne|dopoledne|v\s+noci)\b""")

    /** What Polish counts through: "na osiemnastą rocznicę", "na trzecią stronę". */
    private val COUNTED_BEHIND = Regex("""\s+(?:rocznic|urodzin|stron|lekcj|minut|edycj|kolejk|klas|pozycj|czesc|wersj|rund|faz|lig|zmian)\w*""")
    private val DAY_BEFORE = Regex("""\b(?:jutro|pojutrze|dzis|dzisiaj|rano|wieczorem|poniedzialek|wtorek|srode|czwartek|piatek|sobote|niedziele)\s+$""")
    private val ANY_DAY_BEFORE = Regex(
        """\b(?:heute|morgen|uebermorgen|abend|frueh|mittag|nachmittag|vormittag|[a-z]*tag|today|tomorrow|tonight|morning|afternoon|evening|night|[a-z]*day|jutro|pojutrze|dzis|dzisiaj|rano|""" +
            """wieczorem|poniedzialek|wtorek|srod[eaay]|czwartek|piatek|sobot[eay]|niedziel[eaai]|dnes|zitra|pozitri|vecer|odpoledne|dopoledne|pondeli|utery|stred[ua]|ctvrtek|patek|sobot[ua]|nedel[ei]),?\s+$"""
    )
    private val NEXT_WORD = Regex("""\s+([a-z]{2,})\b""")

    /** What goes on behind a time and is not counted: "8 passt mir", "9 works for me", "7 bitte". */
    private val BEHIND_A_TIME = (
        "uhr bitte und oder bis passt waere wird ist geht ginge klingt reicht gut ok okay am im in ab abends morgens nachmittags vormittags mittags nachts frueh frueher dann rum herum circa ca " +
            "etwa aber wenn fuer mit bei beim zum zur auch schon lieber besser doch genau punkt heute morgen uebermorgen nicht statt anstatt ein draus daraus " +
            "please and or to till until is works would will sounds fits good fine great on at for with then but if sharp exactly today tomorrow tonight instead not it that oclock am pm " +
            "prosze lub albo do bedzie jest pasuje moze na we od dobrze rano wieczorem po jutro dzis dzisiaj dopiero raczej nie bo ale " +
            "prosim nebo az bude je sedi muze na ve od dobre rano vecer odpoledne dopoledne zitra dnes radsi ne ale kdyz"
        ).split(' ').toSet()
    private val ABOUT_OR_AT = setOf("o", "v", "ve")

    /** The case in which Polish and Czech speak of several things: "o 3 paczkach", "v 3 obchodech". */
    private val SEVERAL_BEHIND = Regex("""\s+[a-z]{2,}(?:ach|ech)\b""")
    private val JOINED = Regex("""(?<![\d:.])(\d{1,2})(\s+(?:und|oder|and|or)\s+(?:um\s+|at\s+)?\d{1,2}:\d{2})""")

    /** The hours of the night that are meant for the afternoon where nothing says otherwise. */
    private val SMALL_HOURS = 1..5

    /** What says that an early hour is meant: a part of the day, or getting up. */
    private val EARLY = Regex(
        """\b(?:frueh\w*|morgens|nachts|nacht|vormittags?|(?:am|jeden|\w+tag|mittwoch)\s+morgen|\w+tagmorgen|\w*wecke?r?|\w*wecken|aufstehen|aufwachen|wach|""" +
            """alarm|wake|get\s+(?:(?:me|us|him|her|them|the\s+kids)\s+)?up|morning|night|(?:\d|one|two|three|four|five)\s*a\.?m|rano|w\s+nocy|budzik\w*|obudz\w*|""" +
            """wstac|wstaje|wstawac|pobudk\w|budik\w*|vzbud\w*|vstavat|vstavam|budicek|v\s+noci|dopoledne|sonnenaufgang|sunrise|""" +
            // "Ich muss um zehn vor sechs raus" - and with the dog one goes at any time.
            """(?:ich\s+muss|muss\s+ich|wir\s+muessen|muessen\s+wir)\s+(?:(?!mit\b)[\w:]+\s+){0,6}raus|(?:be|am|are|is)\s+up\s+(?:at|by|before))\b"""
    )

    /** Whether [text] is about getting up: an hour said to it is one of the morning. */
    internal fun isAboutWaking(text: String): Boolean = WAKING.containsMatchIn(AssistantDates.normalize(text))
    private val WAKING = Regex("""\b(?:\w*wecke?r?|\w*wecken|aufstehen|alarm|wake|get\s+(?:(?:me|us)\s+)?up|budzik\w*|obudz\w*|wstac|budik\w*|vzbud\w*|vstavat)\b""")

    /** The parts of a day behind noon. */
    private val LATE = Regex(
        """\b(?:(?:heute|morgen|am|gestern|jeden|\w+tag|mittwoch)\s+(?:abend|nachmittag)|abends|nachmittags|""" +
                """\w+(?:tag|woch|sonn)(?:abend|nachmittag)|tonight|evening|afternoon|wieczor(?:em|a)?|po\s+poludniu|vecer|odpoledne)\b"""
    )
    private val NIGHTLY = Regex("""\b(?:nightly|(?:every|each|tomorrow|this|last|(?:mon|tues|wednes|thurs|fri|satur|sun)day)\s+night|jede\s+nacht)\b""")
    private val BEDTIME = 6..11
    private val EVENING = 6..10

    /** What nobody does at seven in the morning: "Elternabend um sieben", "dinner at eight". */
    private val IN_THE_EVENING = Regex(
        """\b(?:\w+abend(?:s|es)?|abend(?:essen|brot|mahl)|konzert|kino|theater|oper|party|stammtisch|kneipe|feuerwerk|chorprobe|bandprobe|dinner|supper|concert|cinema|""" +
            """movies?|theatre|opera|pub|drinks|fireworks|choir|band\s+practice|(?:quiz|game|games|movie|date|film)\s+night|parents\W*\s+(?:evening|meeting)|kolacj\w+|koncert\w*|kinie|""" +
            """kina|teatr\w*|imprez\w+|wywiadowk\w+|vecer[ei]\w*|divadl\w+|vecirek|vecirk\w+|tridni\s+schuzk\w)\b"""
    )

    /** "9-17 Uhr", which [RANGE] only reads with its spaces. */
    private val TIGHT_RANGE = Regex("""(?<![\d.-])(\d{1,2})[-–](\d{1,2})(?=(?::\d{2})?\s*uhr)""")
    private val AMOUNT_RANGE = Regex("""\b\d{1,2}\s*(?:bis|to|-|–)\s*\d{1,2}\s*$UNIT""")
    private val BARE = Regex("""(?:[a-z]+\s+)?(\d{1,4})\s*(?:uhr|h)""")

    private val CLOCK = Regex("""(?<![\d:])(\d{1,2}):(\d{2})(?!\d|:\d)""")
    private val LOOSE = Regex("""(?<![\d.,:a-z])\d{1,2}(?![\d:])""")
    private val ORDINAL_BEHIND = Regex("""(?:\.\s+[a-z]|(?:st|nd|rd|th)\b)""")
    private val WORD = Regex("""[a-z]+""")
    private val SPAN_OF_DAYS = Regex("""^\s*\.?\s*(?:bis|to|till|until|through|do|az|-|–|und|and|i|a)\s*(?:zum\s+|the\s+)?\d{1,2}\.?\s*([a-z]+)""")
    private val DATE_SHAPE = Regex("""\d{4}-\d{2}-\d{2}|\b\d{1,2}\.\d{1,2}\b(?:\.(?:\d{2,4}\b)?)?""")
    private const val GAP = " . "

    private const val PATTERN = "HH:mm"
}

/**
 * A length of time named in a sentence.
 *
 * **What this is for.** "Wie viele Stunden fehlen mir diese Woche auf 40?" is answerable from data
 * the app already has - the bookings of the week are one call away and adding them up is a sum. The
 * one thing that is **not** in any backend field is the 40: it is the person's own contract, and the
 * app does not know it. It stands in the question, though, and reading it out of there is the
 * difference between answering and asking back.
 *
 * So this reads a **target**, not a measurement. A number is one when a word beside it says so
 * ("40 Stunden", "8 Std", "38,5 h") or when the sentence puts it behind "auf" - the way anybody
 * phrases a target in German.
 */
object AssistantDurations {

    /** Source spans allow a follow-up to replace a target without discarding its date or topic. */
    internal fun targetRanges(text: String): List<IntRange> = text.lowercase().let { lower ->
        (lengths(lower) + minutes(lower)).map { it.first } +
            PREPOSITION.findAll(lower).filter { bounded(it) != null }.map { it.range }
    }

    internal fun withoutTarget(text: String): String {
        val ranges = targetRanges(text)
        return text.mapIndexed { index, character ->
            if (ranges.any { index in it }) ' ' else character
        }.joinToString("")
    }

    /**
     * The length of time [text] names, in minutes - or `null` when it names none.
     *
     * **Why the bounds.** "Arbeitszeit von 7 bis 16 Uhr auf 4711" names a cost unit behind "auf",
     * and reading that as four and a half months of working time would be worse than reading
     * nothing. A week has 168 hours; anything beyond that was not a length of time somebody meant.
     */
    fun target(text: String): Int? {
        val lower = text.lowercase()

        // "2 Stunden 30 Minuten" is one length: the minutes belong to the hours before them.
        val minutes = minutes(lower).firstOrNull()?.second
        lengths(lower).firstOrNull()?.let { return it.second + (minutes ?: 0) }
        minutes?.takeIf { it > 0 }?.let { return it }

        return PREPOSITION.find(lower)?.let(::bounded)
    }

    /** Whether [text] is a length of time and nothing else: "zwanzig Minuten", "half an hour". */
    internal fun isLength(text: String): Boolean = text.lowercase().trim().let { lower ->
        (lengths(lower) + minutes(lower)).any { it.first == lower.indices }
    }

    /** Every length [text] names, with where it stands and how many minutes it is. */
    internal fun spans(text: String): List<Pair<IntRange, Int>> = text.lowercase().let { lower -> lengths(lower) + minutes(lower) }

    /** Every length counted in hours, with where it stands. */
    private fun lengths(lower: String): List<Pair<IntRange, Int>> {
        if (!HOURLY.containsMatchIn(lower)) return emptyList()
        val found = mutableListOf<Pair<IntRange, Int>>()
        SHAPES.forEach { (shape, minutes) ->
            shape.findAll(lower).forEach { match ->
                val isFree = found.none { (range, _) -> match.range.first <= range.last && range.first <= match.range.last }
                minutes(match)?.takeIf { isFree && it in 1..MAX_HOURS * MINUTES_PER_HOUR }?.let { found += match.range to it }
            }
        }
        return found.sortedBy { it.first.first }
    }

    private fun minutes(lower: String): List<Pair<IntRange, Int>> =
        if (!MINUTELY.containsMatchIn(lower)) emptyList()
        else (MINUTES.findAll(lower).map { it to AssistantNumbers.of(it.groupValues[1]) } + MINUTES_LONG.findAll(lower).map { it to counted(AssistantDates.normalize(it.groupValues[1])) })
            .mapNotNull { (match, minutes) -> minutes?.let { match.range to it } }.toList()

    /** A number of hours in digits, or `null` when it is out of range. */
    private fun bounded(match: MatchResult): Int? {
        val whole = match.groupValues[1].toIntOrNull() ?: return null
        val written = match.groupValues.getOrNull(2).orEmpty()

        val fraction = written.toIntOrNull()
            ?.let { part -> part / PLACES[written.length.coerceAtMost(PLACES.lastIndex)] }
            ?: 0.0

        val hours = whole + fraction
        if (hours <= 0.0 || hours > MAX_HOURS) return null

        return (hours * MINUTES_PER_HOUR).toInt()
    }

    /** What the lengths of [SHAPES] are counted in, asked first: most sentences name none. */
    private val HOURLY = Regex("""stunde|std|st(?:ü|ue)ndig|\dh\b|\bh\b|hour|hodin|godzin|kwadrans""")
    private val MINUTELY = Regex("""min""")

    private const val HOUR = """(?:stunden?|std\.?|h\b|hours?|hodin\w*|godzin\w*)(?!\p{L})"""
    private const val START = """(?<![\p{L}\d])"""

    /**
     * The ways a length is said, the longer before what they contain, each with the minutes it is
     * worth. The words of all four languages in one expression: a length of time is the same thing
     * in each, and one list per language would be four places to forget "std" in.
     */
    private val SHAPES: List<Pair<Regex, (MatchResult) -> Int?>> by lazy {
        val number = AssistantNumbers.PATTERN
        val and = """\s+(?:und|and|i|a)\s+"""
        // "zwei Stunden zehn" ends there; "zwei Stunden zehn Kollegen helfen" does not.
        val end = """(?=\s*(?:$|[,.;!?]|(?:an|fuer|für|auf|ab|bitte|please|for|about|to|na|do|o|pro|und|and)\b))"""
        val shapes = mutableListOf<Pair<Regex, (MatchResult) -> Int?>>()
        fun shape(pattern: String, minutes: (MatchResult) -> Int?) {
            shapes += Regex(START + pattern) to minutes
        }
        fun MatchResult.count(group: Int): Int? = groupValues[group].takeIf { it.isNotEmpty() }?.let(AssistantNumbers::of)

        // "eine Stunde und eine Viertelstunde", "an hour and a quarter", "hodinu a čtvrt".
        shape("""(?:an?\s+)?($number|)\s*$HOUR$and(?:a\s+|eine\s+)?(?:quarter|viertelstunde|kwadrans|čtvrt|ctvrt)(?!\p{L})""") {
            (it.count(1) ?: 1) * MINUTES_PER_HOUR + QUARTER
        }
        shape("""(?:an?\s+)?($number|)\s*$HOUR$and(?:a\s+|eine\s+)?(?:half|halbe|pół|pol|půl|pul)(?!\p{L})""") {
            (it.count(1) ?: 1) * MINUTES_PER_HOUR + HALF
        }
        // "two and a half hours", "dwie i pół godziny", "zweieinhalb Stunden".
        shape("""($number)$and(?:a\s+)?(?:half|pół|pol|půl|pul)\s+$HOUR""") {
            it.count(1)?.let { hours -> hours * MINUTES_PER_HOUR + HALF }
        }
        // "Dreistündige Sitzung", "dwugodzinne zebranie", "půlhodinový hovor": the length is a quality of what is on.
        shape("""(\p{L}{2,}?|\d{1,2}(?:[.,]\d)?)[\s-]?(?:st(?:ü|ue)ndige[nmrs]?|godzinn\p{L}+|hodinov\p{L}+)(?!\p{L}|$WAGES)""") { hoursLong(it.groupValues[1]) }
        shape("""(?:godzinn\p{L}+|hodinov\p{L}+|(?:an?\s+)?hour-long)(?!\p{L}|$WAGES)""") { MINUTES_PER_HOUR }
        shape("""(\p{L}+?)einhalb\s+$HOUR""") { it.count(1)?.let { hours -> hours * MINUTES_PER_HOUR + HALF } }
        shape("""(?:anderthalb|półtorej|poltorej|p[ůu]l\s*druh[éeý])\s+$HOUR""") { MINUTES_PER_HOUR + HALF }
        shape(
            """(?:(?:eine[rn]?\s+)?drei\s?viertel\s?stunden?|three\s+quarters\s+of\s+an\s+hour|trzy\s+kwadranse|""" +
                """t[řr]i\s?[čc]tvrt[ěe]\s?hodin\w*)(?!\p{L})"""
        ) { 3 * QUARTER }
        shape(
            """(?:(?:ein(?:e|er)?\s+)?viertel\s?stunde|(?:a\s+)?quarter(?:\s+of\s+an)?\s+hour|kwadrans|[čc]tvrt\s?hodin\w*)(?!\p{L})"""
        ) { QUARTER }
        shape("""(?:(?:eine[rn]?\s+)?halben?\s+stunde|half[\s-]+(?:an\s+)?hour|pół\s+godziny|pol\s+godziny|p[ůu]l\s?hodin\w*)(?!\p{L})""") { HALF }
        shape("""(\d{1,3})(?:[.,](\d{1,2}))\s*$HOUR""", ::bounded)
        // "2 Stunden 10", "zwei Stunden und zehn" - with its minutes named they are added in [target].
        shape("""($number)\s*$HOUR\s+(?:und\s+|and\s+|i\s+|a\s+)?($number)$end""") {
            val rest = it.count(2)?.takeIf { minutes -> minutes in 1 until MINUTES_PER_HOUR } ?: return@shape null
            it.count(1)?.let { hours -> hours * MINUTES_PER_HOUR + rest }
        }
        shape("""($number)(?:\s*|-)$HOUR""") { it.count(1)?.let { hours -> hours * MINUTES_PER_HOUR } }
        // "Timer godzina piętnaście": what is measured there is a length and no time of day.
        shape("""(?<=(?:timer|minutnik|stoper|trwa|potrwa|zajmie|časovač|casovac|minutku|minutka|trvá|trva|potrvá|potrva|trvat)\s(?:na\s|asi\s|jakąś\s)?)(?:godzin[aęe]|hodin[auy])\s+(?:i\s+|a\s+)?($number)$end""") {
            it.count(1)?.takeIf { minutes -> minutes in 5 until MINUTES_PER_HOUR }?.let { minutes -> MINUTES_PER_HOUR + minutes }
        }
        // Czech and Polish leave the "one" out.
        shape("""(?:an?\s+hour|(?<=\b(?:na|za|o)\s)(?:godzinę|godzine|hodinu))(?!\p{L})""") { MINUTES_PER_HOUR }
        shapes
    }

    /** "30 Minuten", "zehn min", "a 90-minute lesson" - the same in all four languages. */
    private val MINUTES by lazy {
        Regex(START + "(" + AssistantNumbers.PATTERN + """)(?:\s*|-)(?:minuten?|minutes?|mins?|minut(?:[ayu]|ami|ach|ama)?)\b""")
    }

    /** "Zehnminütige Pause", "trzydziestominutowy spacer", "desetiminutová přestávka". */
    private val MINUTES_LONG = Regex(START + """(\p{L}{2,}?|\d{1,3})[\s-]?(?:min(?:ü|ue)tige[nmrs]?|minutow\p{L}+|minutov\p{L}+)(?!\p{L})""")

    /** What is counted by the hour and lasts none: "hodinová mzda", "hodinový manžel". */
    private const val WAGES = """\s+(?:sazb|mzd|odm[ěe]n|man[žz]el|ru[čc]i[čc]k|stawk)\p{L}*"""

    /** The minutes of what is [count] hours long, "drei", "anderthalb", "dwu", "půl" - or `null`. */
    private fun hoursLong(count: String): Int? {
        count.replace(',', '.').toDoubleOrNull()?.let { return (it * MINUTES_PER_HOUR).toInt() }
        val plain = AssistantDates.normalize(count)
        PARTS_OF_HOUR[plain]?.let { return it }
        // "Zweieinhalbstündig".
        val whole = plain.removeSuffix("einhalb")
        return counted(whole)?.let { it * MINUTES_PER_HOUR + if (whole == plain) 0 else HALF }
    }

    private val PARTS_OF_HOUR = mapOf(
        "halb" to HALF, "pol" to HALF, "pul" to HALF, "viertel" to QUARTER, "ctvrt" to QUARTER, "dreiviertel" to 3 * QUARTER, "tricvrte" to 3 * QUARTER,
        "anderthalb" to MINUTES_PER_HOUR + HALF, "poltora" to MINUTES_PER_HOUR + HALF, "puldruha" to MINUTES_PER_HOUR + HALF
    )

    /** The number in front of such a word, in the form it has there: "dwu", "trzydziesto", "pětačtyřiceti". */
    private fun counted(count: String): Int? = count.toIntOrNull() ?: AssistantNumbers.of(count) ?: JOINED[count]

    private val JOINED: Map<String, Int> by lazy {
        fun all(from: Int, step: Int, words: String) = words.split(' ').mapIndexed { at, forms -> forms.split('/').map { it to from + at * step } }.flatten()
        val ones = "jedno dwu/dvou trzy/tri cztero/ctyr piecio/peti szescio/sesti siedmio/sedmi osmio/osmi dziewiecio/deviti dziesiecio/deseti"
        val tens = all(20, 10, "dwudziesto/dvaceti trzydziesto/triceti czterdziesto/ctyriceti piecdziesiecio/padesati szescdziesiecio/sedesati") + ("dziewiecdziesiecio" to 90) + ("devadesati" to 90)
        val fives = tens.flatMap { (name, ten) -> listOf(name + "piecio", name + "peti", "peta$name").map { it to ten + 5 } }
        (all(1, 1, ones) + ("dwunasto" to 12) + ("dvanacti" to 12) + ("pietnasto" to 15) + ("patnacti" to 15) + tens + fives).toMap()
    }

    /**
     * A number behind the word that makes it a target: "auf 40", "na 40", "to 40".
     *
     * Deliberately without a unit - that is exactly the wording this exists for, and the bounds in
     * [bounded] are what keep a cost unit out of it.
     */
    private val PREPOSITION = Regex("""\b(?:auf|to|na)\s+(\d{1,3})(?:[.,](\d{1,2}))?\b(?![.,:]\d|\s*(?:[ap]\.?m\b|uhr\b|o'?clock\b))""")

    /** What a decimal place is worth, by how many digits were written. */
    private val PLACES = listOf(1.0, 10.0, 100.0)

    /** A week has this many hours; nothing beyond it was meant as a length of time. */
    private const val MAX_HOURS = 168

    private const val MINUTES_PER_HOUR = 60
    private const val HALF = 30
    private const val QUARTER = 15
}

/**
 * Every value a sentence carries.
 *
 * The readers run in a fixed order and each one reports what it finds; nothing is consumed, so a
 * caller that wants only days is not affected by one that wants numbers. Where the order matters -
 * a break time taken out before the working times are read - it is the caller's business, because
 * only the caller knows what its own numbers mean.
 */
object AssistantEntities {

    /** The readers the module brings. A host app may run its own beside them. */
    val extractors: List<AssistantEntityExtractor> = listOf(
        AssistantDayExtractor,
        AssistantDurationExtractor,
        AssistantTimeExtractor,
        AssistantNumberExtractor
    )

    /** Everything [extractors] find in one text. */
    fun read(text: String, today: LocalDate = Assistant.today()): List<AssistantEntity> =
        extractors.flatMap { it.extract(text, today) }
}