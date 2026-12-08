package com.nmd.assistantkit.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/**
 * What a turn cost, and whether the figure is the real one.
 *
 * **Why this is worth a test at all.** A usage figure nobody checks is a figure that drifts: a
 * counter left behind when the reading was restructured, an average divided by the wrong number, a
 * field renamed on one side of the store. Every one of those is invisible - the screen still shows
 * a plausible number. So what is tested here is not that the numbers exist but that they are the
 * ones the matcher really produced.
 */
class AssistantUsageTest {

    private val index = AssistantFixture.index

    private val today = LocalDate.of(2026, 9, 18)

    private fun interpret(query: String) =
        AssistantEngine.interpret(query, index, today, conversation = CONVERSATION)

    /** The counts are the tokeniser's own - not an estimate taken afterwards. */
    @Test
    fun `the input tokens are the words that were said`() {
        val query = "Trag mir morgen Urlaub ein"
        val usage = interpret(query).usage

        assertEquals(AssistantEngine.tokenize(query).size, usage.inputTokens)
        assertEquals(
            AssistantSemantics.read(query, index, today).tokens.size,
            usage.semanticTokens
        )
    }

    /** The search space is the catalogue, and it is reported as what it is. */
    @Test
    fun `the compared wordings are the catalogue that was searched`() {
        val usage = interpret("Urlaub beantragen").usage

        assertEquals(index.skills.sumOf { it.keywords.size }, usage.comparedPhrases)
        assertEquals(index.help.size, usage.comparedTexts)
    }

    /** Nothing said, nothing counted - and no division by zero on the way. */
    @Test
    fun `an empty input costs nothing`() {
        val usage = interpret("   ").usage

        assertEquals(0, usage.inputTokens)
        assertEquals(AssistantUsageOutcome.UNKNOWN, usage.outcome)
        assertEquals(0, AssistantUsageTotals.of(emptyList()).averageInputTokens)
        assertEquals(0L, AssistantUsageTotals.of(emptyList()).averageMicroseconds)
    }

    /** The turn says what became of it, and which capability that was. */
    @Test
    fun `the turn carries its own answer`() {
        val acted = interpret("Urlaub beantragen").usage

        assertEquals(AssistantUsageOutcome.ACT, acted.outcome)
        assertEquals(AssistantFixture.request.id, acted.skill)
        assertTrue(acted.confidence > 0f)

        val refused = interpret("Ich will keinen Urlaub beantragen").usage

        assertEquals(AssistantUsageOutcome.CLARIFY, refused.outcome)

        val nothing = interpret("blablabla").usage

        assertEquals(AssistantUsageOutcome.UNKNOWN, nothing.outcome)
        assertNull(nothing.skill)
    }

    /** The reading and its figures come from the same pass - the answer is the plain one. */
    @Test
    fun `measuring changes nothing about the answer`() {
        listOf("Urlaub beantragen", "Resturlaub", "blablabla", "Einstempeln").forEach { query ->
            assertEquals(
                query,
                AssistantEngine.understand(query, index, today),
                interpret(query).result
            )
        }
    }

    /** Every turn is filed under the conversation it belongs to. */
    @Test
    fun `a turn knows its conversation`() {
        assertEquals(CONVERSATION, interpret("Urlaub beantragen").usage.conversation)
    }

    // ------------------------------------------------------------------- totals

    @Test
    fun `the totals add up what was measured`() {
        val turns = listOf(
            turn(conversation = 1L, input = 4, semantic = 3, micros = 100),
            turn(conversation = 1L, input = 2, semantic = 2, micros = 200),
            turn(conversation = 2L, input = 6, semantic = 5, micros = 300)
        )

        val totals = AssistantUsageTotals.of(turns)

        assertEquals(3, totals.turns)
        assertEquals(2, totals.conversations)
        assertEquals(12, totals.inputTokens)
        assertEquals(10, totals.semanticTokens)
        assertEquals(600L, totals.microseconds)
        assertEquals(4, totals.averageInputTokens)
        assertEquals(200L, totals.averageMicroseconds)
    }

    // ------------------------------------------------------------------- what was not understood

    /**
     * A sentence that reached nothing hands out the words it was made of.
     *
     * That tally is the only feedback this assistant has ever had: until now somebody rephrased or
     * gave up, and nobody who could have added the word ever heard about it.
     */
    @Test
    fun `an input that reaches nothing gives up its unknown words`() {
        val reading = AssistantEngine.interpret("Ich muss zum Doktor", index, today)

        assertEquals(AssistantUsageOutcome.UNKNOWN, reading.usage.outcome)
        assertTrue(reading.unknownWords.toString(), "doktor" in reading.unknownWords)
    }

    /** What the assistant does know is not in the list - that would bury what it does not. */
    @Test
    fun `a word the catalogue knows is not reported as unknown`() {
        val reading = AssistantEngine.interpret("Urlaub beantragen", index, today)

        assertTrue(reading.unknownWords.toString(), "urlaub" !in reading.unknownWords)
    }

    /** And no sentence is ever handed out - only the words, and each of them once. */
    @Test
    fun `only single words are reported`() {
        val reading = AssistantEngine.interpret("Doktor Doktor Zahnarzt", index, today)

        assertEquals(reading.unknownWords.distinct(), reading.unknownWords)
        assertTrue(reading.unknownWords.none { " " in it })
    }

    // ------------------------------------------------------------------- the store's mapping

    /** A turn survives being written down and read back, field for field. */
    @Test
    fun `a turn survives the store`() {
        val turn = turn(conversation = 7L, input = 5, semantic = 4, micros = 1234)
            .copy(skill = "vacation_request", confidence = 0.75f)

        val back = AssistantUsageJson.read(AssistantUsageJson.write(turn))

        assertNotNull(back)
        assertEquals(turn.at, back?.at)
        assertEquals(turn.conversation, back?.conversation)
        assertEquals(turn.inputTokens, back?.inputTokens)
        assertEquals(turn.semanticTokens, back?.semanticTokens)
        assertEquals(turn.comparedPhrases, back?.comparedPhrases)
        assertEquals(turn.comparedTexts, back?.comparedTexts)
        assertEquals(turn.microseconds, back?.microseconds)
        assertEquals(turn.outcome, back?.outcome)
        assertEquals(turn.skill, back?.skill)
        assertEquals(turn.confidence, back?.confidence ?: 0f, 0.0001f)
    }

    /** A list of turns likewise, and rubbish in the file costs nothing but the file. */
    @Test
    fun `an unreadable log is an empty log`() {
        val turns = listOf(turn(1L, 3, 2, 10), turn(2L, 4, 3, 20))

        assertEquals(turns, AssistantUsageJson.read(AssistantUsageJson.write(turns).toString()))
        listOf("not json", "[{}]").forEach { log ->
            assertEquals(log, emptyList<AssistantTurnUsage>(), AssistantUsageJson.read(log))
        }
    }

    private fun turn(conversation: Long, input: Int, semantic: Int, micros: Long) =
        AssistantTurnUsage(
            at = 1_000L + conversation,
            conversation = conversation,
            inputTokens = input,
            semanticTokens = semantic,
            comparedPhrases = 40,
            comparedTexts = 2,
            microseconds = micros,
            outcome = AssistantUsageOutcome.ACT
        )

    private companion object {

        const val CONVERSATION = 4711L
    }
}