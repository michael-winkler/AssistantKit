package com.nmd.assistantkit.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate

class AssistantDatesTest {

    private val today = LocalDate.of(2026, 9, 15)

    @Test
    fun `date variants have the same meaning across languages and flows`() {
        mapOf(
            today to listOf("heute", "today", "dnes", "dziś"),
            today.plusDays(1) to listOf("morgen", "tomorrow", "zítra", "jutro"),
            today.minusDays(1) to listOf("gestern", "yesterday", "včera", "wczoraj"),
            today.plusDays(2) to listOf("übermorgen", "uebermorgen", "pozítří", "pojutrze"),
            LocalDate.of(2026, 9, 12) to listOf("12.09.", "12.09.26", "12.09.2026", "2026-09-12")
        ).forEach { (expected, variants) ->
            variants.forEach { assertEquals(it, expected, AssistantDates.day(it, today)) }
        }
    }

    @Test
    fun `a range keeps both endpoints instead of choosing one relative word`() {
        listOf("Urlaub von heute bis morgen", "Urlaub today until tomorrow").forEach {
            assertEquals(today..today.plusDays(1), AssistantDates.range(it, today))
        }
        listOf(
            "Urlaub vom 12.09.2026 bis 20.09.2026",
            "Urlaub vom 2026-09-12 bis 2026-09-20", "Urlaub 12.09.-20.09."
        ).forEach {
            assertEquals(LocalDate.of(2026, 9, 12)..LocalDate.of(2026, 9, 20),
                AssistantDates.range(it, today))
        }
    }

    @Test
    fun `single relative days and named working weeks remain supported`() {
        assertEquals(today..today, AssistantDates.range("Mach mir heute Urlaub rein", today))
        assertEquals(LocalDate.of(2026, 9, 21)..LocalDate.of(2026, 9, 25),
            AssistantDates.range("Urlaub für nächste Woche", today))
    }

    /**
     * **A number and a month name are one date, dot or no dot.**
     *
     * The assistant asked "Für welchen Tag?", the answer was "23 September", and it replied that it
     * could do nothing with it: a bare number counted as a date only with the full stop of the
     * German ordinal behind it - which hardly anybody types, least of all into a one-word answer.
     */
    @Test
    fun `a day written out with its month is a date`() {
        val expected = LocalDate.of(2026, 9, 23)

        listOf(
            "23 September", "23. September", "23.September", "23 september",
            "September 23", "September 23rd", "23rd September",
            "am 23 September", "23 září", "23 wrzesień"
        ).forEach { assertEquals(it, expected, AssistantDates.day(it, today)) }
    }

    /**
     * And the month it belongs to is the one standing beside it, not the first in the sentence.
     *
     * "Vom 21. September bis 3. Oktober" used to take one month for the whole sentence and read
     * the third of *September* - a fortnight before the day that was asked for.
     */
    @Test
    fun `each day takes the month named next to it`() {
        assertEquals(
            LocalDate.of(2026, 9, 21)..LocalDate.of(2026, 10, 3),
            AssistantDates.range("Urlaub vom 21. September bis 3. Oktober", today)
        )

        assertEquals(
            LocalDate.of(2026, 9, 21)..LocalDate.of(2026, 9, 23),
            AssistantDates.range("Urlaub vom 21. bis 23. September", today)
        )
    }

    /**
     * A number without a dot only counts when the month stands right beside it.
     *
     * Otherwise every number in a sentence that names a month would become a date, and "trag 8
     * Stunden am 23. September ein" would book the eighth as well.
     */
    @Test
    fun `a loose number in a sentence with a month is no date`() {
        assertEquals(
            listOf(LocalDate.of(2026, 9, 23)),
            AssistantDates.days("trag 8 Stunden am 23. September ein", today)
        )
    }

