package com.nmd.assistantkit.core

import java.time.LocalDate

/**
 * What a word of an input means, stripped of how it was said.
 *
 * **Why the meaning and not the word.** "Beantragen", "eintragen", "erstellen", "mach rein" are
 * four spellings of one intention, and a matcher that compares spellings has to be told about each
 * of them separately, everywhere. Reduced to [CREATE] they are one signal, and a rule about that
 * signal - a negation overrules it, a cancel word contradicts it - is written once and holds for
 * all four.
 *
 * The action categories are the [AssistantWordGroup]s by another name, deliberately: the groups
 * are what the keywords are composed from, so a verb added there is a signal the semantic layer
 * reads the same day. The rest are the things a sentence carries besides its verb.
 */
enum class AssistantSemanticCategory {

    CREATE,
    REQUEST,
    TAKE,
    COPY,
    SHOW,
    OPEN,
    START,
    STOP,
    REPORT,
    PLANNED,
    DESIRE,
    BALANCE,

    /** Takes an instruction back: "stornieren", "loeschen", "abbrechen". */
    CANCEL,

    /** "noch", "schon" - the sentence looks at where a thing stands, not at doing it. */
    REMAINDER,

    /** Looks for one thing: "suchen", "finden" - and "wo ist ...". Reads, writes nothing. */
    SEARCH,

    /** Changes what is there: "ändern", "korrigieren". */
    CHANGE,

    /** A word the catalogue wrote down for a capability - "urlaub", "arbeitszeit". */
    SUBJECT,

    /** A day or a stretch of days; [AssistantSemanticToken.normalizedValue] carries it as ISO. */
    DATE,

    /** A time of day, as `HH:mm`. */
    TIME,

    /** A plain number. */
    NUMBER,

    /** "kein", "nicht" - the sentence says the opposite of its own words. */
    NEGATION,

    /** "wie", "warum", "was" - the sentence asks rather than orders. */
    QUESTION,

    /** A word that means nothing to the assistant. */
    UNKNOWN;

    /** Whether this category asks for something to happen. */
    val isAction: Boolean
        get() = this in ACTIONS

    /** Whether this category brings something about that was not there before. */
    val isCreating: Boolean
        get() = this in CREATING

    companion object {

        /** The meaning of a word group, by the same name. */
        fun of(group: AssistantWordGroup): AssistantSemanticCategory =
            entries.first { it.name == group.name }

        private val ACTIONS = setOf(
            CREATE, REQUEST, TAKE, COPY, SHOW, OPEN, START, STOP, REPORT, CANCEL, SEARCH, CHANGE
        )

        /**
         * The actions that write something.
         *
         * They are what a [CANCEL] in the same sentence contradicts, and what a [NEGATION] takes
         * away. Showing and opening are in neither list: they can be got wrong without costing
         * anybody anything.
         */
        private val CREATING = setOf(CREATE, REQUEST, TAKE, COPY, START, STOP, REPORT, CHANGE)
    }
}

/**
 * One word of an input, with what it means.
 *
 * @property rawValue the word or phrase as it stands in the sentence.
 * @property normalizedValue what it resolves to, where it resolves to anything: a date as ISO, a
 * time as `HH:mm`, a number as digits. `null` for everything whose meaning **is** its category.
 * @property clause which part of the sentence it stands in. A sentence breaks into clauses at the
 * words that join two statements - "aber", "sondern", "jedoch" - and a negation only reaches what
 * shares its clause. See [AssistantMeaning.refuses].
 */
data class AssistantSemanticToken(
    val category: AssistantSemanticCategory,
    val rawValue: String,
    val normalizedValue: String? = null,
    val clause: Int = 0
)

/**
 * What one input means, as signals rather than as words.
 *
 * "Trag mir morgen Urlaub ein" and "Ich moechte morgen frei nehmen" arrive here as the same three
 * signals - a creating action, a date, a subject - which is the whole point of reading a sentence
 * this way.
 */
