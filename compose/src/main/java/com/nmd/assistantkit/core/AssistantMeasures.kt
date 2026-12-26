package com.nmd.assistantkit.core

import java.math.BigDecimal
import java.math.BigInteger
import java.math.MathContext
import java.math.RoundingMode

/**
 * One measure said in another: "Wie viele Kilometer sind fünf Meilen?", "70 Fahrenheit in Celsius",
 * "How many minutes are there in a week?"
 *
 * As with all that [AssistantFacts] answers, every word has to be known here: "Wie viele Stunden habe ich diese Woche"
 * has three too many, and is a question to the app.
 *
 * **Only what is the same everywhere and every day.** What money is worth changes by the hour, and what a cup of flour
 * weighs hangs on the flour. A number that may be wrong is worse than none.
 */
internal object AssistantMeasures {

    private enum class Kind { LENGTH, AREA, VOLUME, WEIGHT, HEAT, SPEED, TIME }

    /**
     * @property size how many of the smallest measure one of these is, in [parts] of it: a kilometre an hour is
     * 1000 metres in 3600 seconds, and stays exact this way.
     * @property zero where its scale begins; only those of warmth do not all begin at the same place.
     */
    private class Measure(val kind: Kind, size: String, parts: String = "1", zero: String = "0") {
        val size = BigDecimal(size)
        val parts = BigDecimal(parts)
        val zero = BigDecimal(zero)
    }

    /** What [query] asks to have in another measure - or `null` where it asks for anything else. */
    fun of(query: String, language: String): AssistantFacts.Fact.Measured? {
        val words = WORDS[language]?.value ?: return null
        val said = TOKEN.findAll(query.replace(FEET, "$1 ft ").replace(INCHES, "$1 inch ")).map { it.value }.filterNot { it in SILENT }
            .flatMap { words.apart(AssistantDates.normalize(it).filterNot { sign -> sign in APOSTROPHES }) }
            // Of a sign that only dresses up the one before it, as in a heart, nothing is left.
            .filter { it.isNotEmpty() }.toList()
        if (said.size > MOST_WORDS || said.none { it.first().isLetterOrDigit() }) return null
        val reader = Reader(said, words, language)
        while (!reader.isDone) if (!reader.step()) return null
        val (from, to) = reader.asked() ?: return null

        val target = to.measure
        if (from.any { it.name.measure.kind != target.kind } || from.singleOrNull()?.name?.measure === target) return null
        // Two temperatures do not add up to a third.
        if (target.kind == Kind.HEAT && from.size > 1) return null
        val sum = from.fold(BigDecimal.ZERO) { sum, (number, name) ->
            sum + ((number - name.measure.zero) * name.measure.size).divide(name.measure.parts, PRECISE)
        }
        val exact = (sum * target.parts).divide(target.size, PRECISE) + target.zero
        // A third of something comes back a hair away from where it was: 10 knots are 18.52 kilometres an hour.
        val whole = exact.round(MathContext(CERTAIN)).stripTrailingZeros()
        val isSmall = exact.abs() < BigDecimal.ONE
        val isExact = whole.scale() <= if (isSmall) MOST_SMALL_DECIMALS else MOST_DECIMALS
        val result = when {
            isExact -> whole
            isSmall -> exact.round(MathContext(DIGITS))
            else -> exact.setScale(DECIMALS, RoundingMode.HALF_UP)
        }.stripTrailingZeros()
        return AssistantFacts.Fact.Measured(
            said = from.map { (number, name) -> AssistantFacts.Fact.Amount(number, name.behind(number, language)) },
            result = result,
            unit = to.behind(result, language),
            isExact = isExact
        )
    }

    /** Whether [query] wants one thing reckoned into another: "**Convert** 35 pounds to francs". Known or not, no part of an app does that. */
    fun converts(query: String): Boolean = query.any(Char::isDigit) && AssistantEngine.tokenize(query).let { said ->
        // "**Rechne** 80 Meilen in Kilometer **um**": German puts the half of the verb that says it at the end.
        said.any { it in CONVERTING } || said.lastOrNull() == "um" && said.any { it in RECKONING }
    }

    private val RECKONING = setOf("rechne", "rechnest", "rechnen", "rechnet")

    private val CONVERTING = "umrechnen umrechne umrechnung umgerechnet konvertiere convert converted przelicz przeliczyc prepocitej prepocitat preved prevest".split(' ').toSet()

    /**
     * What a [measure] was called.
     *
     * @property forms how it is written behind a number: a sign as it is, a German or English word for one and for
     * more, a Polish or Czech one for one, for a few, for many and for a part.
     */
    private class Name(val measure: Measure, val forms: List<String>) {

