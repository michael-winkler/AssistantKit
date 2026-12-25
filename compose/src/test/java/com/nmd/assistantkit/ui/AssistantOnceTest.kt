package com.nmd.assistantkit.ui

import com.nmd.assistantkit.ui.AssistantOnce.Value
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Each thing stands in an answer once - and none is lost over it. */
class AssistantOnceTest {

    private fun value(lead: String, title: String = "", subtitle: String = "", caption: String = "", isComplete: Boolean = false) =
        Value(lead = lead, caption = caption, title = title, subtitle = subtitle, isComplete = isComplete)

    @Test
    fun aSumIsItsResult() {
        val drawn = AssistantOnce.of("12 × 14 = 168", "12 mal 14", value("168", "12 × 14", isComplete = true))
        assertFalse("the result twice", drawn.sentence)
        assertTrue(drawn.lead)
        assertFalse("the question once more", drawn.title)
        assertEquals("12 × 14 = 168", drawn.spoken)

        // In words it is worth seeing what was understood.
        assertTrue(AssistantOnce.of("12 × 14 = 168", "zwölf mal vierzehn", value("168", "12 × 14", isComplete = true)).title)
    }

    @Test
    fun whatTheQuestionDoesNotSayStaysUnderTheValue() {
        val tip = value("33 €", "30 € + 10 %", "10 % = 3 €", isComplete = true)
        val drawn = AssistantOnce.of("30 € + 10 % = 33 € (10 % = 3 €)", "30 € plus 10 Prozent", tip)
        assertFalse(drawn.title)
        assertTrue("what the ten percent are", drawn.subtitle)
    }

    @Test
    fun aSentenceThatOnlySaysTheCardIsNotDrawn() {
        val leaf = value("7", "Konzert", "Donnerstag", caption = "JAN")
        val drawn = AssistantOnce.of("Dein Konzert ist am Donnerstag, 7. Januar.", "Wann ist mein Konzert?", leaf)
        assertFalse(drawn.sentence)
        assertTrue(drawn.lead)
        assertFalse("the concert was asked about", drawn.title)
        assertTrue(drawn.subtitle)

        // Said without its name, the card has to bring it.
        assertTrue(AssistantOnce.of("Dein Konzert ist am Donnerstag, 7. Januar.", "Und wann genau?", leaf).title)
    }

    @Test
    fun aSingleWordOfItsOwnKeepsTheSentence() {
        val leaf = value("7", "Konzert", "Donnerstag", caption = "JAN")
        listOf("Dein Konzert ist nicht am 7. Januar.", "Dein Konzert ist nur am 7. Januar.", "Dein Konzert am 7. Januar fällt aus.", "Dein Konzert ist bis 7. Januar.").forEach {
            assertTrue(it, AssistantOnce.of(it, "Wann ist mein Konzert?", leaf).sentence)
        }
    }

    @Test
    fun whatTheSentenceSaysIsMarkedInItAndNotSetApart() {
        val said = "Dir bleiben noch 12 Tage, danach verfallen sie."
        val drawn = AssistantOnce.of(said, "Wie viel Zeit habe ich?", value("12", "Bis Freitag", caption = "TAGE"))
        assertTrue(drawn.sentence)
        assertFalse("the number twice", drawn.lead)
        assertEquals("12 Tage", said.substring(drawn.within!!))
        assertTrue("only the card says until when", drawn.title)
    }

    @Test
    fun aValueTheSentenceDoesNotSayStandsBesideIt() {
        val drawn = AssistantOnce.of("Das Treffen ist im großen Saal.", "Wo ist das Treffen?", value("3", "Treffen", "Samstag", caption = "OKT"))
        assertTrue(drawn.sentence)
        assertTrue(drawn.lead)
        assertNull(drawn.within)
        assertFalse(drawn.title)
        assertTrue(drawn.subtitle)
    }

    @Test
    fun aNumberIsOnlyItself() {
        val drawn = AssistantOnce.of("Es sind 30 Punkte offen.", "Wie viele Punkte?", value("3", caption = "PUNKTE"))
        assertTrue("three is not thirty", drawn.sentence && drawn.lead)
        assertNull(drawn.within)
    }