data class AssistantMeaning(
    val tokens: List<AssistantSemanticToken> = emptyList(),
    /**
     * The sentence has the shape of a yes-or-no question: the verb stands in front of the person.
     *
     * "Muss ich noch eintragen" against "Ich muss noch eintragen" - the same five words, and the
     * order is the whole difference between asking and announcing. German marks a yes-or-no
     * question by word order alone and by no other sign, which is why no list of question words
     * can find these (see [AssistantSemantics.asksYesNo]).
     */
    val asksYesNo: Boolean = false
) {

    /** Every category the input carries. */
    val categories: Set<AssistantSemanticCategory> = tokens.map { it.category }.toSet()

    operator fun contains(category: AssistantSemanticCategory): Boolean = category in categories

    /** The sentence carries a word of refusal somewhere. */
    val isNegated: Boolean
        get() = AssistantSemanticCategory.NEGATION in categories

    /**
     * The sentence refuses **what it is about**.
     *
     * **Why a bare "there is a no in it" is not enough.** "Trag mir Urlaub ein, aber nicht für
     * Montag" carries a refusal and is an instruction all the same: the "nicht" belongs to the
     * Monday, not to the entry. Read as a plain refusal it produced a question back for a sentence
     * that could not have been clearer - the safe direction, and still wrong.
     *
     * **How the scope is drawn.** The idea is borrowed from NegEx, the rule clinical text has been
     * read with since 2001: a trigger negates what stands in its **scope**, and the scope ends at a
     * word that starts a new statement. So the sentence is cut into clauses at "aber", "sondern",
     * "jedoch" and their like, and a refusal reaches only its own clause.
     *
     * **And it has to have something to refuse.** A clause of nothing but "nicht" and a date
     * refuses nothing - there is no subject and no action in it. A clause carrying a subject or an
     * action is a clause where the refusal means something, and that is the one case the assistant
     * has to stop for.
     */
    val refuses: Boolean
        get() = tokens
            .filter { it.category == AssistantSemanticCategory.NEGATION }
            .map { it.clause }
            .distinct()
            .any { clause ->
                tokens.any {
                    it.clause == clause &&
                            (it.category == AssistantSemanticCategory.SUBJECT ||
                                    it.category.isAction ||
                                    it.category == AssistantSemanticCategory.DESIRE)
                }
            }

    /** The sentence asks rather than orders. */
    val isQuestion: Boolean
        get() = AssistantSemanticCategory.QUESTION in categories

    /**
     * The sentence asks after a **state** rather than ordering a change to it.
     *
     * **The case this is for.** "Kann ich noch zehn Tage Urlaub nehmen" filed a leave request, and
     * "muss ich fuer heute noch Arbeitszeit eintragen" opened the booking form. Both read as an
     * instruction to every signal there is: a subject, a verb of doing, and no question word -
     * "wie" and "was" are what [AssistantSemanticCategory.QUESTION] knows, and neither sentence uses one. So the action
     * bonus went to the writing skill, it won by more than a dozen points, and a question was
     * answered with a form.
     *
     * **Two halves, and the first is always needed.** "Noch" and "schon" are what a sentence looks
     * at a state with. On their own they settle nothing - "Ich muss noch Stunden nachtragen" is an
     * announcement and has to stay one - so something has to say that the sentence **asks**:
     *
     * - a **counted amount**: "noch zehn Tage" is a number that is being asked about, and a number
     *   being asked about is what a stock is;
     * - or the **shape of a question**: the verb before the person ([asksYesNo]), which is the
     *   only mark German gives a yes-or-no question.
     *
     * Either way what is right is the capability that reads the state, never the one that writes
     * it - and where none reads it, asking back (see `AssistantEngine.preferReading`).
     */
    val asksState: Boolean
        get() = AssistantSemanticCategory.REMAINDER in categories &&
                (AssistantSemanticCategory.NUMBER in categories || asksYesNo)

    /** The sentence tells the assistant to do something. */
    val isCommand: Boolean
        get() = !isQuestion && categories.any { it.isAction }

    /**
     * The sentence asks for a thing and takes it back in the same breath.
     *
     * "Urlaub beantragen und doch wieder loeschen" carries both halves as full signals, and either
     * half on its own would be carried out. Together they are a question for the user, not an
     * instruction - see [AssistantUnderstanding.NeedsClarification].
     */
    val contradicts: Boolean
        get() = AssistantSemanticCategory.CANCEL in categories &&
                categories.any { it.isCreating }

    /** The values the sentence carries, in the order they appear. */
    fun values(category: AssistantSemanticCategory): List<String> =
        tokens.filter { it.category == category }.mapNotNull { it.normalizedValue }
}