        fun behind(number: BigDecimal, language: String): String {
            if (forms.size == 1 || number.abs().compareTo(BigDecimal.ONE) == 0) return forms.first()
            if (forms.size == TWO_FORMS) return forms.last()
            val whole = try { number.abs().toBigIntegerExact() } catch (_: ArithmeticException) { return forms[PART] }
            val last = whole.mod(HUNDRED).toInt()
            // "22 metry", and in Czech "22 metrů".
            val isFew = if (language == "pl") last % TEN in FEW && last !in TEENS else whole.bitLength() < Int.SIZE_BITS && whole.toInt() in FEW
            return forms[if (isFew) A_FEW else MANY]
        }
    }

    private data class Amount(val number: BigDecimal, val name: Name)

    /** Goes through a question word by word, and gives up at the first one that has no business in it. */
    private class Reader(private val said: List<String>, private val words: Words, private val language: String) {

        private val amounts = mutableListOf<Amount>()

        /** The measures without a number: the one that is asked for, and in "Wie viele Tage hat **die Woche**" the other as well. */
        private val alone = mutableListOf<Name>()

        private var isAsked = false
        private var isInto = false
        private var isAskedFirst = false
        private var at = 0

        val isDone: Boolean get() = at >= said.size

        fun step(): Boolean {
            val (number, length) = numberAt(at)
            if (number != null) {
                val found = nameAt(at + length)
                // "Six foot two", "ein Meter achtzig": the rest is of the next smaller kind.
                // "2026 rok" is that year, and not so many of them: those would be "2026 lat".
                if (found != null && found.first.measure === YEAR && number in NAMED_YEARS && said[at + length] != AssistantDates.normalize(found.first.behind(number, language))) return false
                val name = found?.first ?: amounts.lastOrNull()?.takeIf { alone.isEmpty() }?.let { REST[it.name.measure] }?.let(words::nameOf) ?: return false
                at += length + (found?.second ?: 0)
                add(number, name, isWithName = found != null)
                return true
            }
            nameAt(at)?.let { (name, length) ->
                // "Hodina a půl": Polish and Czech leave the one of it out.
                if (moreAt(at + length) != null) {
                    at += length
                    add(BigDecimal.ONE, name)
                    return true
                }
                if (alone.isEmpty()) isAskedFirst = amounts.isEmpty()
                // "5 miles **in** km" and "5 miles are **how many** km" name what is wanted, "5 miles km" nothing at all.
                if (amounts.isNotEmpty() && !isInto) return false
                alone += name
                at += length
                return true
            }
            val word = said[at++]
            if (word in words.asking) isAsked = true
            isInto = word in words.into || word in words.asking
            return isInto || word in words.beside
        }

        /** "An hour **and a half**" is one amount. */
        private fun add(number: BigDecimal, name: Name, isWithName: Boolean = true) {
            val more = if (isWithName) moreAt(at) else null
            amounts += Amount(if (more == null) number else number + HALF, name)
            at += more ?: 0
            isInto = false
        }

        /** What was asked about and what it is wanted in. */
        fun asked(): Pair<List<Amount>, Name>? {
            if (isAskedFirst && !isAsked) return null
            val to = alone.firstOrNull() ?: opposite() ?: return null
            val from = when {
                alone.size == 2 && amounts.isEmpty() -> listOf(Amount(BigDecimal.ONE, alone.last()))
                alone.size <= 1 && amounts.isNotEmpty() -> amounts
                else -> return null
            }
            if (to.measure === DEGREES && from.any { it.name.measure === DEGREES }) return null
            return from.map { it.copy(name = whose(it.name, to)) } to whose(to, from.first().name)
        }

        /** "20 Grad in Fahrenheit" are those of Celsius, and "70 degrees in Celsius" the other ones. */
        private fun whose(name: Name, other: Name): Name =
            if (name.measure !== DEGREES) name else words.nameOf(if (other.measure === CELSIUS) FAHRENHEIT else CELSIUS)

        /** "How hot is 100 Fahrenheit" names nothing it is wanted in. Whoever asks does not know those, and there is one other. */
        private fun opposite(): Name? {
            val measure = amounts.singleOrNull()?.name?.measure?.takeIf { isAsked }
            return when {
                measure === FAHRENHEIT -> words.nameOf(CELSIUS)
                measure === CELSIUS && language == "en" -> words.nameOf(FAHRENHEIT)
                else -> null
            }
        }

        /** How many words behind a number say that there is a half more of it: "two **and a half**", "dva **a půl**". */
        private fun moreAt(start: Int): Int? = words.more.firstOrNull { more -> more.indices.all { said.getOrNull(start + it) == more[it] } }?.size

