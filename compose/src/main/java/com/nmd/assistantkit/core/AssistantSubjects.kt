package com.nmd.assistantkit.core

import java.time.LocalDate

/**
 * Which part of the app a sentence names: the alarms, the messages, the shopping list.
 *
 * A host calls its screens by name, and those names are the subjects people speak about. "Do I have any
 * alarms for Saturday" is built like a question for the appointments, and a network that has mostly heard
 * the appointments asked about that way takes it for one. But it says "alarms", and that is what it is
 * about. Two words that mean the same name the same thing (see [AssistantConcepts]). An action with a
 * word all of its own is named by that: "steps", "dark mode".
 *
 * What a person wants kept or sent names nothing: "remind me of the appointment" is about a reminder. Nor
 * does what a thing is about: "my notes about the appointment" are notes. And a question for what is on
 * names the calendar without saying so (see [AssistantAgenda]).
 */
internal class AssistantSubjects(skills: List<AssistantSkillEntry>, private val ignored: Set<String>, private val language: String) {

    /** @property of the part of the app, or the id of the one action called that. */
    private class Name(val words: List<String>, val of: Any) {
        val isWord: Boolean get() = words.size == 1
    }

    private val names: List<Name>

    /** What finds a thing written down, where the app has it: the search, or the notes. */
    private val finder: Any?

    /** The part each action with a word of its own belongs to. */
    private val parts: Map<Any, Any> = skills.associate { it.skill.id to partOf(it.skill) }

    /** The part that holds what takes place, where there is one. */
    val calendar: Any?

    /** The part that deals with a kind of thing: the shopping with what one buys. */
    private val kinds: Map<AssistantKinds.Kind, Any>

    /** The same for what somebody tells: whoever has been swimming did what they mean to do every day. */
    private val told: Map<AssistantKinds.Kind, Any>

    /** The part with the things to do, where there is one. */
    val tasks: Any?

    /** The parts people speak of without calling them by their name - see [AssistantSayings]. */
    private val otherwise: Map<String, Any>

    init {
        val screens = skills.filter { it.skill.ability == AssistantAbility.OPEN && it.skill.within == null }
            .flatMap { entry -> entry.keywords.map { it.split(' ') }.filter(::isName).distinct().map { Name(it, partOf(entry.skill)) } }
        val words = screens.filter { it.isWord }.map { it.words.single() }
        val actions = skills.filter { it.skill.ability != AssistantAbility.OPEN }
            .flatMap { entry -> entry.keywords.filter { ' ' !in it && isName(listOf(it)) }.distinct().map { it to entry.skill.id } }
            .filter { (word, _) -> words.none { isSaidOf(it, word) } }
            .groupBy({ it.first }, { it.second }).filterValues { it.size == 1 }
            .map { (word, ids) -> Name(listOf(word), ids.single()) }
        val called = screens + actions
        calendar = called.partWith(CALENDAR)
        // "What did I write down about ...": what was written down is a note.
        val notes = called.partWith(NOTES)
        val searching = AssistantVocabulary.groups(language)[AssistantWordGroup.SEARCH].orEmpty().map { " $it " }
        val search = skills.filter { entry ->
            entry.skill.writes && parts[entry.skill.id] == notes && entry.keywords.any { keyword -> searching.any { it in " $keyword " } }
        }
        finder = if (notes == null) null else search.singleOrNull()?.skill?.id ?: notes
        names = called + if (finder == null) emptyList() else WRITTEN_DOWN[language].orEmpty().map { Name(it, finder) }
        kinds = OF_KIND.mapNotNull { (kind, words) -> called.partWith(words)?.let { kind to it } }.toMap()
        told = TOLD_OF_KIND.mapNotNull { (kind, words) -> called.partWith(words)?.let { kind to it } }.toMap()
        tasks = called.partWith(TASKS)
        otherwise = AssistantSayings.parts.mapNotNull { (part, words) -> called.partWith(words)?.let { part to it } }.toMap() +
            AssistantSayings.actions.mapNotNull { (action, words) -> doneBy(skills, words)?.let { action to it } }
    }

    /** The one part called one of [words] - before one that is only a kind of that: the "Wecker" and the "Kurzzeitwecker". */
    private fun List<Name>.partWith(words: List<String>): Any? = partWith(words, ::isSaid) ?: partWith(words, ::isSaidOf)

