package com.nmd.assistantkit.core

import java.time.LocalDate

/**
 * What somebody says is missing: "Wir brauchen noch Klopapier" - "Klopapier", "We're out of milk" -
 * "milk", "Zahnpasta ist leer" - "Zahnpasta".
 *
 * Nobody says "put it on the list" there, and the thing is still the one word that matters. It is
 * read only where nothing asks for more: with a day in it, "Ich brauche morgen einen Termin" is about
 * something else.
 */
internal object AssistantNeeds {

    /**
     * The thing that is missing - or `null` when [sentence] says no such thing.
     *
     * @param isShared only where it is missing in the house: what one person needs may be anything,
     * an appointment as well.
     */
    fun of(sentence: String, today: LocalDate, isShared: Boolean = true): String? {
        return found(sentence, today, if (isShared) WANTED + LACKING else WANTED + LACKING + OWN)
    }

    /** Whether [sentence] says that something has run out - which no list is asked for with. */
    fun isLacking(sentence: String, today: LocalDate): Boolean = found(sentence, today, LACKING) != null

    private fun found(sentence: String, today: LocalDate, shapes: List<Regex>): String? {
        if (AssistantPeriods.words(sentence, today).isNotEmpty()) return null
        // "Rice is empty too".
        val said = sentence.trim().trimEnd('.', '!', ',').replace(TOO, "")
        if (said.endsWith('?')) return null
        return shapes.firstNotNullOfOrNull { it.find(said) }?.groups?.get(1)?.value
            ?.takeIf { thing ->
                val words = AssistantEngine.tokenize(thing)
                words.size in 1..MOST && ',' !in thing && words.none { it in NOT_BOUGHT || AssistantContents.isKept(it) }
            }
    }

    /**
     * The plainest ways to say what [sentence] says is missing: "Zahnpasta ist leer" - "Wir brauchen
     * Zahnpasta".
     *
     * @param isUnheard nothing in the catalogue knows the thing. For what is missing in the house the
     * last one then names something everybody buys: what is to be done about it does not hang on
     * whether the word was ever heard before.
     */
    fun plainly(sentence: String, language: String, today: LocalDate, isUnheard: Boolean = true): List<String> {
        val (plain, known) = PLAIN[language] ?: return emptyList()
        val thing = of(sentence, today, isShared = false) ?: return emptyList()
        return listOfNotNull("$plain $thing", "$plain $known".takeIf { isUnheard && of(sentence, today) != null })
    }

    private val PLAIN = mapOf(
        "de" to ("Wir brauchen" to "Milch"), "en" to ("We need" to "milk"), "pl" to ("Potrzebujemy" to "mleko"), "cs" to ("Potřebujeme" to "mléko")
    )

    /** What runs out as well and is on nobody's list. */
    private val NOT_BOUGHT = ("akku handy konto bildschirm display tank liste einkaufsliste kalender postfach raum zimmer kopf haus zeit geld hilfe rat " +
        "pause taxi plan idee ideen loesung ruhe luft lust battery phone account screen list inbox calendar room house office time money help advice break rest " +
        "idea ideas solution energy jemand jemanden someone somebody kogos nekoho bateria telefon lista czas pieniadze pomoc pomocy przerwa przerwy mobil ucet seznam cas penize pauza pauzu")
        .split(' ').toSet()

    /** More words than this are a story: "Wir brauchen jemanden, der sich darum kümmert". */
    private const val MOST = 4

    private val TOO = Regex("""\s+(?:too|as well)$""", RegexOption.IGNORE_CASE)
    private fun shape(pattern: String) = Regex(pattern, RegexOption.IGNORE_CASE)
    private const val START = """^(?:(?:oh|ach|ach je|mist|so|also|hey|hallo|du|shoot|damn|hm)[,!]?\s+)?"""
    private const val MORE = """(?:(?:noch|mal|wieder|dringend|unbedingt|bald|auch|neue[nrs]?|mehr|ein|eine|einen|ein paar|""" +
        """some|more|new|another|a|an|a few|jeszcze|nowe|nowy|nową|ještě|nový|nové|novou|zase|znowu)\s+)*"""
    private const val FEW = """(?:(?:fast|bald|schon|jetzt|gleich|beinahe|auch|nun|nearly|almost|just|also|all|completely|już|prawie|už|skoro)\s+)*"""

