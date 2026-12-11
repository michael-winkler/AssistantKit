package com.nmd.assistantkit.core

import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.Calendar

/**
 * How the history sorts its conversations into days.
 *
 * The list is looked up with "what did I ask yesterday?", so the day headings are the part a reader
 * navigates by. Getting them wrong is not a cosmetic slip: an entry from last night filed under
 * "Heute" makes the reader doubt the list rather than the heading.
 *
 * The awkward case is deliberate here - **whole days, not elapsed hours**. Twenty minutes can span
 * a day boundary, and a conversation from 23:50 has to stay "yesterday" at 00:10.
 */
class AssistantDayBucketTest {

    /** Wednesday, 10 June 2026, 12:00. */
    private val now = at(2026, Calendar.JUNE, 10, 12, 0)

    private fun at(year: Int, month: Int, day: Int, hour: Int, minute: Int): Long =
        Calendar.getInstance().apply {
            clear()
            set(year, month, day, hour, minute)
        }.timeInMillis

    @Test
    fun `the same day is today`() {
        assertEquals(
            AssistantDayBucket.TODAY,
            assistantDayBucket(at(2026, Calendar.JUNE, 10, 0, 5), now)
        )
        assertEquals(
            AssistantDayBucket.TODAY,
            assistantDayBucket(at(2026, Calendar.JUNE, 10, 23, 55), now)
        )
    }

    /**
     * The case this is about: asked just before midnight, looked up just after it. Counted in
     * hours that would be twenty minutes - and therefore wrongly "today".
     */
    @Test
    fun `just before midnight stays yesterday`() {
        val justAfterMidnight = at(2026, Calendar.JUNE, 10, 0, 10)
        val lateYesterday = at(2026, Calendar.JUNE, 9, 23, 50)

        assertEquals(
            AssistantDayBucket.YESTERDAY,
            assistantDayBucket(lateYesterday, justAfterMidnight)
        )
    }

    @Test
    fun `the days before that lie in the last week`() {
        assertEquals(
            AssistantDayBucket.LAST_WEEK,
            assistantDayBucket(at(2026, Calendar.JUNE, 8, 9, 0), now)
        )
        assertEquals(
            AssistantDayBucket.LAST_WEEK,
            assistantDayBucket(at(2026, Calendar.JUNE, 4, 9, 0), now)
        )
    }

    @Test
    fun `everything older drops out at the end`() {
        assertEquals(
            AssistantDayBucket.OLDER,
            assistantDayBucket(at(2026, Calendar.JUNE, 1, 9, 0), now)
        )
        assertEquals(
            AssistantDayBucket.OLDER,
            assistantDayBucket(at(2025, Calendar.DECEMBER, 24, 9, 0), now)
        )
    }

    /** Across the turn of the year the arithmetic must not hang on the day of the year. */
    @Test
    fun `the turn of the year does not confuse the arithmetic`() {
        val newYear = at(2027, Calendar.JANUARY, 1, 10, 0)
        val newYearsEve = at(2026, Calendar.DECEMBER, 31, 18, 0)

        assertEquals(AssistantDayBucket.YESTERDAY, assistantDayBucket(newYearsEve, newYear))
        assertEquals(
            AssistantDayBucket.LAST_WEEK,
            assistantDayBucket(at(2026, Calendar.DECEMBER, 28, 9, 0), newYear)
        )
    }

    /**
     * The day is counted in the zone the host's clock names, not in the device's: 23:30 UTC is
     * already the next day in a zone two hours ahead. A history that counted in the device's zone
     * would put the entry on another day than the rest of the assistant.
     */
    @Test
    fun `the day is counted in the zone it is given`() {
        val utc = java.util.TimeZone.getTimeZone("UTC")
        val ahead = java.util.TimeZone.getTimeZone("GMT+02:00")
        val lateEvening = java.time.Instant.parse("2026-06-09T23:30:00Z").toEpochMilli()
        val noon = java.time.Instant.parse("2026-06-10T12:00:00Z").toEpochMilli()

        assertEquals(AssistantDayBucket.YESTERDAY, assistantDayBucket(lateEvening, noon, utc))
        assertEquals(AssistantDayBucket.TODAY, assistantDayBucket(lateEvening, noon, ahead))
    }
}