package com.nmd.assistantkit.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate

/** "Jeden Montag" is more than the coming one. */
class AssistantRepeatsTest {

    /** A Wednesday. */
    private val today = LocalDate.of(2026, 3, 11)

    @Test
    fun theRuleIsRead() = listOf(
        "Erinnere mich jeden Montag um acht an den Müll" to "FREQ=WEEKLY;BYDAY=MO",
        "Alle zwei Wochen Blumen gießen" to "FREQ=WEEKLY;INTERVAL=2",
        "jeden Tag um sieben Tabletten" to "FREQ=DAILY",
        "Immer am Dienstag und Freitag Training" to "FREQ=WEEKLY;BYDAY=TU,FR",
        "Miete am 1. jedes Monats" to "FREQ=MONTHLY;BYMONTHDAY=1",
        "Remind me every other Thursday about the bins" to "FREQ=WEEKLY;INTERVAL=2;BYDAY=TH",
        "wake me at six on weekdays" to "FREQ=WEEKLY;BYDAY=MO,TU,WE,TH,FR",
        "every month pay the rent" to "FREQ=MONTHLY",
        "Przypominaj mi w każdy poniedziałek o śmieciach" to "FREQ=WEEKLY;BYDAY=MO",
        "Připomeň mi každý pátek nákup" to "FREQ=WEEKLY;BYDAY=FR"
    ).areRead()

    /** Several days, a day counted within the month, and what the working days are called. */
    @Test
    fun theDaysAreRead() = listOf(
        "Wecker um halb sechs, werktags." to "FREQ=WEEKLY;BYDAY=MO,TU,WE,TH,FR",
        "Hanteln jeden Montag und jeden Donnerstag" to "FREQ=WEEKLY;BYDAY=MO,TH",
        "Montags bis donnerstags Vesper richten" to "FREQ=WEEKLY;BYDAY=MO,TU,WE,TH",
        "Jedes zweite Wochenende Opa abholen" to "FREQ=WEEKLY;INTERVAL=2;BYDAY=SA,SU",
        "Wöchentlich freitags Kasse zählen" to "FREQ=WEEKLY;BYDAY=FR",
        "Miete am 1. und 15. jedes Monats" to "FREQ=MONTHLY;BYMONTHDAY=1,15",
        "Jeden 20. Sparplan prüfen" to "FREQ=MONTHLY;BYMONTHDAY=20",
        "Alle drei Monate am 1. Filter tauschen" to "FREQ=MONTHLY;INTERVAL=3;BYMONTHDAY=1",
        "Zähler ablesen am letzten Tag jedes Monats" to "FREQ=MONTHLY;BYMONTHDAY=-1",
        "Jeden ersten und dritten Montag im Monat Papier raus" to "FREQ=MONTHLY;BYDAY=1MO,3MO",
        "Am letzten Werktag jedes Monats abrechnen" to "FREQ=MONTHLY;BYDAY=MO,TU,WE,TH,FR;BYSETPOS=-1",
        "Rent on the 1st and 15th of every month" to "FREQ=MONTHLY;BYMONTHDAY=1,15",
        "Book club on the last Friday of each month" to "FREQ=MONTHLY;BYDAY=-1FR",
        "Backup every first Monday of the month" to "FREQ=MONTHLY;BYDAY=1MO",
        "Invoice monthly on the 5th" to "FREQ=MONTHLY;BYMONTHDAY=5",
        "Stretch every single day." to "FREQ=DAILY",
        "Once a week on Sunday call grandma" to "FREQ=WEEKLY;BYDAY=SU",
        "Basen w poniedziałki i środy" to "FREQ=WEEKLY;BYDAY=MO,WE",
        "W każdy wtorek i w każdy piątek angielski" to "FREQ=WEEKLY;BYDAY=TU,FR",
        "Budzik w każdy dzień roboczy" to "FREQ=WEEKLY;BYDAY=MO,TU,WE,TH,FR",
        "Czynsz 15. każdego miesiąca" to "FREQ=MONTHLY;BYMONTHDAY=15",
        "Plavání v pondělky a ve středy" to "FREQ=WEEKLY;BYDAY=MO,WE",
        "Budík každý všední den" to "FREQ=WEEKLY;BYDAY=MO,TU,WE,TH,FR",
        "Nájem každý měsíc 5." to "FREQ=MONTHLY;BYMONTHDAY=5"
    ).areRead()

