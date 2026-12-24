package com.nmd.assistantkit.core

import java.time.LocalDate

/**
 * Tells the requests of one sentence apart: "Stell den Timer und zeig mir die Termine" are two,
 * "Erinnere mich an Milch und Brot" is one.
 *
 * **In two steps.** The sentence is cut wherever another request may begin ([pieces]) - that is
 * grammar: at the "and" of its language, a comma, a full stop, and not in front of a subordinate
 * clause. Then the pieces are read one by one, and what asks for nothing of its own goes back to
 * the piece before ([of]).
 *
 * **Per language.** The words are short and mean something else next door: the Polish "i" is the
 * English "I", the Czech "a" the English "a" - read as an "and" in every language, "Plan a meeting"
 * was a plan and a meeting, and opened the plants.
 */
internal object AssistantRequests {

    /**
     * One piece of the sentence.
     *
     * @property link what stood between it and the piece before - put back when they are joined.
     * @property isNext it was said to come after: "und **dann** ...". That is a new request.
     */
    data class Piece(val text: String, val link: String = "", val isNext: Boolean = false) {

        /** Only a comma stood before it, no "and". */
        val isBesides: Boolean get() = !isNext && link.isNotEmpty() && link.none(Char::isLetter)

        operator fun plus(next: Piece) = Piece(text + next.link + next.text, link, isNext)
    }

    /**
     * What [sentence] asks for, in the order said: the words of each request and what [read] makes
     * of them - or `null` where it asks for one thing, or where one of the pieces means nothing to
     * the app: "Trag mir Urlaub ein, aber nicht für Montag" is read whole.
     */
    fun of(
        sentence: String,
        index: AssistantIndex,
        today: LocalDate,
        read: (String) -> AssistantUnderstanding.Act?
    ): List<Pair<String, AssistantUnderstanding.Act>>? {
        val pieces = pieces(sentence, index.language)
        // A letter that is dictated or pasted is one thing to write down, however many sentences it has.
        if (pieces.size !in 2..MOST_PIECES) return null

        val known = mutableMapOf<String, AssistantUnderstanding.Act?>()
        val grammar = Grammar(index, today) { text -> known.getOrPut(text) { read(text) } }
        val requests = mutableListOf<Pair<String, AssistantUnderstanding.Act>>()
        var piece = pieces.first()
        for (next in pieces.drop(1)) {
            // "Montags und mittwochs" is one answer to how often.
            if (AssistantRepeats.isAcross((piece + next).text, piece.text.length, today)) {
                piece += next
                continue
            }
            // "Half an hour from now, remind me ...": when it is wanted asks for nothing by itself.
            val before = piece.text.takeIf { !AssistantWhen.isWhen(it, today) && grammar.asks(it) }?.let(grammar.read)
            val follows = before?.let { grammar.after(piece.text, it.skill, next) }
            if (follows == null) {
                piece += next
            } else {
                requests += piece.text to before
                piece = next.copy(text = follows)
            }
        }
        if (requests.isEmpty()) return null
        return requests + (piece.text to (grammar.read(piece.text) ?: return null))
    }

