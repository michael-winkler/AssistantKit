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
        // "2 bis 3 Tage" is an amount.
        if (UNIT_BEHIND.matchesAt(lower, match.range.last + 1)) return null
        val from = time(match.groupValues[1]) ?: return null
        val to = time(match.groupValues[2]) ?: return null

        return from to to
    }

    /**
     * Every time of day the text names, in the order they appear.
     *
     * An explicit range answers first, because it says which of the two is the start; two loose
     * times in a sentence do not. Next comes what is said to be a time - "um 9", "19.30 Uhr",
     * "halb acht", "3 pm" - and only without any of it a bare number counts, unless it belongs to
     * a date or an amount: "am 12.09. um 9 Uhr" began at twelve, and "in 3 Tagen" at three.
     */
    fun times(text: String): List<String> {
        range(text)?.let { return listOf(it.first, it.second) }

        val lower = clock(text)
        val said = CLOCK.findAll(lower).mapNotNull(::clockTime).toList()
        val found = said.ifEmpty {
            val plain = lower.replace(DATE_SHAPE, GAP).replace(AMOUNT_RANGE, GAP)
            LOOSE.findAll(plain)
                .filterNot { UNIT_BEHIND.matchesAt(plain, it.range.last + 1) || isDayOfMonth(plain, it) }
                .filter { it.value.matches(SHAPE) }
                .mapNotNull { time(it.value) }
                .toList()
        }

        return found.singleOrNull()?.let { listOf(afterNoon(it, text)) } ?: found
    }

    /** Whether the number belongs to a month beside it - "21. September", "September 21". */
    private fun isDayOfMonth(text: String, number: MatchResult): Boolean {
        val behind = text.substring(number.range.last + 1)
        if (ORDINAL_BEHIND.matchesAt(behind, 0)) return true
        val next = WORD.find(behind.removePrefix("."))?.value
        val before = WORD.findAll(text.substring(0, number.range.first)).lastOrNull()?.value
        return AssistantPeriods.monthOf(next) != null || AssistantPeriods.monthOf(before) != null
    }

    private fun clockTime(match: MatchResult): String? = runCatching {
        LocalTime.of(match.groupValues[1].toInt(), match.groupValues[2].toInt())
            .format(DateTimeFormatter.ofPattern(PATTERN))
    }.getOrNull()

    /** "Heute Abend um 8" is twenty hundred: the part of the day named beside one time settles it. */
    private fun afterNoon(time: String, text: String): String {
        val clock = LocalTime.parse(time)
        if (clock.hour !in 1..11 || !LATE.containsMatchIn(AssistantDates.normalize(text))) return time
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

    /** [text] with every spoken or marked time of day written as "7:30". */
    private fun clock(text: String): String {
        var lower = colons(AssistantDates.normalize(text)).replace(TIGHT_RANGE, "$1 - $2")

        fun rewrite(shape: Regex, time: (MatchResult) -> Pair<Int, Int>?) {
            lower = shape.replace(lower) { match ->
                val (hour, minute) = time(match) ?: return@replace match.value
                "%d:%02d".format(Locale.ROOT, hour, minute)
            }
        }

        rewrite(AM_PM) { m ->
            val hour = m.groupValues[1].toInt().takeIf { it in 1..HALF_DAY } ?: return@rewrite null
            (hour % HALF_DAY + if (m.groupValues[3] == "p") HALF_DAY else 0) to
                    (m.groupValues[2].toIntOrNull() ?: 0)
        }
        rewrite(HALF_TO) { m -> hour(m.groupValues[1])?.let { before(it) to 30 } }
        rewrite(HALF_PAST) { m -> hour(m.groupValues[1])?.let { it to 30 } }
        rewrite(MINUTES_OFF) { m ->
            val minutes = OFF[m.groupValues[1]] ?: m.groupValues[1].toIntOrNull()?.takeIf { it in 1..59 }
                ?: return@rewrite null
            val hour = hour(m.groupValues[3]) ?: return@rewrite null
            if (m.groupValues[2] in BEFORE) before(hour) to 60 - minutes else hour to minutes
        }
        rewrite(OCLOCK) { m -> hour(m.groupValues[1])?.let { it to (m.groupValues[2].toIntOrNull() ?: 0) } }
        rewrite(NAMED) { m -> (if (m.value == "noon") HALF_DAY else 0) to 0 }
        lower = AT.replace(lower) { match ->
            val word = match.groupValues[2]
            val hour = hour(word)
            // "O drugiej notatce" is about the second note: a spoken hour ends what it stands in.
            val ends = word.all { it.isDigit() } || word in PLAIN_HOURS || SPOKEN_END.matchesAt(lower, match.range.last + 1)
            if (hour == null || !ends) match.value else "${match.groupValues[1]} $hour:00"
        }
        // "7 und 16 Uhr": the mark behind the second counts for both.
        return lower.replace(JOINED, "$1:00 $2")
    }

    /** An hour in digits or as a word. */
    private fun hour(word: String): Int? = (word.toIntOrNull() ?: HOURS[word])?.takeIf { it in 0..23 }

    /** Whether [word] is the name of an hour - "acht", "nine", "ósmej" once its accents are gone. */
    internal fun isHour(word: String): Boolean = word in HOURS

    /** The hour before - "halb eins" is half past twelve. */
    private fun before(hour: Int): Int = when (hour) {
        0 -> 23
        1 -> HALF_DAY
        else -> hour - 1
    }

    private const val HALF_DAY = 12

    private val DOTTED_RANGE =
        Regex("""(?<![\d.])(\d{1,2})\.(\d{2})\s*(bis|-|–|to)\s*(\d{1,2})\.(\d{2})\s*uhr""")
    private val DOTTED_UHR = Regex("""(?<![\d.])(\d{1,2})\.(\d{2})(?=\s*uhr)""")
    private val DOTTED_AT = Regex("""\b(um|gegen|at)\s+(\d{1,2})\.(\d{2})(?!\.?\d)""")
    private val DOTTED_MINUTES = Regex(
        """(?<![\d.,])([01]?\d|2[0-3])\.(1[3-9]|[2-5]\d)(?!\.?\d)""" +
                """(?!\s*(?:euro?|eur|€|\$|%|h\b|std|stunde|hour|kg|km|zl|kc|prozent))"""
    )

    /** "3 pm", "7:30 a.m." - but not the German "um 7 am Montag". */
    private val AM_PM = Regex(
        """(?<!\bum )\b(\d{1,2})(?:[:.](\d{2}))?\s*([ap])\.?m\b\.?""" +
                """(?!\s+(?:montag|dienstag|mittwoch|donnerstag|freitag|samstag|sonnabend|sonntag|\d|""" +
                """morgen|frueh|abend|nachmittag|vormittag|wochenende|ende|anfang))"""
    )

    /** The hours by name: what "um" and "at" take, and the forms Czech and Polish decline. */
    private val PLAIN_HOURS: Map<String, Int> = listOf(
        "eins", "zwei two", "drei three", "vier four", "fuenf five", "sechs six", "sieben seven",
        "acht eight", "neun nine", "zehn ten", "elf eleven", "zwoelf twelve"
    ).flatMapIndexed { at, names -> names.split(' ').map { it to at + 1 } }.toMap()
    private val HOURS: Map<String, Int> = PLAIN_HOURS + listOf(
        "ein one jedna jedne pierwszej pierwsza", "dve druhe drugiej druga", "tri treti trzeciej trzecia",
        "ctyri ctvrte czwartej czwarta", "pet pate piatej piata", "sest seste szostej szosta", "sedm sedme siodmej siodma",
        "osm osme osmej osma", "devet devate dziewiatej dziewiata", "deset desate dziesiatej dziesiata",
        "jedenact jedenacte jedenastej jedenasta", "dvanact dvanacte dwunastej dwunasta"
    ).flatMapIndexed { at, names -> names.split(' ').map { it to at + 1 } }.toMap()

    /** What makes the number before it an amount or a date and not an hour. */
    private const val UNIT =
        """(?:tag|woche|monat|jahr|stunde|std|minute|min\b|h\b|day|week|month|year|hour|dn[iyu]|den\b|""" +
                """dzien|tyg|tyd|mies|mesic|hodin|godzin|minut|euro|eur\b|€|%|prozent|kg|km|mal\b|times\b|""" +
                """punkt|zeile|person|leute|platz|stueck|[.,]\d)"""
    private val UNIT_BEHIND = Regex("""\s*$UNIT""")
    private const val HOUR = """(\d{1,2}|[a-z]+)\b(?![:\d])"""

    /** "halb acht", "v půl osmé", "wpół do ósmej" - half an hour before the hour named. */
    private val HALF_TO = Regex("""\b(?:halb|pul|wpol\s+do)\s+$HOUR(?!\s*$UNIT)""")
    private val HALF_PAST = Regex("""\bhalf\s+past\s+$HOUR""")

    /** "Viertel nach 7", "zehn vor acht", "quarter to nine", "kwadrans po ósmej". */
    private val MINUTES_OFF = Regex(
        """\b(?:a\s+)?(viertel|quarter|kwadrans|fuenf|zehn|zwanzig|five|ten|twenty|\d{1,2})""" +
                """(?:\s+(?:minuten|minutes))?\s+(vor|nach|past|po|(?<=quarter\s)to)\s+$HOUR(?!\s*$UNIT)"""
    )
    private val OFF = mapOf(
        "viertel" to 15, "quarter" to 15, "kwadrans" to 15, "fuenf" to 5, "five" to 5,
        "zehn" to 10, "ten" to 10, "zwanzig" to 20, "twenty" to 20
    )
    private val BEFORE = setOf("vor", "to")

    /** "9 Uhr", "neun Uhr", "9 Uhr 15", "v 14 hodin", "o godzinie 9". */
    private val OCLOCK = Regex(
        """(?<![:\d.])\b(\d{1,2}|[a-z]+)\s*(?:uhr\b|o'?clock\b)(?:\s*([0-5]\d)\b(?!\s*[:.a-z]))?"""
    )
    private val NAMED = Regex("""\b(?:mitternacht|midnight|noon)\b""")

    /** "um 9", "at nine", "o 9", "v 9 hodin". */
    private val AT = Regex(
        """\b(um|gegen|at|around|o\s+godzinie|o\s+godz\.?|kolem|okolo|o|ve|v)\s+""" +
                """(?:(\d{1,2}|[a-z]+)\b(?![:\d])(?!\.\d)(?:(?<=\b(?:v|ve|kolem|okolo)\s\d{1,2})\s+hodin\w*|(?!\.?\s*$UNIT)))"""
    )
    private val SPOKEN_END =
        Regex("""\s*(?:$|[,.?!]|(?:rano|po|wieczorem|vecer|odpoledne|jutro|dzis|zitra|dnes|w|v|ve)\b)""")
    private val JOINED = Regex("""(?<![\d:.])(\d{1,2})(\s+(?:und|oder|and|or)\s+(?:um\s+|at\s+)?\d{1,2}:\d{2})""")

    /** The parts of a day behind noon. */
    private val LATE = Regex(
        """\b(?:(?:heute|morgen|am|gestern|\w+tag|mittwoch)\s+(?:abend|nachmittag)|abends|nachmittags|""" +
                """\w+(?:tag|woch|sonn)(?:abend|nachmittag)|tonight|evening|afternoon|wieczorem|po\s+poludniu|vecer|odpoledne)\b"""
    )

    /** "9-17 Uhr", which [RANGE] only reads with its spaces. */
    private val TIGHT_RANGE = Regex("""(?<![\d.-])(\d{1,2})[-–](\d{1,2})(?=(?::\d{2})?\s*uhr)""")
    private val AMOUNT_RANGE = Regex("""\b\d{1,2}\s*(?:bis|to|-|–)\s*\d{1,2}\s*$UNIT""")
    private val BARE = Regex("""(?:[a-z]+\s+)?(\d{1,4})\s*(?:uhr|h)""")

    private val CLOCK = Regex("""(?<![\d:])(\d{1,2}):(\d{2})(?![\d:])""")
    private val LOOSE = Regex("""(?<![\d.,:])\d{1,2}(?![\d:])""")
    private val ORDINAL_BEHIND = Regex("""(?:\.\s+[a-z]|(?:st|nd|rd|th)\b)""")
    private val WORD = Regex("""[a-z]+""")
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
    internal fun targetRanges(text: String): List<IntRange> =
        (NAMED.findAll(text.lowercase()) + PREPOSITION.findAll(text.lowercase()))
            .filter { minutes(it) != null }.map { it.range }.toList() +
                (MINUTES.findAll(text.lowercase()) + SPOKEN.findAll(text.lowercase())).map { it.range }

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
        val minutes = MINUTES.find(lower)?.groupValues?.get(1)?.toIntOrNull()
        NAMED.find(lower)?.let { match -> minutes(match)?.let { return it + (minutes ?: 0) } }
        SPOKEN.find(lower)?.let { match -> spoken(match)?.let { return it + (minutes ?: 0) } }
        minutes?.takeIf { it > 0 }?.let { return it }

        return PREPOSITION.find(lower)?.let(::minutes)
    }

    /** "eine halbe Stunde", "anderthalb Stunden", "two hours" in minutes. */
    private fun spoken(match: MatchResult): Int? = match.groupValues[1].let { count ->
        when {
            count.isEmpty() -> if ("dreiviertel" in match.value) 45 else 15
            else -> COUNTS.entries.firstOrNull { count in it.value }?.key
        }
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

    /** "30 Minuten", "10 min" - the same in all four languages. */
    private val MINUTES = Regex("""\b(\d{1,3})\s*(?:minuten?|minutes?|mins?|minut[ayu]?)\b""")

    /** A length written in words, by the minutes it is worth. */
    private val COUNTS: Map<Int, Set<String>> = mapOf(
        30 to setOf("halbe", "halben", "half an", "half", "pół", "pol", "půl", "pul"),
        60 to setOf("eine", "einer", "an", "one"),
        90 to setOf("anderthalb", "eineinhalb", "półtorej", "poltorej"),
        120 to setOf("zwei", "two", "dwie", "dvě", "dve"),
        150 to setOf("zweieinhalb"),
        180 to setOf("drei", "three", "trzy", "tři", "tri"),
        240 to setOf("vier", "four", "cztery", "čtyři", "ctyri")
    )
    private val SPOKEN = Regex(
        """(?<!\p{L})(?:(""" + COUNTS.values.flatten().sortedByDescending { it.length }.joinToString("|") +
                """)\s+(?:stunden?|hours?|hodin\w*|godzin\w*)|(?:drei)?viertelstunde)(?!\p{L})"""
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