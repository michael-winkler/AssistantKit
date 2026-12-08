package com.nmd.assistantkit.core

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Polish and Czech replace an ending where German adds one - the light stemmer reads both. */
class AssistantSlavicStemTest {

    @Test
    fun `case forms of one word are one word`() {
        listOf(
            "koszty" to "kosztow", "podrozy" to "podroze", "dokumenty" to "dokumentow",
            "prescasy" to "prescasu", "naklady" to "nakladu", "pracownikow" to "pracownikami"
        ).forEach { (word, token) ->
            assertTrue("$word / $token", AssistantEngine.isSameWord(word, token))
        }
    }

    /** Short words keep apart: five letters of stem have to stay. */
    @Test
    fun `short and different words stay apart`() {
        listOf("konto" to "konta", "kasse" to "kassa", "urlaub" to "urlaubsantrag", "termin" to "terminal")
            .forEach { (word, token) -> assertFalse("$word / $token", AssistantEngine.isSameWord(word, token)) }
    }
}