    /**
     * The order at the end of [sentence] where all that stands before it only says why: "Ich bin gleich
     * im Kino, mach das Handy leise". `null` where it is said any other way.
     *
     * @param isWhole only an order that says all there is: "trag **das** ein" is about the reason.
     * @param isAnyReason whatever stands in front is one, because nothing in it is asked for.
     */
    fun orderBehindReason(
        sentence: String,
        index: AssistantIndex,
        today: LocalDate,
        isWhole: Boolean = false,
        isAnyReason: Boolean = false
    ): String? {
        val pieces = pieces(sentence, index.language).let { said -> if (said.size == 1) pieces(paused(sentence, index), index.language) else said }
            .takeIf { it.size == 2 && it[1].isBesides } ?: return null
        val (reason, order) = pieces.map { AssistantEngine.tokenize(it.text).filterNot { word -> word in BREATHS } }
        val isReason = isAnyReason && reason.size > 1 && reason.none { AssistantEngine.isVerb(it, index) || it in ORDERING } ||
            reason.firstOrNull() in SPEAKERS && reason.getOrNull(1) !in WANTING ||
            reason.any { it in STATES || it == "nicht" || it == "not" }
        if (isWhole && order.withIndex().any { (at, it) ->
                (it in REFERRING[index.language].orEmpty() || it in GERMAN_ARTICLES && index.language == "de") &&
                    (it !in ARTICLES && it !in GERMAN_ARTICLES || at == order.lastIndex || order[at + 1] in index.stopWords || order[at + 1] in BEHIND_IT)
            }) return null
        return pieces[1].text.takeIf {
            isReason && order.size > 1 && (AssistantTakingBack.isMeant(it, index, today) || order.first().let { verb ->
                AssistantEngine.isVerb(verb, index) || verb in ORDERING || AssistantContents.isSaidToSomebody(verb)
            })
        }
    }

    /**
     * [sentence] with the comma a recogniser leaves out: "Ich bin gleich im Kino mach das Handy leise".
     * An order in the middle of a sentence that began with something else is one of its own - unless
     * somebody does it there: "dass ich mach", "I want to call Lena".
     */
    private fun paused(sentence: String, index: AssistantIndex): String {
        val words = WORD.findAll(sentence.trim()).map { it.value }.toList()
        val plain = words.map { AssistantEngine.normalize(it).trim() }
        fun orders(at: Int) = plain[at].let { it in ORDERING || AssistantContents.isSaidToSomebody(it) || AssistantEngine.isVerb(it, index) } &&
            INFINITIVE[index.language]?.containsMatchIn(plain[at]) != true
        if (words.size < SHORTEST_REASON + 2 || orders(0) || plain[0] in ASKING) return sentence
        val at = (SHORTEST_REASON until words.lastIndex).firstOrNull { orders(it) && plain[it - 1] !in DOING && !orders(it - 1) } ?: return sentence
        val from = if (plain[at - 1] in BREATHS) at - 1 else at
        return words.take(from).joinToString(" ") + ", " + words.drop(from).joinToString(" ")
    }

    /** How many words say why, at least: "Tobias antwortet nicht". */
    private const val SHORTEST_REASON = 3

    /** Who does what stands behind them, and what leads to it: that is no order. */
    private val DOING = setOf(
        "ich", "du", "er", "sie", "es", "wir", "ihr", "man", "i", "you", "he", "she", "it", "we", "they", "to", "zu", "will", "would", "can", "could", "should",
        "must", "ll", "d", "dont", "t", "not", "the", "a", "an", "my", "der", "die", "das", "den", "dem", "ein", "eine", "einen", "mein", "meine", "meinen",
        "and", "und", "i", "a", "nie", "ne", "ja", "ty", "on", "ona"
    )

    /** Whether a clause of [sentence] says what is told or written down: "dass ...", "that we ...". */
    fun reports(sentence: String): Boolean = reports(AssistantEngine.tokenize(sentence))

    private fun reports(words: List<String>): Boolean =
        (1 until words.lastIndex).any { words[it] in REPORTING || words[it] == "that" && (words[it + 1] in SPEAKERS || words[it + 1] in SUBJECTS) }

