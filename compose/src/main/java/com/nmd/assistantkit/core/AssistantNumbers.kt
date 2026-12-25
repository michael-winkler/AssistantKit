package com.nmd.assistantkit.core

/**
 * Numbers said as words: "fünfundvierzig", "twenty-five", "piętnaście", "dvacet pět".
 *
 * **Why the library reads them.** A recogniser writes "10 Minuten" or "zehn Minuten" as it pleases,
 * and who types says both. The length of a timer and the minutes of a time of day must not depend
 * on it.
 *
 * From one to ninety-nine, which is as far as minutes, hours and pieces are counted in words.
 */
internal object AssistantNumbers {

    /** Any number up to three digits or in words, for the middle of another expression. */
    val PATTERN: String by lazy { """(?:\d{1,3}|$WORDS)""" }

    /** A number in words alone. */
    val WORDS: String by lazy {
        // The longest first: "fuenf" is also how "fuenfzehn" begins.
        val single = (values.keys + spelledOut(values.keys)).sortedByDescending { it.length }.joinToString("|")
        val tens = TENS.flatMap { it.split(' ') }.let { it + spelledOut(it) }.sortedByDescending { it.length }.joinToString("|")
        val ones = JOINED_ONES.split(' ').let { it + spelledOut(it) }.sortedByDescending { it.length }.joinToString("|")
        """(?:(?:$tens)[\s-](?:$ones)|$single)(?!\p{L})"""
    }

    /** What [said] counts, in digits or in words, whichever way it is spelled - or `null`. */
    fun of(said: String): Int? {
        val plain = AssistantDates.normalize(said).trim()
        plain.toIntOrNull()?.let { return it }
        values[plain]?.let { return it }
        val (tens, ones) = plain.split(' ', '-').takeIf { it.size == 2 } ?: return null
        val ten = values[tens]?.takeIf { it >= 20 && it % 10 == 0 } ?: return null
        return values[ones]?.takeIf { it in 1..9 }?.plus(ten)
    }

    /** Whether [word], normalised as an input is, is a number in words. */
    fun isNumber(word: String): Boolean = word in values

    /** The words the way they are written with their accents, where the letters differ. */
    private fun spelledOut(words: Collection<String>): List<String> = words.mapNotNull { ACCENTED[it] }

    private val ONES = listOf(
        "ein eins eine einen einer einem one jeden jedna jedno jednu jednou",
        "zwei zwo two dwa dwie dva dve", "drei three trzy tri", "vier four cztery ctyri", "fuenf five piec pet",
        "sechs six szesc sest", "sieben seven siedem sedm", "acht eight osiem osm", "neun nine dziewiec devet"
    )
    private const val JOINED_ONES =
        "one two three four five six seven eight nine jeden jedna dwa dwie trzy cztery piec szesc siedem osiem dziewiec " +
            "dva dve tri ctyri pet sest sedm osm devet"
    private val TEENS = listOf(
        "zehn ten dziesiec deset", "elf eleven jedenascie jedenact", "zwoelf twelve dwanascie dvanact",
        "dreizehn thirteen trzynascie trinact", "vierzehn fourteen czternascie ctrnact",
        "fuenfzehn fifteen pietnascie patnact", "sechzehn sixteen szesnascie sestnact",
        "siebzehn seventeen siedemnascie sedmnact", "achtzehn eighteen osiemnascie osmnact",
        "neunzehn nineteen dziewietnascie devatenact"
    )
    private val TENS = listOf(
        "zwanzig twenty dwadziescia dvacet", "dreissig thirty trzydziesci tricet",
        "vierzig forty czterdziesci ctyricet", "fuenfzig fifty piecdziesiat padesat",
        "sechzig sixty szescdziesiat sedesat", "siebzig seventy siedemdziesiat sedmdesat",
        "achtzig eighty osiemdziesiat osmdesat", "neunzig ninety dziewiecdziesiat devadesat"
    )

    private val values: Map<String, Int> by lazy {
        buildMap {
            ONES.forEachIndexed { at, names -> names.split(' ').forEach { put(it, at + 1) } }
            TEENS.forEachIndexed { at, names -> names.split(' ').forEach { put(it, at + 10) } }
            TENS.forEachIndexed { at, names ->
                val ten = (at + 2) * 10
                names.split(' ').forEach { put(it, ten) }
                // "einundzwanzig", "pětadvacet".
                val (german, _, _, czech) = names.split(' ')
                GERMAN_ONES.forEachIndexed { one, name -> put(name + "und" + german, ten + one + 1) }
                CZECH_ONES.forEachIndexed { one, name -> put(name + "a" + czech, ten + one + 1) }
                put("jedena$czech", ten + 1)
            }
        }
    }
    private val GERMAN_ONES = listOf("ein", "zwei", "drei", "vier", "fuenf", "sechs", "sieben", "acht", "neun")
    private val CZECH_ONES = listOf("jedn", "dva", "tri", "ctyri", "pet", "sest", "sedm", "osm", "devet")

    private val ACCENTED: Map<String, String> by lazy {
        val written = (
            "fünf zwölf fünfzehn dreißig fünfzig pięć sześć dziewięć dziesięć jedenaście dwanaście trzynaście czternaście " +
                "piętnaście szesnaście siedemnaście osiemnaście dziewiętnaście dwadzieścia trzydzieści czterdzieści " +
                "pięćdziesiąt sześćdziesiąt siedemdziesiąt osiemdziesiąt dziewięćdziesiąt dvě tři čtyři pět šest devět " +
                "jedenáct dvanáct třináct čtrnáct patnáct šestnáct sedmnáct osmnáct devatenáct třicet čtyřicet padesát " +
                "šedesát sedmdesát osmdesát devadesát"
            ).split(' ')
        written.associateBy(AssistantDates::normalize) +
            values.keys.filter { "fuenf" in it || "dreissig" in it }
                .associateWith { it.replace("fuenf", "fünf").replace("dreissig", "dreißig") }
    }
}
