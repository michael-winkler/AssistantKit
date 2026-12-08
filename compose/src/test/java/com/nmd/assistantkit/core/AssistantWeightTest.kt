package com.nmd.assistantkit.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/**
 * What a word is worth, by how few capabilities claim it.
 *
 * **The idea is not new and that is the point.** Weighting a term by its inverse document frequency
 * is how search has worked since the seventies, and the reason carries over exactly: a word six
 * capabilities carry says which **subject** was meant and nothing about which capability. Before
 * this, the difference had to be made up afterwards by hand - by the action bonus, by
 * `preferAction`, by a rule forbidding a word to stand in two keyword lists at all.
 */
class AssistantWeightTest {

    private val index = AssistantFixture.index

    private val today = LocalDate.of(2026, 9, 18)

    private val weights = AssistantWeights.of(index.skills)

    /** A word only one capability claims is worth more than one four of them share. */
    @Test
    fun `a distinctive word outweighs a shared one`() {
        val shared = weights.getValue("urlaub")
        val distinctive = weights.getValue("resturlaub")

        assertTrue("urlaub=$shared resturlaub=$distinctive", distinctive > shared)
    }

    /**
     * And it only ever adds.
     *
     * The classic formula weights a common word **down**, which would push plain nouns under the
     * threshold: "Urlaub" on its own has to keep opening the leave module. Running from 1 upwards
     * means nothing that used to be understood can stop being understood by this.
     */
    @Test
    fun `no word is ever worth less than it was`() {
        val below = weights.filterValues { it < 1f }

        assertTrue("Diese Wörter würden abgewertet: " + below.keys.joinToString(), below.isEmpty())
    }

    /** Without a catalogue there is nothing to weigh, and nothing breaks. */
    @Test
    fun `an empty catalogue weighs nothing`() {
        assertEquals(emptyMap<String, Float>(), AssistantWeights.of(emptyList()))
    }

    /** A hand-built index without weights scores exactly as it always did. */
    @Test
    fun `an index without weights behaves as before`() {
        val plain = index.copy(weights = emptyMap())

        listOf("Urlaub beantragen", "Resturlaub", "Einstempeln").forEach { query ->
            assertTrue(
                query,
                AssistantEngine.understand(query, plain, today) is AssistantUnderstanding.Act
            )
        }
    }

    /**
     * A date word is not a subject word.
     *
     * "Zeig mir die Arbeitszeiten der letzten Woche" landed on the week view the moment
     * distinctiveness started counting: "Woche" is distinctive there, and it was not a subject at
     * all but half of "letzte Woche". A period says **when**, never **what**.
     */
    @Test
    fun `a period does not decide the capability`() {
        val withPeriod = AssistantEngine.rank("Urlaub letzte Woche", index, today)
        val withoutPeriod = AssistantEngine.rank("Urlaub", index, today)

        assertEquals(
            "Der Zeitraum darf den Treffer nicht verschieben",
            withoutPeriod.firstOrNull()?.skill?.id,
            withPeriod.firstOrNull()?.skill?.id
        )
    }
}