    /** The pieces of [sentence] in the order said; one where nothing is chained. */
    fun pieces(sentence: String, language: String): List<Piece> {
        val words = WORD.findAll(sentence.trim()).map { it.value }.toList()
        val pieces = mutableListOf<Piece>()
        val chains = CHAINS[language].orEmpty()
        var link = ""
        var isNext = false
        var isAfter = false
        var said = mutableListOf<String>()

        fun close() {
            if (said.isNotEmpty()) {
                pieces += Piece(said.joinToString(" ").trimEnd(*SEPARATORS), link, isNext)
                isNext = false
                link = if (said.last().last() in SEPARATORS) said.last().takeLast(1) + " " else " "
                said = mutableListOf()
            }
        }

        words.forEachIndexed { at, word ->
            val plain = AssistantEngine.normalize(word).trim()
            when {
                // "Hin- und Rückfahrt" is one thing.
                plain in chains && at > 0 && !words[at - 1].endsWith('-') && !isHalf(words, at) -> {
                    close()
                    link += "$word "
                }
                // The word of the order, and only in front of something: "und dann".
                said.isEmpty() && pieces.isNotEmpty() && (plain in THEN || plain in TOO) && at < words.lastIndex -> {
                    link += "$word "
                    isNext = isNext || plain in THEN
                }
                // "Call Peter and **after that** open the calendar" - and not "after that meeting".
                said.isEmpty() && pieces.isNotEmpty() && at < words.lastIndex - 1 && listOf(plain, AssistantEngine.normalize(words[at + 1]).trim()) in AFTER_THAT &&
                    AssistantAims.opensWithOrder(words.drop(at + 2).joinToString(" "), language) -> {
                    link += "$word "
                    isAfter = true
                }
                isAfter -> {
                    link += "$word "
                    isAfter = false
                    isNext = true
                }
                else -> {
                    said += word
                    if (at < words.lastIndex && ends(word)) close()
                }
            }
        }
        close()

        return pieces.foldIndexed(mutableListOf()) { at, joined, piece ->
            // "Schreib Oma, dass ich komme" and "Wenn ich zu Hause bin, erinnere mich". And ":)" says nothing by itself.
            if (at > 0 && (piece.text.none(Char::isLetterOrDigit) || isClause(piece, language) || at == 1 && opens(joined[0], language))) {
                joined[joined.lastIndex] = joined.last() + piece
            } else {
                joined += piece
            }
            joined
        }
    }

    /** "an hour **and a half**", "hodinu a půl": what follows the "and" at [at] is part of the length. */
    private fun isHalf(words: List<String>, at: Int): Boolean = AssistantEngine.normalize(words[at - 1]).trim()
        .let { HOUR.matches(it) || AssistantNumbers.of(it) != null } &&
        (1..2).any { more -> words.getOrNull(at + more)?.let { AssistantEngine.normalize(it).trim() in HALVES } == true }

    /**
     * Whether [piece] is a subordinate clause. "When" begins one only where the person goes on
     * about themselves - "when I am home" - and a question everywhere else: "when is the next".
     */
    private fun isClause(piece: Piece, language: String): Boolean {
        val (first, second) = AssistantEngine.tokenize(piece.text).let { it.firstOrNull() to it.getOrNull(1) }
        return first in SUBORDINATE[language].orEmpty() && !(first == "after" && second == "that") ||
            first == "when" && second in SPEAKERS || isRelative(piece, first, second)
    }

    /** "das letzte Bild, **das ich gemacht habe**": says which one, and asks for nothing. */
    private fun isRelative(piece: Piece, first: String?, second: String?): Boolean = piece.isBesides && (
        first in RELATIVE && (second in WHO || AssistantEngine.tokenize(piece.text).last() in HAVING) || first in RELATIVE_ONLY)

    /** Whether the sentence begins with a clause; a "so" in front is only a breath: "so what's next". */
    private fun opens(piece: Piece, language: String): Boolean =
        isClause(piece, language) && AssistantEngine.tokenize(piece.text).first() != "so"

    /** A comma and a semicolon always, a full stop where it is none of "12." or "Dr.". */
    private fun ends(word: String): Boolean = when (word.last()) {
        ',', ';' -> true
        '.', '!', '?' -> word.count(Char::isLetter) > SHORT
        else -> false
    }