/**
 * Reads an input as meanings instead of as words.
 *
 * **Where it sits.** Between the normalisation and the matching, and it decides nothing on its
 * own: the ranking of the capabilities stays with [AssistantEngine], which has years of calibration
 * in it. What this adds is the handful of judgements a score cannot make - whether the sentence was
 * a refusal, whether it contradicts itself, what values it carries - and those are exactly the ones
 * where being wrong costs data rather than a helpful answer.
 *
 * **Phrases before single words.** "Frei nehmen" is one signal, not two, and "mach rein" says
 * nothing once it falls apart. The longest wording wins and takes its words out of the running, so
 * the same word is never counted twice.
 */
object AssistantSemantics {

    /**
     * What [query] means.
     *
     * @param index the lookup index - it brings the language, the stop words, the negation words
     * and the catalogue's own subjects.
     * @param today the day relative dates are counted from; a parameter so a test does not have to
     * wait for tomorrow.
     */
    fun read(
        query: String,
        index: AssistantIndex,
        today: LocalDate = Assistant.today()
    ): AssistantMeaning {
        val words = AssistantEngine.tokenize(query)
        if (words.isEmpty()) return AssistantMeaning()

        val taken = BooleanArray(words.size)
        val tokens = mutableListOf<AssistantSemanticToken>()
        val clauses = clausesOf(words)

        // The refusal first, and read from the **raw** words: a negation is a stop word itself, and
        // it is the one signal that must never be lost to a filter. A pseudo-negation is skipped:
        // "nicht nur" says the opposite of "nicht".
        words.forEachIndexed { at, word ->
            if (isNegation(word, index) &&
                words.getOrNull(at + 1) !in PSEUDO &&
                !remembers(words, at) && !stillNot(query, words, at, index.language) && !isGone(words, at) &&
                !(at > 1 && AssistantAims.isHeadedNew(words, index.language)) && !isSent(query, words, at, index.language)
            ) {
                taken[at] = true
                tokens += AssistantSemanticToken(
                    AssistantSemanticCategory.NEGATION, word, clause = clauses[at]
                )
            }
        }

        // "Lösch meinen **Plan**" makes nothing: the word is a noun there, and the order stands before it.
        // And "**Mach** die Liste leer" says with its last word what is done.
        val verbs = BooleanArray(words.size) { at ->
            taken[at] || AssistantAims.isNounIn(words, at, index.language) || words[at] in LIGHT && words.drop(at + 1).any { it in EMPTYING }
        }

        AssistantVocabulary.groups(index.language).forEach { (group, phrases) ->
            val category = AssistantSemanticCategory.of(group)

            phrases.sortedWith(LONGEST_FIRST).forEach { phrase ->
                val parts = phrase.split(SPACE).filter { it.isNotBlank() }
                val free = if (category.isCreating && parts.size == 1) verbs else taken
                var found = consume(parts, words, free)

                while (found != null) {
                    val claimed = found
                    claimed.forEach { taken[it] = true; verbs[it] = true }
                    tokens += AssistantSemanticToken(
                        category, phrase, clause = clauses[claimed.first()]
                    )
                    found = consume(parts, words, free)
                }
            }
        }

        // The words that say **when**. They are taken out of the running before the leftovers are
        // looked at, or "letzte" and "woche" would come back as words the assistant has never
        // heard of - and the one rule that reads the leftovers is about exactly that difference
        // (see [AssistantContextResolver]).
        val whenWords = AssistantPeriods.words(query, today)

        words.forEachIndexed { at, word -> if (word in whenWords) taken[at] = true }

        // The values. They are read from the sentence as a whole rather than word by word, because
        // "12.09.2026" and "von 7 bis 16" are values made of several words.
        AssistantEntities.read(query, today).forEach { entity ->
            tokens += when (entity) {
                is AssistantEntity.Day -> AssistantSemanticToken(
                    AssistantSemanticCategory.DATE, entity.raw, entity.date.toString()
                )

                is AssistantEntity.Period -> AssistantSemanticToken(
                    AssistantSemanticCategory.DATE, entity.raw, entity.from.toString()
                )

                is AssistantEntity.Time -> AssistantSemanticToken(
                    AssistantSemanticCategory.TIME, entity.raw, entity.value
                )

                is AssistantEntity.Amount -> AssistantSemanticToken(
                    AssistantSemanticCategory.NUMBER, entity.raw, entity.value.toString()
                )

                // A length of time is a number with a unit, and the unit is what it is read for -
                // so it arrives as a number whose value is already in minutes. A category of its
                // own would only matter to a rule that wanted to tell "40 Stunden" from "4711",
                // and that rule is the reader itself (see [AssistantDurations]).
                is AssistantEntity.Duration -> AssistantSemanticToken(
                    AssistantSemanticCategory.NUMBER, entity.raw, entity.minutes.toString()
                )
            }
        }

        if (AssistantEngine.asksQuestion(query, index.language)) {
            tokens += AssistantSemanticToken(AssistantSemanticCategory.QUESTION, query)
        }

        val subjects = index.subjects

        words.forEachIndexed { at, word ->
            if (taken[at] || word in index.stopWords) return@forEachIndexed

            tokens += when {
                subjects.any { AssistantEngine.isSameWord(it, word) } -> AssistantSemanticToken(
                    AssistantSemanticCategory.SUBJECT, word, clause = clauses[at]
                )

                word.all { it.isDigit() } -> return@forEachIndexed

                else -> AssistantSemanticToken(
                    AssistantSemanticCategory.UNKNOWN, word, clause = clauses[at]
                )
            }
        }

        return AssistantMeaning(tokens, asksYesNo = asksYesNo(words) || index.language == CZECH && asksWhetherTo(words))
    }

