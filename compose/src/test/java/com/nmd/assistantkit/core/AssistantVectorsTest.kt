package com.nmd.assistantkit.core

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AssistantVectorsTest {

    @Test
    fun `words of one meaning lie closer than words of another`() {
        val meeting = AssistantVectors.of("Termin vereinbaren")
        val appointment = AssistantVectors.of("Verabredung ausmachen")
        val bicycle = AssistantVectors.of("Fahrrad reparieren")

        assertTrue(AssistantVectors.similarity(meeting, appointment) > AssistantVectors.similarity(meeting, bicycle))
    }

    @Test
    fun `the meaning carries across languages`() {
        val german = AssistantVectors.of("Wie wird das Wetter morgen")
        val english = AssistantVectors.of("What will the weather be tomorrow")
        val other = AssistantVectors.of("Neue Notiz anlegen")

        assertTrue(AssistantVectors.similarity(german, english) > AssistantVectors.similarity(german, other))
    }

    @Test
    fun `a vector has unit length and the same text the same vector`() {
        val one = AssistantVectors.of("Zeig mir meine Notizen")
        val length = one.fold(0f) { sum, v -> sum + v * v }

        assertEquals(1f, length, 1e-4f)
        assertArrayEquals(one, AssistantVectors.of("Zeig mir meine Notizen"), 0f)
    }

    @Test
    fun `nothing known is no direction at all`() {
        assertTrue(AssistantVectors.of("").all { it == 0f })
        assertTrue(AssistantVectors.of("   ").all { it == 0f })
    }
}