    /** Whether a piece asks for something, by the way it is said. */
    private class Grammar(
        val index: AssistantIndex,
        val today: LocalDate,
        val read: (String) -> AssistantUnderstanding.Act?
    ) {

        private fun words(piece: String) = AssistantEngine.tokenize(piece)
        private fun isVerb(word: String) = AssistantEngine.isVerb(word, index)
        private fun content(piece: String) = AssistantContents.asked(piece, today = today)
        private fun saying(piece: String) = words(piece).filterNot { it in index.stopWords }

        /**
         * The words of the second request, where [next] is one after [piece], which asked for
         * [skill] - or `null` where it only goes on with it.
         */
        fun after(piece: String, skill: AssistantSkill, next: Piece): String? {
            // "Zapytaj Sabinę, **czy** jutro przyjdzie": what somebody is asked is no question for this app.
            if (next.isBesides && words(next.text).firstOrNull() in WHETHER && AssistantSayings.isSentTo(piece, index.language)) return null
            // "Notier, dass Lena krank ist und wir später kommen": both are what is to be written down.
            if (reports(words(piece)) && !next.isNext && words(next.text).firstOrNull()?.let { it in ASKING || isVerb(it) } != true &&
                !AssistantAims.opensWithOrder(next.text, index.language)
            ) return null
            val own = read(next.text)?.skill
            // "..., ich hab frei" says why.
            if (next.isBesides && words(next.text).let { it.firstOrNull() in SPEAKERS && it.getOrNull(1) !in WANTING }) return null
            // "Pack Bananen" and "Joghurt auf den Einkaufszettel": only together do they say where.
            if (skill.writes && !next.isNext && content(piece) == null && isPutting(piece) && !hasVerb(next.text) &&
                AssistantContents.namesPlace(words(next.text)) && content(piece + next.link + next.text) != null
            ) return null
            if (own != null && isAbout(piece, skill, next, own)) return null
            // Two things with a comma between them and no verb at all: "Neue Notiz, Reifen wechseln".
            val isAsked = own != null && asksForItself(next.text, own)
            if (next.isBesides && !isAsked && !asksForItself(piece, skill)) return null
            if (own != null && (next.isNext || isAsked)) {
                return next.text.takeIf { isAnother(piece, skill, it, own) }
            }

            // One more noun. After a note or a search it is more of what to write down or look for, and "und Reis" is
            // needed as well as the onions before it.
            val takesWords = skill.ability == AssistantAbility.FLOW &&
                (content(piece) != null || next.isBesides || words(piece).any { it in searching } || AssistantNeeds.of(piece, today) != null)
            // And an order nobody understands alone - "streich ihn" - is about what was said before.
            val isOrder = own == null && (pointsBack(next.text) || saying(next.text).firstOrNull()?.let(::isVerb) == true)
            if (takesWords || isOrder || words(next.text).any { it in STATES }) return null

            // One verb for two nouns: "Lösch die Notizen und die Einkaufsliste".
            val borrowed = borrowed(piece, skill, next.text)
            read(borrowed)?.takeIf { borrowed != next.text && isAnother(piece, skill, borrowed, it.skill) }
                ?.let { return borrowed }

            // A single word is a request only where it names a place: "Medikament erledigt, abhaken".
            return next.text.takeIf {
                own != null && isAnother(piece, skill, it, own) &&
                    (own.ability == AssistantAbility.OPEN || words(it).size > 1)
            }
        }

        /**
         * Whether [piece] asks for anything: "At six today, remind me ..." begins with a time, and
         * "Ich bin im Laden, zeig mir die Liste" with the reason.
         */
        fun asks(piece: String): Boolean {
            val words = words(piece)
            if (words.firstOrNull() in ASKING || AssistantEngine.asksQuestion(piece, index.language)) return true
            if (words.firstOrNull() in SPEAKERS && words.getOrNull(1) !in WANTING) return false
            // "Schreib auf, dass der Zaun gestrichen ist" states something, and orders it to be written down.
            if (saying(piece).firstOrNull()?.let(::isVerb) == true || AssistantAims.opensWithOrder(piece, index.language)) return true
            // "Ich möchte wissen, wie viele Notizen ich habe" - what it is about comes behind it.
            if (words.any { it in STATES } || words.lastOrNull() in KNOWING) return false
            val dates = AssistantPeriods.words(piece, today)
            return saying(AssistantDurations.withoutTarget(piece)).any {
                it !in dates && it.none(Char::isDigit) && !AssistantTimes.isHour(it) && it !in SPANS
            }
        }

        private fun isPutting(piece: String) = saying(piece).firstOrNull()?.let(AssistantContents::isVerbOfPutting) == true
        private fun hasVerb(piece: String) = words(piece).any(::isVerb)

        /** Once more the same is said in two breaths; two notes are two when both say what to write. */
        private fun isAnother(piece: String, skill: AssistantSkill, next: String, own: AssistantSkill): Boolean =
            own.id != skill.id ||
                own.writes && asksForItself(next, own) && content(piece) != null && content(next) != null

        /**
         * Whether [next] says what to do with what was said before it: "Ich muss morgen zur Post, sag
         * mir Bescheid", "Mam wizytę jutro, zapisz to", "Makaron gotowy, zatrzymaj minutnik".
         */
        private fun isAbout(piece: String, skill: AssistantSkill, next: Piece, own: AssistantSkill): Boolean {
            if (next.isNext) return false
            // "Ich brauche die Notiz nicht mehr, lösch sie": the second says what the first one means.
            val isStated = isDuty(piece) || words(piece).firstOrNull() == "mam" || !asksForItself(piece, skill) || AssistantTakingBack.isMeant(piece, index, today)
            val isBare = content(next.text) == null || saying(next.text).count { it !in referring } < 2
            val pointsBack = pointsBack(next.text) && (own.writes || saying(next.text).none { it in showing })
            return isStated && (pointsBack || own.writes && isBare && (isDuty(piece) || next.isBesides)) ||
                isStated && next.isBesides && own.module == skill.module
        }

        /** "Trag **das** ein" points back, "das dunkle Design" does not. */
        private fun pointsBack(piece: String): Boolean = words(piece).let { words ->
            words.indices.any { at ->
                words[at] in referring &&
                    (words[at] !in ARTICLES || at == words.lastIndex || words[at + 1] in index.stopWords)
            }
        }

        private val referring = REFERRING[index.language].orEmpty()

        private fun isDuty(piece: String): Boolean =
            words(piece).let { it.take(2) in DUTIES || it.firstOrNull() in DUTY_VERBS }

        /**
         * Whether [piece], read as [skill], is a request with a verb or a question of its own.
         *
         * The verbs are those of the library and those the skill is called with - "ruf", "zavolej"
         * - but not in the infinitive: "Erinnere mich daran, Milch zu holen und Anna anzurufen".
         */
        private fun asksForItself(piece: String, skill: AssistantSkill): Boolean {
            val first = words(piece).firstOrNull() ?: return false
            if (first in ASKING || first in SPEAKERS || AssistantEngine.asksQuestion(piece, index.language)) return true
            val verb = saying(piece).firstOrNull() ?: return false
            if (isVerb(verb)) return true
            if (INFINITIVE[index.language]?.containsMatchIn(verb) == true) return false
            // "..., lösch alle Erinnerungen": no word of the skill begins with it, and it is an order all the same.
            if (AssistantAims.opensWithOrder(piece, index.language)) return true
            return index.skills.any { entry ->
                entry.skill.id == skill.id && entry.keywords.any { it.substringBefore(' ') == verb }
            } && index.skills.none { entry ->
                entry.skill.ability == AssistantAbility.OPEN && entry.keywords.any { verb in it.split(' ') }
            }
        }

        /** [next] with the opening of [piece]: "Zeig mir meine Termine" lends "Zeig" to "die Aufgaben". */
        private fun borrowed(piece: String, skill: AssistantSkill, next: String): String {
            val opening = piece.split(' ').takeWhile { word ->
                words(word).all {
                    it in index.stopWords || isVerb(it) || AssistantEngine.isCalledWith(it, skill, index) ||
                        AssistantEngine.asksQuestion(it, index.language)
                }
            }
            val verb = opening.indexOfLast { word -> words(word).none { it in index.stopWords } }
            val hasArticle = words(next).firstOrNull() in index.stopWords
            return ((if (hasArticle) opening.take(verb + 1) else opening) + next).joinToString(" ")
        }

        private val searching = wordsOf(AssistantWordGroup.SEARCH)
        private val showing = wordsOf(AssistantWordGroup.SHOW) + wordsOf(AssistantWordGroup.OPEN) + searching

        private fun wordsOf(group: AssistantWordGroup): Set<String> =
            AssistantVocabulary.groups(index.language)[group].orEmpty().flatMap(AssistantEngine::tokenize).toSet()
    }