    /**
     * Whether the sentence has the shape of a yes-or-no question.
     *
     * **German marks it by word order and by nothing else.** "Muss ich das noch eintragen?" and
     * "Ich muss das noch eintragen." use the same words; the question puts the verb first. There
     * is no question word to look for - [AssistantEngine.asksQuestion] knows "wie", "warum" and
     * "was", and a yes-or-no question uses none of them - and the question mark is typed by
     * roughly nobody on a telephone.
     *
     * **So the verb is looked for, and only a handful of them.** The finite verbs such a question
     * actually starts with: the modals, "haben", "sein", "werden" and the few verbs of sufficing.
     * Full verbs are left out on purpose - "Trag mir Urlaub ein" also puts its verb first, and
     * that is an imperative and the opposite of a question. The person behind it is what tells the
     * two apart: an imperative addresses somebody else and names no "ich".
     *
     * This says nothing about **what** is being asked, only that something is. What the sentence
     * is about stays with the matcher (see [AssistantMeaning.asksState]).
     */
    /**
     * Whether the word at [at] stands in what is sent and not in the order to send it: "Send an email to
     * Emilia **saying don't wait**". The order comes first, and somebody is named who gets it.
     */
    private fun isSent(query: String, words: List<String>, at: Int, language: String): Boolean {
        if (at < LEAST_ORDER || !AssistantSayings.isSentTo(query, language)) return false
        return words.subList(0, at).let { before -> before.any { it in SAYING } || query.indexOfFirst { it in ",:;." }.let { sign -> sign > 0 && AssistantEngine.tokenize(query.take(sign)).size <= at } }
    }

