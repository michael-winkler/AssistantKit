package com.nmd.assistantkit.ui

import com.nmd.assistantkit.core.AssistantFacts
import com.nmd.assistantkit.text.UiText
import com.nmd.assistantkit.ui.models.AssistantChipAction
import com.nmd.assistantkit.ui.models.AssistantMessage
import com.nmd.assistantkit.ui.models.AssistantTone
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

    private fun reply(said: String, language: String, today: String, random: Random = Random, zone: ZoneId = BERLIN) = LocalDate.parse(today).let { day ->
        val clock = Clock.fixed(day.atTime(LocalTime.NOON).atZone(zone).toInstant(), zone)
        AssistantFactReply.message(1, said, AssistantFacts.of(said, language, day) ?: throw AssertionError(said), language, clock, random)
    }

    /** What stands on the card: large, above it, and the two lines beside it. */
    private fun AssistantMessage.card() = highlight!!.run { listOf(lead, caption, title, subtitle).map { it?.asString(app) } }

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

    /** The unit that was asked for stands large, and what is left over of it below - and one day is no "1 Tage". */
    @Test
    @Config(qualifiers = "de")
    fun howFarADayIsIsToldInTheUnitThatWasAskedFor() {
        val weeks = reply("Wie viele Wochen sind es noch bis Ostern?", "de", "2026-03-11")
        assertEquals("Noch 3 Wochen und 4 Tage: Sonntag, 5. April 2026.", weeks.text.asString(app))
        assertEquals(listOf("3", "WOCHEN", "Sonntag, 5. April 2026", "+ 4 Tage"), weeks.card())
        assertEquals("Das ist 2 Monate und 1 Tag her: Samstag, 10. Januar 2026.", reply("Wie viele Monate ist der 10. Januar her?", "de", "2026-03-11").text.asString(app))
        // Less than one of them is told in days.
        assertEquals(listOf("5", "TAGE", "Montag, 16. März 2026", null), reply("Wie viele Wochen sind es noch bis zum 16. März?", "de", "2026-03-11").card())
        assertEquals("Das macht 30 Tage: 01.05.2026 – 31.05.2026.", reply("Wie viele Tage sind es vom 1. bis zum 31. Mai?", "de", "2026-03-11").text.asString(app))
    }

    /** Every language counts the days its own way: "76 dni" in Polish, where the platform says "76 dób". */
    @Test
    @Config(qualifiers = "pl")
    fun daysAreCountedAsPeopleDo() {
        val left = reply("Ile tygodni zostało do Wigilii?", "pl", "2026-03-11")
        assertEquals("Jeszcze 41 tygodni i 1 dzień: czwartek, 24 grudnia 2026.", left.text.asString(app))
        assertEquals("Luty 2028 ma 29 dni.", reply("Ile dni ma luty w 2028 roku?", "pl", "2026-03-11").text.asString(app))
    }

    @Test
    @Config(qualifiers = "cs")
    fun weeksAndDaysAreJoinedInCzech() =
        assertEquals("Ještě 41 týdnů a 1 den: čtvrtek 24. prosince 2026.", reply("Kolik týdnů zbývá do Štědrého dne?", "cs", "2026-03-11").text.asString(app))

    /**
     * Whether a year is a leap year is a yes or a no: a card with the number that was asked about would answer nothing.
     * Of one that is long over it is not told when the next one comes.
     */
    @Test
    @Config(qualifiers = "de")
    fun aLeapYearIsSaidWithTheNextOne() {
        assertEquals("Nein, 2027 ist kein Schaltjahr. Das nächste ist 2028.", reply("Ist 2027 ein Schaltjahr?", "de", "2026-03-11").text.asString(app))
        assertEquals("Nein, 1900 ist kein Schaltjahr.", reply("War 1900 ein Schaltjahr?", "de", "2026-03-11").text.asString(app))
        val yes = reply("Ist 2028 ein Schaltjahr?", "de", "2026-03-11")
        assertEquals(Triple("Ja, 2028 ist ein Schaltjahr.", null, AssistantTone.NEUTRAL), Triple(yes.text.asString(app), yes.highlight, yes.tone))
        assertEquals(listOf("2028", null, "Schaltjahr", null), reply("Wann ist das nächste Schaltjahr?", "de", "2026-03-11").card())
        assertEquals(listOf("29", "TAGE", "Februar 2028", "Schaltjahr"), reply("Wie viele Tage hat der Februar 2028?", "de", "2026-03-11").card())
    }

    /** The day is said where it is another one. */
    @Test
    @Config(qualifiers = "de")
    fun aTimeSaysWhichDayItIsOnlyWhereItIsAnother() {
        assertEquals("Dann ist es 13:30 Uhr.", reply("Wie spät ist es in anderthalb Stunden?", "de", "2026-03-11").text.asString(app))
        assertEquals("Dann ist es Donnerstag, 12. März 2026, 02:00 Uhr.", reply("Wie spät ist es in 14 Stunden?", "de", "2026-03-11").text.asString(app))
        assertEquals("Noch 6 Stunden und 15 Minuten: 18:15.", reply("Wie lange noch bis 18:15?", "de", "2026-03-11").text.asString(app))
        assertEquals("Dann ist es 20:15 Uhr.", reply("Das Spiel beginnt um 18:30 und dauert 105 Minuten, wann ist es zu Ende?", "de", "2026-03-11").text.asString(app))
    }

    /** Born in 1984 is one of two ages, and both are told. */
    @Test
    @Config(qualifiers = "en")
    fun anAgeIsToldAsWellAsItIsKnown() {
        assertEquals("41 – 42 years old, born: 1984.", reply("How old is somebody who was born in 1984?", "en", "2026-03-11").text.asString(app))
        assertEquals(listOf("35", "YEARS", "Born: May 4, 1990", null), reply("I was born on May 4th 1990, how old am I?", "en", "2026-03-11").card())
    }

    /** The clocks are put forward on a day, and at an hour that is not there. */
    @Test
    @Config(qualifiers = "de")
    fun theClocksChangeOnADay() {
        val change = reply("Wann wird wieder auf Sommerzeit umgestellt?", "de", "2026-03-11")
        assertEquals("Zeitumstellung: Sonntag, 29. März 2026, 02:00 → 03:00.", change.text.asString(app))
        assertEquals(listOf("29", "MÄR", "Sonntag", "2026 · 02:00 → 03:00"), change.card())
        // No value, no card, and a plain sentence.
        val never = reply("Wann wird wieder auf Sommerzeit umgestellt?", "de", "2026-03-11", zone = ZoneId.of("Asia/Tokyo"))
        assertEquals("In deiner Zeitzone wird die Uhr nicht umgestellt.", never.text.asString(app))
        assertEquals(null to AssistantTone.NEUTRAL, never.highlight to never.tone)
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
            "Wie viele Tage sind es noch bis Ostern?", "Wie viele Kilometer sind 5 Meilen?", "In welcher Woche ist Ostern?", "Wie viele Wochen ist Silvester her?",
            "Wie viele Tage liegen zwischen dem 3. April und dem 1. Juni?", "Wie viele Tage hat der September?", "Wie spät ist es in 14 Stunden?",
            "Wie viele Stunden noch bis 22 Uhr?", "Wie viele Stunden sind es von 8 bis 16 Uhr?", "Wie alt ist jemand, der 1971 geboren wurde?"
        )
        assertEquals(emptyMap<String, String>(), asked.associateWith(::lost).filterValues { it != null })
    }

    private companion object {
        val BERLIN: ZoneId = ZoneId.of("Europe/Berlin")
    }
}
