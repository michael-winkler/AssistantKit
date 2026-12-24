package com.nmd.assistantkit.core

import com.nmd.assistantkit.corpus.CorpusCatalog
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/** Which part of the app a sentence names - in the words of a catalogue it is given, not in its own. */
class AssistantSubjectsTest {

    private val today = LocalDate.of(2026, 3, 11)

    private fun partOf(id: String, language: String): Any =
        AssistantSubjects.partOf(CorpusCatalog.index(language).skills.first { it.skill.id == id }.skill)

    private fun assertNames(id: String, vararg said: Pair<String, String>) = said.forEach { (language, sentence) ->
        assertEquals(sentence, AssistantSubjects.WHOLE, CorpusCatalog.index(language).parts.of(sentence, today)[partOf(id, language)])
    }

    @Test
    fun aPartIsNamedByItsName() {
        assertNames(CorpusCatalog.ALARMS, "de" to "Gibt es Wecker für Sonntag?", "en" to "Any alarms on Sunday?")
        assertNames(CorpusCatalog.NOTES, "de" to "Lies mir die Notiz vom Umzug vor", "en" to "Read me the note about the move", "pl" to "Przeczytaj notatkę o przeprowadzce")
        assertNames(CorpusCatalog.SHOPPING, "de" to "Setz Farbe auf die Einkaufsliste", "cs" to "Dej barvu na nákupní seznam")
    }

    @Test
    fun aPartIsSpokenOfWithoutItsName() {
        assertNames(CorpusCatalog.MESSAGES, "de" to "Hat mir Tante Ulla geschrieben?", "en" to "Did aunt Ulla text me?", "en" to "Has aunt Ulla written to me?")
        assertNames(CorpusCatalog.CALENDAR, "de" to "Was habe ich am Sonntag vor?", "en" to "What am I doing on Sunday?")
    }

    /** What is to be kept is not what the sentence is about. */
    @Test
    fun whatIsToBeKeptNamesNothing() {
        val parts = CorpusCatalog.index("de").parts
        assertNull(parts.of("Erinnere mich an die Notiz für Tom", today)[partOf(CorpusCatalog.NOTES, "de")])
        assertTrue(partOf(CorpusCatalog.REMINDERS, "de") in parts.of("Erinnere mich an die Notiz für Tom", today))
    }

    /** Where something is put says more than what it is. */
    @Test
    fun whereItGoesWins() {
        val parts = CorpusCatalog.index("de").parts
        assertEquals(setOf(partOf(CorpusCatalog.TASKS, "de")), parts.of("Setz den Anruf beim Notar auf die Aufgabenliste", today).filterValues { it == AssistantSubjects.WHOLE }.keys)
    }

    @Test
    fun aSlipInANameIsRead() =
        assertEquals("neue notiz heizung geht nicht", CorpusCatalog.index("de").parts.spelled("Neue Notz Heizung geht nicht")?.lowercase())

    @Test
    fun aListIsNamedByHalf() = assertTrue(CorpusCatalog.index("de").parts.ofSeveral("Welche Listen gibt es?", today).size >= 2)

    @Test
    fun aThingBelongsToAPart() {
        assertEquals(setOf(partOf(CorpusCatalog.SHOPPING, "de")), CorpusCatalog.index("de").parts.dealingWith("Kauf Haferflocken"))
        // A journey is no rice.
        assertTrue(partOf(CorpusCatalog.SHOPPING, "de") !in CorpusCatalog.index("de").parts.dealingWith("Wann beginnt die Reise?"))
    }

    @Test
    fun whatOtherAppsAreForIsTold() {
        val parts = CorpusCatalog.index("de").parts
        assertTrue(parts.speaksOfElsewhere("Wie wird das Wetter?") { false })
        assertTrue(!parts.speaksOfElsewhere("Wie viele Notizen habe ich?") { false })
    }
}