    /** What a half or a quarter can belong to, and the words for one: "an hour and a half". */
    private val HOUR = Regex("""stunden?|hours?|hodin[uya]?|godzin[eay]?""")
    private val HALVES = setOf("half", "quarter", "halbe", "viertelstunde", "pol", "pul", "ctvrt", "kwadrans")

    /** Verbs that ask for something with the word at the end of the sentence, and what is said before one. */
    private val ORDERING = setOf(
        "mach", "stell", "schalt", "dreh", "nimm", "turn", "put", "make", "switch", "shut", "take", "mute", "silence", "gib", "let", "daj", "dej",
        "zrob", "wylacz", "wlacz", "wycisz", "przycisz", "ztlum", "ztis", "vypni", "zapni", "udelej"
    )
    private val BREATHS = setOf("bitte", "also", "dann", "please", "so", "then", "prosze", "prosim")

    /** What a German relative clause begins with, and what stands behind it there and not behind an article ... */
    private val RELATIVE = setOf("der", "die", "das", "den", "dem", "denen")
    private val WHO = setOf("ich", "du", "er", "sie", "es", "wir", "ihr", "man", "mir", "mich", "dir", "uns", "jemand", "sich", "auf", "mit")

    /** ... or at its end. */
    private val HAVING = setOf(
        "hab", "habe", "hast", "hat", "haben", "hatte", "ist", "sind", "war", "waren", "wurde", "wurden", "wird", "kann", "soll", "muss"
    )
    private val RELATIVE_ONLY = setOf("welchen", "deren", "dessen", "whose", "ktora", "ktorego", "ktorej", "kterou", "ktereho", "jenz")
    private val WORD = Regex("""\S+""")
    private val SEPARATORS = charArrayOf(',', ';', '.', '!', '?')

