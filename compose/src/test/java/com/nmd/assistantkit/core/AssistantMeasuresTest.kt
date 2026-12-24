package com.nmd.assistantkit.core

import com.nmd.assistantkit.core.AssistantFacts.Fact
import java.math.BigDecimal
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** One measure said in another, and everything that only sounds like it. */
class AssistantMeasuresTest {

    private val today = LocalDate.of(2026, 3, 11)

    private fun fact(said: String, language: String) = AssistantFacts.of(said, language, today) as? Fact.Measured

    private fun assertMeasures(language: String, vararg expected: Pair<String, String>) = expected.forEach { (said, result) ->
        val fact = fact(said, language) ?: throw AssertionError("not understood: $said")
        assertEquals(said, 0, fact.result.compareTo(BigDecimal(result)))
    }

    private fun assertNothing(language: String, vararg said: String) = said.forEach { assertNull(it, fact(it, language)) }

    @Test
    fun whatIsAskedInGermanIsMeasured() = assertMeasures(
        "de",
        "Wie viele Kilometer sind 5 Meilen?" to "8.05",
        "wieviel meter sind drei kilometer" to "3000",
        "Was sind 70 Fahrenheit in Celsius" to "21.11",
        "20 Grad in Fahrenheit" to "68",
        "Rechne mir bitte 10 Zoll in Zentimeter um" to "25.4",
        "Wie viele Minuten hat ein Tag?" to "1440",
        "Wie viele Stunden hat die Woche" to "168",
        "Wie viele Sekunden sind eine halbe Stunde?" to "1800",
        "3 Pfund in Kilo" to "1.5",
        "Wie viele Esslöffel sind 90 ml?" to "6",
        "1 Meter 80 in Zentimetern" to "180",
        "100 km/h in m/s" to "27.78",
        "Wie schnell sind 60 Meilen pro Stunde in km/h?" to "96.56",
        "Wie groß ist ein Hektar in Quadratmetern?" to "10000",
        "2,5 m² in cm2" to "25000",
        "minus 40 Grad Celsius in Fahrenheit" to "-40",
        "8 Meilen sind wie viele Kilometer?" to "12.87"
    )

    /** Hardly anybody counts in decimals out loud. */
    @Test
    fun aHalfAndAQuarterAreNumbersToo() {
        assertMeasures(
            "de", "Wie viele Minuten sind eine Viertelstunde?" to "15", "Wie viele Minuten sind anderthalb Stunden" to "90", "zweieinhalb Kilo in Gramm" to "2500",
            "Dreiviertelliter in ml" to "750"
        )
        assertMeasures("en", "How many minutes are an hour and a half?" to "90", "two and a half pounds in ounces" to "40", "how many minutes in a quarter of an hour" to "15")
        assertMeasures("pl", "Ile minut to półtorej godziny?" to "90", "dwa i pół kilo w gramach" to "2500")
        assertMeasures("cs", "Kolik minut je hodina a půl?" to "90", "čtvrt litru v mililitrech" to "250")
    }

    /** What is not in one's own degrees is asked for without saying in which ones it is wanted. */
    @Test
    fun otherDegreesAreSaidInOnesOwn() {
        assertMeasures("de", "Wie warm sind 86 Grad Fahrenheit?" to "30")
        assertMeasures("en", "how hot is 40 Celsius" to "104", "How cold is 5 degrees Fahrenheit?" to "-15")
        assertNothing("de", "Wie warm sind 20 Grad?", "Wie heiß sind 100 Grad Celsius")
    }

    @Test
    fun whatIsAskedInEnglishIsMeasured() = assertMeasures(
        "en",
        "How many ounces are in a pound?" to "16",
        "what's 70 degrees in Celsius" to "21.11",
        "Convert 5.5 miles to kilometers, please" to "8.85",
        "how many feet in half a mile" to "2640",
        "5 feet 11 inches in cm" to "180.34",
        "six foot two in centimetres" to "187.96",
        "How many teaspoons are there in two tablespoons" to "6",
        "0°C in °F" to "32",
        "10 knots in km/h" to "18.52",
        "how tall is 5'11\" in cm" to "180.34"
    )

