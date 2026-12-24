package com.nmd.assistantkit.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.DayOfWeek
import java.time.LocalDate

/**
 * Reading a period out of a sentence.
 *
 * This is the one piece of understanding the assistant does without asking back: whoever says
 * "trage mir Urlaub fuer diese Woche ein" has already given both dates, and a follow-up question
 * for something that was just said is exactly the detour the assistant exists to remove. If the
 * reading is wrong, it books the wrong days - silently, because the sentence looked understood.
 *
 * The dates are fixed rather than relative to today: a test that drifts with the calendar proves
 * nothing on a Monday and something else on a Sunday.
 */
class AssistantPeriodsTest {

    /** Wednesday, 10 June 2026 - a plain working day in the middle of a week. */
    private val wednesday = LocalDate.of(2026, 6, 10)

    @Test
    fun `this week runs from Monday to Sunday`() {
        val period = AssistantPeriods.read("zeige mir diese woche", wednesday)!!

        assertEquals(LocalDate.of(2026, 6, 8), period.from)
        assertEquals(LocalDate.of(2026, 6, 14), period.to)
        assertEquals(DayOfWeek.MONDAY, period.from.dayOfWeek)
    }

    /**
     * "Trage mir Urlaub fuer diese Woche ein" means Monday to Friday. Nobody requests leave for a
     * Sunday, and a request that includes one costs two days depending on the rules - in any case
     * not what was asked for.
     */
    @Test
    fun `working days cut the weekend away`() {
        val week = AssistantPeriods.read("diese woche", wednesday)!!.workingDays

        assertEquals(LocalDate.of(2026, 6, 8), week.from)
        assertEquals(LocalDate.of(2026, 6, 12), week.to)
        assertEquals(DayOfWeek.FRIDAY, week.to.dayOfWeek)
    }

    /**
     * The longer phrase has to be asked about first: "vorletzte Woche" contains "letzte Woche",
     * and "uebermorgen" contains "morgen".
     */
    @Test
    fun `the longer phrase wins`() {
        val beforeLast = AssistantPeriods.read("vorletzte woche", wednesday)!!
        assertEquals(LocalDate.of(2026, 5, 25), beforeLast.from)

        val afterTomorrow = AssistantPeriods.read("uebermorgen", wednesday)!!
        assertEquals(LocalDate.of(2026, 6, 12), afterTomorrow.from)
    }

    @Test
    fun `a sentence without a time returns nothing`() {
        assertNull(AssistantPeriods.read("zeige mir meine arbeitszeiten", wednesday))
    }

    /**
     * "Kopiere meinen Arbeitseintrag von heute auf morgen" names two days, and which is which
     * follows from the order and from nothing else.
     */
    @Test
    fun `two named days come in their order`() {
        val days = AssistantPeriods.days("kopiere meinen eintrag von heute auf morgen", wednesday)

        assertEquals(listOf(wednesday, LocalDate.of(2026, 6, 11)), days)
    }

    /** A bare number is not a date - otherwise a copy would land in the wrong week. */
    @Test
    fun `a number without a dot is not a date`() {
        assertEquals(emptyList<LocalDate>(), AssistantPeriods.days("20", wednesday))
    }

    @Test
    fun `written dates are read in both notations`() {
        assertEquals(
            listOf(LocalDate.of(2026, 9, 12)),
            AssistantPeriods.days("12.09.2026", wednesday)
        )
        assertEquals(
            listOf(LocalDate.of(2026, 9, 12)),
            AssistantPeriods.days("2026-09-12", wednesday)
        )
    }

    /** "Und im September?" - the whole of that month, asked on the phone and answered for today. */
    @Test
    fun `a month named on its own is that whole month`() {
        val period = AssistantPeriods.read("und im september", wednesday)!!

        assertEquals(LocalDate.of(2026, 9, 1), period.from)
        assertEquals(LocalDate.of(2026, 9, 30), period.to)
        assertEquals(LocalDate.of(2026, 5, 31), AssistantPeriods.read("im mai", wednesday)!!.to)
    }

    /** A day in front makes it a date, and a short month name needs its "im" to be one. */
    @Test
    fun `a day or an ordinary word is no month`() {
        assertNull(AssistantPeriods.read("schick mir die mail", wednesday))
        assertNull(AssistantPeriods.read("may i see my hours", wednesday))
        assertEquals(
            LocalDate.of(2026, 9, 21),
            AssistantDates.range("vom 21. september bis 25. september", wednesday)?.start
        )
    }

    private fun span(text: String) =
        AssistantPeriods.read(text, LocalDate.of(2026, 3, 11))?.let { "${it.from}..${it.to}" }

    /** "Morgen" behind a day or a greeting is the morning and not the day after. */
    @Test
    fun `the morning is no tomorrow`() {
        assertEquals("2026-03-11..2026-03-11", span("heute Morgen"))
        assertEquals("2026-03-11..2026-03-11", span("Guten Morgen, was steht heute an"))
        assertEquals("2026-03-16..2026-03-16", span("Montag Morgen"))
        assertEquals("2026-03-12..2026-03-12", span("morgen früh"))
    }

