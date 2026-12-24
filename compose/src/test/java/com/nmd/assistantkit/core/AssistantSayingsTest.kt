package com.nmd.assistantkit.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/** What people say for a thing without calling it by its name. */
class AssistantSayingsTest {

    private val today = LocalDate.of(2026, 3, 11)

    @Test
    fun aMessageIsWrittenToSomebody() {
        listOf("de" to "Frag Onkel Rudi, ob er kommt", "de" to "Schreib Frau Kern, dass ich krank bin", "en" to "Ask uncle Rudi if he is coming", "pl" to "Napisz do Ewy, że się spóźnię", "cs" to "Napiš Evě, že přijdu pozdě")
            .forEach { (language, said) -> assertTrue(said, AssistantSayings.isSentTo(said, language)) }
        listOf("de" to "Schreib auf, dass Rudi kommt", "en" to "Write down that Rudi is coming")
            .forEach { (language, said) -> assertFalse(said, AssistantSayings.isSentTo(said, language)) }
    }

    @Test
    fun toBeToldOnceSomethingHappensIsNoMessage() {
        listOf("de" to "Sag mir Bescheid, wenn Rudi schreibt", "en" to "Let me know when Rudi texts")
            .forEach { (language, said) -> assertTrue(said, AssistantSayings.isToldWhen(said, language, today)) }
        // With a time it is something to be reminded of.
        assertFalse(AssistantSayings.isToldWhen("Sag mir in zehn Minuten Bescheid", "de", today))
        assertTrue(AssistantSayings.isToldLater("Sag mir in zehn Minuten Bescheid", "de", today))
    }

    @Test
    fun whatSomebodyTellsWantsSomething() {
        assertEquals(AssistantAim.MAKE, AssistantSayings.aimOf("Der Reis braucht zwölf Minuten", "de", today))
        assertEquals(AssistantAim.MAKE, AssistantSayings.aimOf("Klopapier ist bald alle", "de", today))
        assertEquals(AssistantAim.MAKE, AssistantSayings.aimOf("Give me ten minutes", "en", today))
        assertNull(AssistantSayings.aimOf("Der Film dauert zwei Stunden", "de", today))
        assertNull(AssistantSayings.aimOf("Braucht der Reis zwölf Minuten?", "de", today))
    }

    @Test
    fun silenceIsAskedForWithoutItsName() {
        assertEquals(AssistantSayings.SILENT, AssistantSayings.actionOf("Bitte nicht mehr klingeln", "de"))
        assertNull(AssistantSayings.actionOf("Wer hat geklingelt?", "de"))
    }

    @Test
    fun aLanguageIsSpoken() {
        assertEquals(AssistantSayings.LANGUAGE, AssistantSayings.actionOf("Kannst du auch Polnisch?", "de"))
        assertNull(AssistantSayings.actionOf("Polnisch lernen morgen um acht", "de"))
    }

    @Test
    fun moneyThatIsGoneWasSpent() {
        assertTrue(AssistantSayings.EXPENSE in AssistantSayings.of("Achtzehn Euro für Farbe ausgegeben", "de", today))
        assertTrue(AssistantSayings.EXPENSE in AssistantSayings.of("I paid 18 euros for paint", "en", today))
        assertFalse(AssistantSayings.EXPENSE in AssistantSayings.of("Was kostet Farbe?", "de", today))
    }

    @Test
    fun whoSomebodyIsSaysTheContacts() = assertTrue(AssistantSayings.CONTACT in AssistantSayings.of("Wer ist Frau Kern?", "de", today))

    /** Somebody and the age they come to, told with its day: that is a birthday, and one to be kept. */
    @Test
    fun anAgeSomebodyComesTo() {
        listOf(
            "de" to "Onkel Rudi wird im Juni sechzig", "en" to "My uncle turns sixty in June", "pl" to "Wujek kończy w czerwcu sześćdziesiąt lat",
            "cs" to "Strejdovi bude v červnu šedesát"
        ).forEach { (language, said) -> assertEquals(said, AssistantAim.MAKE, AssistantSayings.aimOf(said, language, today)) }
        listOf(
            "de" to "Wann wird Rudi sechzig?", "de" to "Es wird im Juni dreißig Grad", "de" to "Das Essen wird auf 15 Uhr verschoben",
            "en" to "My phone turns itself off on Friday"
        ).forEach { (language, said) -> assertNull(said, AssistantSayings.aimOf(said, language, today)) }
    }
}
