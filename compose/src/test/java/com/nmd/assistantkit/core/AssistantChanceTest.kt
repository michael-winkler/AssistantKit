package com.nmd.assistantkit.core

import com.nmd.assistantkit.core.AssistantFacts.Fact
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** What is left to chance, and what only has a coin or a number in it. */
class AssistantChanceTest {

    private fun assertThrown(language: String, vararg expected: Pair<String, Fact>) =
        expected.forEach { (said, fact) -> assertEquals(said, fact, AssistantFacts.of(said, language, LocalDate.of(2026, 3, 11))) }

    private fun assertNothing(language: String, vararg said: String) = said.forEach { assertNull(it, AssistantChance.of(it, language)) }

    @Test
    fun aCoinIsThrown() {
        assertThrown("de", *listOf("Wirf bitte mal eine Münze", "Kopf oder Zahl?", "Münzwurf", "kannst du eine Münze werfen").map { it to Fact.Coin }.toTypedArray())
        assertThrown("en", *listOf("Flip a coin", "heads or tails?", "can you toss a coin for me", "coin flip").map { it to Fact.Coin }.toTypedArray())
        assertThrown("pl", *listOf("Rzuć monetą", "Orzeł czy reszka?", "rzut monetą").map { it to Fact.Coin }.toTypedArray())
        assertThrown("cs", *listOf("Hoď mincí", "Panna nebo orel?", "hod mincí").map { it to Fact.Coin }.toTypedArray())
    }

    @Test
    fun soManyDiceAreThrownAsAreNamed() {
        assertThrown("de", "Würfel mal" to Fact.Dice(1, 6), "Wirf drei Würfel" to Fact.Dice(3, 6), "würfle mit zwei Würfeln" to Fact.Dice(2, 6), "Würfel 2W20" to Fact.Dice(2, 20))
        assertThrown("en", "Roll the dice" to Fact.Dice(1, 6), "roll two dice" to Fact.Dice(2, 6), "Roll a d20 please" to Fact.Dice(1, 20))
        assertThrown("pl", "Rzuć kostką" to Fact.Dice(1, 6), "rzuć dwiema kostkami" to Fact.Dice(2, 6))
        assertThrown("cs", "Hoď kostkou" to Fact.Dice(1, 6), "hoď třemi kostkami" to Fact.Dice(3, 6))
    }

    @Test
    fun anyNumberBetweenTwoEnds() {
        assertThrown(
            "de", "Eine Zahl zwischen 1 und 10" to Fact.AnyNumber(1, 10), "Nenn mir eine Zahl von 5 bis 50" to Fact.AnyNumber(5, 50), "Zufallszahl" to Fact.AnyNumber(1, 100),
            "Denk dir eine Zahl zwischen eins und zwanzig aus" to Fact.AnyNumber(1, 20), "Sag eine Zahl bis 12" to Fact.AnyNumber(1, 12)
        )
        assertThrown("en", "Pick a number between 1 and 10" to Fact.AnyNumber(1, 10), "give me a random number from 1 to 1000" to Fact.AnyNumber(1, 1000), "random number" to Fact.AnyNumber(1, 100))
        assertThrown("pl", "Podaj liczbę od 1 do 10" to Fact.AnyNumber(1, 10), "wylosuj liczbę między 1 a 49" to Fact.AnyNumber(1, 49))
        assertThrown("cs", "Řekni číslo od 1 do 10" to Fact.AnyNumber(1, 10), "náhodné číslo mezi 1 a 6" to Fact.AnyNumber(1, 6))
    }

    @Test
    fun oneOfSeveralThingsIsDecidedOn() {
        assertThrown(
            "de", "Entscheide für mich: Pizza oder Pasta" to Fact.AnyOf(listOf("Pizza", "Pasta")), "Rad fahren, wandern oder daheim bleiben? Entscheide du!" to Fact.AnyOf(listOf("Rad fahren", "wandern", "daheim bleiben")),
            "Entscheide zwischen Rot und Blau" to Fact.AnyOf(listOf("Rot", "Blau")), "hilf mir entscheiden, Tee oder Kaffee" to Fact.AnyOf(listOf("Tee", "Kaffee")),
            "Ich kann mich nicht entscheiden: links oder rechts" to Fact.AnyOf(listOf("links", "rechts")),
            "Soll ich kochen oder bestellen? Entscheide du" to Fact.AnyOf(listOf("kochen", "bestellen"))
        )
        assertThrown("en", "Decide for me: stairs or lift" to Fact.AnyOf(listOf("stairs", "lift")), "Tea, coffee or juice? You decide" to Fact.AnyOf(listOf("Tea", "coffee", "juice")), "I can't decide, bus or bike" to Fact.AnyOf(listOf("bus", "bike")))
        assertThrown("pl", "Zdecyduj za mnie: herbata czy kawa" to Fact.AnyOf(listOf("herbata", "kawa")))
        assertThrown("cs", "Rozhodni za mě: čaj nebo káva" to Fact.AnyOf(listOf("čaj", "káva")))
    }

    @Test
    fun whatIsForTheAppStaysThere() {
        assertNothing(
            "de", "Zahl bitte", "Zahl die Miete", "Kopf hoch", "Wie viele Münzen habe ich", "Nenn mir die Zahl der offenen Rechnungen", "Kino oder Theater", "Wähl Anna oder Ben",
            "Wirf das weg", "Stell den Würfel auf den Tisch", "Entscheide dich", "Wirf 100 Würfel", "Nummer 5", "Nenn mir die Zahl"
        )
        assertNothing("en", "roll", "Flip the page", "How many coins do I have", "my number", "Tea or coffee", "pick up the kids", "number 5", "decide later", "I can't decide if the red one is any good, I'd like to try it on", "Give me the number")
        assertNothing("pl", "rzuć to", "ile mam monet", "numer telefonu", "Wybierz numer", "herbata czy kawa")
        assertNothing("cs", "hoď to do koše", "kolik mám mincí", "číslo účtu", "čaj nebo káva")
    }
}
