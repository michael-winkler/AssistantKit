package com.nmd.assistantkit.core

import com.nmd.assistantkit.core.AssistantDurations.minutes
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter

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
     */
    fun time(text: String): String? {
        val digits = text.filter { it.isDigit() }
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
        val match = RANGE.find(text.lowercase()) ?: return null
        val from = time(match.groupValues[1]) ?: return null
        val to = time(match.groupValues[2]) ?: return null

        return from to to
    }

    /**
     * Every time of day the text names, in the order they appear.
     *
     * An explicit range answers first, because it says which of the two is the start; two loose
     * times in a sentence do not.
     */
    fun times(text: String): List<String> {
        range(text)?.let { return listOf(it.first, it.second) }

        return text.lowercase()
            .split(SEPARATORS)
            .filter { it.matches(SHAPE) }
            .mapNotNull { time(it) }
    }

    private val SEPARATORS = Regex("""[^0-9:]+""")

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
    internal fun targetRanges(text: String): List<IntRange> =
        (NAMED.findAll(text.lowercase()) + PREPOSITION.findAll(text.lowercase()))
            .filter { minutes(it) != null }.map { it.range }.toList()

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

        NAMED.find(lower)?.let { match -> minutes(match)?.let { return it } }

        return PREPOSITION.find(lower)?.let(::minutes)
    }

    /** One match as minutes, or `null` when it is out of range. */
    private fun minutes(match: MatchResult): Int? {
        val whole = match.groupValues[1].toIntOrNull() ?: return null
        val written = match.groupValues.getOrNull(2).orEmpty()

        val fraction = written.toIntOrNull()
            ?.let { part -> part / PLACES[written.length.coerceAtMost(PLACES.lastIndex)] }
            ?: 0.0

        val hours = whole + fraction
        if (hours <= 0.0 || hours > MAX_HOURS) return null

        return (hours * MINUTES_PER_HOUR).toInt()
    }

    /**
     * A number with a word beside it that makes it a span.
     *
     * The words of all four languages in one expression: a length of time is the same thing in
     * each, and one list per language would be four places to forget "std" in.
     */
    private val NAMED = Regex(
        """\b(\d{1,3})(?:[.,](\d{1,2}))?\s*""" +
                """(?:stunden|stunde|std\.?|h\b|hours?|hodin\w*|godzin\w*)"""
    )

    /**
     * A number behind the word that makes it a target: "auf 40", "na 40", "to 40".
     *
     * Deliberately without a unit - that is exactly the wording this exists for, and the bounds in
     * [minutes] are what keep a cost unit out of it.
     */
    private val PREPOSITION = Regex("""\b(?:auf|to|na)\s+(\d{1,3})(?:[.,](\d{1,2}))?\b""")

    /** What a decimal place is worth, by how many digits were written. */
    private val PLACES = listOf(1.0, 10.0, 100.0)

    /** A week has this many hours; nothing beyond it was meant as a length of time. */
    private const val MAX_HOURS = 168

    private const val MINUTES_PER_HOUR = 60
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