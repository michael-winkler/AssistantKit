package com.nmd.assistantkit.core

import com.nmd.assistantkit.corpus.CorpusCatalog
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/** Whether a sentence wants something gone, and what goes then. */
class AssistantTakingBackTest {

    private val today = LocalDate.of(2026, 3, 11)

    @Test
    fun anOrderToTakeSomethingAway() {
        said("de", "Lösch die Notiz", "Wirf die letzte Notiz weg", "Streich den Termin am Montag", "Termin am Montag absagen", "und jetzt lösch sie")
        said("en", "Take bread off the shopping list", "Take it out of my calendar")
        notSaid("en", "I take Friday off", "Take a note")
        said("en", "Delete the note", "Get rid of my reminders", "Drop the meeting on Monday", "Cancel my appointment")
        said("pl", "Usuń notatkę", "Wyrzuć notatkę")
        said("cs", "Smaž poznámku", "Vyhoď poznámku")
    }

    @Test
    fun aThingThatIsNotNeeded() {
        said("de", "Morgen brauche ich keinen Wecker", "Ich will keine Erinnerungen mehr")
        said("en", "I don't need the alarm tomorrow", "I don't need the note anymore")
    }

    @Test
    fun anEventThatWillNotBe() {
        said("de", "Der Termin am Donnerstag fällt aus")
        said("en", "Thursday's meeting is off", "The meeting is cancelled")
    }

    @Test
    fun whatOnlySoundsLikeIt() {
        notSaid(
            "de", "Lösch die Notiz nicht", "Neue Aufgabe: Abo kündigen", "Erinnere mich daran, den Termin abzusagen", "Ich muss den Termin absagen",
            "Schreib Jonas, dass das Training ausfällt", "Wie lösche ich eine Notiz", "Ich will keine Notiz", "Streich Milch kaufen durch"
        )
        notSaid(
            "en", "Task: cancel the subscription", "Text Jonas that training is cancelled", "I don't need the calendar, show me my notes",
            "Remind me to drop the kids at school", "Note it down as a task, cancel the subscription",
            "Write that down as a to-do, cancel the subscription"
        )
        // Who is off, or can go, is somebody.
        notSaid("en", "My brother is off today", "Emma is off tomorrow", "We can go on Monday")
        said("en", "The barbecue is off", "That note can go")
    }

    /** The "no" is about the taking away, and not about the thing. */
    @Test
    fun whatIsStillNeededStays() {
        notSaid("de", "Ich brauche den Wecker noch, nicht ausschalten", "Die Notiz kann nicht weg", "Ich kann den Friseur nicht absagen")
        notSaid("en", "I need the alarm, don't turn it off", "I'm not going to cancel the haircut", "I still want that note, please don't delete it")
        notSaid("pl", "Potrzebuję budzika, nie wyłączaj go")
        notSaid("cs", "Potřebuju budík, nevypínej ho")
        said("de", "Ich brauche den Wecker nicht mehr, schalt ihn aus")
    }

    @Test
    fun whatGoesIsWhatTheSentenceNames() {
        assertEquals(CorpusCatalog.APPOINTMENT_CANCEL, act("de", "Der Termin am Donnerstag fällt aus").skill.id)
        assertEquals(CorpusCatalog.APPOINTMENT_CANCEL, act("en", "Thursday's meeting is off").skill.id)
        assertEquals(CorpusCatalog.NOTE_DELETE, act("de", "Wirf die letzte Notiz weg").skill.id)
    }

    /** Found by a rule or by the model: nothing goes without a question. */
    @Test
    fun nothingGoesUnasked() {
        listOf("de" to "Der Termin am Donnerstag fällt aus", "de" to "Wirf die letzte Notiz weg", "en" to "Get rid of my reminders").forEach { (language, sentence) ->
            assertTrue(sentence, act(language, sentence).skill.writes)
        }
    }

    // ------------------------------------------------------------------- an order to keep something

    /** No screen keeps anything: "merk dir das" writes something down or is asked about. */
    @Test
    fun anOrderToKeepOpensNoScreen() {
        listOf("Nicht vergessen, morgen Geburtstagskarte einwerfen", "Peter wird am dritten Mai vierzig, merk dir das").forEach { sentence ->
            val result = AssistantEngine.understand(sentence, CorpusCatalog.index("de"), today)
            assertNotEquals(sentence, AssistantAbility.OPEN, (result as? AssistantUnderstanding.Act)?.skill?.ability)
        }
    }

    private fun act(language: String, sentence: String) =
        AssistantEngine.understand(sentence, CorpusCatalog.index(language), today) as AssistantUnderstanding.Act

    private fun said(language: String, vararg sentences: String) = check(language, sentences, true)
    private fun notSaid(language: String, vararg sentences: String) = check(language, sentences, false)

    private fun check(language: String, sentences: Array<out String>, expected: Boolean) {
        val index = CorpusCatalog.index(language)
        val wrong = sentences.filter { AssistantTakingBack.isMeant(it, index, today) != expected }
        assertEquals(emptyList<String>(), wrong)
    }

    /** Somebody who is off has the day to themselves, and no appointment is called off by that. */
    @Test
    fun somebodyWhoIsOff() {
        val today = LocalDate.of(2026, 3, 11)
        assertTrue(AssistantTakingBack.isSomebodyOff("Kate is off on Monday", "en", today))
        assertTrue(AssistantTakingBack.isSomebodyOff("My brother is off today", "en", today))
        assertFalse(AssistantTakingBack.isSomebodyOff("Swimming is off on Monday", "en", today))
        assertFalse((AssistantEngine.understand("Kate is off on Monday", CorpusCatalog.index("en"), today) as? AssistantUnderstanding.Act)?.skill?.id == CorpusCatalog.APPOINTMENT_CANCEL)
    }
}