        /** The number that begins at [start], and how many words it takes - or none. */
        private fun numberAt(start: Int): Pair<BigDecimal?, Int> {
            val isBelow = said.getOrNull(start) in BELOW
            val first = if (isBelow) start + 1 else start
            val word = said.getOrNull(first) ?: return NO_NUMBER
            fun found(number: BigDecimal, length: Int) = (if (isBelow) number.negate() else number) to first - start + length
            if (word.first().isDigit()) {
                val (number, length) = AssistantSums.number(word, language) ?: return NO_NUMBER
                return if (length == word.length) found(number, 1) else NO_NUMBER
            }
            // "Eine halbe Stunde", "half an hour", "a quarter of a mile".
            val one = if (word in words.one) 1 else 0
            said.getOrNull(first + one)?.let(words.pieces::get)?.let { piece ->
                val behind = first + one + 1
                val between = said.drop(behind).takeWhile { it in words.one || it == OF }.size
                return found(piece, one + 1 + if (nameAt(behind + between) != null) between else 0)
            }
            // "One" and "a" count only in front of what is counted.
            if (one == 1) {
                val more = moreAt(first + 1)
                return if (more != null) found(BigDecimal.ONE + HALF, 1 + more) else if (nameAt(first + 1) != null) found(BigDecimal.ONE, 1) else NO_NUMBER
            }
            for (count in minOf(MOST_NUMBER_WORDS, said.size - first) downTo 1) {
                val number = AssistantBigNumbers.of(said.subList(first, first + count).joinToString(" "), language)?.toBigDecimal() ?: continue
                val more = moreAt(first + count) ?: return found(number, count)
                return found(number + HALF, count + more)
            }
            // "Zweieinhalb Stunden".
            if (language == "de" && word.endsWith(AND_A_HALF)) {
                AssistantBigNumbers.of(word.removeSuffix(AND_A_HALF), language)?.let { return found(it.toBigDecimal() + HALF, 1) }
            }
            return NO_NUMBER
        }

        /** The measure that begins at [start], and how many words it takes: "Kilometer", "square feet", "Meilen pro Stunde", "Grad Celsius". */
        private fun nameAt(start: Int): Pair<Name, Int>? {
            for (count in minOf(MOST_NAME_WORDS, said.size - start) downTo 1) {
                words.names[said.subList(start, start + count).joinToString(" ")]?.let { return it to count }
            }
            return null
        }
    }

    private val MILLIMETRE = Measure(Kind.LENGTH, "0.001")
    private val CENTIMETRE = Measure(Kind.LENGTH, "0.01")
    private val METRE = Measure(Kind.LENGTH, "1")
    private val KILOMETRE = Measure(Kind.LENGTH, "1000")
    private val INCH = Measure(Kind.LENGTH, "0.0254")
    private val FOOT = Measure(Kind.LENGTH, "0.3048")
    private val YARD = Measure(Kind.LENGTH, "0.9144")
    private val MILE = Measure(Kind.LENGTH, "1609.344")
    private val SEA_MILE = Measure(Kind.LENGTH, "1852")

    private val SQUARE_CENTIMETRE = Measure(Kind.AREA, "0.0001")
    private val SQUARE_METRE = Measure(Kind.AREA, "1")
    private val SQUARE_KILOMETRE = Measure(Kind.AREA, "1000000")
    private val ARE = Measure(Kind.AREA, "100")
    private val HECTARE = Measure(Kind.AREA, "10000")
    private val ACRE = Measure(Kind.AREA, "4046.8564224")
    private val SQUARE_FOOT = Measure(Kind.AREA, "0.09290304")

    private val MILLILITRE = Measure(Kind.VOLUME, "0.001")
    private val CENTILITRE = Measure(Kind.VOLUME, "0.01")
    private val DECILITRE = Measure(Kind.VOLUME, "0.1")
    private val LITRE = Measure(Kind.VOLUME, "1")
    private val CUBIC_METRE = Measure(Kind.VOLUME, "1000")
    private val TEASPOON = Measure(Kind.VOLUME, "0.005")
    private val TABLESPOON = Measure(Kind.VOLUME, "0.015")

    private val MILLIGRAM = Measure(Kind.WEIGHT, "0.001")
    private val GRAM = Measure(Kind.WEIGHT, "1")
    private val DECAGRAM = Measure(Kind.WEIGHT, "10")
    private val KILOGRAM = Measure(Kind.WEIGHT, "1000")
    private val TONNE = Measure(Kind.WEIGHT, "1000000")
    private val OUNCE = Measure(Kind.WEIGHT, "28.349523125")
    private val POUND = Measure(Kind.WEIGHT, "453.59237")
    private val STONE = Measure(Kind.WEIGHT, "6350.29318")

