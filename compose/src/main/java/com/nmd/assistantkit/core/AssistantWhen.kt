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

    /**
     * The day and the time [text] says where it says nothing else of its own: "mach halb zehn draus",
     * "make it ten", "dann am Freitag". `null` where another word is in it.
     */
    fun among(text: String, today: LocalDate): String? {
        val words = text.trim().split(SPACE)
        val isAround = words.map { word -> AssistantEngine.normalize(word).trim().let { it.isEmpty() || it in AROUND } }
        val first = words.indices.takeWhile { isAround[it] }.count()
        val last = words.indices.reversed().takeWhile { isAround[it] }.count().let { words.lastIndex - it }
        // The longest first: "at" and "for" stand around a time and are a part of it as well.
        for (from in 0..minOf(first, words.lastIndex)) {
            for (to in words.lastIndex downTo maxOf(from, last)) {
                val part = words.subList(from, to + 1).joinToString(" ").trim(',', '.', '!', '?', ';', ' ')
                if (isWhen(part, today)) return part
                // "Ten" is only read as a time where something says that it is one.
                if (AssistantTimes.isTime(part)) return if (AssistantTimes.times(part).isEmpty()) "um $part" else part
                // "Eight in the evening".
                if (AssistantTimes.isHour(AssistantEngine.normalize(part.substringBefore(' ')).trim()) && isWhen("at $part", today)) return "at $part"
            }
        }
        return null
    }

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

    private val SPACE = Regex("""\s+""")

    /** What is said around a value that takes the place of another. */
    private val AROUND = (
        "mach machen wir es das ihn sie draus daraus dann also und bitte lieber eher doch besser stell setz verschieb verschiebe leg aender auf jetzt mal " +
            "ist soll sollte waere hm aeh ja geht nehmen nimm sagen sag aendern kannst koennen koennten koenntest du auch gleich noch stattdessen rum herum " +
            "make it that set move change to then and please rather better should be is let s say lets instead can could we you " +
            "zmien zrob ustaw przesun na to wtedy prosze raczej lepiej niech bedzie zmen udelej nastav posun tak pak prosim radsi at bude"
        ).split(' ').toSet()

    /** Stands for a time of day in the words. */
    private const val SAID = "0"
    private val TIME = Regex("""(?:(?<!\d)\d{1,2}:\d{2}(?:\s*-\s*\d{1,2}:\d{2})?)(?:\s*uhr)?""")

    /** "3. bis" in front of "7. April", which names the month of both. */
    private val FIRST_DAY = Regex("""\b\d{1,2}\.?\s*(?:bis|to|-|–|do|az)\s+(?:zum\s+)?(?=\d{1,2}\.)""")
    private val AHEAD = Regex("""^(?:in|za|within|innerhalb von)\s+""")
    private val LINKS = "am um an auf ab bis von vom zum den der dem im in fuer gegen nach at on by for from to until the of and around about circa ca etwa ungefaehr roughly w we v ve na o od do kolem okolo"
        .split(' ').toSet()
}
