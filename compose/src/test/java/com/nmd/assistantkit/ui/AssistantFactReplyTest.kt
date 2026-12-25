package com.nmd.assistantkit.ui

import com.nmd.assistantkit.core.AssistantFacts
import com.nmd.assistantkit.text.UiText
import com.nmd.assistantkit.ui.models.AssistantChipAction
import java.time.Clock
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import kotlin.random.Random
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

    private fun reply(said: String, language: String, today: String, random: Random = Random) = LocalDate.parse(today).let { day ->
        val clock = Clock.fixed(day.atTime(LocalTime.NOON).atZone(BERLIN).toInstant(), BERLIN)
        AssistantFactReply.message(1, said, AssistantFacts.of(said, language, day) ?: throw AssertionError(said), language, clock, random)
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

    /** The price stands large, and below it what the percentage alone comes to: the tip to leave, the money saved. */
    @Test
    @Config(qualifiers = "de")
    fun aPercentageIsSaidWithWhatItComesTo() {
        fun plain(text: String?) = text?.replace('\u00A0', ' ')
        val tax = reply("Was sind 49 Euro plus 19 Prozent?", "de", "2026-03-11")
        assertEquals("49 € + 19 % = 58,31 € (19 % = 9,31 €)", plain(tax.text.asString(app)))
        assertEquals("58,31 €", plain(tax.highlight?.lead?.asString(app)))
        assertEquals("49 € + 19 %", plain(tax.highlight?.title?.asString(app)))
        assertEquals("19 % = 9,31 €", plain(tax.highlight?.subtitle?.asString(app)))
        assertEquals("100 € ÷ 3 ≈ 33,33 €", plain(reply("100 Euro durch 3 Leute", "de", "2026-03-11").text.asString(app)))
        assertEquals("20 ÷ 80 = 25 %", plain(reply("Wie viel Prozent sind 20 von 80?", "de", "2026-03-11").text.asString(app)))
        assertEquals("350 ÷ 2 = 175", plain(reply("Was ist die Hälfte von 350?", "de", "2026-03-11").text.asString(app)))
    }

    /** Money is written the way the language writes it. */
    @Test
    @Config(qualifiers = "en")
    fun moneyIsWrittenAsTheLanguageDoes() {
        assertEquals("$60 − 25 % = $45 (25 % = $15)", reply("25 percent off 60 dollars", "en", "2026-03-11").text.asString(app))
        assertEquals("£90 ÷ 4 = £22.50", reply("Split 90 pounds between 4 people", "en", "2026-03-11").text.asString(app))
    }

    /** Every side comes up, and nothing that is not one - and it is thrown again with one tap. */
    @Test
    @Config(qualifiers = "de")
    fun whatIsLeftToChanceFallsEveryWay() {
        fun all(said: String) = (1..400).map { reply(said, "de", "2026-03-11", Random(it)).highlight!!.lead.asString(app) }.toSet()
        assertEquals(setOf("Kopf", "Zahl"), all("Wirf eine Münze"))
        assertEquals((1..6).map(Int::toString).toSet(), all("Würfel mal"))
        assertEquals((2..12).map(Int::toString).toSet(), all("Wirf zwei Würfel"))
        assertEquals((5..9).map(Int::toString).toSet(), all("Nenn mir eine Zahl zwischen 5 und 9"))
        assertEquals(setOf("Kino", "Theater"), all("Entscheide für mich: Kino oder Theater"))

        val reply = reply("Wirf zwei Würfel", "de", "2026-03-11", Random(1))
        val (first, second) = reply.highlight!!.title.asString(app).split(" + ").map(String::toInt)
        assertEquals("Gewürfelt: $first + $second = ${first + second}.", reply.text.asString(app))
        assertEquals(AssistantChipAction.Ask("Wirf zwei Würfel"), reply.chips.single().action)
    }

    /**
     * Only the value is drawn. Whatever the sentence says has to stand in it, or in what was asked - but for the
     * "Gewürfelt:" in front of what fell.
     */
    @Test
    @Config(qualifiers = "de")
    fun nothingIsSaidThatIsNotShown() {
        fun lost(said: String) = reply(said, "de", "2026-03-11", Random(1)).let { reply ->
            val value = reply.highlight!!
            fun words(text: UiText?) = text?.asString(app).orEmpty()
            val shown = AssistantOnce.Value(words(value.lead), words(value.caption), words(value.title), words(value.subtitle), isComplete = false)
            reply.text.asString(app).takeIf { value.isComplete && AssistantOnce.of(it, said, shown).sentence }
        }
        val asked = listOf(
            "Was ist 17 mal 23", "siebzehn mal dreiundzwanzig", "15 Prozent von 80", "30 Euro plus 10 Prozent", "Wie spät ist es?",
            "Wie spät ist es in der Schweiz?", "Welcher Tag ist heute?", "Wann ist Ostern?", "Auf welchen Tag fällt der 1. Mai?",
            "Wie viele Tage sind es noch bis Ostern?", "Wie viele Kilometer sind 5 Meilen?"
        )
        assertEquals(emptyMap<String, String>(), asked.associateWith(::lost).filterValues { it != null })
    }

    private companion object {
        val BERLIN: ZoneId = ZoneId.of("Europe/Berlin")
    }
}