    @Test
    fun howManyLieBetweenIsRead() = listOf(
        "Alle zehn Tage Kaktus gießen" to "FREQ=DAILY;INTERVAL=10",
        "Jeden zweiten Tag Bart schneiden" to "FREQ=DAILY;INTERVAL=2",
        "Einmal im Monat Sieb reinigen" to "FREQ=MONTHLY",
        "Jeden Abend Heizung runter" to "FREQ=DAILY",
        "Water the fern every 3 days" to "FREQ=DAILY;INTERVAL=3",
        "Co dwa dni podlej paproć" to "FREQ=DAILY;INTERVAL=2",
        "Co roku przegląd pieca" to "FREQ=YEARLY",
        "Co drugi piątek szachy" to "FREQ=WEEKLY;INTERVAL=2;BYDAY=FR",
        "Každé dva týdny zalít kaktus" to "FREQ=WEEKLY;INTERVAL=2",
        "Týdně zavolat dědovi" to "FREQ=WEEKLY"
    ).areRead()

    /** "Until" is the end and not the first day, and what is left out is left out. */
    @Test
    fun whereItEndsIsRead() {
        listOf(
            "Jeden Tag bis Freitag Tropfen nehmen" to "FREQ=DAILY;UNTIL=20260313",
            "Jeden Montag bis Ende April Kurs" to "FREQ=WEEKLY;BYDAY=MO;UNTIL=20260430",
            "Drops every day until 5 April" to "FREQ=DAILY;UNTIL=20260405",
            "Jeden Tag außer Sonntag Hund füttern" to "FREQ=WEEKLY;BYDAY=MO,TU,WE,TH,FR,SA",
            "Walk every day except weekends" to "FREQ=WEEKLY;BYDAY=MO,TU,WE,TH,FR",
            "Codziennie oprócz soboty i niedzieli budzik" to "FREQ=WEEKLY;BYDAY=MO,TU,WE,TH,FR",
            "Každý den kromě neděle krmit psa" to "FREQ=WEEKLY;BYDAY=MO,TU,WE,TH,FR,SA"
        ).areRead()
        assertEquals(today, AssistantRepeats.first("Jeden Tag bis Freitag Tropfen nehmen", today))
        assertEquals("jeden Tag bis Freitag", AssistantRepeats.of("Nimm jeden Tag bis Freitag Tropfen", today)?.said)
        assertEquals("Nimm Tropfen", AssistantRepeats.without("Nimm jeden Tag bis Freitag Tropfen", today))
    }

    private fun List<Pair<String, String>>.areRead() =
        forEach { (said, rule) -> assertEquals(said, rule, AssistantRepeats.of(said, today)?.rule) }

    @Test
    fun whatComesOnceHasNoRule() = listOf(
        "Erinnere mich am Montag um acht an den Müll", "Dreimal täglich eine Tablette", "Alle Notizen löschen", "Remind me on Thursday about the bins",
        "Every note about the garden", "Przypomnij mi w poniedziałek o śmieciach", "Připomeň mi v pátek nákup",
        "3x täglich Tropfen", "Take the drops twice daily", "Jeden zweiten Kunden anrufen", "Send off the monthly report",
        "Denk morgen ans Daily", "Przypomnij mi w niedzielę o praniu", "Připomeň mi koncem týdne úklid", "Jeden zweiten Werktag Post holen"
    ).forEach { assertNull(it, AssistantRepeats.of(it, today)) }

