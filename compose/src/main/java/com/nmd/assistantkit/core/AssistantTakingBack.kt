package com.nmd.assistantkit.core

import java.time.LocalDate

/**
 * Whether a sentence wants something gone.
 *
 * **Three ways to say it**, and only the first has a verb the vocabulary knows:
 *
 * - an **order**: "Lösch die Notiz", "Get rid of my reminders", "Wirf die letzte Notiz weg";
 * - a thing that is **not needed**: "Morgen brauche ich keinen Wecker";
 * - an **event that will not be**: "Der Termin am Donnerstag fällt aus", "Thursday's meeting is off".
 *
 * It says nothing about what is to go, and nothing is taken away by it: the engine finds the action
 * and the conversation asks before it runs.
 */
internal object AssistantTakingBack {

    /** Whether [query] says of an event that it will not take place. */
    fun isNoMore(query: String): Boolean = isNoMore(AssistantEngine.tokenize(query))

    fun isMeant(query: String, index: AssistantIndex, today: LocalDate): Boolean {
        val words = AssistantEngine.tokenize(query)
        val meaning = AssistantSemantics.read(query, index, today)
        // "I don't need the calendar, show me my notes" says itself what is wanted instead.
        if (AssistantEngine.asksQuestion(query, index.language) || meaning.asksYesNo ||
            AssistantSemanticCategory.SHOW in meaning || AssistantSemanticCategory.OPEN in meaning
        ) return false

        // "Cancel" is a word of refusal as well, and here it is the order itself.
        val isRefused = words.any { AssistantSemantics.isNegation(it, index) && !isOrder(it, index) }
        // "Text Jonas that training is cancelled" tells somebody about it.
        if (isNoMore(words)) return !keeps(words, index) && words.none(AssistantContents::isSaidToSomebody)
        val orders = orderAt(query, index)
        if (orders == null) return isRefused && isUnneeded(words, index) && !keeps(words, index)
        // "Erinnere mich daran, den Termin abzusagen" keeps a thing, and "Lösch die Notiz nicht"
        // is the opposite of an order - "Ich will keine mehr, lösch sie alle" is one.
        if (keeps(words.take(orders), index) || words.take(2) in DUTIES) return false
        return !isRefused || words.drop(orders).none { AssistantSemantics.isNegation(it, index) && !isOrder(it, index) } &&
            query.substringAfterLast(',', "").let(AssistantEngine::tokenize).any { isOrder(it, index) }
    }

    /**
     * Where the verb stands that takes something away.
     *
     * At the front, as an order does - "Task: cancel the subscription" is a task. Only German also
     * says it behind the thing, and then in the infinitive: "Termin am Montag absagen".
     */
    private fun orderAt(query: String, index: AssistantIndex): Int? {
        val words = AssistantEngine.tokenize(query)
        val phrases = AssistantVocabulary.groups(index.language)[AssistantWordGroup.CANCEL].orEmpty().map(AssistantEngine::tokenize)
        fun begins(at: Int) = isOrder(words[at], index) || phrases.any { it.isNotEmpty() && words.drop(at).take(it.size) == it }
        val first = words.indices.firstOrNull { (words[it] !in index.stopWords && words[it] !in NOW) || begins(it) } ?: return null
        if (begins(first)) return first
        // "Streich Milch kaufen durch" is done, not gone.
        if (words[first] in AT_THE_START[index.language].orEmpty() && words.last() != "durch") return first
        if (words[first] in TAKING && words.last() in AWAY) return first
        if (words[first] == "take" && " ${words.joinToString(" ")} ".let { said -> OFF_FROM.any { " $it " in said } }) return first
        val verb = words.indexOfFirst { isOrder(it, index) }
        val before = AssistantEngine.tokenize(query.substringBefore(':', "")).size
        return verb.takeIf {
            it > 0 && (before == 0 || it < before) && (words[it].endsWith("en") || ',' in query || words[it - 1] in WISHING)
        }
    }

