package com.nmd.assistantkit.core

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/** What is on is asked for, told and called off without the word calendar. */
class AssistantAgendaTest {

    private val today = LocalDate.of(2026, 3, 11)

    @Test
    fun whatIsOnIsAskedFor() = listOf(
        "de" to "Was liegt morgen an?", "de" to "Hab ich am Samstag schon was vor?", "en" to "Am I free on Saturday?", "en" to "What's on tomorrow?",
        "pl" to "Co mam jutro?", "cs" to "Co mám zítra?"
    ).forEach { (language, said) -> assertTrue(said, AssistantAgenda.isMeant(said, language, today)) }

    @Test
    fun whatIsAskedAboutSomethingElseIsNot() = listOf(
        "de" to "Was kostet das morgen?", "en" to "Who called on Saturday?"
    ).forEach { (language, said) -> assertFalse(said, AssistantAgenda.isMeant(said, language, today)) }

    @Test
    fun whatTakesPlaceIsEntered() {
        listOf("de" to "Ich bin am Freitag um zwei beim Notar", "en" to "The electrician comes on Friday at two")
            .forEach { (language, said) -> assertTrue(said, AssistantAgenda.isEntered(said, language, today)) }
        assertFalse(AssistantAgenda.isEntered("Der Notar ist nett", "de", today))
    }

    @Test
    fun aPlanIsCleared() {
        assertTrue(AssistantAgenda.isCleared("Lösch meine Pläne für Samstag", "de", today))
        assertFalse(AssistantAgenda.isCleared("Lösch die Notiz für Samstag", "de", today))
    }

    @Test
    fun whatIsOverIsTold() {
        assertTrue(AssistantAgenda.isPast("Gestern war ich schwimmen", "de"))
        assertFalse(AssistantAgenda.isPast("Morgen gehe ich schwimmen", "de"))
    }

    /** What is on in town stands in nobody's calendar. */
    @Test
    fun whatIsOnInTownIsAnotherMatter() {
        assertTrue(AssistantAgenda.isAnywhere("Welche Konzerte gibt es in der Nähe?", "de"))
        assertFalse(AssistantAgenda.isAnywhere("Wann ist mein Konzert?", "de"))
    }
}
