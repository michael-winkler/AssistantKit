package com.nmd.assistantkit.core

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * How the subword model learns: the same sentences give the same numbers whatever order a
 * catalogue lists them in, and one sentence more does not turn the readings of the others.
 */
class AssistantSubwordModelTest {

    private val documents = listOf(
        listOf("neue notiz anlegen", "notiz schreiben", "schreib mir das auf", "eine notiz erstellen"),
        listOf("wie viele notizen habe ich", "notizen anzeigen", "meine notizen", "zeig die liste der notizen"),
        listOf("erinnere mich morgen", "erinnerung stellen", "wecker auf sieben", "denk an den termin")
    ).map { sentences -> sentences.map { it.split(' ') } }

    private val probes = listOf("notiz anlegen bitte", "wie viele notizen sind da", "erinnere mich an den termin")
        .map { it.split(' ') }

    @Test
    fun `the order of the sentences does not change what is learnt`() {
        val listed = AssistantSubwordModel.train(documents)
        val reversed = AssistantSubwordModel.train(documents.map { it.reversed() })

        probes.forEach { words ->
            assertArrayEquals(listed.probabilities(words), reversed.probabilities(words), 1e-9)
        }
    }

    @Test
    fun `one sentence more leaves the other readings where they were`() {
        val before = AssistantSubwordModel.train(documents)
        val after = AssistantSubwordModel.train(
            documents.mapIndexed { k, sentences -> if (k == 2) sentences + listOf("erinnerung fuer heute abend".split(' ')) else sentences }
        )

        probes.forEach { words ->
            val was = before.probabilities(words).let { shares -> shares.indices.maxBy { shares[it] } }
            val now = after.probabilities(words).let { shares -> shares.indices.maxBy { shares[it] } }
            assertEquals("$words", was, now)
        }
    }

    /**
     * Words are left out while learning, and which ones hangs on the sentence and never on chance:
     * the same catalogue must read a sentence the same way on every phone and after every start.
     */
    @Test
    fun `learning twice gives the same model`() {
        val once = AssistantSubwordModel.train(documents)
        val again = AssistantSubwordModel.train(documents)

        probes.forEach { words ->
            assertArrayEquals(once.probabilities(words), again.probabilities(words), 0.0)
            assertArrayEquals(once.votes(words), again.votes(words), 0f)
        }
    }

    @Test
    fun `every network has one vote`() {
        val model = AssistantSubwordModel.train(documents)

        probes.forEach { words -> assertEquals("$words", 1f, model.votes(words).sum(), 1e-5f) }
        assertEquals("a sentence of the catalogue is no matter of opinion", 1f, model.votes(documents[0][0]).max(), 1e-5f)
        assertEquals(0, model.votes(emptyList()).size)
    }
}