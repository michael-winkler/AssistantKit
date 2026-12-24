package com.nmd.assistantKitSample

import java.time.DayOfWeek
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** What the sample's reminder keeps of the sentence it was asked for with. */
class SampleFlowsTest {

    private val flow = ReminderCreateFlow()

    /** "Every Tuesday" names a day as well, and one Tuesday alone is not what was asked for. */
    @Test
    fun howOftenItComesBackStandsInTheSummary() {
        val values = flow.prefill("Erinnere mich jeden Dienstag um sieben an die Tonne")
        assertEquals(DayOfWeek.TUESDAY, LocalDate.parse(values["date"]).dayOfWeek)
        assertEquals(listOf("07:00", "jeden Dienstag", "Tonne"), listOf("time", "repeats", "text").map(values::get))
        assertTrue("not in the summary", flow.summary(values).any { it.slot == "repeats" })
        assertEquals("asked for what was said", null, flow.next(values))
    }

    /** Nobody is asked for it, and nothing stands there where nobody said so. */
    @Test
    fun whatComesOnceHasNoSuchLine() {
        val values = flow.prefill("Erinnere mich am Dienstag um sieben an die Tonne")
        assertFalse("repeats" in values)
        assertFalse(flow.summary(values).any { it.slot == "repeats" })
    }

    /** Yesterday's date without its year is next year's: nobody is reminded of what is over. */
    @Test
    fun aDayWithoutItsYearIsStillToCome() {
        val yesterday = LocalDate.now().minusDays(1)
        val values = flow.prefill("Erinnere mich am ${yesterday.dayOfMonth}.${yesterday.monthValue}. um sieben an die Tonne")
        assertEquals(yesterday.plusYears(1), LocalDate.parse(values["date"]))
    }

    /** Skipping the question how often takes the repetition away. */
    @Test
    fun whatComesBackCanBeMadeToComeOnce() {
        val values = flow.prefill("Erinnere mich jeden Dienstag um sieben an die Tonne") + ("repeats" to "")
        assertFalse(flow.summary(values).any { it.slot == "repeats" })
        assertTrue(flow.stepFor("repeats", values).optional)
    }
}