    private fun List<Name>.partWith(words: List<String>, isThat: (String, String) -> Boolean): Any? =
        filter { name -> name.words.any { said -> words.any { isThat(it, said) } } }.map { parts[it.of] ?: it.of }.distinct().singleOrNull()

    /** The one action called by a word that begins like one of [words]. */
    private fun doneBy(skills: List<AssistantSkillEntry>, words: List<String>): Any? = skills.filter { entry ->
        entry.skill.ability != AssistantAbility.OPEN && entry.keywords.any { keyword -> keyword.split(' ').any { said -> words.any(said::startsWith) } }
    }.map { it.skill.id }.distinct().singleOrNull()

    private fun isName(words: List<String>): Boolean = words.any { it.length >= SHORTEST && it !in ignored || words.size == 1 && it.length >= SHORTEST }

    /**
     * What a word names on its own, and what it is only the last half of: "list" says that it is about one
     * of the lists, "shopping list" says about which.
     */
    private class Called(val whole: Set<Any>, val half: Set<Any>, val isItself: Boolean)

    private val called = AssistantMemo<String, Called>(MOST_WORDS) { token ->
        // The "Einkaufsliste" is itself, before it is one of the lists.
        val itself = names.filter { it.isWord && isSaid(it.words.single(), token) }.ifEmpty { null }
        Called(
            // "What I noted" is no note to be made, though the verb is the same.
            whole = if (finder != null && listOf(token) in WRITTEN_DOWN[language].orEmpty()) setOf(finder) else
                (itself ?: names.filter { it.isWord && isKindOf(it.words.single(), token) }).map { it.of }.toSet(),
            isItself = itself != null,
            half = if (token in ignored) emptySet() else
                names.filter { name -> headOf(name.words).let { if (name.isWord) isHalf(it, token) else isSaidOf(it, token) } }.map { it.of }.toSet()
        )
    }

    /** The one part a word names with a slip in it, unless it is a word one knows. */
    private val misspelt = AssistantMemo<String, Set<Any>>(MOST_WORDS) { token ->
        if (token in ignored || AssistantKinds.of(token, language) != null || AssistantConcepts.conceptsOf(token).isNotEmpty()) emptySet()
        else names.filter { it.isWord && AssistantEngine.isTypo(it.words.single(), token) }.map { it.of }.toSet().takeIf { it.size == 1 }.orEmpty()
    }

    /** What [query] names, and how plainly: 1 by its name, less by half of it. */
    fun of(query: String, today: LocalDate): Map<Any, Float> {
        val said = withoutNotifying(withoutFetching(withoutAddresses(AssistantAims.heads(query, language))), query).let { it + listOfNotNull(separated(it)) }
        val about = said.indexOfFirst { it in ABOUT }
        // "Was hatte ich mir zum Umzug **notiert**": a German sentence ends with its verb.
        val named = if (about > 0) said.subList(0, about) + listOfNotNull(said.last().takeIf { language == "de" }) else said
        val meant = AssistantSayings.of(query, language, today).let { sayings ->
            // "Schreib Mama: Merk dir das mal": somebody is to get it, whatever it says.
            if (AssistantSayings.MESSAGE in sayings && AssistantSayings.isSentTo(query, language)) setOf(AssistantSayings.MESSAGE) else sayings
        }.mapNotNull(otherwise::get)
        // "Block out two to four **for budget planning**": what it is for says less than what is said to be done.
        val found = of(named).takeIf { found -> about > 0 && meant.isNotEmpty() || found.values.any { it == WHOLE } } ?: of(said)
        // "Did Tom **text** me" asks for what has come, though the app calls sending one by the same word.
        if (meant.isNotEmpty() && AssistantAims.of(query, language) == AssistantAim.LOOK) found.keys.filter { found[it] == WHOLE }
            .let { named -> if (named.isNotEmpty() && named.none { it in meant } && named.all { parts[it] in meant }) return meant.associateWith { WHOLE } }
        // "Schreib Mama: Warte nicht auf mich": somebody is to get it, whatever else one writes down.
        if (found.values.count { it == WHOLE } > 1) otherwise[AssistantSayings.MESSAGE]?.takeIf { found[it] == WHOLE && AssistantSayings.isSentTo(query, language) }
            ?.let { return mapOf(it to WHOLE) }
        if (found.values.any { it == WHOLE }) return placed(said, found, query) ?: found
        return if (meant.isNotEmpty()) found + meant.associateWith { WHOLE }
        else if (calendar != null && (AssistantAgenda.isMeant(query, language, today) || found.isEmpty() && isOfCalendar(query, today))) found + (calendar to WHOLE)
        else found
    }