    @Test
    fun whatIsAskedInPolishAndCzechIsMeasured() {
        assertMeasures(
            "pl", "Ile kilometrów to 5 mil?" to "8.05", "ile minut ma doba" to "1440", "Przelicz 100 stopni Fahrenheita na stopnie Celsjusza" to "37.78",
            "pół litra w mililitrach" to "500", "Ile gramów to 20 deko?" to "200"
        )
        assertMeasures(
            "cs", "Kolik kilometrů je 5 mil?" to "8.05", "kolik hodin má týden" to "168", "Převeď 100 stupňů Fahrenheita na stupně Celsia" to "37.78",
            "půl kila v gramech" to "500", "Kolik centimetrů má 6 stop?" to "182.88"
        )
    }

    /** Whether it is so or only about so is said as well: nobody is told that a pound has 454 grams. */
    @Test
    fun whatIsRoundedIsKnownToBe() {
        assertTrue(fact("1 Zoll in cm", "de")!!.isExact)
        assertTrue(fact("1 mm in km", "de")!!.isExact)
        assertFalse(fact("How many grams in a pound", "en")!!.isExact)
        assertEquals(0, fact("a gram in pounds", "en")!!.result.compareTo(BigDecimal("0.0022")))
    }

    /** "In Zentimetern" is what was asked, and "180 Zentimeter" what is answered. */
    @Test
    fun aMeasureIsWrittenAsItIsBehindItsNumber() {
        fun written(said: String, language: String): String = fact(said, language)!!.let { fact ->
            (fact.said.map { it.number.toPlainString() + " " + it.unit } + (fact.result.toPlainString() + " " + fact.unit)).joinToString(" ")
        }
        assertEquals("1 Meter 80 Zentimeter 180 Zentimeter", written("1 Meter 80 in Zentimetern", "de"))
        assertEquals("5 Meilen 8.05 km", written("5 meilen in KM", "de"))
        assertEquals("1 Fuß 0.3048 Meter", written("ein fuss in metern", "de"))
        assertEquals("2.5 Kilo 5 Pfund", written("wie viel Pfund sind zweieinhalb Kilo", "de"))
        assertEquals("60 minutes 1 hour", written("How many hours are 60 minutes?", "en"))
        assertEquals("6 feet 2 inches 187.96 centimetres", written("6 foot 2 in centimetres", "en"))
        assertEquals("20 °C 68 °F", written("20 degrees in Fahrenheit", "en"))
        assertEquals("3 mile 4.83 kilometra", written("Ile to są 3 mile w kilometrach", "pl"))
        assertEquals("5 lat 1825 dni", written("ile dni to 5 lat", "pl"))
        assertEquals("22 godziny 1320 minut", written("22 godziny w minutach", "pl"))
        assertEquals("22 hodin 1320 minut", written("22 hodin v minutách", "cs"))
        assertEquals("1.5 hodiny 5400 vteřin", written("Kolik vteřin je hodina a půl", "cs"))
    }

    @Test
    fun whatIsForTheAppOrForNobodyIsLeftAlone() {
        assertNothing(
            "de", "Wie viele Stunden habe ich diese Woche?", "Stell einen Timer auf 5 Minuten", "5 Minuten", "In einer Stunde", "Wie viele Minuten sind es noch bis acht?",
            "Wie viele Meter sind 5 Kilo?", "Was sind 5 Pfund in Euro?", "2 Liter Milch", "Wie viele Kilometer bin ich gelaufen", "Was ist ein Meter?", "5 Meilen Kilometer",
            "Wie viele Tage hat der Februar?"
        )
        assertNothing("en", "How many hours did I work", "remind me in 5 minutes", "a cup of flour in grams", "How many miles to go", "5 minutes to midnight", "What's the time in an hour")
        assertNothing("pl", "Ile godzin mam w tym tygodniu?", "przypomnij mi za 5 minut")
        assertNothing("cs", "Kolik hodin mám tento týden?", "připomeň mi to za 5 minut")
    }

    /** Two temperatures make no third one, and a measure is not asked for in itself. */
    @Test
    fun whatMakesNoSenseIsNotAnswered() {
        assertNothing("de", "10 Grad Celsius 20 Grad Celsius in Fahrenheit", "5 km in Kilometer", "20 Grad in Grad")
    }
}
