package com.nmd.assistantkit.core

import com.nmd.assistantkit.text.UiText
import java.time.LocalDateTime
import org.junit.Assert.assertEquals
import org.junit.Test

/** What somebody usually asks at a time, and what is only chance. */
class AssistantHabitsTest {

    /** A Friday. */
    private val now = LocalDateTime.of(2026, 3, 13, 7, 30)

    @Test
    fun whatIsAskedOnMostDaysIsUsual() {
        val before = listOf(1L, 2, 3, 4).map { asked("Was steht heute an?", now.minusDays(it).plusMinutes(10 * it)) }
        assertEquals(listOf("Was steht heute an?"), usual(before))
        assertEquals("in the evening it is something else", emptyList<String>(), usual(before, now.withHour(19)))
        // Twice may be chance, and twenty times on one day is one day.
        assertEquals(emptyList<String>(), usual(before.take(2)))
        assertEquals(emptyList<String>(), usual(List(20) { asked("Was steht heute an?", now.minusDays(1).minusMinutes(it.toLong())) }))
    }

    /** Small words, marks and the case do not make it another request; it stands there as it was put last. */
    @Test
    fun theSameIsPutInManyWays() {
        val before = listOf("was steht heute an", "Was steht denn heute an?", "Was steht heute noch an, bitte").mapIndexed { at, text -> asked(text, now.minusDays(at + 1L)) }
        assertEquals(listOf("was steht heute an"), usual(before))
    }

    @Test
    fun whatIsAskedEveryFridayIsUsualOnFridays() {
        val before = listOf(1L, 2, 3).map { asked("Wie viele Stunden habe ich diese Woche?", now.minusWeeks(it)) }
        assertEquals(listOf("Wie viele Stunden habe ich diese Woche?"), usual(before))
        assertEquals(emptyList<String>(), usual(before, now.minusDays(1)))
        assertEquals("not in the fourth week without it", emptyList<String>(), usual(before, now.plusWeeks(3)))
    }

    @Test
    fun whatBelongsToWorkIsNotBroughtUpOnSunday() {
        val before = (1L..4).map { asked("Welche Aufgaben sind offen", now.minusDays(it)) }
        assertEquals(emptyList<String>(), usual(before, now.plusDays(2)))
        assertEquals(1, usual(before, now.plusDays(3)).size)
    }

    @Test
    fun whoHasTheAnswerDoesNotNeedTheQuestion() {
        val before = (1L..5).map { asked("Was steht heute an", now.minusDays(it)) }
        assertEquals(emptyList<String>(), usual(before + asked("was steht heute an", now.minusMinutes(20))))
        assertEquals(1, usual(before, now.plusDays(3)).size)
    }

    @Test
    fun whatIsMostUsualComesFirstAndNotAllOfIt() {
        fun daily(text: String, days: Int) = (1L..days).map { asked(text, now.minusDays(it)) }
        val before = daily("Zeig mir die Notizen", 3) + daily("Was steht heute an", 6) + daily("Wer hat heute Geburtstag", 5)
        assertEquals(listOf("Was steht heute an", "Wer hat heute Geburtstag"), usual(before))
    }

    /** Around midnight the clock begins anew, and the habit does not. */
    @Test
    fun aHabitGoesAcrossMidnight() {
        val late = LocalDateTime.of(2026, 3, 13, 0, 20)
        val before = listOf(2L, 3, 4).map { asked("Stell den Wecker auf sechs", late.minusDays(it).minusMinutes(50)) }
        assertEquals(1, usual(before, late).size)
    }

    /** A suggestion that was tapped is no sentence of theirs, and a long story is not told every day. */
    @Test
    fun onlyWhatWasSaidCounts() {
        val tapped = (1L..4).map { asked("Notizen", now.minusDays(it)).copy(isTyped = false) }
        val story = (1L..4).map { asked("Schreib auf, " + "dass es wieder spät geworden ist und ".repeat(4), now.minusDays(it)) }
        assertEquals(emptyList<String>(), usual(tapped + story))
    }

    private fun usual(before: List<AssistantConversation>, at: LocalDateTime = now) = AssistantHabits.of(before, at, small = setOf("was", "an", "denn")).map { it.question }

    private fun asked(text: String, at: LocalDateTime) =
        AssistantConversation(id = at.atZone(Assistant.clock().zone).toInstant().toEpochMilli(), title = UiText.DynamicString(text), lines = emptyList())
}
