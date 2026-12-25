package com.nmd.assistantkit.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** What people ask a calculator for is worked out - and what only has numbers in it is not taken for a sum. */
class AssistantSumsTest {

    private fun sum(language: String, said: String) = AssistantSums.of(said, language)

    /** The result with its money and its sign, and what the percentage alone comes to. */
    private fun worked(language: String, said: String): String? = sum(language, said)?.run {
        (if (isExact) "" else "~") + result.toPlainString() + money?.let { " $it" }.orEmpty() + (if (isPercent) " %" else "") + share?.let { " (${it.toPlainString()})" }.orEmpty()
    }

    private fun check(vararg asked: Triple<String, String, String>) =
        asked.forEach { (language, said, result) -> assertEquals(said, result, worked(language, said)) }

    @Test
    fun aPercentageIsPutOnTopOrTakenOff() = check(
        Triple("de", "Was sind 49 Euro plus 19 Prozent?", "58.31 EUR (9.31)"),
        Triple("de", "200 minus 15 %", "170 (30)"),
        Triple("en", "what's 80 minus 5 percent", "76 (4)"),
        Triple("pl", "Ile to 300 minus 10 procent?", "270 (30)"),
        Triple("cs", "kolik je 1000 plus 21 procent", "1210 (210)")
    )

    /** A discount is taken off and a tip is put on top, and nobody has to say so. */
    @Test
    fun whatAPercentageIsForSaysWhichWayItGoes() = check(
        Triple("de", "Wie viel sind 30 Prozent Rabatt auf 89,90 Euro?", "62.93 EUR (26.97)"),
        Triple("de", "wie viel trinkgeld sind 10 prozent von 48 euro", "52.8 EUR (4.8)"),
        Triple("de", "75 € mit 20 % Rabatt", "60 EUR (15)"),
        Triple("en", "What's 25 percent off $60?", "45 USD (15)"),
        Triple("en", "a 20% tip on 55 dollars", "66 USD (11)"),
        Triple("pl", "20 procent rabatu na 150 zł", "120 PLN (30)"),
        Triple("cs", "sleva 30 procent z 900 korun", "630 CZK (270)")
    )

    @Test
    fun aPartOfSomethingIsWorkedOut() = check(
        Triple("de", "Was ist die Hälfte von 350?", "175"),
        Triple("de", "drei Viertel von 80 Euro", "60 EUR"),
        Triple("de", "Was ist das Doppelte von 17", "34"),
        Triple("en", "what's half of 46", "23"),
        Triple("en", "two thirds of 90", "60"),
        Triple("en", "double 125", "250"),
        Triple("en", "3/4 of 80", "60"),
        Triple("pl", "Ile to połowa z 350?", "175"),
        Triple("cs", "Kolik je třetina z 90?", "30")
    )

    @Test
    fun howManyPercentItIsIsWorkedOut() = check(
        Triple("de", "Wie viel Prozent sind 20 von 80?", "25 %"),
        Triple("de", "18 von 24 in Prozent", "75 %"),
        Triple("en", "What percentage of 80 is 20?", "25 %"),
        Triple("en", "what percent is 3 of 12", "25 %"),
        Triple("pl", "Ile procent to 20 z 80?", "25 %"),
        Triple("cs", "Kolik procent je 20 z 80?", "25 %")
    )

    @Test
    fun whatIsSharedOutIsDivided() = check(
        Triple("de", "120 Euro durch vier Leute", "30 EUR"),
        Triple("de", "Teile 100 Euro auf 3 Personen auf", "~33.33 EUR"),
        Triple("en", "Split 90 pounds between 4 people", "22.5 GBP"),
        Triple("en", "60 dollars split 3 ways", "20 USD"),
        Triple("pl", "Podziel 120 złotych na 4 osoby", "30 PLN"),
        Triple("cs", "Rozděl 1200 korun mezi 4 lidi", "300 CZK")
    )

    @Test
    fun moneyStaysMoney() = check(
        Triple("de", "Was sind 3 mal 4,50 Euro?", "13.5 EUR"),
        Triple("de", "3 Euro 50 plus 2 Euro", "5.5 EUR"),
        Triple("en", "$20 plus $15", "35 USD"),
        // How often fifteen go into sixty is no money any more.
        Triple("en", "what's 60 dollars divided by 15 dollars", "4"),
        Triple("de", "Was ist 10 Prozent von 48 Euro?", "4.8 EUR")
    )

    @Test
    fun aRootIsFoundInEveryLanguage() = check(
        Triple("de", "Wurzel aus 144", "12"), Triple("en", "the square root of 81", "9"), Triple("pl", "Pierwiastek ze 144", "12"), Triple("cs", "Odmocnina ze 144", "12")
    )

    /** What has a word too many is about something else, and a price is no sum. */
    @Test
    fun whatOnlyHasNumbersInItIsNoSum() = listOf(
        "de" to "Kaffee für 3 Euro", "de" to "120 Euro für 4 Stühle", "de" to "20 Prozent", "de" to "Akku auf 20 Prozent", "de" to "Mach das Licht 20 Prozent heller",
        "de" to "Teile Lena 20 Euro", "de" to "Zwei von drei", "de" to "die Hälfte der Leute", "de" to "10 Dollar plus 5 Euro", "en" to "Split the groceries with Tom",
        "en" to "half past 7", "en" to "a quarter to 5", "en" to "20 dollars for lunch", "en" to "double espresso", "en" to "3 of 12", "pl" to "3 na 4", "pl" to "pół do 8",
        "pl" to "za 20 złotych", "cs" to "půl osmé", "cs" to "4 na 5"
    ).forEach { (language, said) -> assertNull("$said ${worked(language, said)}", sum(language, said)) }
}