    /** "Schreib Tom nicht": within so many words the order itself may be refused. */
    private const val LEAST_ORDER = 3
    private val SAYING = setOf("saying", "says", "that", "dass", "ze", "zeby", "aby", "at", "informacja", "informacji", "whether", "ob", "message", "text")

    /** "**Mám zastavit** minutku": Czech asks with the "have" of having something, and a verb behind it. */
    private fun asksWhetherTo(words: List<String>): Boolean = words.firstOrNull() == "mam" && words.getOrNull(1).orEmpty().let { it.length > LEAST_VERB && it.endsWith("t") }
    private const val LEAST_VERB = 4

    private fun asksYesNo(words: List<String>): Boolean {
        val first = words.firstOrNull() ?: return false
        val second = words.getOrNull(1) ?: return false

        // "Hab ich gemacht" tells.
        if (AssistantAims.isDone(words)) return false
        // "Hab meine Tablette genommen" leaves out who, and a question never does.
        if (first in OWN_VERBS && second != "ich") return false
        return first in QUESTION_VERBS && second in QUESTION_PERSONS ||
                first in THING_QUESTION_VERBS && second in THINGS ||
                first in YES_NO_STARTS ||
                // "Did my meditation" tells what was done.
                first in OTHER_QUESTION_VERBS && second in OTHER_QUESTION_PERSONS && !(first == "did" && second == "my")
    }

    /**
     * "**Müssen die** Blumen gegossen werden", "**Ist das** Paket da", "**Are the** bins out": the same
     * order of words, asked about a thing. Only the verbs nobody gives an order with.
     */
    private val THING_QUESTION_VERBS = setOf(
        "muss", "muessen", "ist", "sind", "war", "waren", "hat", "haben", "wird", "werden", "wurde", "wurden", "steht", "laeuft",
        "is", "are", "was", "were", "has", "have", "does"
    )
    private val THINGS = setOf(
        "der", "die", "das", "den", "mein", "meine", "unser", "unsere", "wir", "heute", "morgen", "noch", "schon",
        "the", "my", "our", "any", "anyone", "anybody", "somebody", "someone", "we"
    )

    /** Words that make a yes-or-no question of whatever follows: the Polish "czy". */
    private val YES_NO_STARTS = setOf("czy")

    /**
     * The English verbs a yes-or-no question about oneself starts with - "Do I have ...", "Is
     * there ...", "Anything on my ..." - and whom they have to be about. Kept apart from the German
     * lists so that neither language's short words reach into the other.
     */
    private val OTHER_QUESTION_VERBS =
        setOf("do", "does", "did", "is", "are", "am", "have", "has", "can", "will", "should", "shall", "anything", "any")

    private val OTHER_QUESTION_PERSONS = setOf("i", "my", "me", "there", "on", "we")

    /**
     * Which clause each word of the input belongs to.
     *
     * A new clause starts at a word that joins two statements. Everything before the first such
     * word is clause zero, and there is always at least that one - a sentence without a joining
     * word is one clause, which is what nearly every sentence here is.
     */
    private fun clausesOf(words: List<String>): IntArray {
        val clauses = IntArray(words.size)
        var clause = 0

        words.forEachIndexed { at, word ->
            if (word in BREAKS) clause++
            clauses[at] = clause
        }

        return clauses
    }

    /**
     * The words a new statement starts at - where the scope of a refusal ends.
     *
     * Adversative conjunctions, in four languages: they are the ones that set what follows against
     * what came before, which is exactly when a "nicht" stops reaching backwards. "Und" is
     * deliberately **not** in here - "kein Urlaub und keine Arbeitszeit" is one refusal of two
     * things, not a refusal and a statement.
     */
    private val BREAKS = setOf(
        "aber", "sondern", "jedoch", "allerdings", "trotzdem", "dennoch",
        "but", "however", "instead", "though",
        "ale", "jenze", "naopak", "zato",
        "lecz", "natomiast", "jednak", "zamiast"
    )

