package com.nmd.assistantkit.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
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
}