package com.nmd.assistantkit.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/**
 * Whether different wordings arrive as the same meaning.
 *
 * This is the layer the whole concept turns on: five ways of asking for a day off have to reduce to
 * one set of signals, or every rule above them has to be written five times.
 */
class AssistantSemanticsTest {

    private val index = AssistantFixture.index

    private val today = LocalDate.of(2026, 9, 18)

    private fun read(query: String) = AssistantSemantics.read(query, index, today)

    /** The sentence from the top of the concept, in the five shapes people say it in. */
    @Test
    fun `every wording of a leave request carries the same signals`() {
        val wordings = listOf(
            "Trag mir morgen Urlaub ein",
            "Erstelle mir fuer morgen einen Urlaubsantrag",
            "Ich moechte morgen frei nehmen",
            "Beantrage Urlaub fuer morgen",
            "Mach fuer morgen Urlaub"
        )

        val missing = wordings.filterNot { wording ->
            val meaning = read(wording)

            meaning.categories.any { it.isCreating } &&
                    AssistantSemanticCategory.DATE in meaning &&
                    AssistantSemanticCategory.SUBJECT in meaning
        }

        assertTrue(
            "Diese Formulierungen tragen nicht dieselben Signale: " + missing.joinToString(),
            missing.isEmpty()
        )
    }

    /** All five name the same day, and the day is read out - not guessed at by the matcher. */
    @Test
    fun `the date is read as a value and not as a word`() {
        assertEquals(
            listOf(today.plusDays(1).toString()),
            read("Trag mir morgen Urlaub ein").values(AssistantSemanticCategory.DATE)
        )
    }

    /** A refusal is a signal of its own, and it survives the stop words. */
    @Test
    fun `a refusal is recognised`() {
        assertTrue(read("Ich will keinen Urlaub beantragen").isNegated)
        assertFalse(read("Ich will Urlaub beantragen").isNegated)
    }

    /** Asking for a thing and cancelling it in the same breath is neither of the two. */
    @Test
    fun `asking and cancelling at once contradicts`() {
        assertTrue(read("Urlaub beantragen und doch wieder loeschen").contradicts)
        assertFalse(read("Urlaub beantragen").contradicts)

        // A cancel word on its own is no contradiction - there is nothing for it to contradict.
        assertFalse(read("Storniere das").contradicts)
    }

    /** A question is not an instruction, however many verbs stand in it. */
    @Test
    fun `a question is not a command`() {
        assertTrue(read("Wie beantrage ich Urlaub?").isQuestion)
        assertFalse(read("Wie beantrage ich Urlaub?").isCommand)
        assertTrue(read("Beantrage Urlaub").isCommand)
    }

    /**
     * A phrase is one signal and not two.
     *
     * "Frei nehmen" is the whole of what somebody said, and reading it as "frei" plus "nehmen"
     * would count the same evidence twice.
     */
    @Test
    fun `a phrase is read before its single words`() {
        val meaning = read("Ich moechte frei nehmen")
        val takes = meaning.tokens.count { it.category == AssistantSemanticCategory.TAKE }

        assertEquals(1, takes)
    }

    /** The word order is not what says anything - the same signals arrive either way. */
    @Test
    fun `the word order does not change the meaning`() {
        assertEquals(
            read("Urlaub beantragen fuer morgen").categories,
            read("Beantrage fuer morgen Urlaub").categories
        )
    }

    /** Nothing said, nothing read. */
    @Test
    fun `an empty input means nothing`() {
        assertTrue(read("   ").tokens.isEmpty())
        assertFalse(read("   ").isNegated)
    }
}