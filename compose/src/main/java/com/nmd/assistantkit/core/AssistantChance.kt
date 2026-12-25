package com.nmd.assistantkit.core

import com.nmd.assistantkit.core.AssistantFacts.Fact

/**
 * What is left to chance: "Wirf eine Münze", "Roll two dice", "Eine Zahl zwischen 1 und 10" - and "Entscheide für
 * mich: Kino oder Theater".
 *
 * Only what is thrown is read here. How it falls is up to the answer, which falls anew each time the same is asked.
 */
internal object AssistantChance {

    /** What [query] wants thrown - or `null` where it wants anything else. */
    fun of(query: String, language: String): Fact? {
        val words = WORDS[language]?.value ?: return null
        any(query, words)?.let { return it }
        val said = WORD.findAll(AssistantDates.normalize(query)).map { it.value }.filterNot { it in words.beside }.toList()
        if (said.isEmpty()) return null
        return coin(said, words) ?: number(said, words) ?: dice(said, words)
    }

    private fun coin(said: List<String>, words: Words): Fact.Coin? {
        val isBothSides = said.filterNot { it in words.or }.toSet() in words.sides
        val isOne = said.any { it in words.coin } && said.all { it in words.coin || it in words.throwing || it in words.the }
        return if (isBothSides || isOne) Fact.Coin else null
    }

    /** "Zwei Würfel", "2d6", "a d20" - and "roll" by itself is nothing. */
    private fun dice(said: List<String>, words: Words): Fact.Dice? {
        var count = 1
        var sides = SIDES
        var isAny = false
        said.forEachIndexed { at, word ->
            val short = DICE.matchEntire(word)
            when {
                short != null -> {
                    count = short.groupValues[1].ifEmpty { "1" }.toIntOrNull() ?: return null
                    sides = short.groupValues[2].toIntOrNull() ?: return null
                    isAny = true
                }
                word in words.die -> isAny = true
                word in words.throwing || word in words.number || word in words.the -> Unit
                said.getOrNull(at + 1) in words.die -> count = MANY[word] ?: AssistantNumbers.of(word) ?: return null
                else -> return null
            }
        }
        return Fact.Dice(count, sides).takeIf { isAny && count in 1..MOST_DICE && sides in 2..MOST_SIDES }
    }

    /**
     * "Zahl bitte" may be about a bill, and "Nenn mir **die** Zahl" is about one that is known. It takes a "nenn mir", an
     * "irgendeine" or two ends to be about any.
     */
    private fun number(said: List<String>, words: Words): Fact.AnyNumber? {
        if (said.none { it in words.number || it in words.anyNumber }) return null
        val ends = said.mapNotNull { word -> if (word in words.ends) null else AssistantNumbers.of(word) }
        val isKnown = said.all { it in words.number || it in words.anyNumber || it in words.picking || it in words.ends || it in words.throwing || AssistantNumbers.of(it) != null }
        if (!isKnown || ends.size > 2) return null
        return when {
            // "Würfel eine Zahl" is about a die.
            ends.isEmpty() && said.any { it in words.die } -> null
            ends.size == 2 -> Fact.AnyNumber(ends.min(), ends.max()).takeIf { it.from < it.to }
            ends.size == 1 -> Fact.AnyNumber(1, ends.single()).takeIf { said.any { word -> word in words.ends } && it.to > 1 }
            said.any { it in words.anyNumber || it in words.picking } -> Fact.AnyNumber(1, USUAL)
            else -> null
        }
    }

