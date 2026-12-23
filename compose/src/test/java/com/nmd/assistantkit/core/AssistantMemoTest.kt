package com.nmd.assistantkit.core

import java.util.concurrent.atomic.AtomicInteger
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** What is remembered is what would have been worked out - once, and never without end. */
class AssistantMemoTest {

    @Test
    fun everyAnswerIsWorkedOutOnce() {
        val asked = AtomicInteger()
        val lengths = AssistantMemo<String, Int>(limit = 10) { asked.incrementAndGet(); it.length }
        repeat(3) { assertEquals(4, lengths["Note"]) }
        assertEquals(1, asked.get())
    }

    @Test
    fun itNeverGrowsBeyondItsLimit() {
        val asked = AtomicInteger()
        val squares = AssistantMemo<Int, Int>(limit = 10) { asked.incrementAndGet(); it * it }
        repeat(1_000) { assertEquals(it * it, squares[it]) }
        assertEquals(1_000, asked.get())
        // The first one went long ago; asked for again, it is the same answer.
        assertEquals(0, squares[0])
        assertEquals(1_001, asked.get())
    }

    @Test
    fun severalThreadsReadTheSame() {
        val lengths = AssistantMemo<String, Int>(limit = 50) { it.length }
        val right = AssistantParallel.map(8) { n ->
            (0 until 2_000).all { at -> "word$n${at % 200}".let { lengths[it] == it.length } }
        }
        assertTrue(right.all { it })
    }

    /** A keyword is taken apart once per language, not once and for all. */
    @Test
    fun theWordsOfASkillFollowTheWordsLeftOut() {
        val entry = AssistantSkillEntry(
            skill = AssistantSkill("lights", 0, 0, 0, AssistantAbility.OPEN, AssistantIcon.HELP),
            title = "The lights", description = "", keywords = listOf("turn the lights on")
        )
        assertEquals(listOf(listOf("turn", "the", "lights", "on")), entry.wordings(emptySet()).keywords)
        assertEquals(listOf(listOf("turn", "lights")), entry.wordings(setOf("the", "on")).keywords)
        assertEquals(setOf("lights"), entry.wordings(setOf("the")).title)
    }
}
