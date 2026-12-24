package com.nmd.assistantkit.ui

import com.nmd.assistantkit.core.AssistantFacts
import java.time.Clock
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** What a telephone knows by itself, as it is said and as it stands on its card. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class AssistantFactReplyTest {

    private val app = RuntimeEnvironment.getApplication()

    private fun reply(said: String, language: String, today: String) = LocalDate.parse(today).let { day ->
        val clock = Clock.fixed(day.atTime(LocalTime.NOON).atZone(BERLIN).toInstant(), BERLIN)
        AssistantFactReply.message(1, AssistantFacts.of(said, language, day) ?: throw AssertionError(said), language, clock)
    }

    /** The first of January may belong to the last week of the year before. */
    @Test
    @Config(qualifiers = "en")
    fun theWeekIsSaidWithTheYearItIsCountedIn() {
        fun week(today: String) = reply("What day is it?", "en", today).highlight?.subtitle?.asString(app)
        assertEquals("Week 53 of 2026", week("2027-01-01"))
        assertEquals("Week 1 of 2030", week("2029-12-31"))
    }

    @Test
    @Config(qualifiers = "de")
    fun aDayThatIsOverWas() {
        assertEquals("Das war Freitag, 25. Dezember 2026.", reply("An welchem Tag war Weihnachten?", "de", "2026-12-28").text.asString(app))
        assertEquals("Das ist Donnerstag, 31. Dezember 2026.", reply("Wann ist Silvester?", "de", "2026-12-28").text.asString(app))
    }

    /** A country keeps its article, and a place the word before it: "ve Vídni", not "v Vídni". */
    @Test
    @Config(qualifiers = "de")
    fun aPlaceIsNamedAsItWasSaid() {
        val there = reply("wie spät ist es in der Schweiz?", "de", "2026-03-11")
        assertEquals("In der Schweiz ist es 12:00 Uhr.", there.text.asString(app))
        assertEquals("Schweiz", there.highlight?.title?.asString(app))
    }

    @Test
    @Config(qualifiers = "cs")
    fun theWordBeforeAPlaceIsTheOneThatWasSaid() =
        assertEquals("Ve Vídni je 12:00.", reply("Kolik je hodin ve Vídni?", "cs", "2026-03-11").text.asString(app))

    /** Rounded or not is said, and the number stands large, with its measure behind it. */
    @Test
    @Config(qualifiers = "de")
    fun aMeasureIsSaidInTheWordsOfTheQuestion() {
        val rounded = reply("wie viele kilometer sind 5 meilen", "de", "2026-03-11")
        assertEquals("5 Meilen sind etwa 8,05 Kilometer.", rounded.text.asString(app))
        assertEquals("≈ 8,05 Kilometer", rounded.highlight?.lead?.asString(app))
        assertEquals("5 Meilen", rounded.highlight?.title?.asString(app))
        assertEquals("1 Tag sind 1.440 Minuten.", reply("Wie viele Minuten hat ein Tag?", "de", "2026-03-11").text.asString(app))
    }

    private companion object {
        val BERLIN: ZoneId = ZoneId.of("Europe/Berlin")
    }
}