    /**
     * Where something is put, or taken from, says more than what it is: "Add groceries **to my to do list**",
     * "Setz den Artikel **auf die Liste**", "Usuń zakupy **z mojego harmonogramu**".
     */
    private fun placed(said: List<String>, found: Map<Any, Float>, query: String): Map<Any, Float>? {
        val aim = AssistantAims.of(query, language)
        val ways = when (aim) { AssistantAim.MAKE -> TOWARDS; AssistantAim.TAKE -> OUT_OF; else -> return null }
        val behind = said.indices.reversed().filter { said[it] in ways }.map { said.drop(it + 1) }
        if (aim == AssistantAim.TAKE && calendar != null && behind.any { rest -> rest.any { AssistantAgenda.isPlan(it, language) } }) return mapOf(calendar to WHOLE)
        val there = behind.map(::of).firstOrNull { it.isNotEmpty() } ?: return null
        // "Send the list to Tom" puts nothing there, and "zur Liste" says less than "die Einkaufsliste".
        return there.takeIf { place -> if (place.values.any { it == WHOLE }) found.values.count { it == WHOLE } > 1 else place.values.all { it == HALF } && found.keys.none { found[it] == WHOLE && it in place } }
    }

    /** Whether [query] speaks of several of the parts by the half of their name they share: "Which **lists** are there". */
    fun ofSeveral(query: String, today: LocalDate): Set<Any> {
        val named = of(query, today)
        if (named.size < 2 || named.values.any { it == WHOLE }) return emptySet()
        val said = AssistantAims.heads(query, language)
        val isSeveral = said.any { token -> SEVERAL[language].orEmpty().any(token::endsWith) && called[token].half.size > 1 } &&
            // "Do mojej **listy**" is one of them.
            (language != "pl" || said.any { it in ALL_OF_THEM })
        return if (isSeveral) named.keys.map { parts[it] ?: it }.toSet() else emptySet()
    }

    private fun isOfCalendar(query: String, today: LocalDate): Boolean =
        AssistantAgenda.isEntered(query, language, today) || AssistantAgenda.isCleared(query, language, today)

    /**
     * "Set a **notification** for Monday": what is to come up by itself later is a reminder, though the
     * notifications one gets are messages - where the app has reminders.
     */
    private fun withoutNotifying(said: List<String>, query: String): List<String> =
        if (AssistantSayings.REMINDER !in otherwise || said.none { it in NOTIFYING } || AssistantAims.of(query, language) != AssistantAim.MAKE) said
        else said.filterNot { it in NOTIFYING }

    /** The parts that deal with something [query] speaks of: "Buy **quark**", "when is the **party**". */
    fun dealingWith(query: String): Set<Any> =
        if (kinds.isEmpty() || AssistantAims.addsDoing(query, language)) emptySet()
        else AssistantAims.heads(query, language).mapNotNull { word -> AssistantKinds.of(word, language)?.let(kinds::get) }.toSet()

    /** The one part [query] names, or else the one that deals with something it speaks of anywhere: "I don't want **Netflix** any more". */
    fun spokenOf(query: String, today: LocalDate): List<Any> =
        of(query, today).filterValues { it == WHOLE }.keys.map { parts[it] ?: it }.distinct()
            .ifEmpty { AssistantEngine.tokenize(query).mapNotNull { word -> AssistantKinds.of(word, language)?.let(kinds::get) }.distinct() }
            .takeIf { it.size == 1 }.orEmpty()

    /** [query] with the app's own word where one was misspelt: "Neue **notz** Wlan geht nicht". */
    fun spelled(query: String): String? {
        var isOther = false
        val words = query.split(' ').map { word ->
            val token = AssistantEngine.normalize(word).trim()
            val of = if (token.length < LEAST_HALF - 1 || called[token].whole.isNotEmpty()) null else misspelt[token].singleOrNull()
            val name = names.firstOrNull { it.isWord && it.of == of && AssistantEngine.isTypo(it.words.single(), token) }?.words?.single()
            if (name == null) word else name.also { isOther = true }
        }
        return words.joinToString(" ").takeIf { isOther }
    }

