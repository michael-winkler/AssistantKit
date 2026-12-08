package com.nmd.assistantkit.core

import com.nmd.assistantkit.text.UiText
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Searching the history the way people type on a telephone. */
class AssistantConversationSearchTest {

    private fun conversation(vararg lines: String) = AssistantConversation(
        id = 1L,
        title = UiText.DynamicString(lines.first()),
        lines = lines.mapIndexed { index, line ->
            AssistantHistoryLine(isUser = index % 2 == 0, text = UiText.DynamicString(line))
        }
    )

    private val resolve: (UiText) -> String = { (it as UiText.DynamicString).value }

    @Test
    fun `umlauts and accents are found either way`() {
        val overtime = conversation("Wie viele Überstunden habe ich?", "Überstundenkonto: -2h 15min")
        val payslip = conversation("Kde je moje výplatní páska", "Výplatní pásky nejsou v aplikaci.")

        assertTrue(overtime.matches("ueberstunden", resolve))
        assertTrue(payslip.matches("vyplatni", resolve))
        assertFalse(overtime.matches("urlaub", resolve))
    }

    /** A follow-up deeper in the conversation is what is remembered - it is searched as well. */
    @Test
    fun `a later line of the conversation is found`() {
        val talk = conversation("Wie viele Überstunden habe ich?", "-2h 15min", "Und Gleitzeit?", "12h 34min")

        assertTrue(talk.matches("gleitzeit", resolve))
    }

    /** Only a typed question can be asked again. */
    @Test
    fun `the question to ask again is the typed one`() {
        assertEquals("Und Gleitzeit?", conversation("Und Gleitzeit?").question)
    }
}