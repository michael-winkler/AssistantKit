package com.nmd.assistantkit.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/**
 * Answers to the assistant's own question.
 *
 * **What is being tested and what is not.** The values of an operation - from when, to when, which
 * cost unit - belong to the operation and are tested with it. What belongs here is the other half
 * of a conversation: the assistant asked which of several readings was meant, and the reply is a
 * word that means nothing on its own.
 */
class AssistantContextTest {

    private val index = AssistantFixture.index

    private val today = LocalDate.of(2026, 9, 18)

    private val asked = AssistantContext(
        query = "Ich will keinen Urlaub beantragen",
        pending = listOf(AssistantFixture.open, AssistantFixture.balance),
        doubt = AssistantDoubt.NEGATED
    )

    /** A reply to a question the assistant asked. */
    private fun answer(text: String, context: AssistantContext = asked) =
        AssistantContextResolver.answer(context, text, index, today)
            ?: AssistantContextResolver.followUp(context, text, index, today)

    /** With nothing pending there is nothing to resolve - the matcher has the input to itself. */
    @Test
    fun `without a question nothing is read into an answer`() {
        assertNull(answer("morgen", AssistantContext()))
    }

    /** Naming one of the offered readings settles it. */
    @Test
    fun `the named reading wins`() {
        val result = answer("Resturlaub")

        assertEquals(
            AssistantFixture.balance.id,
            (result as? AssistantUnderstanding.Act)?.skill?.id
        )
    }

    /** An authored example can settle one of the already displayed choices. */
    @Test
    fun `learned example resolves a natural clarification reply within the pending choices`() {
        val learned = index.copy(skills = index.skills.map { entry ->
            when (entry.skill) {
                AssistantFixture.request -> entry.copy(
                    trainingPhrases = listOf("freie tage erholung")
                )

                AssistantFixture.balance -> entry.copy(
                    trainingPhrases = listOf("verbleibende tage guthaben")
                )

                else -> entry
            }
        })

        // The request has to be one of the offered readings: the resolver never picks one that
        // was not offered (see "only what was offered can be chosen").
        val offered = asked.copy(
            pending = listOf(AssistantFixture.request, AssistantFixture.balance)
        )
        val result = AssistantContextResolver.answer(offered, "freie tage erholung", learned, today)

        assertEquals(AssistantFixture.request, (result as? AssistantUnderstanding.Act)?.skill)
    }

    /** What was not offered cannot be chosen by accident. */
    @Test
    fun `only what was offered can be chosen`() {
        assertNull(answer("einstempeln"))
    }

    /** A "doch" after a refusal can only mean the one thing that was offered. */
    @Test
    fun `agreement settles a question with a single reading`() {
        val single = asked.copy(pending = listOf(AssistantFixture.request))
        val result = answer("Doch", single)

        assertEquals(
            AssistantFixture.request.id,
            (result as? AssistantUnderstanding.Act)?.skill?.id
        )
    }

    /** With several readings, agreeing says nothing - the question stands. */
    @Test
    fun `agreement alone does not choose between several`() {
        assertNull(answer("Ja"))
    }

    /** "Nein" ends it, and nothing is carried out. */
    @Test
    fun `a refusal ends the question`() {
        assertTrue(answer("Nein") is AssistantUnderstanding.Unclear)
    }

    /**
     * A bare date answers the question it was asked after.
     *
     * The example from the concept, section 38: an operation was asked about, the reply is one
     * word, and that word is a day.
     */
    @Test
    fun `a bare date answers the pending question`() {
        val pending = asked.copy(pending = listOf(AssistantFixture.request))
        val result = answer("Morgen.", pending)

        assertEquals(
            AssistantFixture.request.id,
            (result as? AssistantUnderstanding.Act)?.skill?.id
        )
    }

    /** A whole sentence is a change of subject and goes to the matcher untouched. */
    @Test
    fun `a new sentence is not read as an answer`() {
        assertNull(answer("Stempel mich bitte morgen ein"))
    }

    // ------------------------------------------------------------------- follow-ups

    private val about = AssistantContext(
        query = "Zeig mir meine Arbeitszeit von dieser Woche",
        topic = AssistantFixture.balance
    )

    /** "Und letzte Woche?" is the same question with another period in it. */
    @Test
    fun `a follow up inherits the subject of the last answer`() {
        val result = answer("Und letzte Woche?", about)

        assertEquals(
            AssistantFixture.balance.id,
            (result as? AssistantUnderstanding.Act)?.skill?.id
        )
    }

    /** So is a bare period, with nothing joining it on. */
    @Test
    fun `a bare period inherits the subject too`() {
        assertTrue(answer("Naechste Woche", about) is AssistantUnderstanding.Act)
        assertTrue(answer("Am Montag", about) is AssistantUnderstanding.Act)
    }

    /** A word the assistant does not know is a change of subject, whatever else stands beside it. */
    @Test
    fun `an unknown word stops the subject being inherited`() {
        assertNull(answer("Wie ist das Wetter morgen", about))
        assertNull(answer("Und der Kaffee von gestern", about))
    }

    /** Without a value and without a joining word there is no follow-up, only an empty sentence. */
    @Test
    fun `an empty follow up is not one`() {
        assertNull(answer("asdfgh", about))
        assertNull(answer("hm", about))
    }

    /** With nothing said before, there is nothing to inherit. */
    @Test
    fun `without a subject nothing is inherited`() {
        assertNull(answer("Und letzte Woche?", AssistantContext()))
    }

    /**
     * Repeating something that writes is asked about first.
     *
     * A repeated read costs nothing; a repeated write would file a second request off a sentence
     * the user never finished.
     */
    @Test
    fun `an inherited write is confirmed and an inherited read is not`() {
        val write = answer("Und am Montag", about.copy(topic = AssistantFixture.request))
        val read = answer("Und am Montag", about)

        assertTrue(
            AssistantPolicy.confirms(
                AssistantFixture.request,
                (write as AssistantUnderstanding.Act).confidence
            )
        )
        assertFalse(
            AssistantPolicy.confirms(
                AssistantFixture.balance,
                (read as AssistantUnderstanding.Act).confidence
            )
        )
    }

    /** What the user chose themselves is not a guess. */
    @Test
    fun `a chosen reading carries full confidence`() {
        val result = answer("Resturlaub") as AssistantUnderstanding.Act

        assertEquals(1f, result.confidence, 0.001f)
    }

    /** Answered is answered: the context does not keep asking. */
    @Test
    fun `a cleared context waits for nothing`() {
        assertTrue(asked.isWaiting)
        assertTrue(!asked.cleared().isWaiting)
    }
}