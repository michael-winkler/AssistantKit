package com.nmd.assistantkit.core

import com.nmd.assistantkit.corpus.CorpusCatalog
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/** What is missing in the house is to go on the list, though nobody says so. */
class AssistantNeedsTest {

    private val today = LocalDate.of(2026, 3, 11)

    @Test
    fun theThingThatIsMissingIsFound() {
        listOf(
            "Wir brauchen noch Spülmaschinentabs" to "Spülmaschinentabs",
            "Der Senf ist fast leer" to "Senf",
            "Wir haben keine Zwiebeln mehr" to "Zwiebeln",
            "Uns geht der Reis aus" to "Reis",
            "We're nearly out of rice" to "rice",
            "The mustard is almost gone" to "mustard",
            "Kończy się ryż" to "ryż",
            "Dochází nám rýže" to "rýže"
        ).forEach { (said, thing) -> assertEquals(said, thing, AssistantNeeds.of(said, today)) }
    }

    @Test
    fun whatRunsOutAndIsNotBoughtIsNone() = listOf(
        "Mein Akku ist leer", "Wir brauchen Ruhe", "Ich habe keine Lust mehr", "Das Licht ist aus", "My keys are gone",
        "We need to talk", "Brauchen wir noch Milch?", "Wir brauchen morgen einen Tisch"
    ).forEach { assertEquals(it, null, AssistantNeeds.of(it, today)) }

    @Test
    fun itGoesOnTheListAndIsAskedAboutFirst() = listOf(
        "de" to "Der Senf ist leer", "de" to "Uns geht der Reis aus", "en" to "We're running out of rice",
        "pl" to "Skończył się ryż", "cs" to "Došla nám rýže"
    ).forEach { (language, said) ->
        val act = AssistantEngine.understand(said, CorpusCatalog.index(language), today) as? AssistantUnderstanding.Act
        assertEquals(said, CorpusCatalog.SHOPPING_ADD, act?.skill?.id)
        assertTrue(said, act!!.confidence < AssistantPolicy.SURE)
    }

    @Test
    fun aBatteryIsNotPutOnTheList() = listOf("de" to "Mein Akku ist leer", "de" to "Der Tank ist leer", "en" to "My battery is empty").forEach { (language, said) ->
        assertNotEquals(said, CorpusCatalog.SHOPPING_ADD, (AssistantEngine.understand(said, CorpusCatalog.index(language), today) as? AssistantUnderstanding.Act)?.skill?.id)
    }

    /** "Leer" is how a list is cleared as well, and "left" what is still to be done. */
    @Test
    fun whatHasRunOutIsNoOrderToEmptyTheList() {
        val index = CorpusCatalog.index("de")
        val first = AssistantDialogue.interpret(AssistantContext(), "Setz Brot auf die Einkaufsliste", index, today)
        val context = AssistantContext(topic = (first.reading.result as AssistantUnderstanding.Act).skill, query = first.request)
        val next = AssistantDialogue.interpret(context, "Senf ist auch leer", index, today)
        assertEquals(CorpusCatalog.SHOPPING_ADD, (next.reading.result as? AssistantUnderstanding.Act)?.skill?.id)
        val left = AssistantEngine.understand("We don't have any rice left", CorpusCatalog.index("en"), today)
        assertEquals(CorpusCatalog.SHOPPING_ADD, (left as? AssistantUnderstanding.Act)?.skill?.id)
    }

    @Test
    fun severalThingsMayBeMissing() {
        assertEquals("Zwiebeln, Paprika und Reis", AssistantNeeds.of("Wir brauchen noch Zwiebeln, Paprika und Reis.", today))
        assertEquals("onions and rice", AssistantNeeds.of("We need onions and rice", today))
        // What goes on behind the comma is no second thing.
        assertEquals(null, AssistantNeeds.of("Wir brauchen Zwiebeln, kannst du welche holen", today))
    }

    @Test
    fun thatItIsToBeWrittenDownIsNoPartOfIt() = listOf(
        "cukier mi się skończył dopisz" to "cukier", "Der Senf ist leer, schreib's auf" to "Senf", "Došla nám rýže, zapiš ji" to "rýže"
    ).forEach { (said, thing) -> assertEquals(said, thing, AssistantNeeds.of(said, today)) }

    /** "The list" is the one of things to buy or the one of things to do, and only what goes on it tells which. */
    @Test
    fun somethingToDoIsToldFromSomethingToBuy() {
        listOf(
            "de" to "Setz Regenrinne säubern auf die Liste", "en" to "Add buy stamps to my list", "en" to "put call the landlord on the list", "pl" to "Dopisz umyć samochód do listy",
            "cs" to "Přidej umýt auto na seznam"
        ).forEach { (language, said) -> assertTrue(said, AssistantNeeds.isToDo(said, language)) }
        listOf(
            "de" to "Setz Briefmarken auf die Liste", "de" to "Setz Regenrinne säubern auf die Einkaufsliste", "en" to "Add stamps to my list", "en" to "Add order pads to my list",
            "en" to "Buy stamps", "pl" to "Dopisz znaczki do listy", "cs" to "Přidej známky na seznam", "fr" to "Ajoute des timbres à la liste"
        ).forEach { (language, said) -> assertFalse(said, AssistantNeeds.isToDo(said, language)) }
    }
}