    /**
     * What turns a refusal into its opposite when it follows one.
     *
     * "Nicht nur Urlaub, auch die Arbeitszeit" refuses nothing at all. NegEx calls these
     * pseudo-negations, and skipping them is the cheapest correction in the whole rule.
     */
    private val PSEUDO = setOf("nur", "only", "just", "tylko", "jen", "pouze")

    /**
     * A refusal of forgetting is a request to remember.
     *
     * "Vergiss nicht, mich an den Müll zu erinnern", "nicht vergessen: Zahnarzt", "don't let me
     * forget the meeting" carry a "nicht" and a "don't" - and ask for exactly the reminder they
     * seem to refuse. Read as a refusal they were asked back about, the safe direction and still
     * the wrong one. A negation with a word of forgetting close by (three words either side, within
     * the same statement) is the double negative, not a no.
     */
    private fun remembers(words: List<String>, at: Int): Boolean =
        (maxOf(0, at - FORGET_REACH)..minOf(words.lastIndex, at + FORGET_REACH)).any { near ->
            near != at && FORGET.any { words[near].startsWith(it) }
        }

    /**
     * "Welche Meldungen sind **noch nicht** erledigt?" asks where things stand; the "nicht" says
     * what is not done yet, and refuses nothing. Only in a question: "Trag noch keine Zeit ein"
     * refuses, and has to stay a refusal.
     */
    private fun stillNot(query: String, words: List<String>, at: Int, language: String): Boolean =
        (words.getOrNull(at - 1) in STILL || words.getOrNull(at + 1) == "yet") &&
                AssistantEngine.asksQuestion(query, language)

    /**
     * "Wir haben **keine** Butter **mehr**", "We have **no** milk **left**", "**Nie ma** już masła": says what
     * is gone and refuses nothing. Only with a verb of having in the sentence - "Ich will keine
     * Erinnerungen mehr" does refuse.
     */
    private fun isGone(words: List<String>, at: Int): Boolean =
        words.any { it in HAVING } && (words.drop(at + 1).any { it in NO_LONGER } || words.take(at).any { it in NO_LONGER }) &&
            words.none { it in WANTING }

    private val HAVING = setOf(
        "haben", "hab", "habe", "ist", "sind", "gibt", "have", "has", "got", "is", "there", "ma", "mam", "mamy", "mame", "je"
    )
    private val NO_LONGER = setOf("mehr", "left", "anymore", "more", "juz", "uz")
    private val WANTING = setOf("will", "moechte", "brauche", "brauch", "want", "need", "chce", "chci", "potrzebuje", "potrebuji")

    private val LIGHT = setOf("mach", "mache", "machst", "machen", "make", "get", "zrob", "udelej")
    private val EMPTYING = setOf("leer", "empty", "pusta", "puste", "pusty", "prazdny", "prazdna", "prazdne")

    /** "Still", in the four languages - what a "not yet" is said with. */
    private val STILL = setOf("noch", "still", "jeszcze", "jeste")

    /**
     * Whether the sentence refuses to forget something - "Vergiss nicht ...", "Don't let me forget
     * ...", "Nie zapomnij ...", "Nezapomeň ...": a request to be reminded of it.
     */
    internal fun refusesToForget(words: List<String>): Boolean =
        words.indices.any { at ->
            val word = words[at]
            // Czech writes the "not" onto the verb: "nezapomeň".
            FORGET.any { word.startsWith("ne$it") } ||
                // "Bevor ich's vergesse", "Before I forget".
                FORGET.any { word.startsWith(it) } && words.take(at).any { it in BEFORE } ||
                FORGET.any { word.startsWith(it) } &&
                (maxOf(0, at - FORGET_REACH)..minOf(words.lastIndex, at + FORGET_REACH))
                    .any { it != at && words[it] in NOT_FORGETTING }
        }

    /** Whether the word says "not" - a word of the language's list, or a Czech verb with "ne". */
    internal fun isNegation(word: String, index: AssistantIndex): Boolean =
        word in index.negationWords || negatedVerb(word, index.language)

    /** "Nicht nur", "not only": the words after a negation that take it back - see [PSEUDO]. */
    internal fun takesBack(word: String?): Boolean = word in PSEUDO