    /** What somebody cannot decide between, as it was written. */
    private fun any(query: String, words: Words): Fact.AnyOf? {
        val asked = words.deciding.find(query) ?: return null
        // "I can't decide if it's any good, I'd have to see it" names nothing to choose between.
        if (asked.range.first == 0 && query.getOrNull(asked.range.last + 1) != ':' && !words.either.containsMatchIn(query)) return null
        val rest = (if (asked.range.first == 0) query.drop(asked.range.last + 1) else query.take(asked.range.first)).trim { !it.isLetterOrDigit() }
        val all = rest.replace(words.shallI, "").split(words.between).map { it.trim { sign -> !sign.isLetterOrDigit() && sign !in CLOSING } }
        return Fact.AnyOf(all).takeIf { all.size in 2..MOST_THINGS && all.all { it.isNotEmpty() && it.length <= LONGEST } && all.toSet().size == all.size }
    }

    private val WORDS: Map<String, Lazy<Words>> = mapOf(
        "de" to lazy {
            Words(
                beside = "hey ok bitte mal doch kannst koenntest du mir dir fuer mich uns ein eine einen einem ne nen mit aus lass jetzt nochmal noch einmal",
                throwing = "wirf wirfst werfe werfen wuerfle wuerfele wuerfeln wuerfel wuerfelst schnipp schnippe",
                coin = "muenze muenzwurf", sides = "kopf zahl", the = "den die der dem", die = "wuerfel wuerfeln wuerfle wuerfele",
                number = "zahl", anyNumber = "zufallszahl zufaellige zufaellig irgendeine beliebige",
                picking = "nenn nenne sag sage gib such suche denk denke waehl waehle zieh ziehe brauche ich", ends = "zwischen und von bis",
                deciding = """^(?:(?:hey|ok|bitte|mal|doch|kannst|könntest|du|für|mich|uns|mir|hilf|beim|ich|kann|nicht)[ ,]+)*entscheiden?(?: (?:du|bitte|mal|für|mich|uns))*(?: zwischen)?(?=[\s:,.?!–-])|[?.,!–-]\s*(?:(?:bitte|kannst|du|für|mich|uns) )*entscheiden?(?: (?:du|bitte|mal|für|mich|uns))*[.!?]?$""",
                shallI = "soll ich|sollen wir|lieber", or = "oder|und"
            )
        },
        "en" to lazy {
            Words(
                beside = "hey ok please can could you for me us a an let lets now again with some of any",
                throwing = "flip flips toss throw roll rolls rolling spin", coin = "coin coins", sides = "heads tails", the = "the", die = "die dice",
                number = "number", anyNumber = "random", picking = "pick give tell say choose name think i need want draw generate", ends = "between and from to up",
                deciding = """^(?:(?:hey|ok|please|can|could|you|help|me|us|to|i|can't|cannot)[ ,]+)*(?:decide(?: for (?:me|us))?(?: between)?|(?:pick|choose)(?: one)? for (?:me|us))(?: please)?(?=[\s:,.?!–-])|[?.,!–-]\s*(?:please )?(?:you (?:decide|choose|pick)|(?:decide|choose|pick)(?: one)? for (?:me|us))(?: please)?[.!?]?$""",
                shallI = "should i|should we|shall i|shall we", or = "or|and"
            )
        },
        "pl" to lazy {
            Words(
                beside = "hej ok prosze czy mozesz mi dla mnie nas jeszcze raz teraz sobie", throwing = "rzuc rzucaj rzut rzucic", coin = "moneta monete",
                sides = "orzel reszka", the = "", die = "kostka kostke kostkami kosc koscia koscmi kosci",
                number = "liczba liczbe", anyNumber = "losowa losowy przypadkowa jakas dowolna", picking = "podaj wybierz wylosuj losuj daj powiedz pomysl",
                ends = "miedzy pomiedzy a i od do",
                deciding = """^(?:(?:hej|ok|proszę|czy|możesz|pomóż|mi|nam|nie|mogę|się|za|mnie|nas)[ ,]+)*(?:zdecyduj|zdecydować|wybierz za (?:mnie|nas)|wybrać)(?: (?:ty|proszę|za|mnie|nas))*(?: (?:po)?między)?(?=[\s:,.?!–-])|[?.,!–-]\s*(?:(?:proszę|ty) )*(?:zdecyduj|wybierz)(?: (?:ty|proszę|za|mnie|nas))*[.!?]?$""",
                shallI = "czy mam|czy mamy|mam|mamy", or = "czy|lub|albo|a|i"
            )
        },
        "cs" to lazy {
            Words(
                beside = "hej ok prosim muzes mi pro me nas za jeste jednou ted si", throwing = "hod hodit hazej hazet", coin = "minci mince", sides = "panna orel,hlava orel", the = "",
                die = "kostkou kostka kostku kostkami kostky", number = "cislo", anyNumber = "nahodne libovolne nejake", picking = "rekni vyber vylosuj losuj dej mysli zvol", ends = "mezi a od do",
                deciding = """^(?:(?:hej|ok|prosím|můžeš|pomoz|mi|nám|se|nemůžu|za|mě|mne|nás)[ ,]+)*(?:rozhodni|rozhodnout|vyber za (?:mě|mne|nás)|vybrat)(?: (?:ty|prosím|za|mě|mne|nás))*(?: mezi)?(?=[\s:,.?!–-])|[?.,!–-]\s*(?:(?:prosím|ty) )*(?:rozhodni|vyber)(?: (?:ty|prosím|za|mě|mne|nás))*[.!?]?$""",
                shallI = "mám|máme", or = "nebo|anebo|a"
            )
        }
    )

