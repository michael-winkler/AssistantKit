package com.nmd.assistantkit.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class AssistantDialogueTest {

    private val index = AssistantFixture.index
    private val today = LocalDate.of(2026, 9, 21)
    private val topic = AssistantContext().about(AssistantFixture.balance, "Resturlaub diese Woche auf 40 Stunden")
    private val pending = AssistantContext(
        query = "Urlaub morgen", pending = listOf(AssistantFixture.request, AssistantFixture.balance)
    )

    @Test
    fun `explicit selection wins over global recognition and retains original request`() {
        val turn = AssistantDialogue.interpret(pending, "das zweite", index, today)
        assertEquals(AssistantFixture.balance, (turn.reading.result as AssistantUnderstanding.Act).skill)
        assertTrue(turn.request.contains("morgen"))
        assertEquals(AssistantFixture.balance.id, turn.reading.usage.skill)
    }

    @Test
    fun `yes never guesses between multiple pending choices`() {
        val turn = AssistantDialogue.interpret(pending, "ja", index, today)
        assertTrue(turn.reading.result is AssistantUnderstanding.NeedsClarification)
        assertEquals(pending.query, turn.request)
    }

    /** A reply that names no candidate keeps the exact question instead of starting over. */
    @Test
    fun `unassigned clarification reply keeps the original choices and request`() {
        val turn = AssistantDialogue.interpret(pending, "asdfgh", index, today)
        val result = turn.reading.result as AssistantUnderstanding.NeedsClarification

        assertEquals(AssistantDoubt.REPHRASE, result.doubt)
        assertEquals(pending.pending, result.candidates)
        assertEquals(pending.query, turn.request)
    }

    /** A clear new request is still allowed to replace an earlier unanswered question. */
    @Test
    fun `clear new request replaces a pending clarification`() {
        val turn = AssistantDialogue.interpret(pending, "einstempeln", index, today)

        assertEquals(AssistantFixture.toggle, (turn.reading.result as AssistantUnderstanding.Act).skill)
        assertEquals("einstempeln", turn.request)
    }

    @Test
    fun `corrected intent replaces the previous topic without inheriting its values`() {
        val turn = AssistantDialogue.interpret(topic, "Nein, ich meinte Urlaub beantragen", index, today)
        val result = turn.reading.result as AssistantUnderstanding.Act

        assertEquals(AssistantFixture.request, result.skill)
        assertEquals("Urlaub beantragen", turn.request)
    }

    @Test
    fun `corrected clarification choice retains original request`() {
        val turn = AssistantDialogue.interpret(pending, "Nein, ich meinte den zweiten", index, today)

        assertEquals(AssistantFixture.balance, (turn.reading.result as AssistantUnderstanding.Act).skill)
        assertTrue(turn.request.contains("morgen"))
        assertFalse(turn.request.contains("meinte"))
    }

    @Test
    fun `negation inside a correction still blocks a write`() {
        val turn = AssistantDialogue.interpret(topic, "Nein, ich meinte keinen Urlaub beantragen", index, today)

        assertFalse((turn.reading.result as? AssistantUnderstanding.Act)?.skill == AssistantFixture.request)
    }

    @Test
    fun `a subject reply restores the preceding parameter only after rechecking the full request`() {
        val missingTopic = AssistantContext(unresolved = "morgen")
        val turn = AssistantDialogue.interpret(missingTopic, "Resturlaub", index, today)

        assertEquals(AssistantFixture.balance, (turn.reading.result as AssistantUnderstanding.Act).skill)
        assertEquals("morgen Resturlaub", turn.request)
        assertEquals(
            turn.request,
            AssistantContextResolver.completeTopic(
                missingTopic, "Resturlaub", AssistantFixture.balance, index, today
            )
        )
        assertNull(
            AssistantContextResolver.completeTopic(
                missingTopic, "Resturlaub", AssistantFixture.request, index, today
            )
        )
    }

    @Test
    fun `only safe parameter-only messages ask for a missing topic`() {
        assertTrue(AssistantContextResolver.needsTopic("morgen", index, today))
        assertFalse(AssistantContextResolver.needsTopic("Wetter morgen", index, today))
        assertFalse(AssistantContextResolver.needsTopic("Urlaub morgen", index, today))
        assertFalse(AssistantContextResolver.needsTopic("nicht morgen", index, today))
    }

    @Test
    fun `a date alone never selects the first of several pending choices`() {
        assertNull(AssistantContextResolver.answer(pending, "morgen", index, today))
    }

    @Test
    fun `changed period replaces old period while preserving independent target`() {
        val turn = AssistantDialogue.interpret(topic, "Und letzte Woche?", index, today)
        assertEquals(AssistantFixture.balance, (turn.reading.result as AssistantUnderstanding.Act).skill)
        assertEquals(AssistantPeriods.read("letzte Woche", today), AssistantPeriods.read(turn.request, today))
        assertTrue(turn.request.contains("40 Stunden"))
        assertFalse(turn.request.contains("diese Woche"))
    }

    @Test
    fun `successive followups retain the effective request`() {
        val first = AssistantDialogue.interpret(topic, "letzte Woche", index, today)
        val second = AssistantDialogue.interpret(topic.about(AssistantFixture.balance, first.request), "morgen", index, today)
        assertTrue(second.request.contains("40 Stunden"))
        assertEquals(today.plusDays(1), AssistantDates.day(second.request, today))
        assertFalse(second.request.contains("letzte Woche"))
    }

    @Test
    fun `a target correction preserves the previous period`() {
        val turn = AssistantDialogue.interpret(topic, "Und auf 35 Stunden?", index, today)
        assertEquals(AssistantFixture.balance, (turn.reading.result as AssistantUnderstanding.Act).skill)
        assertEquals(35 * 60, AssistantDurations.target(turn.request))
        assertEquals(AssistantPeriods.read("diese Woche", today), AssistantPeriods.read(turn.request, today))
    }

    @Test
    fun `calendar week number does not erase equal target number`() {
        val previous = topic.copy(query = "Resturlaub KW 40 auf 40 Stunden")
        val request = AssistantContextResolver.followUpQuery(previous, "letzte Woche", today)
        assertEquals(40 * 60, AssistantDurations.target(request))
        assertFalse(request.contains("KW"))
    }

    @Test
    fun `explicit date correction retains topic without retaining negation`() {
        val turn = AssistantDialogue.interpret(topic, "nein, letzte Woche", index, today)
        assertEquals(AssistantFixture.balance, (turn.reading.result as AssistantUnderstanding.Act).skill)
        assertFalse(turn.request.contains("nein"))
        assertTrue(turn.request.contains("40 Stunden"))
    }

    /**
     * A month name is a period like any other.
     *
     * The entity readers build no value out of a bare month - a day needs a number beside it - so
     * the follow-up saw nothing but a joining word and let the subject go. It is a parameter all
     * the same: [AssistantPeriods.words] knows it, and [AssistantContextResolver.followUpQuery]
     * replaces the old date with it.
     */
    @Test
    fun `a month name carries a follow up like any other period`() {
        val turn = AssistantDialogue.interpret(topic, "Und im September", index, today)
        assertEquals(AssistantFixture.balance, (turn.reading.result as AssistantUnderstanding.Act).skill)
        assertTrue(turn.request.contains("September"))
        assertFalse(turn.request.contains("diese Woche"))
    }

    @Test
    fun `refusal never becomes an inherited action`() {
        assertNull(AssistantContextResolver.followUp(topic, "nicht morgen", index, today))
        assertNull(AssistantContextResolver.followUp(topic, "und", index, today))
    }

    @Test
    fun `disabled context cannot run or shift ordinal positions`() {
        val turn = AssistantDialogue.interpret(pending, "das erste", index, today) { it != AssistantFixture.request }
        assertTrue(turn.reading.result is AssistantUnderstanding.Unclear)
        val followUp = AssistantDialogue.interpret(topic, "morgen", index, today) { it != AssistantFixture.balance }
        assertFalse((followUp.reading.result as? AssistantUnderstanding.Act)?.skill == AssistantFixture.balance)
    }

    @Test
    fun `date answer to a pending write still requires confirmation`() {
        val single = pending.copy(pending = listOf(AssistantFixture.request))
        val turn = AssistantDialogue.interpret(single, "morgen", index, today)
        val result = turn.reading.result as AssistantUnderstanding.Act
        assertTrue(AssistantPolicy.confirms(result.skill, result.confidence))
    }

    @Test
    fun `new topic wins over prior conversation`() {
        val turn = AssistantDialogue.interpret(topic, "einstempeln", index, today)
        assertEquals(AssistantFixture.toggle, (turn.reading.result as AssistantUnderstanding.Act).skill)
        assertEquals("einstempeln", turn.request)
    }
}