    @Test
    fun `ambiguous or impossible dates remain questions`() {
        listOf("morgens", "20", "32.13.2026", "heute und morgen").forEach {
            assertNull(it, AssistantDates.day(it, today))
        }
        listOf(
            "Urlaub ab 12.09.2026", "Urlaub ab morgen", "Urlaub bis heute", "Urlaub morgens",
            "Urlaub vom 20.09.2026 bis 12.09.2026", "Urlaub heute morgen übermorgen"
        ).forEach { assertNull(it, AssistantDates.range(it, today)) }
    }

    /** The day the rollover was found on - late September, with Christmas still ahead. */
    private val autumn = LocalDate.of(2026, 9, 24)

    /** A day just after the holidays, when "21.12. bis 02.01." already lies behind. */
    private val january = LocalDate.of(2027, 1, 10)

    /**
     * **A span across New Year runs into the next year.**
     *
     * "Reicht mein Urlaub vom 21.12. bis 02.01.?" used to read the second of January of the
     * current year - a span that ended before it started, and so no span at all.
     */
    @Test
    fun `a span without years crosses new year instead of running backwards`() {
        val christmas = LocalDate.of(2026, 12, 21)..LocalDate.of(2027, 1, 2)

        listOf(
            "Reicht mein Urlaub vom 21.12. bis 02.01.?",
            "Urlaub vom 21. Dezember bis 2. Januar"
        ).forEach {
            assertEquals(it, christmas, AssistantDates.range(it, autumn))
            assertEquals(it, christmas, AssistantDates.range(it, autumn, ahead = true))
        }

        // The single days keep reading the current year - only the span knows better.
        assertEquals(
            listOf(LocalDate.of(2026, 12, 21), LocalDate.of(2026, 1, 2)),
            AssistantDates.days("vom 21.12. bis 02.01.", autumn)
        )

        // Asked in January, the same words mean the holidays just over - the nearer New Year.
        assertEquals(christmas, AssistantDates.range("vom 21.12. bis 02.01.", january))
    }

    /** A written year is never moved; the loose end follows it. */
    @Test
    fun `a written year stays and the loose end moves next to it`() {
        assertEquals(
            LocalDate.of(2026, 12, 21)..LocalDate.of(2027, 1, 2),
            AssistantDates.range("vom 21.12.2026 bis 02.01.", autumn)
        )
        assertEquals(
            LocalDate.of(2025, 12, 21)..LocalDate.of(2026, 1, 2),
            AssistantDates.range("vom 21.12. bis 02.01.2026", autumn, ahead = true)
        )
        assertNull(AssistantDates.range("vom 21.12.2026 bis 02.01.2026", autumn, ahead = true))
    }

    /**
     * **Leave lies ahead.** A span of loose dates that is already over means the next one - but
     * only for a question that can only be about the future. A report of hours keeps the year it
     * always read.
     */
    @Test
    fun `a question about the future moves a past span into the next year`() {
        val thisYear = LocalDate.of(2026, 1, 2)..LocalDate.of(2026, 1, 5)
        val nextYear = LocalDate.of(2027, 1, 2)..LocalDate.of(2027, 1, 5)

        assertEquals(thisYear, AssistantDates.range("vom 02.01. bis 05.01.", autumn))
        assertEquals(nextYear, AssistantDates.range("vom 02.01. bis 05.01.", autumn, ahead = true))
        assertEquals(
            thisYear,
            AssistantDates.range("vom 02.01.2026 bis 05.01.2026", autumn, ahead = true)
        )

        // Still running is not over: the rest of this September is this September.
        assertEquals(
            LocalDate.of(2026, 9, 20)..LocalDate.of(2026, 9, 30),
            AssistantDates.range("vom 20.09. bis 30.09.", autumn, ahead = true)
        )

        // The relative words were never loose.
        assertEquals(
            autumn.minusDays(1)..autumn.plusDays(1),
            AssistantDates.range("von gestern bis morgen", autumn, ahead = true)
        )
    }

