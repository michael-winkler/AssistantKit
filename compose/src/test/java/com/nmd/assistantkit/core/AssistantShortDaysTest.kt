package com.nmd.assistantkit.core

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate

/** "Fr 14 Uhr" is a Friday, and "do it", "I am so tired" and "sun cream" are no days. */
class AssistantShortDaysTest {

    /** A Wednesday. */
    private val today = LocalDate.of(2026, 3, 11)

    private fun check(vararg cases: Pair<String, String>) {
        val wrong = cases.mapNotNull { (said, days) ->
            val got = AssistantDates.days(said, today).joinToString(" ")
            if (got == days) null else "\"$said\" -> $got, meant $days"
        }
        assertEquals(wrong.joinToString("\n"), 0, wrong.size)
    }

    @Test
    fun aTimeBehindItMakesItADay() = check(
        "Fr 14 Uhr Zahnarzt" to "2026-03-13",
        "Mo. 9:00 Teamrunde" to "2026-03-16",
        "Massage Do 8:30" to "2026-03-12",
        "Mi 10 Uhr Friseur" to "2026-03-11",
        "So 11 Uhr Brunch" to "2026-03-15",
        "Sa früh joggen" to "2026-03-14",
        "sat 10am car wash" to "2026-03-14",
        "football wed 6pm" to "2026-03-11",
        "sun evening call Rosa" to "2026-03-15",
        "śr. 17:30 basen" to "2026-03-11",
        "sob rano targ" to "2026-03-14",
        "čt 17:30 plavání" to "2026-03-12",
        "so večer kino" to "2026-03-14"
    )

    @Test
    fun aWordInFrontMakesItOne() = check(
        "am Di um fünf" to "2026-03-17",
        "bis Fr Steuer abgeben" to "2026-03-13",
        "nächsten Mo Reifen wechseln" to "2026-03-16",
        "am So Kuchen backen" to "2026-03-15",
        "haircut on sun at 11" to "2026-03-15",
        "pay the gardener by sat" to "2026-03-14",
        "dentysta w pt o 15" to "2026-03-13",
        "oddać książki do czw" to "2026-03-12",
        "zubař ve st v 15" to "2026-03-11",
        "v ne oběd u babičky" to "2026-03-15"
    )

    @Test
    fun whatIsNoOtherWordIsOneAnywhere() = check(
        "thurs choir" to "2026-03-12",
        "lunch fri w/ Ben" to "2026-03-13",
        "dentist mon" to "2026-03-16",
        "wt fryzjer" to "2026-03-17"
    )

    @Test
    fun oneSaysOfTheOtherWhatItIs() = check(
        "Mo, Mi und Fr um sieben laufen" to "2026-03-16 2026-03-11 2026-03-13",
        "Di + Do Sport" to "2026-03-17 2026-03-12",
        "tue/thu yoga" to "2026-03-17 2026-03-12",
        "pon i czw siłownia" to "2026-03-16 2026-03-12",
        "po a st trénink" to "2026-03-16 2026-03-11"
    )

    @Test
    fun aDashIsAStretchOfDays() = listOf("Mo-Mi Seminar", "mon – wed seminar", "pn-śr szkolenie", "po-st školení", "Mo bis Mi Seminar").forEach {
        assertEquals(it, LocalDate.of(2026, 3, 16)..LocalDate.of(2026, 3, 18), AssistantDates.range(it, today))
    }

    @Test
    fun everyOtherWordStaysWhatItIs() = check(
        "Do the laundry" to "",
        "10 am do the dishes" to "",
        "so, do it" to "",
        "I am so tired" to "",
        "ruf ihn so gegen 10 Uhr an" to "",
        "ruf so 10 Uhr rum an" to "",
        "Tue Butter auf die Liste" to "",
        "he sat at the window" to "",
        "buy sun cream" to "",
        "Mon Chéri kaufen" to "",
        "spotkanie w MON" to "",
        "przypomnij mi o 8:30" to "",
        "otwarte do 8:30" to "",
        "zavolej po 9:00" to "",
        "ne ráno" to "",
        "pořad na ČT" to "",
        "50 ct Pfand" to "",
        "St. Pauli" to ""
    )

    /** It belongs to when something is, and not to what it is. */
    @Test
    fun theRestIsWhatItIsAbout() = listOf(
        "Fr 14 Uhr Zahnarzt" to "Zahnarzt", "Mo-Mi Seminar in Ulm" to "Seminar in Ulm", "lunch fri w/ Ben" to "Lunch w/ Ben",
        "get sun cream by sat" to "Get sun cream", "dentysta w pt o 15" to "Dentysta", "v ne oběd u babičky" to "Oběd u babičky"
    ).forEach { (said, thing) -> assertEquals(said, thing, AssistantContents.text(said, today = today)) }

    @Test
    fun theyComeBackAsTheWholeNamesDo() = listOf(
        "jeden Mo und Mi um 18 Uhr Yoga" to "FREQ=WEEKLY;BYDAY=MO,WE", "every tue and thu at 7pm" to "FREQ=WEEKLY;BYDAY=TU,TH",
        "co czw basen o 19" to "FREQ=WEEKLY;BYDAY=TH", "každý pá v 8 porada" to "FREQ=WEEKLY;BYDAY=FR"
    ).forEach { (said, rule) -> assertEquals(said, rule, AssistantRepeats.of(said, today)?.rule) }
}