    /** A German pound is half a kilogram since 1858, whatever it is elsewhere. */
    private val GERMAN_POUND = Measure(Kind.WEIGHT, "500")
    private val GERMAN_HUNDREDWEIGHT = Measure(Kind.WEIGHT, "50000")

    private val CELSIUS = Measure(Kind.HEAT, "1")
    private val FAHRENHEIT = Measure(Kind.HEAT, "5", parts = "9", zero = "32")
    private val KELVIN = Measure(Kind.HEAT, "1", zero = "273.15")

    /** Those of which was not said whose they are. */
    private val DEGREES = Measure(Kind.HEAT, "1")

    private val METRE_A_SECOND = Measure(Kind.SPEED, "1")
    private val KILOMETRE_AN_HOUR = Measure(Kind.SPEED, "1000", parts = "3600")
    private val MILE_AN_HOUR = Measure(Kind.SPEED, "1609.344", parts = "3600")
    private val KNOT = Measure(Kind.SPEED, "1852", parts = "3600")

    private val MILLISECOND = Measure(Kind.TIME, "0.001")
    private val SECOND = Measure(Kind.TIME, "1")
    private val MINUTE = Measure(Kind.TIME, "60")
    private val HOUR = Measure(Kind.TIME, "3600")
    private val DAY = Measure(Kind.TIME, "86400")
    private val WEEK = Measure(Kind.TIME, "604800")

    /** The usual one. A month is left out: nobody can say how many days it has without knowing which. */
    private val YEAR = Measure(Kind.TIME, "31536000")
    private val NAMED_YEARS = BigDecimal(1900)..BigDecimal(2199)

    /** What a bare number behind a measure counts: "six foot two", "1 Meter 80". */
    private val REST = mapOf(FOOT to INCH, METRE to CENTIMETRE)

    /** What they are written with in every language, the one it is answered with in front. */
    private val SIGNS: Map<Measure, String> = mapOf(
        MILLIMETRE to "mm", CENTIMETRE to "cm", METRE to "m", KILOMETRE to "km", FOOT to "ft", YARD to "yd", MILE to "mi", SEA_MILE to "nmi,sm",
        SQUARE_CENTIMETRE to "cm²,cm2", SQUARE_METRE to "m²,m2,qm", SQUARE_KILOMETRE to "km²,km2,qkm", HECTARE to "ha", SQUARE_FOOT to "sq ft,ft²,ft2",
        MILLILITRE to "ml", CENTILITRE to "cl", DECILITRE to "dl", LITRE to "l", CUBIC_METRE to "m³,m3,cbm",
        MILLIGRAM to "mg", GRAM to "g", DECAGRAM to "dag,dkg", KILOGRAM to "kg", TONNE to "t", OUNCE to "oz", POUND to "lb,lbs",
        CELSIUS to "°C,° c", FAHRENHEIT to "°F,° f", KELVIN to "K", DEGREES to "°",
        METRE_A_SECOND to "m/s", KILOMETRE_AN_HOUR to "km/h,kmh,kph", MILE_AN_HOUR to "mph", KNOT to "kn",
        MILLISECOND to "ms", SECOND to "s,sec,sek", MINUTE to "min", HOUR to "h"
    )