    /** 15.09.2026 is a Tuesday; the Thursday after it is the 17th. */
    @Test
    fun `a start day and a number of days are a span of working days`() {
        assertEquals(
            LocalDate.of(2026, 9, 21)..LocalDate.of(2026, 9, 23),
            AssistantDates.range("Urlaub ab nächsten Montag für drei Tage", today)
        )
        // Thursday, Friday and Monday - a weekend in between is not taken off.
        assertEquals(
            LocalDate.of(2026, 9, 17)..LocalDate.of(2026, 9, 21),
            AssistantDates.range("Urlaub ab 17.09. für 3 Tage", today)
        )
        assertEquals(
            today.plusDays(1)..today.plusDays(2),
            AssistantDates.range("leave from tomorrow for two days", today)
        )
        // A length without a start is still a question.
        assertNull(AssistantDates.range("Urlaub für drei Tage", today))
    }

    @Test
    fun `the last days are the ones already over`() {
        val working = AssistantPeriods.read("die letzten drei Arbeitstage", today)
        // Monday, Friday, Thursday - the weekend is skipped, today is not counted.
        assertEquals(LocalDate.of(2026, 9, 10), working?.from)
        assertEquals(LocalDate.of(2026, 9, 14), working?.to)

        val calendar = AssistantPeriods.read("Stunden der letzten 5 Tage", today)
        assertEquals(LocalDate.of(2026, 9, 10), calendar?.from)
        assertEquals(LocalDate.of(2026, 9, 14), calendar?.to)

        val english = AssistantPeriods.read("hours of the last two working days", today)
        assertEquals(LocalDate.of(2026, 9, 11), english?.from)
        assertEquals(LocalDate.of(2026, 9, 14), english?.to)
    }

    /** Every one of these was read as another day, or as none. */
    @Test
    fun `months in the forms they are written in`() {
        mapOf(
            "5. července" to LocalDate.of(2026, 7, 5),
            "5. června" to LocalDate.of(2026, 6, 5),
            "3 marca" to LocalDate.of(2026, 3, 3),
            "12 grudnia" to LocalDate.of(2026, 12, 12),
            "21. Sept" to LocalDate.of(2026, 9, 21),
            "3. Januar 2027" to LocalDate.of(2027, 1, 3)
        ).forEach { (text, day) -> assertEquals(text, day, AssistantDates.day(text, today)) }
        assertNull(AssistantDates.day("Schick 3 Mails", today))
    }

    @Test
    fun `a clock time with a dot is no date`() {
        assertEquals(listOf(today.plusDays(1)), AssistantDates.days("morgen um 8.10 Uhr", today))
    }

    @Test
    fun `both ends lie in the week named`() {
        val monday = today.with(java.time.temporal.TemporalAdjusters.next(java.time.DayOfWeek.MONDAY))
        val range = AssistantDates.range("von Montag bis Mittwoch nächste Woche", today)
        assertEquals(monday, range?.start)
        assertEquals(monday.plusDays(2), range?.endInclusive)
    }

    /** Said in words, a day has no year either, and is moved like one in digits. */
    @Test
    fun aDaySaidInWordsIsStillToCome() {
        val december = LocalDate.of(2026, 12, 20)
        listOf("am ersten Januar", "on the first of January", "January first", "am 1. Januar").forEach {
            assertEquals(it, LocalDate.of(2027, 1, 1), AssistantDates.day(it, december, ahead = true))
        }
        assertEquals(LocalDate.of(2026, 1, 1), AssistantDates.day("am ersten Januar 2026", december, ahead = true))
        assertEquals(LocalDate.of(2026, 12, 21)..LocalDate.of(2027, 1, 2), AssistantDates.range("vom einundzwanzigsten Dezember bis zweiten Januar", december))
    }

    /** One year stands for both ends of a span, wherever it is written. */
    @Test
    fun theYearOfOneEndIsTheYearOfTheOther() {
        val march = LocalDate.of(2026, 3, 11)
        assertEquals(LocalDate.of(2027, 4, 3)..LocalDate.of(2027, 4, 7), AssistantDates.range("vom 3.4. bis 7.4.2027", march))
        assertEquals(LocalDate.of(2025, 4, 3)..LocalDate.of(2025, 4, 7), AssistantDates.range("vom 3.4.2025 bis 7.4.", march))
    }
}
