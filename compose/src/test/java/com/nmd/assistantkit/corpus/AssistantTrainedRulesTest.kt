package com.nmd.assistantkit.corpus

import com.nmd.assistantkit.core.AssistantEngine
import com.nmd.assistantkit.core.AssistantPolicy
import com.nmd.assistantkit.core.AssistantUnderstanding
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/** The rules the trainer's held-out sentences showed missing, on the reference catalogue. */
class AssistantTrainedRulesTest {

    private val today = LocalDate.of(2026, 3, 11)

    private fun reached(sentence: String, language: String) =
        (AssistantEngine.understand(sentence, CorpusCatalog.index(language), today) as? AssistantUnderstanding.Act)?.skill?.id

    @Test
    fun `naming the kind of thing creates it`() {
        assertEquals(CorpusCatalog.TASK_CREATE, reached("Fahrrad flicken, als Aufgabe bitte", "de"))
        assertEquals(CorpusCatalog.NOTE_CREATE, reached("Neue Notiz: Wasserzähler ablesen", "de"))
        assertEquals(CorpusCatalog.NOTE_CREATE, reached("Keep the wifi code as a note", "en"))
    }

    @Test
    fun `asking whether something was written searches for it`() {
        assertEquals(CorpusCatalog.NOTE_SEARCH, reached("Habe ich irgendwo eine Notiz zum Wasserzähler gespeichert", "de"))
        assertNotEquals(CorpusCatalog.NOTE_CREATE, reached("Where did I write down the wifi code", "en"))
        assertEquals(CorpusCatalog.NOTE_SEARCH, reached("Did I save a note about the wifi code", "en"))
        assertEquals(CorpusCatalog.NOTE_COUNT, reached("Wie viele Notizen sind schon gespeichert", "de"))
    }

    @Test
    fun `the things a subject is about are looked for`() {
        assertEquals(CorpusCatalog.NOTE_SEARCH, reached("Zeig mir die Notizen über Fahrräder", "de"))
        assertEquals(CorpusCatalog.NOTE_SEARCH, reached("Show me the notes about bicycles", "en"))
        assertEquals(CorpusCatalog.NOTE_CREATE, reached("Leg eine Notiz über Fahrräder an", "de"))
    }

    @Test
    fun `planning verbs create`() {
        assertEquals(CorpusCatalog.APPOINTMENT_CREATE, reached("Schedule an appointment with the bank on Friday", "en"))
        assertEquals(CorpusCatalog.APPOINTMENT_CREATE, reached("Trag mir für Dienstag einen Termin in den Kalender", "de"))
        assertEquals(CorpusCatalog.APPOINTMENT_CREATE, reached("Merk mir für Freitag den Termin beim Bäcker vor", "de"))
    }

    @Test
    fun `after the colon is the title and chooses nothing`() {
        assertEquals(CorpusCatalog.NOTE_CREATE, reached("Notiere: Reifen wechseln", "de"))
    }

    @Test
    fun `a day said to a door that takes none goes to the action that does`() {
        assertNotEquals(CorpusCatalog.BIRTHDAYS, reached("Am Freitag an Geburtstag von Lisa erinnern", "de"))
        assertEquals(CorpusCatalog.BIRTHDAY_NEXT, reached("Wann hat Anna Geburtstag", "de"))
    }

    @Test
    fun `how many writes nothing`() {
        assertEquals(CorpusCatalog.NOTE_COUNT, reached("Wie viele Einträge sind in meinen Notizen", "de"))
    }

    private fun act(sentence: String, language: String) =
        AssistantEngine.understand(sentence, CorpusCatalog.index(language), today) as? AssistantUnderstanding.Act

    /** The noun named the screen, the sentence asked for the action - and is confirmed. */
    @Test
    fun `a writing action behind the door is taken and asked about`() {
        val put = act("Put lunch with Sarah in my calendar", "en")
        assertEquals(CorpusCatalog.APPOINTMENT_CREATE, put?.skill?.id)
        assertTrue(AssistantPolicy.confirms(put!!.skill, put.confidence))
        assertEquals(CorpusCatalog.CALENDAR, put.alternatives.first().id)
    }

    @Test
    fun `what destroys needs its verb`() {
        assertNotEquals(CorpusCatalog.REMINDER_CLEAR, reached("All reminders", "en"))
        assertNotEquals(CorpusCatalog.REMINDER_CLEAR, reached("Alle Erinnerungen", "de"))
    }

    @Test
    fun `asking to see something sets nothing`() {
        assertEquals("alarms", reached("Zeig mir meine Wecker", "de"))
    }

    @Test
    fun `one harmless reading left is answered`() {
        assertEquals(CorpusCatalog.TASK_OPEN, reached("Was ist noch zu tun", "de"))
    }
}