    private val OWN = listOf(
        shape(START + """ich\s+(?:brauche?|bräuchte)\s+$MORE(\S.*)$"""),
        shape(START + """i(?:\s+(?:really|do|also))?\s+need\s+(?!to\b)$MORE(\S.*)$"""),
        shape(START + """(?:potrzebuję|potřebuj[ui])\s+$MORE(\S.*)$""")
    )

    /** What the house needs ... */
    private val WANTED = listOf(
        shape(START + """wir\s+(?:brauchen|bräuchten)\s+$MORE(\S.*)$"""),
        shape(START + """wir\s+könnten\s+$MORE(\S.*?)\s+(?:gebrauchen|vertragen)$"""),
        shape(START + """we\s+could\s+(?:really\s+)?use\s+$MORE(\S.*)$"""),
        shape(START + """we(?:\s+(?:really|do|also))?\s+need\s+(?!to\b)$MORE(\S.*)$"""),
        shape(START + """(?:brakuje|potrzebujemy|nie mamy)\s+(?:nam\s+|mi\s+)?(?:już\s+)?$MORE(\S.*)$"""),
        shape(START + """(?:potřebujeme|nemáme)\s+(?:už\s+)?$MORE(\S.*)$""")
    )

    /** ... and what has run out there. */
    private val LACKING = listOf(
        shape(START + """(?:wir|ich)\s+haben?\s+(?:gar\s+)?keine?n?\s+(\S.*?)\s+mehr(?:\s+(?:da|hier|im haus|zu hause))?$"""),
        shape(START + """(?:es ist\s+|es gibt\s+)?(?:gar\s+)?keine?n?\s+(\S.*?)\s+mehr\s+(?:da|hier|im haus|zu hause)$"""),
        shape(START + """(?:uns|mir)\s+(?:geht|gehen)\s+$FEW(?:der\s+|die\s+|das\s+)?(\S.*?)\s+$FEW(?:langsam\s+)?(?:aus|zur neige|zu ende)$"""),
        shape(START + """(?:(?:der|die|das|unser|unsere|mein|meine)\s+)?(\S.*?)\s+(?:ist|sind)\s+$FEW(?:leer|alle|aufgebraucht|ausgegangen)$"""),
        shape(START + """(?:(?:der|die|das|unser|unsere|mein|meine)\s+)?(\S.*?)\s+(?:geht|gehen)\s+(?:uns\s+|mir\s+)?$FEW(?:langsam\s+)?(?:aus|zur neige|zu ende)$"""),
        shape(START + """(?:uns|es)\s+fehl(?:t|en)\s+$MORE(?!nur|nichts)(\S.*)$"""),
        shape(START + """(?:we|i)(?:'re|’re|'m|’m|\s+are|\s+am)?\s+(?:run(?:ning)?|ran|have run|getting)?\s*$FEW(?:out of|low on|short of|short on)\s+$MORE(\S.*)$"""),
        shape(START + """(?:the\s+|our\s+|my\s+)?(\S.*?)(?:\s+is|\s+are|'s|’s)\s+(?:(?:all|nearly|almost|just about)\s+(?:gone|finished)|$FEW(?:empty|used up|running (?:low|out)))$"""),
        shape(START + """(?:we|i)\s+(?:have\s+no|(?:don't|don’t|do not)\s+have\s+(?:any\s+)?)\s*(?:more\s+)?(\S.*?)\s+left$"""),
        shape(START + """(?:there(?:'s|’s|\s+is|\s+are)\s+)?no(?:\s+more)?\s+(\S.*?)\s+left$"""),
        shape(START + """(?:kończ[yą]|skończył[aoy]?|skończyły|kończyło)\s+(?:nam\s+|mi\s+)?się\s+(?:nam\s+|mi\s+)?$FEW(\S.*)$"""),
        shape(START + """(?:docház(?:í|ejí)|došl[aoiy]?|došel|chybí)\s+(?:nám\s+|mi\s+)?$FEW(\S.*)$""")
    )
}