    @Test
    fun anAnswerToYesOrNoIsSaid() {
        // Every word of it was the person's own - and none of theirs was the answer.
        assertTrue(AssistantOnce.of("Der Raum ist morgen frei.", "Ist der Raum morgen frei?", value("9", caption = "JAN")).sentence)
        assertFalse(AssistantOnce.of("Der Raum ist am 9. Januar frei.", "Wann ist der Raum frei?", value("9", caption = "JAN")).sentence)
    }

    @Test
    fun rowsNeedNoSentenceThatOnlyRepeatsTheQuestion() {
        val rows = listOf("Milch kaufen", "Paket abholen")
        assertFalse(AssistantOnce.of("Das sind deine Notizen:", "Zeig mir meine Notizen", rows = rows).sentence)
        assertTrue("how many there are", AssistantOnce.of("Du hast 5 Notizen:", "Zeig mir meine Notizen", rows = rows).sentence)
        assertTrue("nothing stands under it", AssistantOnce.of("Das sind deine Notizen", "Zeig mir meine Notizen").sentence)
    }

    @Test
    fun aHeadingThatWasTappedIsNotRepeated() {
        assertFalse(AssistantOnce.of("Wie lege ich eine Notiz an?", "Wie lege ich eine Notiz an?", hasList = true).sentence)
        assertTrue(AssistantOnce.of("Welche der beiden meinst du?", "Notiz oder Erinnerung", hasList = true).sentence)
    }

    @Test
    fun shortFormsAndCompoundsAreTheSameWord() {
        fun isSaid(sentence: String, question: String, value: Value) = !AssistantOnce.of(sentence, question, value).sentence
        assertTrue(isSaid("Es ist Kalenderwoche 14.", "Welche Woche ist es?", value("14", caption = "KW")))
        assertTrue(isSaid("Schůzka je 5. června.", "Kdy je schůzka?", value("5", caption = "ČVN")))
        assertTrue(isSaid("Dein Meeting ist am 3. März.", "Wann ist mein Meeting?", value("3", caption = "MÄR")))
        assertTrue(isSaid("Du hast noch 9 Ferientage.", "Wie viele Ferien habe ich noch?", value("9", caption = "TAGE")))
        // Half a word is not the word: what kind of days they are would be lost.
        assertFalse(isSaid("Du hast noch 9 Sonderurlaubstage.", "Wie viel Urlaub habe ich noch?", value("9", caption = "TAGE")))
        assertFalse(isSaid("Maximal 3.", "Wie viele?", value("3", caption = "MAI")))
        assertFalse(isSaid("Bezahlt sind 3.", "Welche sind unbezahlt?", value("3")))
    }

    @Test
    fun aResultNamesOnlyWhatItDoesNotSay() {
        val said = "Erinnerung für 12.03.2027, 08:30 gespeichert."
        assertTrue(AssistantOnce.says(said, "12.03.2027", "Datum"))
        assertTrue(AssistantOnce.says(said, "08:30", "Uhrzeit"))
        assertFalse(AssistantOnce.says(said, "Reifen wechseln", "Text"))
        // A number alone may stand there for something else.
        assertFalse(AssistantOnce.says("Du hast jetzt 3 Einträge.", "3", "Personen"))
        assertTrue(AssistantOnce.says("Ein Tisch für 3 Personen ist bestellt.", "3", "Personen"))
    }

    @Test
    fun anIntroIsMoreThanTheNameOfWhatFollows() {
        assertTrue(AssistantOnce.announces("Gern, ich lege eine Notiz an.", "Notiz anlegen"))
        assertTrue(AssistantOnce.announces("Sure, I will create a note.", "Create a note"))
        assertFalse(AssistantOnce.announces("Gern. Heute sind nur noch zwei Plätze frei.", "Platz buchen"))
        assertFalse(AssistantOnce.announces("Gern, ich lege eine Notiz an.", ""))
    }

    @Test
    fun nothingToCompareIsNoReasonToFail() {
        listOf("", "?", "👍", "…").forEach { odd ->
            AssistantOnce.of(odd, odd, value(odd, odd, odd, odd), rows = listOf(odd), hasList = true)
            AssistantOnce.of(odd, odd)
            AssistantOnce.says(odd, odd, odd)
            AssistantOnce.announces(odd, odd)
        }
    }
}