    /**
     * "Ich will keine Erinnerungen mehr" and "I don't need the note anymore" have the name of a list
     * in them, not an order to remember - where the "note" of "Note it down" stands in front.
     */
    private fun keeps(words: List<String>, index: AssistantIndex): Boolean {
        val front = words.firstOrNull { it !in index.stopWords }?.takeIf(AssistantContents::isVerbOfKeeping)
        return AssistantContents.keeps(words.filterNot { AssistantEngine.isPlace(it, index) && it != front })
    }

    private fun isOrder(word: String, index: AssistantIndex): Boolean =
        AssistantVocabulary.groups(index.language)[AssistantWordGroup.CANCEL].orEmpty()
            .any { AssistantEngine.isFormOf(AssistantEngine.normalize(it), word) }

    private fun isUnneeded(words: List<String>, index: AssistantIndex): Boolean =
        words.none { isOrder(it, index) } && (words.any { it in NEEDING } || words.any { it in WANTING } && words.any { it in ANY_MORE })

    private fun isNoMore(words: List<String>): Boolean {
        val said = " ${words.joinToString(" ")} "
        return OFF.any { " $it " in said } || OFF_AT_THE_END.any { said.endsWith(" $it ") }
    }

    private fun words(list: String): Set<String> = list.split(' ').toSet()

    /**
     * Verbs that take something away where a sentence begins with them - and may be something to do
     * anywhere else: "Remind me to **drop** the kids at school", "den Zaun **streichen**".
     */
    private val AT_THE_START = mapOf(
        "de" to words("streich streiche verwirf"),
        "en" to words("drop bin ditch kill trash scrap toss dump"),
        "pl" to words("pozbadz wyrzuc wywal skresl przerwij"),
        "cs" to words("zbav vyhod vycisti skrtni prerus")
    )

    /** "Wirf die letzte Notiz weg", "Nimm den Termin raus", "Sag das Treffen ab". */
    private val TAKING = words("wirf werf schmeiss nimm mach raeum tu sag sage blas")
    private val AWAY = words("weg raus runter fort ab leer")

    /** "Take bread **off the** list", "take it **out of my** calendar" - and not "take Friday off". */
    private val OFF_FROM = listOf("off the", "off my", "off our", "out of the", "out of my", "out of our", "it off", "that off", "them off")

    /** "Ich brauche keinen Wecker" - and "Ich will keinen Wecker **mehr**": without it, none was there. */
    private val NEEDING = words("brauche brauch brauchen benoetige need potrzebuje potrzebujemy nepotrebuju nepotrebuji potrebuju potrebuji")
    private val WANTING = words("will moechte want chce chci nechci")
    private val ANY_MORE = words("mehr anymore more longer juz wiecej uz")

    /** What is said of an event that will not take place ... */
    private val OFF = listOf(
        "faellt aus", "faellt flach", "faellt weg", "findet nicht statt", "ist abgesagt", "wurde abgesagt", "ist gestrichen",
        "is cancelled", "is canceled", "was cancelled", "was canceled", "is called off", "is not happening", "isn t happening",
        "won t happen", "nie odbedzie", "jest odwolane", "zostalo odwolane", "odwolane", "se rusi", "rusi se", "je zrusena",
        "je zruseny", "se nekona", "nekona se"
    )

    /** ... and what only means that where nothing follows: "is off", but not "is off to a start". */
    private val OFF_AT_THE_END = listOf("is off", "odpada", "odpadl", "odpadla", "nie ma")

    /** What stands in front of a verb that is wished for: "I want **to** delete". */
    private val WISHING = words("to chce chci prosze prosim und and i a")

    /** What an order may begin with: "Und jetzt lösch sie". */
    private val NOW = words("jetzt dann now then teraz potem ted pak")

    /** "I have to cancel the dentist" is something to do. */
    private val DUTIES = setOf(
        listOf("ich", "muss"), listOf("i", "have"), listOf("i", "must"), listOf("i", "need"), listOf("i", "should")
    )
}