    /** How many letters an abbreviation has at most. */
    private const val SHORT = 3

    private val CHAINS = mapOf(
        "de" to setOf("und"), "en" to setOf("and"), "pl" to setOf("i", "oraz", "a"), "cs" to setOf("a", "i")
    )

    /** The words that say that something comes after ... */
    private val THEN = setOf(
        "dann", "danach", "anschliessend", "then", "afterwards", "potem", "nastepnie", "pak", "potom"
    )

    private val AFTER_THAT = setOf(listOf("after", "that"), listOf("po", "tym"), listOf("po", "tom"))

    /** In how many pieces a sentence falls at most that asks for several things. */
    private const val MOST_PIECES = 12

    /** ... and those that say that it comes on top. */
    private val TOO = setOf(
        "ausserdem", "auch", "noch", "zusaetzlich", "also", "tez", "takze", "take", "jeste"
    )

    private val SUBORDINATE = mapOf(
        "de" to setOf("dass", "weil", "wenn", "damit", "falls", "sobald", "bevor", "nachdem", "obwohl", "bis", "ob"),
        "en" to setOf("that", "because", "if", "so", "as", "before", "after", "until", "once", "whether"),
        "pl" to setOf("ze", "zeby", "zebym", "bo", "jesli", "jezeli", "gdy", "aby", "abym", "zanim", "gdyby", "gdybys"),
        "cs" to setOf("ze", "aby", "abych", "abys", "protoze", "kdyz", "nez", "az", "pokud", "kdyby", "kdybys", "jestli", "zda")
    )

    /** Who begins a sentence of their own: "... und ich brauche einen Wecker" ... */
    private val SPEAKERS = setOf("ich", "wir", "i", "we")

