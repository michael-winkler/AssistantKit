package com.nmd.assistantkit.corpus

import com.nmd.assistantkit.core.AssistantEngine
import com.nmd.assistantkit.core.AssistantUnderstanding
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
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
    fun `planning verbs create`() {
        assertEquals(CorpusCatalog.APPOINTMENT_CREATE, reached("Schedule an appointment with the bank on Friday", "en"))
    }
}