    @Test
    fun `a week named beside a weekday says which one`() {
        listOf("nächste Woche Freitag", "Freitag nächster Woche", "Friday next week").forEach {
            assertEquals(it, "2026-03-20..2026-03-20", span(it))
        }
        assertEquals("2026-03-06..2026-03-06", span("letzte Woche Freitag"))
    }

    @Test
    fun `weeks months and weekends ahead`() {
        assertEquals("2026-03-23..2026-03-29", span("übernächste Woche"))
        assertEquals("2026-04-01..2026-04-30", span("nächsten Monat"))
        assertEquals("2026-04-01..2026-04-30", span("next month"))
        assertEquals("2026-03-14..2026-03-15", span("am Wochenende"))
        assertEquals("2026-03-21..2026-03-22", span("nächstes Wochenende"))
        assertEquals("2025-12-01..2025-12-31", span("im Dezember 2025"))
    }

    @Test
    fun `a count goes back as well as ahead`() {
        listOf("vor drei Tagen", "3 days ago", "trzy dni temu", "před 3 dny").forEach {
            assertEquals(it, "2026-03-08..2026-03-08", span(it))
        }
        listOf("in a week", "za týden", "za tydzień").forEach {
            assertEquals(it, "2026-03-18..2026-03-18", span(it))
        }
        // "Za" is also what something is paid for.
        assertNull(span("ile płacę za abonamenty miesięcznie"))
    }

    /** Nobody switches to a date behind twelve, and a year is counted as a week is. */
    @Test
    fun `counting does not end at twelve`() {
        mapOf(
            "In fünfzehn Tagen läuft die Frist ab" to "2026-03-26", "In 90 Tagen kündigen" to "2026-06-09", "in siebzehn Wochen" to "2026-07-08", "in fourteen days" to "2026-03-25",
            "za osiemnaście dni wyjazd" to "2026-03-29", "před čtrnácti dny" to "2026-02-25", "In einem halben Jahr zur Zahnreinigung" to "2026-09-11",
            "in half a year" to "2026-09-11", "za pół roku" to "2026-09-11", "za půl roku" to "2026-09-11", "In two years renew the passport" to "2028-03-11",
            "za rok wymiana dowodu" to "2027-03-11", "tydzień temu" to "2026-03-04", "vor einem Jahr" to "2025-03-11"
        ).forEach { (said, day) -> assertEquals(said, "$day..$day", span(said)) }
    }

    /** Two weeks ago is when, and a year ago is what somebody wants to look back at: that word may still name the skill. */
    @Test
    fun `a year ago is a day and a subject`() {
        val today = LocalDate.of(2026, 3, 11)
        listOf("Zeig mir, was vor einem Jahr los war" to "jahr", "Where was I a year ago" to "year", "Gdzie byłam rok temu" to "rok").forEach { (said, word) ->
            assertFalse(said, word in AssistantPeriods.words(said, today))
        }
        assertTrue("wochen" in AssistantPeriods.words("Zeig mir, was vor zwei Wochen los war", today))
    }

    /** With their accents and in the case they are said in. */
    @Test
    fun `Polish and Czech days and weeks are read`() {
        listOf("ve středu", "w środę").forEach { assertEquals(it, "2026-03-11..2026-03-11", span(it)) }
        assertEquals("2026-03-15..2026-03-15", span("w niedzielę"))
        assertEquals("2026-03-16..2026-03-16", span("v pondělí"))
        listOf("w przyszłym tygodniu", "v příštím týdnu").forEach {
            assertEquals(it, "2026-03-16..2026-03-22", span(it))
        }
        assertEquals("2026-03-02..2026-03-08", span("zeszły tydzień"))
    }

    @Test
    fun `a word that only begins like a month is no date word`() {
        assertEquals(emptySet<String>(), AssistantPeriods.words("Mail an Anna", wednesday).toSet())
        assertEquals(emptySet<String>(), AssistantPeriods.words("may I see my notes", wednesday).toSet())
    }

    /** On a Wednesday "Montag bis Mittwoch" is no span that ends before it begins. */
    @Test
    fun `the last day of a span lies behind the first`() {
        assertEquals(listOf("2026-06-15", "2026-06-17"), AssistantDates.days("von Montag bis Mittwoch", wednesday).map { it.toString() })
    }

    /** "Since last week", "from next month": Polish and Czech bend the words of it. */
    @Test
    fun aWeekIsReadInItsOtherForms() {
        assertEquals("2026-03-16..2026-03-22", span("od przyszłego tygodnia"))
        assertEquals("2026-03-16..2026-03-22", span("od příštího týdne"))
        assertEquals("2026-03-09..2026-03-15", span("do końca tego tygodnia"))
        assertEquals("2026-04-01..2026-04-30", span("od příštího měsíce"))
    }
}
