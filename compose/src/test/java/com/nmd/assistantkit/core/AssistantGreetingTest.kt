package com.nmd.assistantkit.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * When a sentence is only a greeting.
 *
 * A plain "Hallo" was answered with "Das habe ich nicht verstanden". The
 * other side matters as much: a greeting in front of a question must not swallow the question.
 */
class AssistantGreetingTest {

    private val index = AssistantIndex(
        stopWords = AssistantVocabulary.words("ich,du,mir,noch,habe,wie,viel").toSet(),
        greetingWords = AssistantVocabulary.words("hallo,servus,moin,grüß,gott,guten,morgen,abend").toSet(),
        farewellWords = AssistantVocabulary.words("tschüss,gute,nacht,bis,bald,schönes,wochenende").toSet(),
        thanksWords = AssistantVocabulary.words("danke,vielen,dank,super").toSet()
    )

    /** "Gute Nacht" was answered "Hallo Max!" on the phone. */
    @Test
    fun `a goodbye and a thank you are told from a hello`() {
        mapOf(
            "Guten Abend" to AssistantSmallTalk.GREETING,
            "Gute Nacht" to AssistantSmallTalk.FAREWELL,
            "Tschüss" to AssistantSmallTalk.FAREWELL,
            "Bis bald!" to AssistantSmallTalk.FAREWELL,
            "Schönes Wochenende" to AssistantSmallTalk.FAREWELL,
            "Danke" to AssistantSmallTalk.THANKS,
            "Vielen Dank" to AssistantSmallTalk.THANKS,
            "Super, danke, tschüss" to AssistantSmallTalk.THANKS
        ).forEach { (text, kind) -> assertEquals(text, kind, AssistantEngine.smallTalk(text, index)) }
    }

    @Test
    fun `a thank you before a question is not small talk`() {
        listOf("Danke, wie viel Urlaub habe ich noch?", "Tschüss Arbeitszeit")
            .forEach { assertNull(it, AssistantEngine.smallTalk(it, index)) }
    }

    @Test
    fun `a greeting on its own is one`() {
        listOf("Hallo", "hallo!", "Servus", "Moin moin", "Grüß Gott", "Guten Morgen", "Hallo du")
            .forEach { assertTrue(it, AssistantEngine.isGreeting(it, index)) }
    }

    @Test
    fun `a greeting before a question is not one`() {
        listOf("Hallo, wie viel Urlaub habe ich noch?", "Moin, Arbeitszeit starten")
            .forEach { assertFalse(it, AssistantEngine.isGreeting(it, index)) }
    }

    @Test
    fun `fillers alone and nothing at all are no greeting`() {
        listOf("", "  ", "du", "?").forEach { assertFalse(it, AssistantEngine.isGreeting(it, index)) }
    }
}