    /** The parts [query] speaks of in so many words, and with a person or a time in them: what else is said may be anything. */
    fun saidSo(query: String, today: LocalDate): Set<Any> = laterOf(query, today) + (otherwise[AssistantSayings.MESSAGE]?.takeIf {
        AssistantSayings.isSentTo(query, language) && of(query, today).filterValues { it == WHOLE }.keys == setOf(it)
    }?.let(::setOf).orEmpty())

    /**
     * The part that tells somebody something later, where [query] asks for that and names no other: "**Powiadom
     * mnie** o szóstej", "**Vergiss** den Zahnarzt **nicht**".
     */
    private fun laterOf(query: String, today: LocalDate): Set<Any> = otherwise[AssistantSayings.REMINDER]?.takeIf {
        (AssistantSayings.isToldLater(query, language, today) || AssistantAims.isNotForgotten(query, language)) && of(query, today).filterValues { it == WHOLE }.keys == setOf(it)
    }?.let(::setOf).orEmpty()

    /** What does one of [AssistantSayings.actions], where the app has that. */
    fun doing(action: String): Any? = otherwise[action]

    /** The parts that write down what [query] tells, where it tells something: "Heute war ich **joggen**". */
    fun writingDown(query: String): Set<Any> =
        if (told.isEmpty()) emptySet() else AssistantEngine.tokenize(query).mapNotNull { word -> AssistantKinds.of(word, language)?.let(told::get) }.toSet()

    /**
     * Whether [query] speaks of something other apps are for - the weather, a taxi, a song - and this one is
     * none of them: neither do its parts deal with such things, nor is the word a [isCommon] one in it.
     */
    fun speaksOfElsewhere(query: String, isCommon: (String) -> Boolean): Boolean =
        AssistantAims.heads(query, language).any { AssistantKinds.of(it, language) == AssistantKinds.Kind.ELSEWHERE && !isCommon(it) && called[it].whole.isEmpty() }

    /** "**Call me a** taxi", "Ruf mir einen Wagen": somebody is to be fetched, and nobody to be rung. */
    private fun withoutFetching(said: List<String>): List<String> = said.filterIndexed { at, _ -> !isFetching(said, at) }

    private fun isFetching(said: List<String>, at: Int): Boolean = said[at] in RINGING && said.getOrNull(at + 1) in FOR_ME &&
        said.getOrNull(at + 2)?.let { it in ANY || AssistantKinds.of(it, language) == AssistantKinds.Kind.ELSEWHERE } == true

    /** What rings somebody, where [query] has somebody or something fetched instead. */
    fun notRung(query: String): Set<Any> = AssistantEngine.tokenize(query).let { said ->
        said.indices.filter { isFetching(said, it) }.flatMap { called[said[it]].whole }.toSet()
    }

    /** [query] with "E-Mail-Adresse" in one word, where the app calls something that: a hyphen says nothing. */
    fun joined(query: String): String = if ('-' !in query) query else query.split(' ').joinToString(" ") { word ->
        val parts = word.split('-').map { AssistantEngine.normalize(it).trim() }.filter { it.isNotEmpty() }
        (0..parts.size - 2).map { parts.drop(it).joinToString("") }.firstOrNull { called[it].isItself } ?: word
    }

    /** "**Meld** mich mal **ab**" in one word, as the catalogue has it: a German verb is said in two halves. */
    private fun separated(said: List<String>): String? {
        if (language != "de") return null
        val verb = said.firstOrNull { it !in BEFORE_VERB } ?: return null
        val at = said.indices.lastOrNull { said[it] in HALVES } ?: return null
        return if (at > said.indexOf(verb) && said.drop(at + 1).all { it in BEHIND_VERB }) said[at] + verb else null
    }

    /** "Mum's **email address**" is no message: it stands with the people one knows. */
    private fun withoutAddresses(said: List<String>): List<String> {
        if (said.none(::isAddress)) return said
        return said.filterIndexed { at, word ->
            !(AssistantConcepts.related(word, MESSAGE) || word == MESSAGE) || !(said.getOrNull(at + 1)?.let(::isAddress) == true || said.getOrNull(at - 1)?.let(::isAddress) == true)
        }
    }