    /** Each only when it is asked for: whoever speaks Polish has no use for the English ones. */
    private val WORDS: Map<String, Lazy<Words>> = mapOf(
        "de" to lazy {
            Words(
                asking = "wie wieviel wieviele viel viele was rechne umrechnen umrechnung umgerechnet wandle wandel konvertiere",
                beside = "hey ok okay also bitte mal und kannst du koenntest mir sag sagen weisst sind ist das es gibt hat haben macht machen ergibt " +
                    "ergeben entspricht entsprechen der die den dem von um so ungefaehr etwa genau eigentlich gleich kurz schnell lang weit schwer " +
                    "warm kalt heiss hoch gross passen stecken davon",
                into = "in nach zu als", one = "ein eine einer einem einen eines", more = "und eine halbe,ein halb", degrees = "grad",
                pieces = "0.5=halb,halbe,halber,halben,halbes 0.25=viertel 0.75=dreiviertel 1.5=anderthalb,anderthalbe,eineinhalb",
                names = mapOf(
                    MILLIMETRE to "Millimeter|Millimeter,Millimetern", CENTIMETRE to "Zentimeter|Zentimeter,Zentimetern,Centimeter", METRE to "Meter|Meter,Metern",
                    KILOMETRE to "Kilometer|Kilometer,Kilometern", INCH to "Zoll|Zoll,Inch", FOOT to "Fuß|Fuß", YARD to "Yard|Yards", MILE to "Meile|Meilen",
                    SEA_MILE to "Seemeile|Seemeilen", SQUARE_CENTIMETRE to "Quadratzentimeter|Quadratzentimeter,Quadratzentimetern",
                    SQUARE_METRE to "Quadratmeter|Quadratmeter,Quadratmetern", SQUARE_KILOMETRE to "Quadratkilometer|Quadratkilometer,Quadratkilometern",
                    ARE to "Ar|Ar", HECTARE to "Hektar|Hektar", ACRE to "Acre|Acres", SQUARE_FOOT to "Quadratfuß|Quadratfuß",
                    MILLILITRE to "Milliliter|Milliliter,Millilitern", CENTILITRE to "Zentiliter|Zentiliter,Zentilitern", DECILITRE to "Deziliter|Deziliter,Dezilitern",
                    LITRE to "Liter|Liter,Litern", CUBIC_METRE to "Kubikmeter|Kubikmeter,Kubikmetern", TEASPOON to "Teelöffel|Teelöffel,Teelöffeln,TL",
                    TABLESPOON to "Esslöffel|Esslöffel,Esslöffeln,EL", MILLIGRAM to "Milligramm|Milligramm", GRAM to "Gramm|Gramm", DECAGRAM to "Deka|Deka",
                    KILOGRAM to "Kilogramm|Kilogramm,Kilo|Kilo,Kilos", TONNE to "Tonne|Tonnen", OUNCE to "Unze|Unzen", POUND to "Pound,Pounds",
                    GERMAN_POUND to "Pfund|Pfund", GERMAN_HUNDREDWEIGHT to "Zentner|Zentner", CELSIUS to "Celsius", FAHRENHEIT to "Fahrenheit", KELVIN to "Kelvin",
                    METRE_A_SECOND to "Meter pro Sekunde,Metern pro Sekunde", KILOMETRE_AN_HOUR to "Kilometer pro Stunde,Kilometern pro Stunde,Stundenkilometer,Stundenkilometern",
                    MILE_AN_HOUR to "Meilen pro Stunde", KNOT to "Knoten|Knoten", MILLISECOND to "Millisekunde|Millisekunden", SECOND to "Sekunde|Sekunden",
                    MINUTE to "Minute|Minuten", HOUR to "Stunde|Stunden,Std", DAY to "Tag|Tage,Tagen", WEEK to "Woche|Wochen", YEAR to "Jahr|Jahre,Jahren"
                )
            )
        },
        "en" to lazy {
            Words(
                asking = "how many much what whats convert change turn",
                beside = "hey ok okay so please and can could you tell me do know calculate is are the there of does it equal equals make makes would be " +
                    "about exactly quickly long far heavy hot cold warm fast tall big high from",
                into = "in into to as", one = "a an one", more = "and a half", degrees = "degree degrees", pieces = "0.5=half 0.25=quarter",
                names = mapOf(
                    MILLIMETRE to "millimeter|millimeters,millimetre|millimetres", CENTIMETRE to "centimeter|centimeters,centimetre|centimetres",
                    METRE to "meter|meters,metre|metres", KILOMETRE to "kilometer|kilometers,kilometre|kilometres,kms", INCH to "inch|inches", FOOT to "foot|feet",
                    YARD to "yard|yards", MILE to "mile|miles", SEA_MILE to "nautical mile|nautical miles,sea mile|sea miles",
                    SQUARE_CENTIMETRE to "square centimeters,square centimetres", SQUARE_METRE to "square meter|square meters,square metre|square metres",
                    SQUARE_KILOMETRE to "square kilometer|square kilometers,square kilometre|square kilometres", HECTARE to "hectare|hectares", ACRE to "acre|acres",
                    SQUARE_FOOT to "square foot|square feet", MILLILITRE to "milliliter|milliliters,millilitre|millilitres",
                    CENTILITRE to "centiliter|centiliters,centilitre|centilitres", DECILITRE to "deciliter|deciliters,decilitre|decilitres",
                    LITRE to "liter|liters,litre|litres", CUBIC_METRE to "cubic meter|cubic meters,cubic metre|cubic metres", TEASPOON to "teaspoon|teaspoons,tsp",
                    TABLESPOON to "tablespoon|tablespoons,tbsp", MILLIGRAM to "milligram|milligrams", GRAM to "gram|grams", KILOGRAM to "kilogram|kilograms,kilo|kilos",
                    TONNE to "tonne|tonnes,metric ton|metric tons", OUNCE to "ounce|ounces", POUND to "pound|pounds", STONE to "stone|stone",
                    CELSIUS to "Celsius,centigrade", FAHRENHEIT to "Fahrenheit", KELVIN to "Kelvin", METRE_A_SECOND to "meters per second,metres per second,meters a second,metres a second",
                    KILOMETRE_AN_HOUR to "kilometers per hour,kilometres per hour,kilometers an hour,kilometres an hour", MILE_AN_HOUR to "miles per hour,miles an hour",
                    KNOT to "knot|knots", MILLISECOND to "millisecond|milliseconds", SECOND to "second|seconds,secs", MINUTE to "minute|minutes,mins",
                    HOUR to "hour|hours,hr,hrs", DAY to "day|days", WEEK to "week|weeks", YEAR to "year|years"
                )
            )
        },
        "pl" to lazy {
            Words(
                asking = "ile ilu jak co przelicz przeliczyc zamien policz",
                beside = "hej ok prosze a czy mozesz mozna mi powiedz to jest sa ma maja z o wynosi rowna sie mniej wiecej dokladnie razem szybko dlugo daleko",
                into = "na w we", one = "jeden jedna jedno jednej jednym", more = "i pol", degrees = "stopien stopnie stopni stopniach",
                pieces = "0.5=pol 0.25=cwierc 1.5=poltorej,poltora",
                names = mapOf(
                    MILLIMETRE to "milimetr|milimetry|milimetrów|milimetra,milimetrach", CENTIMETRE to "centymetr|centymetry|centymetrów|centymetra,centymetrach",
                    METRE to "metr|metry|metrów|metra,metrach", KILOMETRE to "kilometr|kilometry|kilometrów|kilometra,kilometrach", INCH to "cal|cale|cali|cala,calach",
                    FOOT to "stopa|stopy|stóp|stopy,stopach", YARD to "jard|jardy|jardów|jarda,jardach", MILE to "mila|mile|mil|mili,milach",
                    SEA_MILE to "mila morska|mile morskie|mil morskich|mili morskiej,milach morskich",
                    SQUARE_CENTIMETRE to "centymetry kwadratowe,centymetrów kwadratowych,centymetrach kwadratowych",
                    SQUARE_METRE to "metr kwadratowy,metry kwadratowe,metrów kwadratowych,metrach kwadratowych",
                    SQUARE_KILOMETRE to "kilometr kwadratowy,kilometry kwadratowe,kilometrów kwadratowych,kilometrach kwadratowych", ARE to "ar|ary|arów|ara,arach",
                    HECTARE to "hektar|hektary|hektarów|hektara,hektarach", ACRE to "akr|akry|akrów|akra,akrach", SQUARE_FOOT to "stóp kwadratowych",
                    MILLILITRE to "mililitr|mililitry|mililitrów|mililitra,mililitrach", CENTILITRE to "centylitr|centylitry|centylitrów|centylitra,centylitrach",
                    DECILITRE to "decylitr|decylitry|decylitrów|decylitra,decylitrach", LITRE to "litr|litry|litrów|litra,litrach",
                    CUBIC_METRE to "metr sześcienny,metry sześcienne,metrów sześciennych,metrach sześciennych", TEASPOON to "łyżeczka|łyżeczki|łyżeczek|łyżeczki,łyżeczkach",
                    TABLESPOON to "łyżka|łyżki|łyżek|łyżki,łyżkach", MILLIGRAM to "miligram|miligramy|miligramów|miligrama,miligramach",
                    GRAM to "gram|gramy|gramów|grama,gramach", DECAGRAM to "dekagram|dekagramy|dekagramów|dekagrama,deko",
                    KILOGRAM to "kilogram|kilogramy|kilogramów|kilograma,kilogramach,kilo", TONNE to "tona|tony|ton|tony,tonach", OUNCE to "uncja|uncje|uncji|uncji,uncjach",
                    POUND to "funt|funty|funtów|funta,funtach", CELSIUS to "Celsjusza,Celsjusz,Celsjuszach", FAHRENHEIT to "Fahrenheita,Fahrenheit,Fahrenheitach",
                    KELVIN to "kelwin,kelwiny,kelwinów,kelwinach", METRE_A_SECOND to "metry na sekundę,metrów na sekundę,metrach na sekundę",
                    KILOMETRE_AN_HOUR to "kilometry na godzinę,kilometrów na godzinę,kilometrach na godzinę", MILE_AN_HOUR to "mile na godzinę,mil na godzinę,milach na godzinę",
                    KNOT to "węzeł|węzły|węzłów|węzła,węzłach", MILLISECOND to "milisekunda|milisekundy|milisekund|milisekundy,milisekundach",
                    SECOND to "sekunda|sekundy|sekund|sekundy,sekundach", MINUTE to "minuta|minuty|minut|minuty,minutach", HOUR to "godzina|godziny|godzin|godziny,godzinach",
                    DAY to "dzień|dni|dni|dnia,dniach,doba|doby|dób|doby", WEEK to "tydzień|tygodnie|tygodni|tygodnia,tygodniach,tygodniu", YEAR to "rok|lata|lat|roku,latach"
                )
            )
        },
        "cs" to lazy {
            Words(
                asking = "kolik co jak preved prevest prepocitej prepocitat",
                beside = "hej ok prosim a muzes mi rekni je to jsou ma maji z asi presne se rychle dlouho daleko dela",
                into = "na v ve do", one = "jeden jedna jedno jedne jednom jednu", more = "a pul", degrees = "stupen stupne stupnu stupnich",
                pieces = "0.5=pul 0.25=ctvrt",
                names = mapOf(
                    MILLIMETRE to "milimetr|milimetry|milimetrů|milimetru,milimetrech", CENTIMETRE to "centimetr|centimetry|centimetrů|centimetru,centimetrech",
                    METRE to "metr|metry|metrů|metru,metrech", KILOMETRE to "kilometr|kilometry|kilometrů|kilometru,kilometrech", INCH to "palec|palce|palců|palce,palcích",
                    FOOT to "stopa|stopy|stop|stopy,stopách", YARD to "yard|yardy|yardů|yardu,yardech", MILE to "míle|míle|mil|míle,mílích,míli",
                    SEA_MILE to "námořní míle|námořní míle|námořních mil|námořní míle,námořních mílích",
                    SQUARE_CENTIMETRE to "centimetry čtvereční,centimetrů čtverečních,centimetrech čtverečních",
                    SQUARE_METRE to "metr čtvereční,metry čtvereční,metrů čtverečních,metrech čtverečních",
                    SQUARE_KILOMETRE to "kilometr čtvereční,kilometry čtvereční,kilometrů čtverečních,kilometrech čtverečních", ARE to "ar|ary|arů|aru,arech",
                    HECTARE to "hektar|hektary|hektarů|hektaru,hektarech", ACRE to "akr|akry|akrů|akru,akrech", SQUARE_FOOT to "stop čtverečních",
                    MILLILITRE to "mililitr|mililitry|mililitrů|mililitru,mililitrech", CENTILITRE to "centilitr|centilitry|centilitrů|centilitru,centilitrech",
                    DECILITRE to "decilitr|decilitry|decilitrů|decilitru,decilitrech,deci", LITRE to "litr|litry|litrů|litru,litrech",
                    CUBIC_METRE to "metr krychlový,metry krychlové,metrů krychlových,metrech krychlových,kubík,kubíky,kubíků",
                    TEASPOON to "lžička|lžičky|lžiček|lžičky,lžičkách", TABLESPOON to "lžíce|lžíce|lžic|lžíce,lžicích",
                    MILLIGRAM to "miligram|miligramy|miligramů|miligramu,miligramech", GRAM to "gram|gramy|gramů|gramu,gramech", DECAGRAM to "dekagram|dekagramy|dekagramů|dekagramu,deka,deko",
                    KILOGRAM to "kilogram|kilogramy|kilogramů|kilogramu,kilogramech,kilo|kila|kil|kila", TONNE to "tuna|tuny|tun|tuny,tunách", OUNCE to "unce|unce|uncí|unce,uncích",
                    POUND to "libra|libry|liber|libry,librách", CELSIUS to "Celsia,Celsius,Celsiu", FAHRENHEIT to "Fahrenheita,Fahrenheit",
                    KELVIN to "kelvin,kelviny,kelvinů,kelvinech", METRE_A_SECOND to "metry za sekundu,metrů za sekundu,metrech za sekundu",
                    KILOMETRE_AN_HOUR to "kilometry za hodinu,kilometrů za hodinu,kilometrech za hodinu", MILE_AN_HOUR to "míle za hodinu,mil za hodinu,mílích za hodinu",
                    KNOT to "uzel|uzly|uzlů|uzlu,uzlech", MILLISECOND to "milisekunda|milisekundy|milisekund|milisekundy,milisekundách",
                    SECOND to "sekunda|sekundy|sekund|sekundy,sekundách,vteřina|vteřiny|vteřin|vteřiny,vteřinách", MINUTE to "minuta|minuty|minut|minuty,minutách",
                    HOUR to "hodina|hodiny|hodin|hodiny,hodinách", DAY to "den|dny|dní|dne,dnů,dnech", WEEK to "týden|týdny|týdnů|týdne,týdnech", YEAR to "rok|roky|let|roku,letech,roků"
                )
            )
        }
    )

