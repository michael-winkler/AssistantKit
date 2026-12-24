package com.nmd.assistantkit.core

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate

/** Days that are described and not written down. */
class AssistantWordedDaysTest {

    /** A Wednesday. */
    private val today = LocalDate.of(2026, 3, 11)

    private fun check(vararg cases: Pair<String, String?>) {
        val wrong = cases.mapNotNull { (said, day) ->
            val got = AssistantPeriods.days(said, today).singleOrNull()?.toString()
            if (got == day) null else "\"$said\" -> $got, meant $day"
        }
        assertEquals(wrong.joinToString("\n"), 0, wrong.size)
    }

    @Test
    fun aWeekdayIsCountedWithinItsMonth() = check(
        "am letzten Donnerstag im Monat" to "2026-03-26",
        "der zweite Montag im Juni" to "2026-06-08",
        "the last Thursday of the month" to "2026-03-26",
        "the first Monday in April" to "2026-04-06",
        "ostatni czwartek miesiąca" to "2026-03-26",
        "poslední čtvrtek v měsíci" to "2026-03-26",
        // The first Monday of March is over.
        "der erste Montag im Monat" to "2026-04-06"
    )

    @Test
    fun weeksAreCountedOnFromTheDayThatWasSaid() = check(
        "morgen in einer Woche" to "2026-03-19",
        "Samstag in zwei Wochen" to "2026-03-28",
        "two weeks from tomorrow" to "2026-03-26",
        "a week from Saturday" to "2026-03-21"
    )

    @Test
    fun aDateInWordsIsADate() = check(
        "am siebten Mai" to "2026-05-07",
        "am einundzwanzigsten Juni" to "2026-06-21",
        "on the ninth of May" to "2026-05-09",
        "May ninth" to "2026-05-09",
        "dziewiątego maja" to "2026-05-09",
        "devátého května" to "2026-05-09",
        "am 17." to "2026-03-17",
        "on the 5th" to "2026-04-05",
        "the 22nd of April" to "2026-04-22",
        "until the 20th" to "2026-03-20",
        "Ende Mai" to "2026-05-31",
        "am Ende des Monats" to "2026-03-31",
        "koniec miesiąca" to "2026-03-31"
    )

    @Test
    fun whatIsCountedAndIsNoDayStaysAsItIs() = check(
        "am dritten Tag" to null,
        "zum zweiten Mal" to null,
        "for the first time" to null,
        "am einunddreißigsten April" to null,
        "der erste Eindruck" to null
    )

    @Test
    fun theDayAfterTomorrowIsNotTomorrow() = check(
        "the day after tomorrow" to "2026-03-13",
        "Remind me the day after tomorrow about the bins" to "2026-03-13",
        "the day before yesterday" to "2026-03-09",
        "tomorrow" to "2026-03-12"
    )

    /** A day may be a word that describes something else. */
    @Test
    fun whatBelongsToADayNamesIt() = check(
        "die morgige Fahrt" to "2026-03-12",
        "der heutige Einkauf" to "2026-03-11",
        "das gestrige Spiel" to "2026-03-10",
        "jutrzejsza wizyta" to "2026-03-12",
        "zítřejší výlet" to "2026-03-12"
    )

    /** Whichever is said first. */
    @Test
    fun aWeekdayInSomeWeeks() = check(
        "Montag in zwei Wochen" to "2026-03-30",
        "in zwei Wochen am Montag" to "2026-03-30",
        "in two weeks on Monday" to "2026-03-30",
        "in zwei Tagen am Freitag" to "2026-03-13"
    )

    @Test
    fun theMonthOfASpanIsSaidOnce() = assertEquals(
        listOf("2026-04-03", "2026-04-07"), AssistantDates.days("vom dritten bis siebten April", today).map { it.toString() }
    )

    /** "From tomorrow on": Polish and Czech bend that word as well. */
    @Test
    fun tomorrowIsReadInItsOtherForms() = check("Od jutra bez cukru" to "2026-03-12", "Od zítřka bez cukru" to "2026-03-12")
}