    @Test
    fun theFirstDayIsTheComingOne() {
        assertEquals(LocalDate.of(2026, 3, 16), AssistantRepeats.first("jeden Montag um acht", today))
        assertEquals(today, AssistantRepeats.first("jeden Mittwoch", today))
        assertEquals(LocalDate.of(2026, 3, 15), AssistantRepeats.first("am 15. jedes Monats", today))
        assertEquals(LocalDate.of(2026, 4, 6), AssistantRepeats.first("jeden Montag ab dem ersten April", today))
        assertEquals(LocalDate.of(2026, 3, 16), AssistantRepeats.first("jeden ersten und dritten Montag im Monat", today))
        assertEquals(LocalDate.of(2026, 3, 31), AssistantRepeats.first("am letzten Tag jedes Monats", today))
        assertEquals(LocalDate.of(2026, 4, 30), AssistantRepeats.first("am letzten Werktag jedes Monats", LocalDate.of(2026, 4, 2)))
        assertEquals(LocalDate.of(2026, 5, 31), AssistantRepeats.first("am 31. jedes Monats", LocalDate.of(2026, 4, 1)))
    }

    /** What comes back begins with a day still to come: the January that was is over. */
    @Test
    fun aDayWithoutItsYearIsTheComingOne() {
        assertEquals(LocalDate.of(2027, 1, 5), AssistantRepeats.first("Opas Geburtstag jedes Jahr am 5. Januar", today))
        assertEquals(LocalDate.of(2027, 1, 11), AssistantRepeats.first("jeden Montag ab dem 5. Januar", today))
        assertEquals(LocalDate.of(2027, 1, 5), AssistantDates.day("am 05.01.", today, ahead = true))
        assertEquals(LocalDate.of(2026, 1, 5), AssistantDates.day("am 05.01.", today))
        assertEquals(LocalDate.of(2026, 1, 5), AssistantDates.day("am 05.01.2026", today, ahead = true))
    }

    /** "Every Monday", moved to a Tuesday, is every Tuesday - in the words it was said with. */
    @Test
    fun itMovesWithItsDay() {
        val (friday, twentieth) = LocalDate.of(2026, 3, 13) to LocalDate.of(2026, 4, 20)
        listOf(
            Triple("jeden Montag", friday, "jeden Freitag"), Triple("alle zwei Wochen am Montag", friday, "alle zwei Wochen am Freitag"),
            Triple("montags", friday, "freitags"), Triple("every other Monday", friday, "every other Friday"),
            Triple("każdy wtorek", LocalDate.of(2026, 3, 18), "każdą środę"), Triple("každé pondělí", friday, "každý pátek"),
            Triple("am 15. jedes Monats", twentieth, "am 20. jedes Monats"), Triple("every month on the 3rd", twentieth, "every month on the 20th"),
            Triple("jeden Tag", friday, "jeden Tag"), Triple("jeden Freitag", friday, "jeden Freitag"),
            Triple("montags und mittwochs", friday, null), Triple("jeden ersten Montag im Monat", friday, null), Triple("Milch", friday, null)
        ).forEach { (said, day, moved) -> assertEquals(said, moved, AssistantRepeats.moved(said, day, today)) }
    }

    @Test
    fun theRestIsWhatItIsAbout() {
        assertEquals("Erinnere mich um acht an den Müll", AssistantRepeats.without("Erinnere mich jeden Montag um acht an den Müll"))
        assertEquals("Remind me about the bins", AssistantRepeats.without("Remind me every other Thursday about the bins"))
        assertEquals("Milch kaufen", AssistantRepeats.without("Milch kaufen"))
        assertEquals("Kaktus gießen.", AssistantRepeats.without("Kaktus gießen, alle zehn Tage."))
    }

    @Test
    fun itCanBeSaidAgainAsItWasSaid() = assertEquals("jeden Montag", AssistantRepeats.of("Erinnere mich jeden Montag um acht an den Müll")?.said)

    /** "Czwarty" and "čtvrtý" are the fourth, and the Thursday begins like them. */
    @Test
    fun aThursdayIsNoFourth() = listOf(
        "basen co czwartek o 19" to "FREQ=WEEKLY;BYDAY=TH", "każdy czwartek basen" to "FREQ=WEEKLY;BYDAY=TH", "každý čtvrtek bazén" to "FREQ=WEEKLY;BYDAY=TH",
        "co czwarty tydzień raport" to "FREQ=WEEKLY;INTERVAL=4", "każdy czwarty czwartek miesiąca" to "FREQ=MONTHLY;BYDAY=4TH"
    ).areRead()
}