    /**
     * What one language throws with.
     *
     * @property sides both of a coin at once: nobody says more than "Kopf oder Zahl?".
     * @property the in front of a coin and of dice, and of a number that is known already.
     * @property ends the words around where a number begins and ends.
     * @property deciding what stands in front of or behind the things somebody cannot decide between.
     * @property shallI what may stand in front of the first of them and is none.
     */
    private class Words(
        beside: String, throwing: String, coin: String, sides: String, the: String, die: String, number: String, anyNumber: String, picking: String, ends: String,
        deciding: String, shallI: String, or: String
    ) {
        val beside: Set<String> = beside.split(' ').toSet()
        val throwing: Set<String> = throwing.split(' ').toSet()
        val coin: Set<String> = coin.split(' ').toSet()
        val sides: Set<Set<String>> = sides.split(',').map { it.split(' ').toSet() }.toSet()
        val the: Set<String> = the.split(' ').toSet()
        val die: Set<String> = die.split(' ').toSet()
        val number: Set<String> = number.split(' ').toSet()
        val anyNumber: Set<String> = anyNumber.split(' ').toSet()
        val picking: Set<String> = picking.split(' ').toSet()
        val ends: Set<String> = ends.split(' ').toSet()
        val deciding = Regex(deciding, RegexOption.IGNORE_CASE)
        val shallI = Regex("""^(?:$shallI)\s+""", RegexOption.IGNORE_CASE)
        val or: Set<String> = or.split('|').toSet()
        val either = Regex("""\s(?:$or)\s""", RegexOption.IGNORE_CASE)
        val between = Regex("""\s*,\s*(?:(?:$or)\s+)?|\s+(?:$or)\s+""", RegexOption.IGNORE_CASE)
    }

    private val WORD = Regex("""[\p{L}\d]+""")

    /** "2d6", and what it is in the other languages: "2w6", "2k6". */
    private val DICE = Regex("""(\d{0,2})[dwk](\d{1,3})""")

    /** "Dwiema kostkami": in these cases they count nothing but what is thrown. */
    private val MANY = mapOf("dwiema" to 2, "dwoma" to 2, "trzema" to 3, "czterema" to 4, "dvema" to 2, "tremi" to 3, "ctyrmi" to 4)
    private const val CLOSING = ")!?"
    private const val SIDES = 6
    private const val MOST_SIDES = 100
    private const val MOST_DICE = 6
    private const val USUAL = 100
    private const val MOST_THINGS = 8
    private const val LONGEST = 40
}
