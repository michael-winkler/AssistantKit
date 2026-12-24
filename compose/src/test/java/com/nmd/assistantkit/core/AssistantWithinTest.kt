package com.nmd.assistantkit.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/** An order at the end of a sentence means what the beginning of it is about. */
class AssistantWithinTest {

    private val today = LocalDate.of(2026, 3, 11)

    @Test
    fun theThingIsPutIntoTheOrder() = listOf(
        "Der Senf ist alle, setz den auf die Liste" to "setz Senf auf die Liste",
        "I never watch that channel, cancel it" to "cancel that channel"
    ).forEach { (said, written) -> assertEquals(said, written, AssistantWithin.of(said, today)?.written) }

    @Test
    fun allThatWasSaidIsMeantWhereNoThingIs() {
        val found = AssistantWithin.of("Der Fahrradcode ist 4711, merk dir das", today)
        assertEquals("Der Fahrradcode ist 4711", found?.reason)
        assertNull(found?.thing)
    }

    @Test
    fun whatIsMissingGoesOnAList() = assertTrue(AssistantWithin.of("Der Senf ist alle, setz den auf die Liste", today)?.let { it.isLacking && it.isListed } == true)

    @Test
    fun twoOrdersAreNoneOfIt() = listOf("Such die Notiz und lösch sie", "Setz Senf auf die Liste", "Ist der Senf alle?").forEach { assertNull(it, AssistantWithin.of(it, today)) }

    /** "We must not forget it" keeps what was said before it, though it orders nothing. */
    @Test
    fun aRemarkMeansAllThatWasSaid() = listOf(
        "Tante Irma hat am 3. Juni Geburtstag, den dürfen wir nicht vergessen" to "Tante Irma hat am 3. Juni Geburtstag",
        "The recital is on Friday, don't let me forget it" to "The recital is on Friday",
        "Wir fahren am Montag nach Wien, leg die Reise mal an" to "Wir fahren am Montag nach Wien",
        "Finn wird am 9. Oktober zwölf, speicher das bitte" to "Finn wird am 9. Oktober zwölf"
    ).forEach { (said, reason) -> assertEquals(said, reason, AssistantWithin.of(said, today)?.reason) }
}
