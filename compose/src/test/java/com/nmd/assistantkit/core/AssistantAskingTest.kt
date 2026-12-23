package com.nmd.assistantkit.core

import com.nmd.assistantkit.corpus.CorpusCatalog
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/** What is a question, what is an order and what only sounds like one of them. */
class AssistantAskingTest {

    private val today = LocalDate.of(2026, 3, 11)

    // ------------------------------------------------------------------- question words

    @Test
    fun aQuestionWordIsNotTheBeginningOfAnotherWord() {
        assertTrue(AssistantEngine.asksQuestion("was steht heute an", "de"))
        assertTrue(AssistantEngine.asksQuestion("whats on my list", "en"))
        assertTrue(AssistantEngine.asksQuestion("jaki jest numer Ani", "pl"))
        assertFalse(AssistantEngine.asksQuestion("wash the car", "en"))
        assertFalse(AssistantEngine.asksQuestion("today was a good day", "en"))
        assertFalse(AssistantEngine.asksQuestion("Wien", "de"))
        assertFalse(AssistantEngine.asksQuestion("Jakub", "pl"))
    }

    @Test
    fun aQuestionAboutAThingIsOne() {
        assertTrue(read("de", "Müssen die Blumen heute gegossen werden").asksYesNo)
        assertTrue(read("de", "Ist das Paket schon da").asksYesNo)
        assertFalse(read("de", "Zeig die Blumen").asksYesNo)
        assertFalse(read("en", "Did my meditation today").asksYesNo)
    }

    /** What asks is not answered by writing it down - unless the question is a favour asked for. */
    @Test
    fun aQuestionWritesNothing() {
        assertEquals(CorpusCatalog.PLANT_DUE, skill("de", "Müssen die Blumen heute gegossen werden"))
        assertEquals(CorpusCatalog.NOTE_CREATE, skill("de", "Kannst du dir was notieren"))
        assertEquals(CorpusCatalog.NOTE_CREATE, skill("pl", "Czy możesz zanotować coś dla mnie"))
    }

    // ------------------------------------------------------------------- refusals that are none

    @Test
    fun whatIsGoneRefusesNothing() {
        assertFalse(AssistantSemanticCategory.NEGATION in read("de", "Wir haben keine Butter mehr"))
        assertFalse(AssistantSemanticCategory.NEGATION in read("en", "We have no milk left"))
        assertTrue(AssistantSemanticCategory.NEGATION in read("de", "Ich will keine Erinnerungen mehr"))
    }

    @Test
    fun beforeIForgetIsNoRefusal() {
        listOf("Bevor ich's vergesse, ich muss noch Mama anrufen", "Before I forget, call the bank tomorrow").zip(listOf("de", "en"))
            .forEach { (sentence, language) -> assertFalse(sentence, AssistantSemanticCategory.NEGATION in read(language, sentence)) }
    }

    // ------------------------------------------------------------------- looking and writing

    @Test
    fun readingSomethingOutWritesNothing() {
        assertEquals(CorpusCatalog.NOTE_SEARCH, skill("en", "read my note about the move to me"))
    }

    @Test
    fun allOfThemIsTheList() {
        assertEquals(CorpusCatalog.NOTES, skill("de", "zeig mir alle Notizen"))
        assertEquals(CorpusCatalog.TASKS, skill("de", "Zeig mir alle Aufgaben"))
        assertEquals(CorpusCatalog.NOTES, skill("en", "show me all my notes"))
    }

    @Test
    fun aDayWithATimeSaysWhatItIs() {
        assertEquals(CorpusCatalog.APPOINTMENT_CREATE, skill("en", "Put the dentist on Friday at ten"))
    }

    /** One word of it names a screen, and nothing else speaks for it: offered, not opened. */
    @Test
    fun aStoryAboutAThingOpensNoScreen() {
        listOf("Das Meeting war langweilig", "Das Meeting war viel zu lang").forEach {
            assertFalse(it, understand("de", it) is AssistantUnderstanding.Act)
        }
    }

    /** What must not be meant is not among the choices, and asking about it broke off with an error. */
    @Test
    fun anOrderToDeleteWhatCannotBeDeletedTakesNothingElse() {
        listOf("lösch die Aufgabe Steuererklärung wieder", "lösch den Kontakt", "lösch das Foto vom Strand", "lies die Notiz").forEach {
            val act = understand("de", it) as? AssistantUnderstanding.Act
            assertNotEquals(it, CorpusCatalog.TASK_DONE, act?.skill?.id)
            assertNotEquals(it, CorpusCatalog.TASK_CREATE, act?.skill?.id)
        }
    }

    // ------------------------------------------------------------------- helpers

    private fun understand(language: String, sentence: String) =
        AssistantEngine.understand(sentence, CorpusCatalog.index(language), today)

    private fun skill(language: String, sentence: String) = (understand(language, sentence) as? AssistantUnderstanding.Act)?.skill?.id

    private fun read(language: String, sentence: String) = AssistantSemantics.read(sentence, CorpusCatalog.index(language), today)
}
