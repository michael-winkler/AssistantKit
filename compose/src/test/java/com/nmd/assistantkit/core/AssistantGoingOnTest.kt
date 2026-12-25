package com.nmd.assistantkit.core

import com.nmd.assistantkit.corpus.CorpusCatalog
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/** What is said next is about what was said last - and sometimes it is not. */
class AssistantGoingOnTest {

    private val today = LocalDate.of(2026, 3, 11)

    private class Turn(val skill: String?, val request: String)

    private fun last(language: String, vararg said: String): Turn {
        val index = CorpusCatalog.index(language)
        var context = AssistantContext()
        var turn: AssistantDialogueTurn? = null
        said.forEach { query ->
            turn = AssistantDialogue.interpret(context, query, index, today).also { read ->
                (read.reading.result as? AssistantUnderstanding.Act)?.let { context = context.about(it.skill, read.request) }
            }
        }
        return Turn((turn!!.reading.result as? AssistantUnderstanding.Act)?.skill?.id, turn.request)
    }

    /** A refusal is nothing to buy. */
    @Test
    fun aRefusalIsNotTheNextThingOnTheList() = listOf(
        "de" to listOf("Setz Mehl auf die Einkaufsliste", "ach nee, lass gut sein"), "en" to listOf("Add flour to the shopping list", "oh no, never mind"),
        "pl" to listOf("Dodaj mąkę do listy zakupów", "nie, zapomnij o tym"), "cs" to listOf("Přidej mouku na nákupní seznam", "ne, zapomeň na to")
    ).forEach { (language, talk) -> assertNull(talk.last(), last(language, *talk.toTypedArray()).skill) }

    @Test
    fun anotherThingInPlaceOfTheLastOneStillIs() = last("de", "Setz Mehl auf die Einkaufsliste", "nein, Zucker").let {
        assertEquals(CorpusCatalog.SHOPPING_ADD, it.skill)
        assertTrue(it.request, "Zucker" in it.request && "Mehl" !in it.request)
    }

    /** One thing is to come off the list. That is no reason to empty it, and even less to put something on it. */
    @Test
    fun takingOneThingBackDoesNotEmptyTheList() {
        assertNull(last("de", "Setz Mehl auf die Einkaufsliste", "nimm es wieder runter").skill)
        assertEquals("that is what it says", CorpusCatalog.SHOPPING_CLEAR, last("de", "Setz Mehl auf die Einkaufsliste", "lösch das wieder").skill)
    }

    /** "Es" is not what was shown last where the order makes no sense with it. */
    @Test
    fun anOrderThatIsClearByItselfKeepsItsOwnWords() = last("de", "Zeig mir die Termine", "mach es hell").let {
        assertEquals(CorpusCatalog.DARK_MODE, it.skill)
        assertEquals("mach es hell", it.request)
    }
}