    /** ... and what they say when they want something by it. */
    private val WANTING = setOf(
        "will", "moechte", "brauche", "muss", "soll", "darf", "wuerde", "haette", "kann", "wollte",
        "wollen", "brauchen", "muessen", "want", "need", "would", "d", "have", "must", "should", "wanna", "can"
    )

    /** What a question or a polite request begins with, beside the words of [AssistantEngine.asksQuestion]. */
    private val ASKING = setOf(
        "wo", "wann", "wer", "wen", "wem", "welche", "welcher", "welches", "welchen",
        "habe", "hab", "hast", "gibt", "kannst", "koenntest", "koennen", "koennten", "wuerdest",
        "where", "when", "who", "which", "do", "does", "did", "have", "is", "are", "can", "could", "would",
        "gdzie", "kiedy", "kto", "ktore", "ktory", "czy", "mozesz",
        "kde", "kdy", "kdo", "ktere", "ktery", "muzes", "mohl", "mohla", "mam"
    )

    private val WHETHER = setOf("ob", "if", "whether", "when", "what", "czy", "kiedy", "co", "jestli", "zda", "kdy", "wann", "was", "wie")

    /** What begins the clause of what is told, and who does something in it. */
    private val REPORTING = setOf("dass", "ze", "zeby", "zebysmy", "aby", "abychom")
    private val SUBJECTS = setOf("he", "she", "they", "the", "my", "our", "it")

    /** What has its question behind it. */
    private val KNOWING = setOf("wissen", "know", "wiedziec", "vedet")

    /** What says how something is, instead of asking for it: "die Nudeln **sind** fertig". */
    private val STATES = setOf(
        "ist", "sind", "war", "hat", "is", "are", "was", "has", "jest", "jestem", "jestesmy", "sa", "mam", "mamy", "siedze", "je", "jsou", "jsem", "jsme", "mame", "sedim"
    )

    /** What a length of time is counted in: "In twenty minutes, remind me ..." only says when. */
    private val SPANS = setOf(
        "minute", "minuten", "stunde", "stunden", "sekunden", "fuenfzehn", "zwanzig", "dreissig",
        "minutes", "hour", "hours", "seconds", "fifteen", "twenty", "thirty", "forty",
        "minut", "minuty", "godzine", "godziny", "godzin", "trzydziesci", "hodinu", "hodiny", "hodin", "tricet"
    )

    /** "I have to ..." - what is said next is about that. */
    private val DUTIES = setOf(
        listOf("ich", "muss"), listOf("ich", "soll"), listOf("ich", "darf"), listOf("ich", "kann"),
        listOf("i", "have"), listOf("i", "need"), listOf("i", "must"), listOf("i", "should")
    )
    private val DUTY_VERBS = setOf("musze", "musim")

    /** What points back at the words before: "put **it** in my calendar". */
    private val REFERRING = mapOf(
        "de" to setOf("es", "das", "ihn", "daran"), "en" to setOf("it", "them", "this"),
        "pl" to setOf("to", "ja", "je", "go"), "cs" to setOf("to", "ji", "je", "ho")
    )

    /** "Ich hab eine neue Kundenkarte, nimm **die mit** auf": there is no noun behind it. */
    private val GERMAN_ARTICLES = setOf("die", "den", "der", "dem", "sie")
    private val BEHIND_IT = setOf("mit", "auf", "rein", "raus", "rauf", "drauf", "ab", "an", "ein", "weg", "dazu", "hinzu", "bitte", "mal", "noch", "auch", "gleich")

    /** Those of them that also stand in front of a noun. */
    private val ARTICLES = setOf("das", "this", "to")

    /** How a verb ends that is said as a thing to do and not as an order; English has no such form. */
    private val INFINITIVE = mapOf(
        "de" to Regex("(en|ern|eln)$"), "pl" to Regex("[aeiyuos]c$"), "cs" to Regex("[aeiyus]t$")
    )
}
