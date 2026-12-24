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
        "a week from Saturday" to "2026-03-21",
        // Counted from the coming Monday.
        "a week on Monday" to "2026-03-23",
        "Monday week at ten" to "2026-03-23",
        "a fortnight tomorrow" to "2026-03-26",
        "in a fortnight" to "2026-03-25",
        "in two weeks' time" to "2026-03-25",
        "za tydzień w sobotę" to "2026-03-21",
        "ve čtvrtek za týden" to "2026-03-19",
        // A planning for the week is no other week.
        "Monday week planning" to "2026-03-16"
    )

    @Test
    fun aDayMayBeCalledByItsName() = check(
        "Heiligabend um fünf Bescherung" to "2026-12-24",
        "an Silvester wollen wir kochen" to "2026-12-31",
        "on Good Friday" to "2026-04-03",
        "Boxing Day at noon" to "2026-12-26",
        "w Wigilię" to "2026-12-24",
        "na Štědrý den" to "2026-12-24",
        // These are not about when.
        "Weihnachten bei Oma" to null,
        "Schreib an Nikolaus" to null,
        "presents for Christmas" to null,
        // The day that is named as one is meant.
        "am Freitag den Baum für Heiligabend kaufen" to "2026-03-13"
    )

    @Test
    fun aSlipInADayDoesNotHideIt() = check(
        "Donerstag um zehn" to "2026-03-12",
        "Smastag" to "2026-03-14",
        "Freittag" to "2026-03-13",
        "tomorow at six" to "2026-03-12",
        "wendesday" to "2026-03-11",
        "w poniedzalek" to "2026-03-16",
        "ve ctvrtk" to "2026-03-12",
        // Words of their own.
        "borgen" to null,
        "Hüte" to null,
        "worek" to null,
        "robota" to null,
        "Frida" to null
    )

    @Test
    fun aMonthSaidOnceBelongsToBothEnds() {
        listOf(
            "vom 4. bis zum 18. Juli", "from the 4th to the 18th of July", "4 to 18 July", "July 4 to 18", "od 4 do 18 lipca", "od 4. do 18. července"
        ).forEach { assertEquals(it, LocalDate.of(2026, 7, 4)..LocalDate.of(2026, 7, 18), AssistantDates.range(it, today)) }
    }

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

    /** An apostrophe and a full stop belong to the name of the day. */
    @Test
    fun theWholeNameOfADayIsRead() = check(
        "Fireworks on New Year's Eve" to "2026-12-31",
        "Fireworks on New Year’s Eve" to "2026-12-31",
        "Kranz basteln am 1. Advent" to "2026-11-29",
        "Opravit kolo od zítřka" to "2026-03-12",
        "Od jutra bez cukru" to "2026-03-12"
    )

    @Test
    fun aMonthMayBeCountedAsWell() = check(
        "Einweihung am zwölften Fünften" to "2026-05-12",
        "trzynastego czwartego masaż" to "2026-04-13",
        "třináctýho čtvrtý masáž" to "2026-04-13",
        // Twenty-one is one number, and no twentieth of January.
        "dvacátého prvního" to "2026-03-21",
        "imieniny Ewy dwudziesty czwarty grudnia" to "2026-12-24",
        "Dentist 4/22" to "2026-04-22",
        "Dentist 22/4" to "2026-04-22",
        // Either of them may be the month.
        "Dentist 3/4" to null,
        "1/2 onion" to null
    )

    @Test
    fun theDayOfAMonthMayStandInFront() = check(
        "Siedemnastego przychodzi hydraulik" to "2026-03-17",
        "Sedmnáctého přijede babička" to "2026-03-17",
        "Pátého začínají prázdniny" to "2026-04-05",
        "Pierwszego dnia pada" to null,
        "Drugiego razu nie będzie" to null
    )

    /** The weekday in such a name was taken for the coming one. */
    @Test
    fun aNameWithAWeekdayInItIsAnotherDay() = check(
        "Am Karsamstag Eier färben" to "2026-04-04",
        "On Black Friday buy a monitor" to "2026-11-27",
        "On Palm Sunday church at ten" to "2026-03-29",
        "W Wielką Sobotę malowanie jajek" to "2026-04-04",
        "W tłusty czwartek kupić pączki" to "2027-02-04",
        "Velký pátek volno" to "2026-04-03",
        "Na Květnou neděli do kostela" to "2026-03-29"
    )

    @Test
    fun moreDaysHaveANameOfTheirOwn() = check(
        "Fronleichnam Ausflug mit den Kindern" to "2026-06-04",
        "Am Buß- und Bettag Kinder betreuen" to "2026-11-18",
        "Am Totensonntag Kerze anzünden" to "2026-11-22",
        "Essen am 2. Weihnachtsfeiertag" to "2026-12-26",
        "On Thanksgiving call Aunt May" to "2026-11-26",
        "Pancake Day dinner with the kids" to "2027-02-09",
        "Meet at the pub on St Patrick's Day" to "2026-03-17",
        "Na Dzień Kobiet kwiaty dla mamy" to "2027-03-08",
        "W Dzień Ojca zadzwonić do taty" to "2026-06-23",
        "Na Den otců koupit dort" to "2026-06-21",
        "Na čarodějnice oheň u Nováků" to "2026-04-30"
    )

    @Test
    fun aDayMayBeWrittenInAHurry() = check(
        "gym tmrw" to "2026-03-12", "pick up parcel tmr" to "2026-03-12", "Kino 2nite" to "2026-03-11", "mrgn friseur" to "2026-03-12", "zejtra kadeřník" to "2026-03-12",
        "Zítřek nechat volný" to "2026-03-12"
    )

    /** Czech counts the ones first as well. */
    @Test
    fun theOnesMayStandInFrontOfTheTens() = check(
        "Pětadvacátého května svatba" to "2026-05-25",
        "třiadvacátýho dubna revize" to "2026-04-23",
        "jednatřicátého srpna" to "2026-08-31"
    )
}
