package com.nmd.assistantkit.core

import com.nmd.assistantkit.core.AssistantFacts.Fact
import com.nmd.assistantkit.corpus.CorpusCatalog
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal
import java.time.LocalDate
import java.time.ZoneId

/** What a telephone knows by itself is answered - and only that. */
class AssistantFactsTest {

    /** A Wednesday. */
    private val today = LocalDate.of(2026, 3, 11)

    private fun fact(said: String, language: String) = AssistantFacts.of(said, language, today)

    @Test
    fun theTimeIsTold() = listOf(
        "de" to "Wie spät ist es?", "de" to "sag mir mal die uhrzeit", "en" to "What's the time?", "en" to "what time is it now",
        "pl" to "Która jest godzina?", "cs" to "Kolik je hodin?"
    ).forEach { (language, said) -> assertEquals(said, Fact.Time(), fact(said, language)) }

    @Test
    fun theTimeElsewhereIsTold() = listOf(
        Triple("de", "Wie spät ist es in Tokio?", "Asia/Tokyo"), Triple("en", "what time is it in New York", "America/New_York")
    ).forEach { (language, said, zone) -> assertEquals(said, ZoneId.of(zone), (fact(said, language) as? Fact.Time)?.zone) }

    @Test
    fun theDayIsTold() {
        assertEquals(Fact.Day(today, isToday = true), fact("Welcher Tag ist heute?", "de"))
        assertEquals(Fact.Day(today, isToday = true), fact("what's the date today", "en"))
        assertEquals(LocalDate.of(2026, 12, 24), (fact("Welcher Wochentag ist Heiligabend?", "de") as? Fact.Day)?.date)
    }

    @Test
    fun theDaysUntilAreCounted() {
        assertEquals(Fact.Until(LocalDate.of(2026, 12, 24), 288), fact("Wie viele Tage noch bis Heiligabend?", "de"))
        assertEquals(14, (fact("how many days until the 25th of March", "en") as? Fact.Until)?.days)
        // A day that has been is the one of next year.
        assertEquals(LocalDate.of(2027, 2, 2), (fact("how long until the 2nd of February", "en") as? Fact.Until)?.date)
    }

    @Test
    fun theWeekIsTold() = assertEquals(Fact.Week(11), fact("Welche Kalenderwoche haben wir?", "de"))

    @Test
    fun sumsAreWorkedOut() = listOf(
        Triple("de", "Was ist 17 mal 23?", "391"), Triple("de", "wie viel sind zwölf plus dreißig", "42"), Triple("en", "what's 144 divided by 12", "12"),
        Triple("pl", "ile to jest 7 razy 8", "56"), Triple("cs", "kolik je 15 minus 6", "9")
    ).forEach { (language, said, result) ->
        val sum = fact(said, language) as? Fact.Sum
        assertTrue(said, sum != null && sum.isExact && sum.result.compareTo(BigDecimal(result)) == 0)
    }

    @Test
    fun whatIsNoQuestionForATelephoneIsLeftAlone() = listOf(
        "de" to "Um wie viel Uhr ist mein Termin?", "de" to "Wie spät kommt das Paket?", "de" to "Welcher Tag passt dir?", "en" to "What time is my flight?",
        "en" to "Set a timer for 5 minutes", "de" to "Stell den Wecker auf 7", "de" to "Zwei plus Kinder"
    ).forEach { (language, said) -> assertNull(said, fact(said, language)) }

    @Test
    fun anAppThatHasNoneOfItKeepsItsOwnSentences() {
        val index = CorpusCatalog.index("de")
        assertEquals(Fact.Time(), AssistantFacts.of("Wie spät ist es?", index, today))
        assertNull(AssistantFacts.of("Wann ist mein nächster Termin?", index, today))
    }
}
