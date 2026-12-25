package com.nmd.assistantkit.core

/**
 * An order without what somebody puts around it to be polite: "Wärst du so nett und schreibst das auf" is "schreib
 * das auf", "do me a favour and wake me at six" is "wake me at six".
 *
 * None of the words of such a frame is for anything in an app, so each of them is a reason to think that the sentence
 * is not for it either - and behind an order they would end up in the note. The lighter ones, "kannst du" and "could
 * you", stay where they are: they leave the verb at the end, and [AssistantAims] knows them.
 */
internal object AssistantPoliteness {

    /** [query] as the plain order it is - or as it stands, where nothing is put around it. */
    fun without(query: String, language: String): String {
        val (before, behind) = FRAMES[language] ?: return query
        val order = before.find(query)?.let { frame -> query.substring(frame.range.last + 1).let { if (AND_YOU.containsMatchIn(frame.value)) ordered(it) else it } }
            ?.takeIf { it.isNotBlank() } ?: query
        // "Schreib Anna, bring Brot mit, wenn du so lieb wärst": that is said to her.
        if (AssistantEngine.tokenize(order).any(AssistantContents::isSaidToSomebody)) return order
        return behind.find(order)?.takeIf { it.range.first > 0 }?.let { order.substring(0, it.range.first) } ?: order
    }

    /**
     * "**Schreibst** das auf" the way it is said without the frame: "Schreib das auf". So it is said behind an "und"
     * alone, and never with a capital: "Tu mir den Gefallen, Ernst anrufen" is about somebody called Ernst.
     */
    private fun ordered(said: String): String {
        val verb = said.substringBefore(' ')
        val plain = when {
            verb.firstOrNull()?.isLowerCase() != true || verb.lowercase() in STAYING -> verb
            else -> AS_ORDER[verb.lowercase()] ?: if (verb.length > SHORTEST && verb.endsWith("st")) verb.dropLast(2) else verb
        }
        return plain + said.substring(verb.length)
    }

    private fun shape(pattern: String) = Regex(pattern, RegexOption.IGNORE_CASE)

    private val AND_YOU = shape("\\sund\\s")

    private const val START = """^\s*(?:(?:hey|hallo|hi|hello|ach|oh|so|also|du|ok|okay|please|bitte|proszę|prosím)[,!.]?\s+)*"""
    private const val LIGHT = """(?:\s+(?:bitte|mal|doch|vielleicht|eben|kurz|wohl|jetzt|noch|auch))*"""
    private const val YOU = """(?:(?:would|could|can|will)\s+you\s+(?:please\s+)?)?"""

    /** What parts the order from what stands behind it. It begins where the blanks do: from each of a page of them, a search would never end. */
    private const val BLANK = """(?<!\s)(?:\s*,)?\s+"""