    private fun isAddress(word: String): Boolean = word == ADDRESS || word == "id" || AssistantConcepts.related(word, ADDRESS)

    private fun of(said: List<String>): Map<Any, Float> {
        // "To do list", "shopping list": all of it, and then "list" says nothing more.
        val long = names.filter { name -> !name.isWord && name.words.all { word -> said.any { isSaidOf(word, it) } } }
        val rest = said.filterIndexed { at, token ->
            token.length >= SHORTEST && long.none { name -> name.words.any { isSaidOf(it, token) } } &&
                // "Phone mum" is a call, "mute the phone" is none.
                (token !in ignored || !AssistantAims.isNoun(said.getOrNull(at - 1), language))
        }
        val whole = long.map { it.of } + rest.map { called[it].whole }.filter { it.size == 1 }.flatten()
        val found = HashMap<Any, Float>()
        if (whole.isNotEmpty()) whole.forEach { found[it] = WHOLE }
        else rest.forEach { token -> called[token].half.forEach { found[it] = HALF } }
        // "Show my taks": a slip, where no other word names anything.
        if (found.isEmpty()) rest.forEach { token -> misspelt[token].forEach { found[it] = HALF } }
        // "Anything unread" is about the messages as well, if less so.
        found.keys.toList().forEach { of -> parts[of]?.let { part -> if (part !in found) found[part] = HALF } }
        return found
    }

    /** "Budź mnie" speaks of no "budżet": a short word is only itself, give or take a letter. */
    private fun isSaid(name: String, token: String): Boolean = name == token || !isOtherThing(name, token) && (
        (minOf(name.length, token.length) >= LEAST_HALF || kotlin.math.abs(name.length - token.length) <= 1) && AssistantEngine.isSameWord(name, token) ||
        AssistantConcepts.related(name, token) || isSameNoun(name, token))

    /** "Reis" is eaten, and no short "Reise". */
    private fun isOtherThing(name: String, token: String): Boolean =
        AssistantKinds.of(token, language) == AssistantKinds.Kind.GOODS && AssistantKinds.of(name, language) != AssistantKinds.Kind.GOODS

    private fun isSaidOf(name: String, token: String): Boolean = isSaid(name, token) || isKindOf(name, token)

    /** "Friseurtermin" is one of the "Termine". */
    private fun isKindOf(name: String, token: String): Boolean = language == "de" && name.length >= LEAST_HALF &&
        (name.length - 1..name.length + 1).any { token.length >= it + SHORTEST && token.takeLast(it).let { end -> !isOtherThing(name, end) && AssistantEngine.isSameWord(name, end) } }

    /** "Lista", "na liście", "w notatce": a Slavic noun changes its end, and often the letter before it. */
    private fun isSameNoun(name: String, token: String): Boolean =
        (language == "pl" || language == "cs") && name.first() == token.firstOrNull() && stemsOf(name).any { it in stemsOf(token) }

    private fun stemsOf(word: String): List<String> {
        val ending = CASES.firstOrNull { word.endsWith(it) && word.length - it.length >= LEAST_STEM } ?: return listOf(word)
        val stem = word.dropLast(ending.length)
        val hard = if (ending != "e" && ending != "ie") emptyList() else SOFTENED.filter { stem.endsWith(it.first) }.map { stem.dropLast(it.first.length) + it.second }
        return hard + stem
    }

    /** "Liste" of "Einkaufsliste". */
    private fun isHalf(name: String, token: String): Boolean =
        language == "de" && token.length >= LEAST_HALF && listOf(token, token.removeSuffix("n")).any { name.length >= it.length + SHORTEST && name.endsWith(it) }

    /** The word a name of several is about: the last one, and in the Slavic languages the first. */
    private fun headOf(words: List<String>): String = if (language == "pl" || language == "cs") words.first() else words.last()

