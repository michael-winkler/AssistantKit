package com.nmd.assistantkit.core

import com.nmd.assistantkit.corpus.CorpusCatalog
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate

/** What somebody takes back while still speaking. */
class AssistantSelfCorrectionTest {

    private val today = LocalDate.of(2026, 3, 11)

    private fun check(language: String, vararg cases: Pair<String, String>) {
        val index = CorpusCatalog.index(language)
        val wrong = cases.mapNotNull { (said, meant) ->
            val got = AssistantSelfCorrection.settled(said, index, today)
            if (got == meant) null else "\"$said\" -> \"$got\", meant \"$meant\""
        }
        assertEquals(wrong.joinToString("\n"), 0, wrong.size)
    }

    @Test
    fun aValueTakesThePlaceOfTheOneOfItsKind() {
        check(
            "de",
            "Erinnere mich Montag, nein, Samstag an die Post" to "Erinnere mich Samstag an die Post",
            "Weck mich um sieben, ach nee, um acht" to "Weck mich um acht",
            "Timer auf zehn, ich meine zwanzig Minuten" to "Timer auf zwanzig Minuten",
            "Trag Montag um neun, äh, zehn Friseur ein" to "Trag Montag um zehn Friseur ein"
        )
        check(
            "en",
            "Remind me on Monday, no wait, Saturday about the mail" to "Remind me on Saturday about the mail",
            "Wake me at six, actually make that seven" to "Wake me at seven"
        )
        check("pl", "Obudź mnie o szóstej, nie, o siódmej" to "Obudź mnie o siódmej")
        check("cs", "Vzbuď mě v šest, ne, v sedm" to "Vzbuď mě v sedm")
    }

    @Test
    fun aThingTakesThePlaceOfTheOneJustNamed() {
        check(
            "de",
            "Ruf Sabine, nein, Markus an" to "Ruf Markus an",
            "Setz Honig, ich meine Marmelade auf die Einkaufsliste" to "Setz Marmelade auf die Einkaufsliste"
        )
        check("en", "Call Susan, I mean Mark" to "Call Mark")
    }

    @Test
    fun whatIsNoCorrectionStaysWordForWord() {
        check(
            "de",
            *listOf(
                "Nein, ich meine den Kalender", "Nicht die Notizen, sondern die Aufgaben", "Lösch die Notiz nicht",
                "Schreib Oma, dass ich nein gesagt habe", "Weck mich um neun", "Notiz:  zwei  Leerzeichen", "nein, nein, nein", "äh"
            ).map { it to it }.toTypedArray()
        )
        check("en", *listOf("Make it dark", "I have no notes", "Actually show me the calendar").map { it to it }.toTypedArray())
        // The Polish and the Czech "no" are a "not" as well.
        check("pl", *listOf("Ten budzik jest mi potrzebny, nie wyłączaj go", "Kup masło, nie margarynę").map { it to it }.toTypedArray())
        check("cs", *listOf("Kup máslo, ne margarín").map { it to it }.toTypedArray())
        check("pl", "Kup masło, nie, margarynę" to "Kup margarynę")
    }

    @Test
    fun thePausesOfThinkingAreGone() {
        check("de", "Ähm, zeig mir, äh, die Notizen" to "zeig mir, die Notizen")
        check("en", "Um, show me my, uh, notes" to "show me my, notes")
    }

    /** A recogniser writes no commas. */
    @Test
    fun aNoBetweenTwoThingsNeedsNoComma() {
        check("de", "Setz Äpfel nein Birnen auf die Liste" to "Setz Birnen auf die Liste")
        check("en", "Call Susan no Mark" to "Call Mark", "I have no notes" to "I have no notes")
    }
}
