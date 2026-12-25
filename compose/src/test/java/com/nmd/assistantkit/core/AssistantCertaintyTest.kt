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
}