    /**
     * What one language asks with, without accents as it is read.
     *
     * @property asking the words that make it a question, [beside] those that change nothing, [into] those in front of
     * what is wanted, [more] what makes it a half more, [pieces] the numbers that are none.
     * @param names what a measure is called there: how it is written behind a number, parted by a `|`, and behind a
     * comma whatever else it is known by. One that is only known by its words is answered with its sign.
     */
    private class Words(asking: String, beside: String, into: String, one: String, more: String, degrees: String, pieces: String, names: Map<Measure, String>) {
        val asking: Set<String> = asking.split(' ').toSet()
        val beside: Set<String> = beside.split(' ').toSet()
        val into: Set<String> = into.split(' ').toSet()
        val one: Set<String> = one.split(' ').toSet()
        val more: List<List<String>> = more.split(',').map { it.split(' ') }
        val pieces: Map<String, BigDecimal> = buildMap {
            pieces.split(' ').forEach { piece -> piece.substringAfter('=').split(',').forEach { put(it, BigDecimal(piece.substringBefore('='))) } }
        }

        private val usual = HashMap<Measure, Name>()

        val names: Map<String, Name> = buildMap {
            SIGNS.forEach { (measure, signs) ->
                val sign = Name(measure, listOf(signs.substringBefore(',')))
                usual[measure] = sign
                signs.split(',').forEach { put(AssistantDates.normalize(it), sign) }
            }
            names.forEach { (measure, groups) ->
                val all = groups.split(',').map { it.split('|') }
                all.firstOrNull { it.size > 1 }?.let { usual[measure] = Name(measure, it) }
                all.forEach { forms ->
                    val name = if (forms.size > 1) Name(measure, forms) else nameOf(measure)
                    forms.forEach { put(AssistantDates.normalize(it), name) }
                }
            }
            degrees.split(' ').forEach { degree ->
                filterValues { it.measure.kind == Kind.HEAT }.forEach { (name, measure) -> put("$degree $name", measure) }
                put("$degree c", nameOf(CELSIUS))
                put("$degree f", nameOf(FAHRENHEIT))
            }
            degrees.split(' ').forEach { put(it, nameOf(DEGREES)) }
        }

