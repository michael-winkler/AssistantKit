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

    /** Whether [query] says of an event that it will not take place - or not with whoever says so. */
    fun isNoMore(query: String, language: String, today: LocalDate): Boolean = AssistantEngine.tokenize(query).let { isNoMore(it, query, language, today) || isWithoutMe(it) }

    /**
     * The plainest way to say what [query] calls off, where what that is was never heard before: "Cancel the
     * haircut on Friday" - with a day it is an appointment - and "Cancel Spotify", whose name says that it is
     * something one pays for. `null` for everything else: "Cancel the order".
     */
    fun calledOff(query: String, language: String, today: LocalDate): String? {
        val (shape, appointment, subscription) = CALLED_OFF[language] ?: return null
        val thing = shape.find(query.trim().trimEnd('.', '!'))?.groups?.get(1)?.value ?: return null
        val dates = AssistantPeriods.words(thing, today)
        val words = AssistantEngine.tokenize(thing)
        return when {
            words.size > MOST -> null
            dates.isNotEmpty() -> "$appointment " + thing.split(' ').filter { AssistantEngine.normalize(it).trim() in dates }.joinToString(" ")
            words.size <= MOST_OF_A_NAME && words.none { it in DETERMINED || it.any(Char::isDigit) } -> subscription
            else -> null
        }
    }

    private const val MOST = 6
    private const val MOST_OF_A_NAME = 2
    private val DETERMINED = words(
        "the a an my our your this that these those it them all everything der die das den dem ein eine einen mein meine meinen alle alles es sie ihn " +
            "ten ta te to go ja je moj moja moje wszystko wszystkie ty muj ma vse vsechno ho ji next last"
    )
    private val CALLED_OFF = mapOf(
        "de" to Triple(Regex("""^(?:bitte\s+)?(?:sage?(?=.*\sab$)|storniere?|cancele?)\s+(?:mal\s+|bitte\s+)?(\S.*?)(?:\s+bitte)?(?:\s+ab)?$""", RegexOption.IGNORE_CASE), "Termin absagen", "Kündige das Abo"),
        "en" to Triple(Regex("""^(?:please\s+)?(?:cancel|call off)\s+(\S.*?)(?:\s+please)?$""", RegexOption.IGNORE_CASE), "Cancel the appointment", "Cancel the subscription"),
        "pl" to Triple(Regex("""^(?:proszę\s+)?(?:odwołaj|anuluj)\s+(\S.*?)(?:\s+proszę)?$""", RegexOption.IGNORE_CASE), "Odwołaj wizytę", "Anuluj subskrypcję"),
        "cs" to Triple(Regex("""^(?:prosím\s+)?(?:zruš|odvolej)\s+(\S.*?)(?:\s+prosím)?$""", RegexOption.IGNORE_CASE), "Zruš schůzku", "Zruš předplatné")
    )

    /** "**Nimm** das wieder **runter**", "**take** the mustard **off**": the one thing just put on a list, and not all of it. */
    fun takesOff(query: String): Boolean = AssistantEngine.tokenize(query).let { words -> words.any { it in TAKING_OFF } && words.any { it in OFF_THE_LIST } }
    private val TAKING_OFF = words("nimm nehm nehmt take zdejmij sciagnij sundej sundat")
    private val OFF_THE_LIST = words("runter herunter raus heraus off out z ze")

    fun isMeant(query: String, index: AssistantIndex, today: LocalDate): Boolean {
        val words = AssistantEngine.tokenize(query)
        val meaning = AssistantSemantics.read(query, index, today)
        // "I don't need the calendar, show me my notes" says itself what is wanted instead.
        if (AssistantEngine.asksQuestion(query, index.language) || meaning.asksYesNo ||
            AssistantSemanticCategory.SHOW in meaning || AssistantSemanticCategory.OPEN in meaning
        ) return false
        // "I still need the timer, don't stop it", "Ich kann nicht absagen".
        if (AssistantAims.isToStay(query, index.language)) return false

        // "Cancel" is a word of refusal as well, and here it is the order itself.
        val isRefused = words.any { AssistantSemantics.isNegation(it, index) && !isOrder(it, index) }
        // "Text Jonas that training is cancelled" tells somebody about it.
        if (isNoMore(words, query, index.language, today)) return !keeps(words, index) && words.none(AssistantContents::isSaidToSomebody) && !AssistantSayings.isSentTo(query, index.language)
        // "I can't make it to the dentist, take it out", "Nie idę jutro do fryzjera, wykreśl to".
        if (isWithoutMe(words) && AssistantAims.of(query, index.language) == AssistantAim.TAKE) return !keeps(words, index)
        // "I never watch Netflix anymore, **get rid of it**": the order may stand behind the reason.
        val orders = orderAt(query, index) ?: query.lastIndexOf(',').takeIf { it > 0 }
            ?.let { comma -> orderAt(query.substring(comma + 1), index)?.plus(AssistantEngine.tokenize(query.substring(0, comma)).size) }
        if (orders == null) return isRefused && (isUnneeded(query, index) || isNone(words, query, today)) && !keeps(words, index)
        // "Erinnere mich daran, den Termin abzusagen" keeps a thing, and "Lösch die Notiz nicht"
        // is the opposite of an order - "Ich will keine mehr, lösch sie alle" is one.
        if (keeps(words.take(orders), index) || words.take(2) in DUTIES) return false
        return !isRefused || words.drop(orders).none { AssistantSemantics.isNegation(it, index) && !isOrder(it, index) } &&
            query.substringAfterLast(',', "").let { last -> AssistantEngine.tokenize(last).any { isOrder(it, index) } || orderAt(last, index) != null }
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
        val at = words.indexOfFirst { it !in index.stopWords }
        // "That **note** can go" orders nothing to be noted.
        val front = words.getOrNull(at)?.takeIf { AssistantContents.isVerbOfKeeping(it) && !AssistantAims.isNoun(words.getOrNull(at - 1), index.language) }
        return AssistantContents.keeps(words.filterNot { AssistantEngine.isPlace(it, index) && it != front })
    }

    private fun isOrder(word: String, index: AssistantIndex): Boolean =
        AssistantVocabulary.groups(index.language)[AssistantWordGroup.CANCEL].orEmpty()
            .any { AssistantEngine.isFormOf(AssistantEngine.normalize(it), word) }

    /** The "no" belongs to the needing: in "I need the timer, I'm not done" it does not. */
    private fun isUnneeded(query: String, index: AssistantIndex): Boolean = query.split(',', ';', '.', '!').map(AssistantEngine::tokenize).any { words ->
        words.any { AssistantSemantics.isNegation(it, index) || it in NOT_NEEDING } && words.none { isOrder(it, index) } &&
            (words.any { it in NEEDING } || words.any { it in WANTING } && words.any { it in ANY_MORE })
    }

    /** "**No** alarm tomorrow please", "Morgen **kein** Wecker": said of a day, or asked for. */
    private fun isNone(words: List<String>, query: String, today: LocalDate): Boolean {
        val dates = AssistantPeriods.words(query, today)
        val rest = words.filter { it !in dates && it !in ASKING && it !in BEFORE_DAYS }
        return rest.size == 2 && rest.first() in NONE && (dates.isNotEmpty() || words.any { it in ASKING })
    }

    private fun isNoMore(words: List<String>, query: String, language: String, today: LocalDate): Boolean =
        whatIsOff(words, query, today)?.let { !isSomebody(it, language) } == true

    /** "**Anna** is off tomorrow", "**I** can go on Friday": that is somebody, and no appointment. */
    fun isSomebodyOff(query: String, language: String, today: LocalDate): Boolean =
        whatIsOff(AssistantEngine.tokenize(query), query, today)?.let { isSomebody(it, language) } == true

    private fun isSomebody(word: String, language: String): Boolean =
        word in PERSONS || AssistantNames.isName(word) || AssistantKinds.of(word, language) == AssistantKinds.Kind.RELATIVE

    /** The last word of what is said to be off, or to be free to go: "meeting", "anna". `null` where nothing is. */
    private fun whatIsOff(words: List<String>, query: String, today: LocalDate): String? {
        val said = " ${words.joinToString(" ")} "
        fun before(phrase: String) = AssistantEngine.tokenize(said.substringBefore(phrase)).lastOrNull().orEmpty()
        OFF.firstOrNull { " $it " in said }?.let { return before(" $it ") }
        // "Swimming **is off** this week": the day may stand behind it.
        val dates = AssistantPeriods.words(query, today)
        return listOf(words, words.dropLastWhile { it in dates || it in BEFORE_DAYS || it in SPANS }).map { " ${it.joinToString(" ")} " }
            .firstNotNullOfOrNull { short -> OFF_AT_THE_END.firstOrNull { short.endsWith(" $it ") }?.let { before(" $it ") } }
    }

    private val PERSONS = words("i you he she we ich du er wir ihr ja ty on ona my")

    private val SPANS = words("this week today tomorrow tonight then dieses diese woche heute morgen dann w tym tygodniu tento tyden")

    /** "I **can't make it to** the dentist", "**Nie idę** jutro do fryzjera". */
    private fun isWithoutMe(words: List<String>): Boolean = " ${words.joinToString(" ")} ".let { said -> WITHOUT_ME.any { " $it " in said } }

    private val WITHOUT_ME = listOf(
        "cant make it", "can t make it", "cannot make it", "wont make it", "won t make it", "not going to", "schaffe es nicht", "schaff es nicht", "schaffe ich nicht",
        "gehe nicht", "geh nicht", "gehe doch nicht", "geh doch nicht", "kann nicht", "nie ide", "nie pojde", "nie dam rady", "nie moge isc", "nejdu", "nepujdu", "nestiham"
    )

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
    private val NONE = words("no kein keine keinen zadnego zadnych zadny zadne bez")
    private val ASKING = words("please bitte prosze prosim mehr anymore")
    private val BEFORE_DAYS = words("fuer am for on na w v ve")
    private val NEEDING = words("brauche brauch brauchen brauchst benoetige need potrzebuje potrzebujemy nepotrebuju nepotrebuji potrebuju potrebuji")
    private val WANTING = words("will moechte want chce chci nechci")
    private val NOT_NEEDING = words("nepotrebuju nepotrebuji nechci")
    private val ANY_MORE = words("mehr anymore more longer juz wiecej uz")

    /** What is said of an event that will not take place ... */
    private val OFF = listOf(
        "faellt aus", "faellt flach", "faellt weg", "faellt ins wasser", "findet nicht statt", "ist geplatzt", "ist hinfaellig", "kommt nicht zustande",
        "fell through", "has fallen through", "ist abgesagt", "wurde abgesagt", "ist gestrichen",
        "is cancelled", "is canceled", "was cancelled", "was canceled", "is called off", "is not happening", "isn t happening",
        "won t happen", "has been cancelled", "has been canceled", "ist ausgefallen", "wird nichts", "nie odbedzie", "jest odwolane", "zostalo odwolane", "odwolane", "se rusi", "rusi se", "je zrusena",
        "je zruseny", "se nekona", "nekona se"
    )

    /** ... and what only means that where nothing follows: "is off", but not "is off to a start". */
    private val OFF_AT_THE_END = listOf("kann weg", "koennen weg", "can go", "moze zniknac", "muze pryc", "is off", "odpada", "odpadl", "odpadla", "nie ma")

    /** What stands in front of a verb that is wished for: "I want **to** delete". */
    private val WISHING = words("to chce chci prosze prosim und and i a")

    /** What an order may begin with: "Und jetzt lösch sie". */
    private val NOW = words("jetzt dann now then teraz potem ted pak")

    /** "I have to cancel the dentist" is something to do. */
    private val DUTIES = setOf(
        listOf("ich", "muss"), listOf("i", "have"), listOf("i", "must"), listOf("i", "need"), listOf("i", "should")
    )
}