    companion object {
        private const val SHORTEST = 3
        private const val LEAST_STEM = 4

        /** What a Polish or a Czech noun ends in, longest first ... */
        private val CASES = listOf("ami", "emi", "ach", "ich", "ech", "iem", "om", "um", "ow", "em", "ie", "ou", "a", "e", "i", "o", "u", "y")

        /** ... and the letters an "e" turns into others: "karta" - "na karcie", "poznámka" - "v poznámce". */
        private val SOFTENED = listOf("sc" to "st", "c" to "t", "c" to "k", "dz" to "d", "dz" to "g", "rz" to "r")
        private const val LEAST_HALF = 5
        const val HALF = 0.5f

        /** A part called by its name. */
        const val WHOLE = 1f
        private const val ADDRESS = "adresse"
        private const val MESSAGE = "nachricht"

        /** One word for each thing meant, the others are found with it (see [AssistantConcepts]). */
        private val CALENDAR = listOf("kalender", "termin")
        private val NOTES = listOf("notiz")
        private val OF_KIND = mapOf(
            AssistantKinds.Kind.OCCASION to CALENDAR, AssistantKinds.Kind.VISIT to CALENDAR, AssistantKinds.Kind.MEDICINE to listOf("medikament"),
            AssistantKinds.Kind.PLANT to listOf("pflanze"), AssistantKinds.Kind.GOODS to listOf("einkauf"), AssistantKinds.Kind.PAPER to listOf("dokument"),
            AssistantKinds.Kind.PLACE to listOf("reise"), AssistantKinds.Kind.SPORT to listOf("training"), AssistantKinds.Kind.MONEY to listOf("ausgabe"),
            AssistantKinds.Kind.LANGUAGE to listOf("sprache"), AssistantKinds.Kind.SERVICE to listOf("abonnement")
        )
        private val TOLD_OF_KIND = mapOf(AssistantKinds.Kind.SPORT to listOf("gewohnheit"))
        private val TASKS = listOf("aufgabe")

        private val WRITTEN_DOWN = mapOf(
            "de" to listOf(listOf("notiert"), listOf("aufgeschrieben"), listOf("vermerkt")),
            "en" to listOf(listOf("write", "down"), listOf("wrote", "down"), listOf("written", "down"), listOf("noted"), listOf("jotted")),
            "pl" to listOf(listOf("zapisalem"), listOf("zapisalam"), listOf("zanotowalem"), listOf("zanotowalam")),
            "cs" to listOf(listOf("zapsal"), listOf("zapsala"), listOf("poznamenal"), listOf("poznamenala"))
        )

        private val NOTIFYING = setOf("benachrichtigung", "notification", "powiadomienie", "upozorneni", "oznameni")
        private val RINGING = setOf("call", "phone", "ring", "ruf", "rufe", "zavolej", "zadzwon")
        private val FOR_ME = setOf("me", "us", "mir", "uns", "mi", "nam")
        private val ANY = setOf("a", "an", "ein", "eine", "einen", "some")
        private val HALVES = setOf("ab", "an", "auf", "aus", "ein", "los", "weg", "zu", "vor", "nach", "durch", "um")
        private val BEFORE_VERB = setOf("bitte", "jetzt", "dann", "also", "ok", "okay", "hey", "und", "kannst", "du")
        private val BEHIND_VERB = setOf("bitte", "jetzt", "hier", "mal", "danke", "gleich", "sofort")

        /** What stands before where something goes. */
        private val TOWARDS = setOf("auf", "in", "ins", "zu", "zur", "zum", "to", "on", "onto", "into", "do", "na", "w", "v")

        /** What stands before where something is taken from. */
        private val OUT_OF = setOf("aus", "von", "vom", "from", "off", "z", "ze", "ode", "od")

        /** What several of a kind end in: "Listen", "lists", "listy", "seznamy". */
        private val SEVERAL = mapOf("de" to listOf("en"), "en" to listOf("s"), "pl" to listOf("y"), "cs" to listOf("y"))

        private val ALL_OF_THEM = setOf("jakie", "moje", "te", "wszystkie", "dostepne", "ktore", "swoje")

        /** What stands before what a thing is about: "notes **about** the move", "Notizen **zum** Umzug". */
        private val ABOUT = setOf("ueber", "zu", "zum", "zur", "wegen", "about", "regarding", "concerning", "for", "o", "ohledne", "kvuli")
        private const val MOST_WORDS = 1_024

        /** The part of the app a skill belongs to: its module, or itself. */
        fun partOf(skill: AssistantSkill): Any = skill.module ?: skill.id
    }
}
