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
    ).forEach { (said, rule) -> assertEquals(said, rule, AssistantRepeats.of(said)?.rule) }

    @Test
    fun whatComesOnceHasNoRule() = listOf(
        "Erinnere mich am Montag um acht an den Müll", "Dreimal täglich eine Tablette", "Alle Notizen löschen", "Remind me on Thursday about the bins",
        "Every note about the garden", "Przypomnij mi w poniedziałek o śmieciach", "Připomeň mi v pátek nákup"
    ).forEach { assertNull(it, AssistantRepeats.of(it)) }

    @Test
    fun theFirstDayIsTheComingOne() {
        assertEquals(LocalDate.of(2026, 3, 16), AssistantRepeats.first("jeden Montag um acht", today))
        assertEquals(today, AssistantRepeats.first("jeden Mittwoch", today))
        assertEquals(LocalDate.of(2026, 3, 15), AssistantRepeats.first("am 15. jedes Monats", today))
        assertEquals(LocalDate.of(2026, 4, 6), AssistantRepeats.first("jeden Montag ab dem ersten April", today))
    }

    @Test
    fun theRestIsWhatItIsAbout() {
        assertEquals("Erinnere mich um acht an den Müll", AssistantRepeats.without("Erinnere mich jeden Montag um acht an den Müll"))
        assertEquals("Remind me about the bins", AssistantRepeats.without("Remind me every other Thursday about the bins"))
        assertEquals("Milch kaufen", AssistantRepeats.without("Milch kaufen"))
    }

    @Test
    fun itCanBeSaidAgainAsItWasSaid() = assertEquals("jeden Montag", AssistantRepeats.of("Erinnere mich jeden Montag um acht an den Müll")?.said)
}
