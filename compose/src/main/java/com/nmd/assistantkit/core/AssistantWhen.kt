package com.nmd.assistantkit.core

import java.time.LocalDate

/**
 * Whether some words say when, and nothing else - "am Freitag um halb neun", "in einer halben
 * Stunde", "tomorrow at noon".
 *
 * The readers of days, times and lengths find their value anywhere in a sentence. Here it is the
 * other way round: these words, are they one? That is what tells the content of a reminder from the
 * day it is for, and a corrected day from the word beside it.
 */
internal object AssistantWhen {

    private data class Asked(val text: String, val today: LocalDate)

    private val days by lazy { AssistantMemo<Asked, Boolean>(MOST) { isOneDay(it.text, it.today) } }
    private val whens by lazy { AssistantMemo<Asked, Boolean>(MOST) { isOnlyWhen(it.text, it.today) } }
    private const val MOST = 512

    /** One day and no word besides: "Mittwoch", "nächsten Freitag", "3. April". */
    fun isDay(text: String, today: LocalDate): Boolean = days[Asked(text, today)]

    /** A day, a time, a span or how long until then, in any order: "Freitag von neun bis elf". */
    fun isWhen(text: String, today: LocalDate): Boolean = whens[Asked(text, today)]

    private fun isOneDay(text: String, today: LocalDate): Boolean {
        val dates = AssistantPeriods.words(text, today)
        val words = AssistantEngine.normalize(text).split(' ').filter { it.isNotBlank() }
        return words.isNotEmpty() && words.all { it in dates || it.all(Char::isDigit) && dates.isNotEmpty() } &&
            AssistantDates.days(text, today).size == 1
    }

    private fun isOnlyWhen(text: String, today: LocalDate): Boolean {
        val dates = AssistantPeriods.words(text, today)
        val clock = AssistantTimes.clocked(text)
        // "in einer halben Stunde", "za godzinę".
        AHEAD.find(clock)?.let { if (AssistantDurations.isLength(clock.substring(it.range.last + 1))) return true }
        val words = AssistantEngine.normalize(clock.replace(FIRST_DAY, "").replace(TIME, " $SAID ")).split(' ').filter { it.isNotBlank() }
        return words.any { it == SAID || it in dates } && words.all { it == SAID || it in dates || it in LINKS || AssistantContents.isDayPart(it) } &&
            words.last() !in LINKS
    }

    /** Stands for a time of day in the words. */
    private const val SAID = "0"
    private val TIME = Regex("""(?:(?<!\d)\d{1,2}:\d{2}(?:\s*-\s*\d{1,2}:\d{2})?)(?:\s*uhr)?""")

    /** "3. bis" in front of "7. April", which names the month of both. */
    private val FIRST_DAY = Regex("""\b\d{1,2}\.?\s*(?:bis|to|-|–|do|az)\s+(?:zum\s+)?(?=\d{1,2}\.)""")
    private val AHEAD = Regex("""^(?:in|za|within|innerhalb von)\s+""")
    private val LINKS = "am um an auf ab bis von vom zum den der dem im in fuer gegen nach at on by for from to until the of and w we v ve na o od do kolem okolo"
        .split(' ').toSet()
}
