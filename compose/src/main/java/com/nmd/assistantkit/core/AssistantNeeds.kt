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

    /** Whether [sentence] says that something has run out which is in no shop: "der Tank ist leer". */
    fun isLackingNoGoods(sentence: String): Boolean =
        LACKING.firstNotNullOfOrNull { it.find(sentence.trim().trimEnd('.', '!', ',')) }?.groups?.get(1)?.value?.let(AssistantEngine::tokenize)?.any { it in NOT_BOUGHT } == true

    private fun found(sentence: String, today: LocalDate, shapes: List<Regex>): String? {
        if (AssistantPeriods.words(sentence, today).isNotEmpty()) return null
        // "Rice is empty too", "Cukier mi się skończył, dopisz".
        val said = sentence.trim().trimEnd('.', '!', ',').replace(TOO, "").replace(WRITE_IT, "")
        if (said.endsWith('?')) return null
        return shapes.firstNotNullOfOrNull { it.find(said) }?.groups?.get(1)?.value
            ?.takeIf { thing ->
                // "Zwiebeln, Paprika und Reis" are three.
                val things = thing.split(BETWEEN).map(AssistantEngine::tokenize)
                things.size <= MOST_THINGS && things.all { words -> words.size in 1..MOST && words.none { it in NOT_BOUGHT || AssistantContents.isKept(it) } } &&
                    (things.size == 1 || things.all { words -> words.none { it in GOING_ON } })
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
        // "We need a holiday", "Ich brauche einen Arzt": nobody buys these.
        if (AssistantEngine.tokenize(thing).any { AssistantKinds.of(it, language) in NEVER_BOUGHT }) return emptyList()
        return listOfNotNull("$plain $thing", "$plain $known".takeIf { isUnheard && of(sentence, today) != null })
    }

    /**
     * What is to go on **the** list, whichever that is: "Schreib Butter auf die Liste" - "Butter". A list
     * of things to buy and one of things to do are both called that, and only what goes on it tells them
     * apart. `null` for something to do, "Keller aufräumen", and in English, whose verbs look like its nouns.
     */
    fun listed(sentence: String, language: String): String? {
        val thing = LISTED[language]?.find(sentence.trim().trimEnd('.', '!'))?.groups?.get(1)?.value ?: return null
        val words = AssistantEngine.tokenize(thing)
        return thing.takeIf { words.size in 1..MOST && words.none { AssistantContents.isKept(it) } && DOING.getValue(language).none { it.containsMatchIn(thing) } }
    }

    /** Whether something to do is to go on **the** list, whichever that is: "Keller aufräumen", "buy milk". */
    fun isToDo(sentence: String, language: String): Boolean {
        val shape = if (language == "en") LISTED_IN_ENGLISH else LISTED[language] ?: return false
        val thing = shape.find(sentence.trim().trimEnd('.', '!'))?.groups?.get(1)?.value ?: return false
        return (if (language == "en") listOf(DOING_IN_ENGLISH) else DOING.getValue(language)).any { it.containsMatchIn(thing) }
    }

    /**
     * The plainest way to ask what is to be bought, where [question] asks for that: "What do I still have to
     * buy" - "What do I need to buy". The "still have to" is how things to do are asked for, and the last
     * word says that these are none.
     */
    fun asked(question: String, language: String): String? {
        val (shape, plain) = ASKED[language] ?: return null
        return plain.takeIf { shape.containsMatchIn(question.trim().trimEnd('?', '.', '!')) && !question.trim().equals("$plain?", ignoreCase = true) }
    }

    private val ASKED = mapOf(
        "de" to (shape("""^(?:(?:und|so|also|sag mal)[,]?\s+)?was\s.*\b(?:einkaufen|kaufen|besorgen)(?:\s+gehen)?$""") to "Was muss ich einkaufen"),
        "en" to (shape("""^(?:(?:and|so|ok|okay)[,]?\s+)?what\s.*\b(?:to|should|must|i|we)\s+(?:buy|get from the (?:store|shop|supermarket)|pick up from the (?:store|shop|supermarket))$""") to "What do I need to buy"),
        "pl" to (shape("""^(?:(?:a|i|to)\s+)?co\s.*\s(?:kupić|kupic|dokupić|dokupic)$""") to "Co muszę kupić"),
        "cs" to (shape("""^(?:(?:a|tak)\s+)?co\s.*\s(?:koupit|nakoupit|dokoupit)$""") to "Co musím koupit")
    )

    /**
     * "Ich hab alles eingekauft, mach die Liste leer": which list, is said by what comes before. `null` where
     * [sentence] names the list itself or says nothing of buying.
     */
    fun shoppingList(sentence: String, language: String): String? {
        val (bought, list, name) = SHOPPED[language] ?: return null
        val order = sentence.substringAfterLast(',', "").trim()
        return if (order.isEmpty() || !bought.containsMatchIn(sentence.substringBeforeLast(','))) null
        else order.replace(list, name).takeIf { it != order }
    }

    private val SHOPPED = mapOf(
        "de" to Triple(shape("""\b(?:eingekauft|einkaufen|gekauft|besorgt|supermarkt|einkauf)\b"""), shape("""\bliste\b"""), "Einkaufsliste"),
        "en" to Triple(shape("""\b(?:shopping|bought|supermarket|groceries|grocery)\b"""), shape("""(?<!shopping )\blist\b"""), "shopping list"),
        "pl" to Triple(shape("""(?:kupił|zakup|sklep)"""), shape("""\blistę(?!\p{L}|\s+zakup)"""), "listę zakupów"),
        "cs" to Triple(shape("""(?:nakoup|koupil|nákup|obchod)"""), shape("""(?<!nákupní )\bseznam\b"""), "nákupní seznam")
    )

    /** The plainest ways to say in [language] that [thing] is needed, the last with something everybody buys. */
    fun needed(thing: String, language: String): List<String> = PLAIN[language]?.let { (plain, known) -> listOf("$plain $thing", "$plain $known") }.orEmpty()

    private val PLAIN = mapOf(
        "de" to ("Wir brauchen" to "Milch"), "en" to ("We need" to "milk"), "pl" to ("Potrzebujemy" to "mleko"), "cs" to ("Potřebujeme" to "mléko")
    )

    private val NEVER_BOUGHT = setOf(
        AssistantKinds.Kind.OCCASION, AssistantKinds.Kind.VISIT, AssistantKinds.Kind.RELATIVE, AssistantKinds.Kind.PLACE, AssistantKinds.Kind.ELSEWHERE,
        AssistantKinds.Kind.SPORT, AssistantKinds.Kind.SERVICE, AssistantKinds.Kind.LANGUAGE, AssistantKinds.Kind.MONEY
    )

    /** What runs out as well and is on nobody's list. */
    private val NOT_BOUGHT = ("akku handy konto bildschirm display tank liste einkaufsliste kalender postfach raum zimmer kopf haus zeit geld hilfe rat " +
        "pause taxi plan idee ideen loesung ruhe luft lust battery phone account screen list inbox calendar room house office time money help advice break rest holiday vacation " +
        "idea ideas solution energy jemand jemanden someone somebody kogos nekoho bateria telefon lista czas pieniadze pomoc pomocy przerwa przerwy mobil ucet seznam cas penize pauza pauzu")
        .split(' ').toSet()

    /** More words than this are a story: "Wir brauchen jemanden, der sich darum kümmert". */
    private const val MOST = 4

    private const val MOST_THINGS = 12

    private val TOO = Regex("""\s+(?:too|as well)$""", RegexOption.IGNORE_CASE)
    private val WRITE_IT = Regex(
        """,?\s+(?:(?:bitte\s+)?(?:schreib['’]?s?|schreib es|schreib das|notier['’]?s?|notier es)(?:\s+(?:mal|bitte))?\s+auf|(?:please\s+)?(?:write|note|jot) (?:it|that) down|""" +
            """(?:dopisz|zapisz|wpisz|dodaj)(?:\s+(?:go|ją|je|to|proszę))*|(?:připiš|zapiš|přidej|napiš)(?:\s+(?:ho|ji|je|to|prosím))*)$""", RegexOption.IGNORE_CASE
    )
    private val BETWEEN = Regex("""\s*,\s*(?:(?:und|and|i|a|oraz)\s+)?|\s+(?:und|and|i|a|oraz)\s+""", RegexOption.IGNORE_CASE)

    /** What goes on behind a comma and is no other thing: "..., bitte denk dran", "..., because we're baking". */
    private val GOING_ON = ("ich du er wir ihr man kannst kann koenntest bitte denk dran daran weil dass wenn also sonst fuer heute morgen please can could you we i they because so " +
        "for if when bo ze zeby prosze mozesz jesli protoze ze aby prosim muzes jestli").split(' ').toSet()
    private fun shape(pattern: String) = Regex(pattern, RegexOption.IGNORE_CASE)
    private const val START = """^(?:(?:oh|ach|ach je|mist|so|also|hey|hallo|du|shoot|damn|hm)[,!]?\s+)?"""
    private const val MORE = """(?:(?:noch|mal|wieder|dringend|unbedingt|bald|auch|neue[nrs]?|mehr|ein|eine|einen|ein paar|""" +
        """some|more|new|another|a|an|a few|jeszcze|nowe|nowy|nową|ještě|nový|nové|novou|zase|znowu)\s+)*"""
    private const val FEW = """(?:(?:fast|bald|schon|jetzt|gleich|beinahe|auch|nun|nearly|almost|just|also|all|completely|już|prawie|už|skoro)\s+)*"""

    private const val PASSING = """(?:(?:mir|bitte|mal|noch|auch|doch|mi|jeszcze|proszę|ještě|prosím|taky)\s+)*"""
    private val LISTED = mapOf(
        "de" to shape(START + """(?:bitte\s+)?(?:setze?|schreibe?|packe?|tue?|nimm|mache?|notiere?|trage?)\s+$PASSING(\S.*?)\s+$PASSING(?:mit\s+)?(?:auf die liste|drauf)(?:\s+(?:bitte|ein))?$"""),
        "pl" to shape(START + """(?:proszę\s+)?(?:dopisz|wpisz|zapisz|dodaj|wrzuć|napisz)\s+$PASSING(\S.*?)\s+(?:do listy|na listę)(?:\s+proszę)?$"""),
        "cs" to shape(START + """(?:prosím\s+)?(?:dej|napiš|připiš|přidej|zapiš|hoď)\s+$PASSING(\S.*?)\s+(?:na seznam|do seznamu)(?:\s+prosím)?$""")
    )

    private val LISTED_IN_ENGLISH = shape(START + """(?:please\s+)?(?:add|put|write|note|stick|pop)\s+(\S.*?)\s+(?:to|on|onto)\s+(?:my|the|our)\s+list(?:\s+please)?$""")

    /** The verbs that are no nouns as well: "order pads" and "iron tablets" may be bought. */
    private val DOING_IN_ENGLISH = Regex(
        """^(?:to\s+)?(?:buy|get(?! well)|pick up|call|ring|pay|clean|fix|repair|send|return|ask|cancel|renew|finish|bring|visit|feed|mow|sell|replace|collect|drop off|go to|take)\s+\S""",
        RegexOption.IGNORE_CASE
    )

    /** A verb among what goes on the list: "Keller aufräumen", "umyć okna", "zaplatit účet". */
    private val DOING = mapOf(
        "de" to listOf(Regex("""(?:^|\s)\p{Ll}+(?:en|ern|eln)$""")), "pl" to listOf(Regex("""\p{Ll}(?:ć|c)\s""", RegexOption.IGNORE_CASE)),
        "cs" to listOf(Regex("""\p{Ll}[aeěiíyý]t\s""", RegexOption.IGNORE_CASE))
    )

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
        shape(START + """(?:docház(?:í|ejí)|došl[aoiy]?|došel|chybí)\s+(?:nám\s+|mi\s+)?$FEW(\S.*)$"""),
        shape(START + """(\S.*?)\s+(?:nam\s+|mi\s+)?(?:się\s+)?(?:nam\s+|mi\s+)?$FEW(?:skończył[aoy]?|skończyły|wyszedł|wyszł[aoy]|kończy|kończą)(?:\s+się)?$"""),
        shape(START + """(\S.*?)\s+(?:nám|mi)\s+(?:už\s+|asi\s+)?(?:došel|došl[aoiy]|docház(?:í|ejí))$""")
    )
}