        /** What a measure is called that nobody has named. */
        fun nameOf(measure: Measure): Name = usual.getValue(measure)

        /** "Viertelstunde" in two, as anything else is said that there is a part of. */
        fun apart(word: String): List<String> {
            if (word in names) return listOf(word)
            val piece = pieces.keys.firstOrNull { word.length > it.length && word.startsWith(it) && word.removePrefix(it) in names } ?: return listOf(word)
            return listOf(piece, word.removePrefix(piece))
        }
    }

    /** A number with its groups and decimals, a word or a sign like "km/h" and "m²" - and anything else, which then is one too many. */
    private val TOKEN = Regex("""\d+(?:[ .,]\d{3}(?!\d))*(?:[.,]\d+)?|°\s?[cCfF](?!\p{L})|\p{L}+(?:['’]\p{L}+)*(?:/\p{L}+)?[²³]?(?:(?<=\p{L})[23](?!\d))?|\S""")

    /** 6'2" is how the English write how tall somebody is. */
    private val FEET = Regex("""(\d)\s?['’′](?!['’′])""")
    private val INCHES = Regex("""(\d)\s?(?:["”″]|['’′]{2})""")
    private val SILENT = setOf(",", ";", ":", ".", "!", "?", "=")
    private const val APOSTROPHES = "'’"
    private val BELOW = setOf("-", "−", "–", "minus")

    private val HALF = BigDecimal("0.5")
    private const val AND_A_HALF = "einhalb"
    private const val OF = "of"
    private val NO_NUMBER: Pair<BigDecimal?, Int> = null to 0

    /** Which of its forms a word has behind a number, where there are four of them. */
    private const val A_FEW = 1
    private const val MANY = 2
    private const val PART = 3
    private const val TWO_FORMS = 2
    private const val TEN = 10
    private val HUNDRED = BigInteger("100")
    private val FEW = 2..4
    private val TEENS = 12..14

    private val PRECISE = MathContext.DECIMAL64

    /** So many digits of a result are right for certain, and with so many decimals at the most it is told as it is. */
    private const val CERTAIN = 12
    private const val MOST_DECIMALS = 4
    private const val MOST_SMALL_DECIMALS = 6

    /** What is told of any other: 8.05 of a kilometre more or less, and of what is less than one 0.454. */
    private const val DECIMALS = 2
    private const val DIGITS = 3

    private const val MOST_WORDS = 20
    private const val MOST_NUMBER_WORDS = 5
    private const val MOST_NAME_WORDS = 3
}