    /** What stands before the order, and what behind it. */
    private val FRAMES = mapOf(
        "de" to (shape(
            START + "(?:(?:(?:w(?:ä|ae)re?st|bist)\\s+du|w(?:ä|ae)ren\\s+sie|seien\\s+sie|sei)$LIGHT\\s+so\\s+(?:nett|lieb|gut|freundlich)(?:\\s*,)?\\s+und$LIGHT\\s+" +
                "|(?:(?:tust|würdest|wuerdest|könntest|koenntest|kannst)\\s+du|tue?)\\s+mir$LIGHT\\s+(?:den|einen|'?nen)\\s+(?:(?:kleinen|großen|grossen|riesigen)\\s+)?gefallen(?:\\s+tun)?(?:(?:\\s*,)?\\s+und$LIGHT\\s+|\\s*[,:.!?]\\s*)" +
                "|h(?:ä|ae)ttest\\s+du$LIGHT\\s+die\\s+(?:g(?:ü|ue)te|freundlichkeit)(?:\\s*,)?\\s+und$LIGHT\\s+)"
        ) to shape(
            """$BLANK(?:wenn\s+du(?:\s+bitte)?\s+so\s+(?:nett|lieb|gut|freundlich)\s+(?:w(?:ä|ae)re?st|bist)|sei(?:\s+bitte)?\s+so\s+(?:nett|lieb|gut)|wenn\s?(?:'?s|\s+es)\s+dir\s+(?:nichts|keine\s+umst(?:ä|ae)nde)\s+(?:aus)?macht)\s*[.!?]*$"""
        )),
        "en" to (shape(
            START + "(?:${YOU}be\\s+(?:so|very)\\s+(?:kind|good|nice|sweet)(?:\\s*,)?\\s+(?:and|as\\s+to)\\s+(?:please\\s+)?" +
                "|${YOU}be\\s+(?:kind|good|nice)\\s+enough\\s+to\\s+" +
                "|${YOU}be\\s+an?\\s+(?:dear|darling|love|sweetheart|star|angel|pal|mate|sport|gem)\\s+and\\s+" +
                "|${YOU}do\\s+me\\s+a\\s+(?:(?:big|huge|quick|small|little)\\s+)?favou?r(?:(?:\\s*,)?\\s+and\\s+|\\s*[,:.!?]\\s*)(?:please\\s+)?)"
        ) to shape(
            """$BLANK(?:if\s+you(?:\s*['’]?d|\s+would)\s+be\s+so\s+(?:kind|good)|if\s+you\s+(?:don|wouldn)['’]?t\s+mind|if\s+it['’]?s\s+not\s+too\s+much\s+(?:trouble|bother|to\s+ask))\s*[.!?]*$"""
        )),
        // "Byłbyś tak miły i zapisał": there the order has the form of something done, and is left alone.
        "pl" to (shape(
            START + "(?:b(?:ą|a)d(?:ź|z)\\s+(?:tak|na\\s+tyle)\\s+(?:miły|miła|mily|mila|dobry|dobra|uprzejmy|uprzejma)(?:\\s*,)?\\s+i\\s+" +
                "|(?:zr(?:ó|o)b|zrobisz)\\s+mi\\s+(?:(?:proszę|małą|wielką|tę)\\s+)*(?:przysług(?:ę|e)|przysluge)(?:(?:\\s*,)?\\s+i\\s+|\\s*[,:.!?]\\s*))"
        ) to shape("""$BLANK(?:je(?:ś|s)li\s+(?:to\s+)?(?:nie\s+(?:problem|kłopot|sprawi\s+(?:ci\s+)?(?:problemu|kłopotu))|łaska)|z\s+łaski\s+swojej)\s*[.!?]*$""")),
        "cs" to (shape(
            START + "(?:bu(?:ď|d)(?:te)?\\s+(?:prosím\\s+)?(?:tak\\s+(?:hodný|hodná|hodny|hodna|hodní|laskav|laskavý|laskavá|milý|milá)|od\\s+té\\s+dobroty)(?:\\s*,)?\\s+a\\s+" +
                "|ud(?:ě|e)l(?:ej|áš|as)\\s+mi\\s+(?:(?:prosím|malou|velkou|tu)\\s+)*laskavost(?:(?:\\s*,)?\\s+a\\s+|\\s*[,:.!?]\\s*))"
        ) to shape("""$BLANK(?:jestli\s+(?:(?:ti\s+)?to\s+(?:není|neni|nevadí|nevadi)(?:\s+problém)?|tě\s+to\s+neobtěžuje)|když\s+budeš\s+tak\s+(?:hodný|hodná|laskav|laskavý|laskavá))\s*[.!?]*$"""))
    )

    /** The verbs whose order is another word than what "du" does without its ending. */
    private val AS_ORDER = mapOf(
        "liest" to "lies", "trägst" to "trag", "traegst" to "trag", "lässt" to "lass", "laesst" to "lass", "fährst" to "fahr", "hältst" to "halt",
        "schlägst" to "schlag", "setzt" to "setz", "schließt" to "schließ", "vergisst" to "vergiss", "löscht" to "lösch"
    )

    /** "Und **würdest** mich wecken" leaves the verb at the end. */
    private val STAYING = setOf("würdest", "wuerdest", "könntest", "koenntest", "kannst", "möchtest")
    private const val SHORTEST = 4
}
