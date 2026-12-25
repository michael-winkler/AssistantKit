package com.nmd.assistantkit.core

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Short sentences about what was just done, and what only looks like one. */
class AssistantReferencesTest {

    @Test
    fun `whatever words ask to take it back`() {
        listOf(
            "Mach das rückgängig", "rückgängig", "Kannst du das bitte wieder rückgängig machen?", "Ups, das war falsch, mach das rückgängig",
            "Nimm das wieder zurück", "Kannst du das zurücknehmen?", "Letzte Aktion rückgängig machen", "Das wollte ich nicht, mach es rückgängig",
            "Stell das wieder her", "Mach das davor auch rückgängig",
            "Undo", "Undo that", "Can you undo that, please?", "Oops, undo the last thing", "Take that back", "Undo what you just did", "Bring them back",
            "Cofnij", "Cofnij to", "Cofnij ostatnią akcję", "Możesz to cofnąć?", "Nie, cofnij to", "Przywróć wszystko",
            "Vrať to", "Vrať to zpět", "Můžeš to vrátit zpátky?", "Vezmi to zpět", "To byl omyl, vrať to"
        ).forEach { assertTrue(it, AssistantReferences.undoes(it)) }
    }

    @Test
    fun `a question for it, a no and another thing are none of it`() {
        listOf(
            "Mach das nicht rückgängig", "Bitte nicht wieder rückgängig machen", "Kann ich das rückgängig machen?", "Nimm die Jacke zurück", "Bestellung rückgängig machen",
            "zurück", "nein", "doch nicht", "Lösch das",
            "Can I undo that?", "Did I undo that?", "Take the drill back", "go back", "Restore the backup",
            "Cofnij zegarek o godzinę", "Mogę to cofnąć?", "wstecz",
            "Vrať tu knihu", "Můžu to vrátit?", "zpět", ""
        ).forEach { assertFalse(it, AssistantReferences.undoes(it)) }
    }

    @Test
    fun `it may be called by its name`() {
        assertFalse(AssistantReferences.undoes("Mach die Notiz rückgängig"))
        assertTrue(AssistantReferences.undoes("Mach die Notiz rückgängig", setOf("notiz", "anlegen")))
    }

    @Test
    fun `right after it a change of mind is enough`() {
        listOf(
            "Ach nee, doch nicht", "Das war ein Versehen", "Vergiss es", "Ich hab es mir anders überlegt", "Lösch das wieder", "Mach das wieder weg", "Lösch die Notiz wieder",
            "Never mind", "Scratch that", "Actually, cancel that", "Delete that again", "Jednak nie", "Anuluj", "Usuń to", "Zruš to", "Smaž to zase", "Radši ne"
        ).forEach { assertTrue(it, AssistantReferences.regrets(it, setOf("notiz"))) }
    }

    /** "Nein, danke" declines more help, and "schon gut" is content with what was done. */
    @Test
    fun `what only sounds like one regrets nothing`() {
        listOf("Nein", "Nein, danke", "Schon gut", "Danke", "Stopp", "No", "Leave it", "Lösch die Liste", "Delete the old ones", "Nie", "Ne", "Nevadí")
            .forEach { assertFalse(it, AssistantReferences.regrets(it, setOf("notiz"))) }
    }

    /** A sigh in front changes nothing. A lone "oh nein" is not said to anybody, though. */
    @Test
    fun `several refusals in a row are one`() {
        listOf("Nein, ach vergiss es", "Ach nein, ach nein", "Ach lass es, vergiss es", "Oh, vergiss es", "Och, lass gut sein", "Nee, nee", "Oh, never mind", "Nie, daj spokój", "Ne, nech to být")
            .forEach { assertTrue(it, AssistantReferences.cancels(it)) }
        listOf("Oh nein!", "Oh, nein!", "Ach", "Ach, na", "Nein, Zucker", "Oh no!", "").forEach { assertFalse(it, AssistantReferences.cancels(it)) }
    }

    @Test
    fun `nothing more is to come`() {
        listOf("Das war's", "Das wars, danke", "Mehr nicht", "That's all, thanks", "That's it", "To wszystko", "To je všechno").forEach { assertTrue(it, AssistantReferences.isEnough(it)) }
        listOf("Das war Salz", "Danke", "Is that all I have to buy", "Ist das alles", "Wszystko o tacie", "").forEach { assertFalse(it, AssistantReferences.isEnough(it)) }
    }

    /** All reminders are gone. "Lösch das wieder" does not bring them back, "doch nicht" does. */
    @Test
    fun `deleting takes back no deletion`() {
        assertFalse(AssistantReferences.regrets("Lösch das wieder", made = null))
        assertTrue(AssistantReferences.regrets("Ach nein, doch nicht", made = null))
    }
}
