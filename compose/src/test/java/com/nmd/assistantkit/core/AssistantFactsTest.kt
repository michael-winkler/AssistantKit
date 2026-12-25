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

    private fun fact(said: String, language: String, today: LocalDate = this.today) = AssistantFacts.of(said, language, today)

    private fun day(said: String, language: String, today: String = "2026-03-11") = (fact(said, language, LocalDate.parse(today)) as? Fact.Day)?.date?.toString()

    @Test
    fun theTimeIsTold() = listOf(
        "de" to "Wie spät ist es?", "de" to "sag mir mal die uhrzeit", "en" to "What's the time?", "en" to "what time is it now",
        "pl" to "Która jest godzina?", "cs" to "Kolik je hodin?"
    ).forEach { (language, said) -> assertEquals(said, Fact.Time(), fact(said, language)) }

    @Test
    fun theTimeElsewhereIsTold() = listOf(
        Triple("de", "Wie spät ist es in Tokio?", "Asia/Tokyo"), Triple("en", "what time is it in New York", "America/New_York"),
        Triple("de", "Wie spät ist es in der Schweiz?", "Europe/Zurich"), Triple("pl", "Która jest godzina na Islandii?", "Atlantic/Reykjavik")
    ).forEach { (language, said, zone) -> assertEquals(said, ZoneId.of(zone), (fact(said, language) as? Fact.Time)?.zone) }

    @Test
    fun theDayIsTold() {
        assertEquals(Fact.Day(today, isToday = true), fact("Welcher Tag ist heute?", "de"))
        assertEquals(Fact.Day(today, isToday = true), fact("what's the date today", "en"))
        assertEquals(LocalDate.of(2026, 12, 24), (fact("Welcher Wochentag ist Heiligabend?", "de") as? Fact.Day)?.date)
    }

    /** "When is it?" is about what was said before, and "What's on today?" about the calendar. */
    @Test
    fun whatPointsAtSomethingElseIsNotToday() = listOf(
        "de" to "Wann ist das genau?", "de" to "An welchem Tag war das?", "en" to "When is it?", "en" to "Which day is it on?", "en" to "whats on today",
        "en" to "What time is it at?", "pl" to "Kiedy to jest?", "cs" to "Kdy je to?"
    ).forEach { (language, said) -> assertNull(said, fact(said, language)) }

    /** "New Year's Eve" is not the eve of something, and "Tag der Deutschen Einheit" no day of the week. */
    @Test
    fun aDayIsKnownByItsWholeName() {
        assertEquals("2026-12-31", day("When is New Year's Eve?", "en"))
        assertEquals("2026-12-26", day("When is Boxing Day?", "en"))
        assertEquals("2026-10-03", day("Wann ist der Tag der Deutschen Einheit?", "de"))
        assertEquals("2026-05-26", day("Kiedy jest Dzień Matki?", "pl"))
        assertEquals("2026-12-24", day("Kdy je Štědrý den?", "cs"))
    }

    /** A day of every year: the coming one, the last one where it "was", and any that is named. */
    @Test
    fun theYearIsTheOneThatIsMeant() {
        assertEquals("2027-01-01", day("What day is January 1st?", "en", today = "2026-12-24"))
        assertEquals("2027-01-01", day("Welcher Wochentag ist der erste Januar?", "de", today = "2026-12-24"))
        assertEquals("2026-12-25", day("An welchem Tag war Weihnachten?", "de", today = "2026-12-28"))
        assertEquals("2027-03-28", day("When is Easter next year?", "en"))
        assertEquals("2030-12-31", day("Auf welchen Tag fällt Silvester 2030?", "de"))
        assertEquals("1990-05-03", day("Welcher Wochentag war der 3. Mai 1990?", "de"))
        // "Yesterday" is one day and moves nowhere.
        assertEquals("2026-03-10", day("Welcher Tag war gestern?", "de"))
    }

    @Test
    fun theDaysUntilAreCounted() {
        assertEquals(Fact.Until(LocalDate.of(2026, 12, 24), 288), fact("Wie viele Tage noch bis Heiligabend?", "de"))
        assertEquals(14, (fact("how many days until the 25th of March", "en") as? Fact.Until)?.days)
        // A day that has been is the one of next year.
        assertEquals(LocalDate.of(2027, 2, 2), (fact("how long until the 2nd of February", "en") as? Fact.Until)?.date)
    }

    @Test
    fun theWeekIsTold() = assertEquals(Fact.Week(11, LocalDate.of(2026, 3, 9)), fact("Welche Kalenderwoche haben wir?", "de"))

    @Test
    fun sumsAreWorkedOut() = listOf(
        Triple("de", "Was ist 17 mal 23?", "391"), Triple("de", "wie viel sind zwölf plus dreißig", "42"), Triple("en", "what's 144 divided by 12", "12"),
        Triple("pl", "ile to jest 7 razy 8", "56"), Triple("cs", "kolik je 15 minus 6", "9"),
        // A dot is a thousand only where one can stand.
        Triple("de", "Was ist 0.125 mal 8?", "1"), Triple("de", "Was ist 1.500 mal 2?", "3000"), Triple("en", "what is 1.500 times 2", "3"),
        Triple("de", "Was ist neun zum Quadrat?", "81"), Triple("cs", "kolik je 5 na druhou", "25")
    ).forEach { (language, said, result) ->
        val sum = fact(said, language) as? Fact.Sum
        assertTrue(said, sum != null && sum.isExact && sum.result.compareTo(BigDecimal(result)) == 0)
    }

    @Test
    fun whatIsNoQuestionForATelephoneIsLeftAlone() = listOf(
        "de" to "Um wie viel Uhr ist mein Termin?", "de" to "Wie spät kommt das Paket?", "de" to "Welcher Tag passt dir?", "en" to "What time is my flight?",
        "en" to "Set a timer for 5 minutes", "de" to "Stell den Wecker auf 7", "de" to "Zwei plus Kinder",
        // Three by four is the size of something.
        "pl" to "3 na 4"
    ).forEach { (language, said) -> assertNull(said, fact(said, language)) }

    @Test
    fun anAppThatHasNoneOfItKeepsItsOwnSentences() {
        val index = CorpusCatalog.index("de")
        assertEquals(Fact.Time(), AssistantFacts.of("Wie spät ist es?", index, today))
        assertNull(AssistantFacts.of("Wann ist mein nächster Termin?", index, today))
    }
}
