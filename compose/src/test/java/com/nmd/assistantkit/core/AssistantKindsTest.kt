package com.nmd.assistantkit.core

import com.nmd.assistantkit.core.AssistantKinds.Kind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/** What kind of thing a word names, a number in words, a day with a name, a job that is done. */
class AssistantKindsTest {

    @Test
    fun aWordHasAKind() {
        assertEquals(Kind.GOODS, AssistantKinds.of("quark", "de"))
        assertEquals(Kind.RELATIVE, AssistantKinds.of("oma", "de"))
        assertEquals(Kind.LANGUAGE, AssistantKinds.of("polish", "en"))
        assertNull(AssistantKinds.of("notiz", "de"))
    }

    /** The end of a German word says what it is. */
    @Test
    fun aCompoundIsWhatItsEndSays() {
        assertEquals(Kind.GOODS, AssistantKinds.of("linsensuppe", "de"))
        assertEquals(Kind.OCCASION, AssistantKinds.of("sommerfeier", "de"))
    }

    @Test
    fun bigNumbersAreRead() = listOf(
        Triple("zweihundertfuenfzig", "de", 250), Triple("tausendvierhundert", "de", 1400), Triple("two hundred and fifty", "en", 250),
        Triple("dwiescie piecdziesiat", "pl", 250), Triple("tisic pet set", "cs", 1500)
    ).forEach { (said, language, number) -> assertEquals(said, number, AssistantBigNumbers.of(said, language)) }

    @Test
    fun aDayWithANameIsTheComingOne() {
        val today = LocalDate.of(2026, 3, 11)
        assertEquals(LocalDate.of(2026, 4, 5), AssistantNamedDays.easter(2026))
        assertEquals(LocalDate.of(2026, 4, 6), AssistantNamedDays.day("ostermontag", today))
        assertEquals(LocalDate.of(2027, 2, 14), AssistantNamedDays.day("valentinstag", today))
        assertNull(AssistantNamedDays.day("waschtag", today))
    }

    @Test
    fun aJobThatIsDoneIsTold() {
        listOf(
            "de" to "Der Zaun ist gestrichen", "de" to "Hab die Garage aufgeräumt", "de" to "Der Müll ist draußen", "en" to "I've finally painted the fence", "en" to "The bins are out"
        ).forEach { (language, said) -> assertTrue(said, AssistantChores.isDone(said, language)) }
        listOf(
            "de" to "Der Zaun muss gestrichen werden", "de" to "Ist der Zaun gestrichen?", "de" to "Bring den Müll raus", "en" to "The shop is closed"
        ).forEach { (language, said) -> assertFalse(said, AssistantChores.isDone(said, language)) }
    }
}