    /**
     * A Czech verb with its "not" written on: "nemaž", "neruš", "nespouštěj".
     *
     * Czech has no separate word for it, so "Nemaž připomínky" carried no negation at all and read
     * as the reminders' door - one step from reading as their deletion. The rest of the word has
     * to end one of the language's verbs ("smaž" ends in "maž"), so that "nemocnice" and
     * "neděle" stay what they are.
     */
    private fun negatedVerb(word: String, language: String): Boolean {
        if (language != CZECH || !word.startsWith(CZECH_NOT)) return false
        val verb = word.removePrefix(CZECH_NOT)
        return verb.length >= MIN_NEGATED_VERB && !FORGET.any { verb.startsWith(it) } &&
            AssistantVocabulary.groups(language).values.flatten().any { ' ' !in it && it.endsWith(verb) }
    }

    private const val CZECH = "cs"
    private const val CZECH_NOT = "ne"

    /** The shortest verb a Czech "ne" is read on. */
    private const val MIN_NEGATED_VERB = 3

    /** The negations a word of forgetting is refused with, normalised. */
    private val NOT_FORGETTING = setOf("nicht", "nie", "not", "dont", "never", "ne")

    private val BEFORE = setOf("bevor", "ehe", "before", "zanim", "nez")

    /** How far from the negation a word of forgetting still belongs to it. */
    private const val FORGET_REACH = 4

    /** The stems of "to forget", normalised (umlauts spelled out), in the four languages. */
    private val FORGET = listOf("vergiss", "vergess", "forget", "forgot", "zapomn", "zapome")

    /**
     * Which words of the input a wording claims - or `null` when it is not in there.
     *
     * **Scattered counts.** German pulls a verb apart and puts its front at the end: "trag mir
     * morgen Urlaub **ein**" is the word "eintragen", with half the sentence wedged into the
     * middle of it. A reading that demanded the two halves side by side missed the plainest
     * sentence in the whole concept - so each part is looked for on its own, and each may answer
     * only once.
     *
     * Inflections count ([AssistantEngine.isSameWord]): the groups are written as infinitives and
     * people speak in conjugations.
     */
    private fun consume(
        parts: List<String>,
        words: List<String>,
        taken: BooleanArray
    ): List<Int>? {
        if (parts.isEmpty() || parts.size > words.size) return null

        val claimed = mutableListOf<Int>()

        parts.forEach { part ->
            val at = words.indices.firstOrNull { index ->
                !taken[index] && index !in claimed && AssistantEngine.isSameWord(part, words[index])
            } ?: return null

            claimed += at
        }

        return claimed
    }

    /** Longest wording first, so that "frei nehmen" is read before "nehmen". */
    /**
     * The verbs a yes-or-no question about a state begins with.
     *
     * Deliberately short. Every word here turns a sentence that begins with it into a question,
     * and a question is not carried out - so a verb too many costs an instruction somebody meant.
     * These are the modals, the three auxiliaries and the few verbs of sufficing; a full verb in
     * first place is an imperative and stays one.
     */
    private val OWN_VERBS = setOf("hab", "habe", "bin", "brauche")
    private val QUESTION_VERBS = setOf(
        "muss", "kann", "darf", "soll", "will", "moechte", "brauche",
        "habe", "hab", "bin", "wird", "werde",
        "reicht", "reichen", "steht", "stehen", "fehlt", "fehlen", "geht", "laeuft", "ist", "sind"
    )

    /**
     * And whom it has to be about.
     *
     * "Muss ich" is a question, "trag mir" is an order - what separates them is the person right
     * behind the verb. Only the first person counts: the assistant answers about the one speaking
     * to it and about nobody else.
     */
    private val QUESTION_PERSONS = setOf("ich", "mir", "mich", "mein", "meine", "meinen")

    private val LONGEST_FIRST =
        compareByDescending<String> { it.count { character -> character == ' ' } }
            .thenByDescending { it.length }

    private const val SPACE = " "
}