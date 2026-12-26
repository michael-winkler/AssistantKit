package com.nmd.assistantkit.core

import com.nmd.assistantkit.corpus.CorpusCatalog
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/** Where whoever knows how people talk is certain of what is meant, no rule stands in the way of it. */
class AssistantCertaintyTest {

    private val today = LocalDate.of(2026, 3, 11)

    private fun read(language: String, said: String) = AssistantEngine.understand(said, CorpusCatalog.index(language), today)

    /** What writes something down on the word of anybody but the app is asked about first. */
    private fun understood(skill: String, vararg said: Pair<String, String>) = said.forEach { (language, sentence) ->
        val act = read(language, sentence) as? AssistantUnderstanding.Act
        assertEquals(sentence, skill, act?.skill?.id)
        assertTrue(sentence, act!!.confidence < AssistantPolicy.SURE)
    }

    /** "120 x 25" is a sum by itself, and the size of a window sill in a note. */
    @Test
    fun aSizeInANoteIsNoSum() = understood(
        CorpusCatalog.NOTE_CREATE,
        "de" to "notiz fensterbank küche 120 x 25", "en" to "jot down shelf in the alcove 90 x 30",
        "pl" to "zapisz wymiary szafki 60 x 40", "cs" to "poznamenej si okno v kuchyni 120 x 90"
    )

    /** Whoever wants to hear nothing refuses nothing. */
    @Test
    fun wantingNothingMayBeTheWish() = understood(
        CorpusCatalog.SILENT_MODE,
        "de" to "Bis morgen früh will ich keinen Ton mehr hören", "pl" to "Do rana nie chcę słyszeć ani jednego dźwięku",
        "cs" to "Do rána nechci slyšet ani pípnutí"
    )

    /** What was first said wrong is refused, and the message is to be sent all the same. */
    @Test
    fun aNoInTheMiddlePutsSomethingRight() = understood(
        CorpusCatalog.MESSAGE_SEND,
        "pl" to "napisz Kubie niech weźmie koc nie ten mały ten duży", "cs" to "napiš Evě ať vezme deku ne tu malou tu velkou"
    )

    /** What it is about is certain, and that it is to stay as well. */
    @Test
    fun whatIsToStayStays() = listOf("de" to "Lass alle Wecker an", "en" to "Keep the alarms on", "de" to "Schick ihr bloß nichts").forEach { (language, sentence) ->
        val act = read(language, sentence) as? AssistantUnderstanding.Act
        assertNotEquals(sentence, CorpusCatalog.ALARM_OFF, act?.skill?.id)
        assertNotEquals(sentence, CorpusCatalog.MESSAGE_SEND, act?.skill?.id)
    }

    /** What the app has is spoken of, and nobody wants it opened. */
    @Test
    fun whatIsOnlyToldOpensNothing() = listOf(
        "de" to "Bei meinem Chef stapeln sich die ungelesenen Nachrichten, der arme Kerl", "en" to "Your brother's holiday pictures are gorgeous",
        "pl" to "Wojtek to ma porządne notatki, nie takie jak moje"
    ).forEach { (language, sentence) -> assertTrue(sentence, read(language, sentence) !is AssistantUnderstanding.Act) }

    /** Nothing happens by a look, so it is given instead of asked about. */
    @Test
    fun aLookIsGivenAndNotAskedAbout() = listOf(
        "de" to "Wie hieß nochmal der Elektriker, hab ich den gespeichert?", "en" to "have i got a number for the late nite chemist?"
    ).forEach { (language, sentence) -> assertEquals(sentence, CorpusCatalog.CONTACT_SEARCH, (read(language, sentence) as? AssistantUnderstanding.Act)?.skill?.id) }

    /** A "no" and a "before" may stand in any order, and the order is one all the same. */
    @Test
    fun aNoAndABeforeStandInNoOrdersWay() = listOf(
        ("cs" to "zavolej Janě ne té z kanceláře ale Janě ze školky") to CorpusCatalog.CONTACT_CALL,
        ("cs" to "Od pondělka bere navíc Ibalgin, jeden po večeři") to CorpusCatalog.MEDICATION_ADD,
        ("en" to "the plumber isn't coming on friday after all so take that off") to CorpusCatalog.APPOINTMENT_CANCEL
    ).forEach { (said, skill) -> assertEquals(said.second, skill, (read(said.first, said.second) as? AssistantUnderstanding.Act)?.skill?.id) }

    /** Where several are on their way and nobody asked for one of them, all are shown. */
    @Test
    fun severalAreShownAsAList() = listOf("en" to "Which parcels are still on their way to me?", "de" to "Welche Pakete sind denn noch alle unterwegs?")
        .forEach { (language, sentence) -> assertEquals(sentence, CorpusCatalog.PARCELS, (read(language, sentence) as? AssistantUnderstanding.Act)?.skill?.id) }

    /** A no in front of the name of a thing is one, and rubbish is no shopping list. */
    @Test
    fun nothingIsSwitchedOnOrEmptiedByASimilarSound() = listOf("Bloß keinen Dunkelmodus" to CorpusCatalog.DARK_MODE, "Trag den Müll runter" to CorpusCatalog.SHOPPING_CLEAR)
        .forEach { (sentence, skill) -> assertNotEquals(sentence, skill, (read("de", sentence) as? AssistantUnderstanding.Act)?.skill?.id) }
}
