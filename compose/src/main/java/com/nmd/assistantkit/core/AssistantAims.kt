package com.nmd.assistantkit.core

/**
 * What a sentence wants done with the thing it names - whatever that thing is.
 *
 * "Which alarms do I have", "read me the alarms", "are there any alarms" want to see something;
 * "set an alarm", "wake me at six" want one made; "switch the alarm off", "get rid of the alarm" want
 * one gone. The noun is the same in all of them, and what tells them apart is grammar: the shape of the
 * question, or the first verb with the small word that belongs to it ("**schalte** den Wecker **aus**").
 * That holds in every app, so it is written down here once, and no catalogue has to teach it.
 */
internal enum class AssistantAim {

    /** To see, hear or know something: writes nothing. */
    LOOK,

    /** To have something made, sent, kept or changed. */
    MAKE,

    /** To have something gone: deleted, cancelled, switched off. */
    TAKE
}

/** Finds the [AssistantAim] of a sentence. */
internal object AssistantAims {

    /** What [query] is after, or `null` where neither its shape nor a verb says so. */
    fun of(query: String, language: String): AssistantAim? = known["$language $query"].aim

    /**
     * The words of [query] that say what it is about. Behind "remind me", "tell Mike" and "write down" stands
     * what is to be kept or sent, and a word in there names nothing: "remind me of the **meeting**".
     */
    fun heads(query: String, language: String): List<String> = known["$language $query"].heads

    /**
     * The words of [query] that say what is to be done, where the rest is only what is to be kept or sent:
     * "**send an email to mum** and ask her how the weather is". `null` where all of it is about that.
     */
    fun order(query: String, language: String): String? = known["$language $query"].order

    /** Whether [query] asks not to forget what it says: "Don't let me forget to call the bank". */
    fun isKept(query: String, language: String): Boolean =
        isNotForgotten(query, language) || GRAMMARS[language]?.keeps(AssistantEngine.tokenize(query)) == true

    /** "**Vergiss** den Termin morgen **nicht**": German puts what is not to be forgotten between the two words. */
    fun isNotForgotten(query: String, language: String): Boolean = language == "de" && clausesOf(query).any { said ->
        val at = said.indexOfFirst { it in FORGETTING }
        at >= 0 && said.drop(at + 1).let { behind -> "nicht" in behind && behind.none { it in ASKER } }
    }
    private val FORGETTING = words("vergiss vergesst vergessen")

    private fun clausesOf(query: String): List<List<String>> = query.split(CLAUSE).map(AssistantEngine::tokenize).filter { it.isNotEmpty() }

    /**
     * Whether [query] says of something that it is **not** to go: "I still need the timer, **don't stop it**", "Der ist für
     * die Eier, **bitte nicht ausschalten**", "Die Notiz **kann nicht weg**". The verb is that of an order, and it means the
     * opposite of one.
     */
    fun isToStay(query: String, language: String): Boolean =
        GRAMMARS[language]?.let { grammar -> clausesOf(query).any(grammar::forbids) } == true && !isKept(query, language)

    /**
     * Whether [query] says of something that it is **not** to be put down, sent, shown or begun: "schick ihr bloß nichts",
     * "**don't add** that", "nic neposílej", "öffne jetzt **nicht** die Fotos" - and not "sag ihr, sie soll nichts schicken".
     */
    fun isUnwanted(query: String, language: String): Boolean = GRAMMARS[language]?.let { grammar ->
        val (unwanted, rest) = clausesOf(query).partition { grammar.forbidsMaking(it) || grammar.forbidsLooking(it) }
        // "Ruf nicht Oma an, sondern Opa" says what is wanted.
        if (unwanted.any { said -> said.any { it in RATHER } } || rest.any { it.first() in RATHER }) return false
        // "Don't add milk, add butter" - and "can't you add it" asks for it.
        unwanted.isNotEmpty() && rest.all { grammar.aimOf(it) == null } && !query.trimEnd().endsWith('?')
    } == true

    /** Whether [query] wants something to go on being there: "die will ich **behalten**", "**lass** ihn ruhig **an**", "**keep** all of it" - and not "das muss ich nicht behalten". */
    fun isHeld(query: String): Boolean = clausesOf(query).any { said ->
        said.indices.any { said[it] in HOLDING && said.take(it).none { word -> word in NEVER } } || said.any { it in LETTING } && said.last() in AS_IT_IS
    }
    private val HOLDING = words("behalte behalten behalt keep zostaw zostawic zachowaj zachowac nech nechat nechej nechte ponech ponechat")
    private val LETTING = words("lass lasst lassen leave let niech")
    private val AS_IT_IS = words("an drin dran da stehen so laufen on in there run running alone dziala leci zostanie")

    /**
     * Whether [said] is about another time than now: "**vor dem** Essen", "**after** work", "**po** pracy". Who goes running then
     * does not want it begun. "Fünf **nach** acht" is a time of day.
     */
    fun isBeforeOrAfter(said: List<String>): Boolean =
        said.indices.any { said[it] in BEFORE_OR_AFTER && said.getOrNull(it + 1)?.let { next -> next.none(Char::isDigit) && !AssistantNumbers.isNumber(next) } == true } && said.none { it in RIGHT_NOW }
    private val BEFORE_OR_AFTER = words("vor nach before after przed po pred")
    private val RIGHT_NOW = words("jetzt gleich los now teraz zaraz ted hned")

    /** Whether the first word of [query] is a verb that wants something done: "**lösch** alle Notizen", "**set** an alarm". */
    fun opensWithOrder(query: String, language: String): Boolean = GRAMMARS[language]?.orders(AssistantEngine.tokenize(query)) == true

    /** Whether a word is no verb behind [before]: "my **plan**", "the **phone**". */
    fun isNoun(before: String?, language: String): Boolean =
        before != null && GRAMMARS[language]?.let { it.both.isEmpty() && before in it.nouns } == true

    /** Whether the word at [at] of [said] is a noun, though a verb is written the same: "lösch meinen **Plan**". */
    fun isNounIn(said: List<String>, at: Int, language: String): Boolean = GRAMMARS[language]?.isVerbalNoun(said, at) == true

    /**
     * Whether [query] is about the person who says it: "Did **my** mum send **me** an email". Whoever only wants
     * to be told something - "tell **me** who invented it" - is not speaking of themselves.
     */
    fun isOwn(query: String, language: String): Boolean = known["$language $query"].isOwn

    /** Whether [query] orders something to be shown - "**check** the emails" - and does not ask. */
    fun isShown(query: String, language: String): Boolean = known["$language $query"].isShown

    /** Whether [query] only tells what somebody does or did: "Ich gehe nach der Arbeit einkaufen". */
    fun isTold(query: String, language: String): Boolean = known["$language $query"].isTold

    /** The same, without keeping it - see [read]. */
    fun readTold(query: String, language: String): Boolean = GRAMMARS[language]?.let { grammar ->
        val opened = grammar.opened(AssistantEngine.tokenize(query))
        !opened.isWish && opened.words.isNotEmpty() && read(query, language) == null && grammar.tells(opened.words)
    } == true

    /**
     * Whether [said] tells that something is done and leaves out what: "Ist erledigt", "Hab ich schon gemacht",
     * "Already done". It begins like a question, and a question would say what: "Hab ich **das** gemacht".
     */
    fun isDone(said: List<String>): Boolean {
        if (said.size !in 1..MOST_DONE || said.last() !in DONE) return false
        // "Das ist erledigt", "That's done".
        val named = said.dropLast(1).let { if (it.firstOrNull() in THAT && it.getOrNull(1) in BEING) it.drop(1) else it }
        val rest = if (named.firstOrNull() in BEING) named.drop(1) else named
        return (if (rest.firstOrNull() in ASKER) rest.drop(1) else rest).all { it in ALREADY }
    }

    private const val MOST_DONE = 5
    private val DONE = words(
        "erledigt gemacht fertig getan geschafft besorgt gekauft bezahlt abgehakt done finished sorted bought paid zrobione gotowe zalatwione kupione zaplacone " +
            "hotovo hotove udelano udelane vyrizeno vyrizene koupeno koupene zaplaceno zaplacene"
    )
    private val BEING = words("ist sind war hab habe haben is are was have has s jest sa je jsou mam mame")
    private val THAT = words("das die es that thats it its they to")

    /**
     * Whether [said] is only a remark about what was shown: "Das ist aber viel", "That was lovely". What it
     * speaks of is all "das" stands for, and it asks for nothing.
     */
    fun isRemark(said: List<String>): Boolean =
        said.size in 3..MOST_REMARKED && said[0] in THAT && said[1] in REMARKING && !isDone(said) && said.none { it in ORDERS }

    private const val MOST_REMARKED = 7
    private val REMARKING = words(
        "ist sind war waren wird werden klingt sieht sehen is are was were s ll will sounds looks look jest sa bylo byla byly bedzie beda je jsou bylo bude budou vypada vypadaji " +
            "wyglada wygladaja"
    )
    private val ORDERS = words("weg aus an ab loeschen off on away delete falsch wrong nichts nix nothing nic")
    private val ALREADY = words(
        "schon bereits laengst inzwischen mittlerweile endlich vorhin jetzt gerade eben alles beide already long finally now just all both juz dawno wlasnie wszystko teraz " +
            "uz davno prave vse vsechno ted"
    )

    /** Whether something to do is added, and no thing: "Add **buy milk** to my list". */
    fun addsDoing(query: String, language: String): Boolean = GRAMMARS[language]?.addsDoing(AssistantEngine.tokenize(query)) == true

    private class Found(
        val aim: AssistantAim?, val heads: List<String>, val isOwn: Boolean, val isShown: Boolean, val isTold: Boolean, val order: String?
    )

    private val known = AssistantMemo<String, Found>(MOST_SENTENCES) {
        val query = it.substringAfter(' ')
        val language = it.substringBefore(' ')
        val clauses = query.split(CLAUSE).map(AssistantEngine::tokenize).filter { said -> said.isNotEmpty() }
        val aim = read(query, language)
        val opened = GRAMMARS[language]?.opened(AssistantEngine.tokenize(query))
        Found(
            aim = aim,
            // "Vergiss **den Friseur** nicht" is about something to remember, whatever it is.
            heads = if (isNotForgotten(query, language)) emptyList() else GRAMMARS[language]?.headsOf(clauses) ?: clauses.flatten(),
            isOwn = opened != null && GRAMMARS.getValue(language).isOwn(opened.words),
            isShown = aim == AssistantAim.LOOK && opened != null && opened.words.isNotEmpty() && !GRAMMARS.getValue(language).asks(opened.words),
            isTold = aim == null && opened != null && !opened.isWish && GRAMMARS.getValue(language).tells(opened.words),
            order = if (aim == AssistantAim.MAKE) opened?.words?.let(GRAMMARS.getValue(language)::orderOf)?.joinToString(" ") else null
        )
    }

    private const val MOST_SENTENCES = 256

    private val CLAUSE = Regex("""[,;:.!?]\s""")

    /** The same, without keeping it: for the many sentences of a catalogue. */
    fun read(query: String, language: String): AssistantAim? {
        val grammar = GRAMMARS[language] ?: return null
        // "Neue Aufgabe: Fenster streichen": what stands behind the colon is what it is about.
        val head = query.substringBefore(": ", "").takeIf { it.isNotBlank() && it.count { char -> char == ' ' } < MOST_HEADING }
        val opened = grammar.opened(AssistantEngine.tokenize(head ?: grammar.ordered(query) ?: query))
        val said = opened.words
        if (said.isEmpty()) return null
        if (grammar.keeps(said) || isNotForgotten(query, language)) return AssistantAim.MAKE
        // "Das mit der Steuer brauchst du mir nicht mehr sagen".
        if (grammar.spares(said)) return AssistantAim.TAKE
        // "Neue Notiz Wlan geht nicht": what stands behind it is what it says, and refuses nothing.
        if (isHeadedNew(AssistantEngine.tokenize(query), language)) return AssistantAim.MAKE
        if (AssistantSayings.isToldTo(said, language)) return AssistantAim.MAKE
        val verb = grammar.aimOf(said, opened.isWish)
        return when {
            // "Wie lösche ich ...", "How can I add ...": a way to do it, which is about doing it.
            grammar.asksWay(said) -> verb ?: AssistantAim.LOOK
            !opened.isWish && grammar.asks(said) -> AssistantAim.LOOK
            // "Can I see ...", "Kann ich die Liste löschen".
            opened.isAsked -> verb ?: AssistantAim.LOOK
            // "Plan", "Order": one word alone is as good as a noun.
            said.size == 1 && verb == AssistantAim.MAKE -> null
            // "Reminder at nine check the oven": what follows is what to be reminded of.
            verb == AssistantAim.LOOK && grammar.isHeaded(said) -> AssistantAim.MAKE
            verb != null || head != null -> verb
            grammar.asksForOne(said) || isOneAlone(said, language) -> AssistantAim.MAKE
            // "Ich brauche mal den Mietvertrag": the one there is, to look at it. Milk one needs is not there.
            grammar.asksForThat(said)?.let { AssistantKinds.of(it, language) } == AssistantKinds.Kind.PAPER -> AssistantAim.LOOK
            opened.isWish -> null
            said.last() in grammar.off && said.size > 1 -> AssistantAim.TAKE
            // "Ich hatte mir **doch mal** eine Seite gespeichert": whoever says that wants it back.
            said.any { it in PUT_AWAY } && said.any { it in ONCE_UPON } -> AssistantAim.LOOK
            // "Today's appointments", and "Today I went for a walk".
            said.first() in grammar.shown && said.getOrNull(1) !in DOERS && said.none { it in grammar.stating } -> AssistantAim.LOOK
            else -> null
        }
    }

    /** "**Notatkę** proszę", "Prosím **poznámku**": there is no article, and the ending says that it is one. */
    private fun isOneAlone(said: List<String>, language: String): Boolean = (language == "pl" || language == "cs") && said.size == 2 &&
        said.any { it in ASKED_FOR } && said.any { it !in ASKED_FOR && (it.endsWith("ke") || it.endsWith("ku")) }

    private val ASKED_FOR = words("prosze poprosze prosim")

    /** Whether one more of a thing is asked for without a verb: "**One** alarm please". */
    fun isOne(query: String, language: String): Boolean {
        val grammar = GRAMMARS[language] ?: return false
        val said = grammar.opened(AssistantEngine.tokenize(query)).words
        return said.isNotEmpty() && !grammar.asks(said) && (grammar.asksForOne(said) || isOneAlone(AssistantEngine.tokenize(query), language))
    }

    /**
     * Whether [said] begins with what is new and goes on with what it says: "**Neue Notiz** Wlan geht nicht",
     * "**New task** call the bank". Several of them are looked at: "Neue Nachrichten von Tom".
     */
    fun isHeadedNew(said: List<String>, language: String): Boolean = said.size >= LEAST_HEADED && (opensNew(said) ||
        // "Note **to self** don't drink so much coffee", "**Notiz** Wlan geht nicht".
        said[0] in ITEMS && (said.subList(1, 3) in TO_SELF || said[1] !in NO_HEADING && !(language == "de" && isRefusedLast(said)) &&
            said.drop(2).any { it in NOT || it.startsWith("ne") && it.length > LONGEST_NOT && it.endsWith("e") }))

    /** "**Neue Notiz** ...": whatever follows is what it says. */
    fun opensNew(said: List<String>): Boolean = said.size > 1 && said[0] in NEW && said[1] in ITEMS

    /** "Termin Zahnarzt **nicht absagen**": that is about the appointment there is, and heads nothing. */
    private fun isRefusedLast(said: List<String>): Boolean = said.last() in CHANGING && said[said.lastIndex - 1] in NOT
    private val CHANGING = words("loeschen absagen entfernen stornieren streichen verschieben verlegen aendern abhaken")

    private const val LEAST_HEADED = 4
    private const val LONGEST_NOT = 5
    private val TO_SELF = listOf(listOf("an", "mich"), listOf("to", "self"), listOf("to", "myself"), listOf("dla", "mnie"), listOf("do", "siebie"), listOf("pro", "me"), listOf("pro", "sebe"))
    private val NOT = words("nicht kein keine keinen not isnt doesnt dont cant wont no nie")
    private val NO_HEADING = words(
        "ist sind war von vom ueber zu zum zur fuer mit nicht kein keine loeschen aendern is are was from of about for on with not o od z ze na je jest byla bylo dla do pro nie"
    )
    private val NEW = words("neue neuer neues neuen new nowa nowe nowy nowego nova nove novy novou")
    private val ITEMS = words(
        "notiz aufgabe erinnerung termin note task todo reminder appointment event notatka notatke zadanie przypomnienie wydarzenie poznamka poznamku ukol pripominka " +
            "pripominku upominka schuzka schuzku"
    )

    /** Whether [query] asks for the way to something: "**Wie entferne ich** einen Rotweinfleck". */
    fun isWay(query: String, language: String): Boolean = GRAMMARS[language]?.let { it.asksWay(it.opened(AssistantEngine.tokenize(query)).words) } == true

    /** From this many words on what stands before a colon is no heading any more. */
    private const val MOST_HEADING = 5

    private fun List<String>.starts(with: List<String>): Boolean = size > with.size && subList(0, with.size) == with

    private fun List<String>.has(part: List<String>): Boolean = windowed(part.size).any { it == part }

    /** How much a verb says about what is wanted. */
    private enum class Kind {
        /** "Remind me", "tell Mike", "write down": the rest is what is kept or sent, whatever verbs stand there. */
        CARRIES,

        /** "Send", "write": the same, and what is sent may be named right behind it - "send **an email** to Mike". */
        SENDS,

        /** "Delete", "cancel". */
        TAKES,

        /** "Add", "set". */
        MAKES,

        /** "Show", "find": what is done with it may follow - "find the list **and delete it**". */
        LOOKS,

        /** "Open": the same, and whatever is ordered next is what it is opened for - "open the list, add milk". */
        OPENS,

        /** "Move", "put", "change": may still turn out to be the end of something - "move it **to the trash**". */
        PUTS,

        /** "I need": what is needed stands behind it, and it may be to know something. */
        WISHES
    }

    /**
     * One row of verbs.
     *
     * @property behind the small word one of them needs further on: "schalte ... **aus**".
     * @property before the word one of them needs somewhere in front: "kannst du **mir** das Datum sagen".
     * @property next what has to follow at once: "tell **me**", not "tell Mike".
     * @property then what has to follow that: "tell me **what** ...", not "tell me **to** ...".
     * @property isFirst only where the sentence starts with it: "**Plan** my day", not "my **plan**".
     * @property isClosing the small word ends what is said: "stell den Wecker **ab**", not "**ab** morgen".
     */
    private class Verb(
        val kind: Kind, val words: Set<String>, val behind: Set<String> = emptySet(), val next: Set<String> = emptySet(), val isFirst: Boolean = false,
        val isClosing: Boolean = false, val before: Set<String> = emptySet(), val then: Set<String> = emptySet()
    ) {
        fun stands(said: List<String>, at: Int): Boolean = said[at] in words && (!isFirst || at == 0) &&
            (next.isEmpty() || said.getOrNull(at + 1) in next) && (then.isEmpty() || said.getOrNull(at + 2) in then) &&
            (before.isEmpty() || (0 until at).any { said[it] in before }) &&
            (behind.isEmpty() || (at + 1..said.lastIndex).any { said[it] in behind && (!isClosing || said.getOrNull(it + 1).let { word -> word == null || word in CLOSING }) })
    }

    /** What a sentence starts with that is not yet what it says. */
    private class Opened(val words: List<String>, val isAsked: Boolean, val isWish: Boolean)

    /**
     * What one language asks, orders and wishes with.
     *
     * @property favours the ways to ask for a favour or to say a wish: what follows is the order.
     * @property permits "can I": a question, and what follows is what it is about.
     * @property ways "how do I": the way to something, not where it stands.
     * @property asking the words a question starts with, and [leading] what may stand before one: "**um** wie viel Uhr".
     * @property states the verbs a question about how things stand begins with.
     * @property some what makes a question of a sentence that begins like a statement: "Mam **jakieś** alarmy".
     * @property shown what a list is asked for with, without any verb: "**alle** Termine", "**latest** news".
     * @property stating the verbs that make a statement of such a beginning: "Mein Neffe **hat** Geburtstag".
     * @property gone what says of a thing that it is not wanted any more: "nicht mehr".
     * @property kept what asks not to forget.
     * @property trash where things go to be gone.
     * @property off the small words that say it alone: "Alle Wecker **aus**".
     * @property nouns what stands before a noun, so that "my **plan**" and "I **read** today" are no orders.
     * @property both the verbs that are nouns behind those: "die **Liste**", but "das **löschen**". None: all of them.
     * @property fresh what makes something of opening it: "open **a new** email".
     * @property headings what stands above a note or a task: "**Reminder** at nine ...".
     * @property every what makes a repetition of the word for "what": "co **drugi** poniedziałek" is every other Monday.
     * @property own the words one speaks of oneself with.
     * @property tellers whoever tells of themselves says one of these.
     * @property ones what one more of a thing is asked for with: "**another** timer please".
     * @property spared what says of a favour that it is not needed, with a few words between.
     * @property lasting the form a verb of taking away has where it is refused: "nie **usuwaj**", "ne**maž**".
     * @property making the same for putting down and sending: "nie **wysyłaj**", "ne**posílej**".
     * @property looking the same for showing and opening: "nie **otwieraj**", "ne**ukazuj**".
     * @property endings the endings of a verb that is only an order at the end: "Setz Zaun **streichen** auf die Liste" is none.
     */
    private class Grammar(
        val favours: List<List<String>>, val permits: List<List<String>>, val ways: List<List<String>>, val asking: Set<String>, val leading: Set<String>,
        val states: Set<String>, val some: Set<String>, val shown: Set<String>, val stating: Set<String>, val gone: List<List<String>>, val kept: List<List<String>>,
        val trash: List<List<String>>, val fillers: Set<String>, val verbs: List<Verb>, val off: Set<String> = emptySet(), val nouns: Set<String> = emptySet(),
        val endings: String? = null, val own: Set<String> = emptySet(), val both: Set<String> = emptySet(), val fresh: List<List<String>> = emptyList(),
        val headings: Set<String> = emptySet(), val every: Set<String> = emptySet(), val tellers: Set<String> = emptySet(),
        val ones: Set<String> = emptySet(), val spared: List<List<String>> = emptyList(), val lasting: Set<String> = emptySet(), val making: Set<String> = emptySet(),
        val looking: Set<String> = emptySet()
    ) {
        /** The words without whom they call and without "could you please". */
        fun opened(words: List<String>): Opened {
            var rest = words
            var isAsked = false
            var isWish = false
            while (true) {
                val opener = favours.firstOrNull { rest.starts(it) }
                val permit = permits.firstOrNull { rest.starts(it) }
                rest = when {
                    opener != null -> rest.drop(opener.size).also { isWish = true }
                    permit != null -> rest.drop(permit.size).also { isAsked = true }
                    rest.size > 1 && (rest.first() in CALLS || rest.first() in fillers) -> rest.drop(1)
                    else -> return Opened(rest, isAsked, isWish)
                }
            }
        }

        /** "Hat **mir** jemand geschrieben", and not "Sag **mir**, wer ...". */
        fun isOwn(said: List<String>): Boolean = said.indices.any { at -> said[at] in own && (at == 0 || kindAt(said, at - 1) == null) }

        fun asks(said: List<String>): Boolean {
            if (isDone(said)) return false
            val first = said.first()
            val second = said.getOrNull(1)
            return first in asking && second !in every || first in leading && second in asking ||
                first in OWN_STATES && second in ASKER ||
                first in states && first !in OWN_STATES && second != null && !isTold(said) && (some.isEmpty() || said.any { it in some }) ||
                // "Brauche ich morgen einen Schirm": the verb before the person.
                second in ASKER && first.endsWith('e') && first !in NO_VERB && said.size > 2
        }

        /** "Do it", "**do remove** it", "had an idea", "did my exercises": starts like a question and is none. */
        private fun isTold(said: List<String>): Boolean = when (said.first()) {
            "do", "dont" -> said[1] in NOT_ASKED || kindAt(said, 1) != null || said[1] in ARTICLES && said.any { it in stating }
            "have", "had" -> said[1] in NOT_ASKED || said[1] in ARTICLES
            "did" -> said[1] in OWN_THINGS && said.drop(2).count { it !in TIMES } < 2
            else -> false
        }

        /**
         * From the clause on that starts with an order, where the first one has none: "Just had an idea,
         * **write it down**". `null` where there is no such clause.
         */
        fun ordered(query: String): String? {
            val clauses = query.split(CLAUSE)
            if (clauses.size < 2) return null
            val at = clauses.indices.firstOrNull { at ->
                val said = opened(AssistantEngine.tokenize(clauses[at])).words
                said.isNotEmpty() && kindAt(said, 0).let { it != null && it != Kind.WISHES }
            } ?: return null
            return if (at == 0) null else clauses.drop(at).joinToString(", ")
        }

        fun isHeaded(said: List<String>): Boolean {
            val at = if (said.first() == "new") 1 else 0
            return said.size > at + 2 && said[at] in headings && said[at + 1] != "list"
        }

        /** "Wie lösche ich ...", "Wo stelle ich ... ein". */
        fun asksWay(said: List<String>): Boolean = ways.any { said.starts(it) } ||
            said.size > 3 && said[0] in HOW && said[2] in ASKER && verbs.firstOrNull { it.stands(said, 1) }.let { it != null && it.kind != Kind.LOOKS }

        /** "Vergiss nicht ...", "Don't let me forget ...": the opposite of forgetting. */
        fun keeps(said: List<String>): Boolean = kept.any { said.has(it) }

        /** "You **don't need to** remind me", "Du **musst** mich **nicht** wecken": what is not to be done any more, or not this time. */
        fun spares(said: List<String>): Boolean = spared.any { phrase ->
            var at = -1
            phrase.all { word -> (at + 1..minOf(at + MOST_SPARED, said.lastIndex)).firstOrNull { said[it] == word }?.also { at = it } != null }
        }

        fun aimOf(said: List<String>, isWish: Boolean = false): AssistantAim? {
            var found: Kind? = null
            var from = 0
            said.indices.forEach { at ->
                val kind = kindAt(said, at) ?: return@forEach
                // "I have to **go to** the bakery" is no way to the app's bakery.
                if (kind == Kind.OPENS && isWish && at == 0 && said[at] in GOING) return@forEach
                when (kind) {
                    Kind.CARRIES, Kind.SENDS -> return when {
                        found == Kind.LOOKS && !isJoined(said, at) || found == Kind.OPENS && at == from + 1 -> AssistantAim.LOOK
                        isGone(said) -> AssistantAim.TAKE
                        else -> AssistantAim.MAKE
                    }
                    // "Put **cancel** the gym in my calendar": what is put on a list may be anything.
                    Kind.TAKES -> if (found != Kind.PUTS || !isListed(said, at) && (endings == null || !said[at].endsWith(endings) || at == said.lastIndex)) return AssistantAim.TAKE
                    Kind.MAKES -> if (found != Kind.LOOKS && (found != Kind.OPENS || at > from + 1) || isJoined(said, at)) {
                        return if (isGone(said) || at > 0 && closing(said) == Kind.TAKES) AssistantAim.TAKE else AssistantAim.MAKE
                    }
                    Kind.LOOKS, Kind.OPENS, Kind.PUTS -> if (found == null || found == Kind.WISHES) { found = kind; from = at }
                    Kind.WISHES -> if (found == null) found = kind
                }
            }
            return when {
                found == Kind.OPENS && fresh.any { said.has(it) } -> AssistantAim.MAKE
                found == Kind.LOOKS || found == Kind.OPENS -> AssistantAim.LOOK
                isGone(said) || found == Kind.PUTS && trash.any { said.has(it) } -> AssistantAim.TAKE
                found == Kind.PUTS -> AssistantAim.MAKE
                else -> null
            }
        }

        /**
         * The words up to what is kept or sent, and what it is sent as: "write **a note** that ...", "**per
         * Mail**". Of several clauses the one with the order: "I'm in a meeting, **mute the phone**".
         */
        fun headsOf(clauses: List<List<String>>): List<String> {
            val at = if (clauses.size < 2) -1 else clauses.indexOfFirst { clause -> clause.indices.any { kindAt(clause, it) != null } }
            val said = when {
                at < 0 -> clauses.flatten()
                // "**Check**, whether Jan has written": what is to be seen stands behind the comma.
                at < clauses.lastIndex && clauses[at].size <= MOST_LOOKING && clauses[at].indices.mapNotNull { kindAt(clauses[at], it) }.all { it == Kind.LOOKS } ->
                    clauses[at] + clauses[at + 1]
                else -> clauses[at]
            }
            // "Don't let me forget" - to call the bank.
            kept.firstNotNullOfOrNull { phrase -> said.windowed(phrase.size).indexOf(phrase).takeIf { it >= 0 }?.plus(phrase.size) }?.let { return said.take(it) }
            val from = said.indices.firstOrNull { kindAt(said, it).let { kind -> kind == Kind.CARRIES || kind == Kind.SENDS } } ?: return said
            val behind = if (kindAt(said, from) == Kind.CARRIES) emptyList() else (from + 1..minOf(from + MOST_OBJECT, said.lastIndex)).map { said[it] }
            return said.take(from + 1) + behind + (from + 1..said.lastIndex).filter { said[it - 1] in AS }.map { said[it] }
        }

        /** "**I** went for a walk", "**Jestem** w kinie" - and not "I **need** my appointments". */
        fun tells(said: List<String>): Boolean = isDone(said) ||
            said.any { it in tellers } && said.none { it in PUT_AWAY } && said.indices.none { kindAt(said, it) == Kind.WISHES } && MEANING.none { said.has(it) }

        /** Whether something goes **on** a list behind [at], and not off it: "in den Kalender", "on my list". */
        private fun isListed(said: List<String>, at: Int): Boolean =
            (at + 1..said.lastIndex).any { said[it] in LISTS && (maxOf(at + 1, it - MOST_BEFORE_LIST) until it).any { onto -> said[onto] in ONTO } }

        /** "Don't cancel it", "bitte nicht löschen", "lösch sie nicht", "nie usuwaj", "nemaž": taking away is said, and refused. */
        fun forbids(said: List<String>): Boolean = !spares(said) && said.indices.any { at ->
            val bare = said[at].removePrefix("ne")
            when {
                bare != said[at] && bare in lasting -> true
                said[at] in lasting -> isRefusedBefore(said, at)
                // "Die Notiz kann **nicht weg**".
                at == said.lastIndex && at > 0 && said[at] in off -> said[at - 1] in NEVER
                isNounAt(said, at) -> false
                else -> verbs.firstOrNull { it.stands(said, at) }?.let { verb ->
                    // "Weck mich nicht" takes something away **by** its "nicht".
                    verb.kind == Kind.TAKES && said[at] !in NEVER && verb.behind.none { it in NEVER } && (isRefusedBefore(said, at) || endings != null && isRefusedBehind(said, at))
                } == true
            }
        }

        /** The same for putting something down and for sending it: "don't add it", "schick ihr nichts", "nic neposílej". */
        fun forbidsMaking(said: List<String>): Boolean = !keeps(said) && said.none { it in ANY_MORE } && said.indices.any { at ->
            val bare = said[at].removePrefix("ne")
            when {
                bare != said[at] && bare in making -> true
                said[at] in making -> isRefusedBefore(said, at)
                else -> kindAt(said, at) in PUTTING && (isRefusedBefore(said, at) || endings != null && (said.size <= SHORT || said.last() in ON) && isRefusedBehind(said, at))
            }
        }

        /** And for showing and opening: "don't open it", "zeig mir bloß **keine** Termine", "ne**ukazuj**" - and not "I can't see my photos". */
        fun forbidsLooking(said: List<String>): Boolean = !keeps(said) && said.none { it in ANY_MORE || it in ABLE } && said.indices.any { at ->
            val bare = said[at].removePrefix("ne")
            when {
                bare != said[at] && bare in looking -> true
                said[at] in looking -> isRefusedBefore(said, at)
                kindAt(said, at) !in LOOKING -> false
                // "I **don't see** my photos" is what somebody misses.
                isRefusedBefore(said, at) -> at < 2 || said[at - 1] == "to" || said[at - 2] !in SELVES
                endings == null -> false
                at == said.lastIndex -> said.first() in NEVER
                // "Öffne **nicht** die Fotos", but "zeig mir **keine erledigten** Aufgaben" wants the others, and "zeig mir,
                // **was** ich **nicht** habe" all of that.
                else -> at == 0 && said.none { it in asking } && (1..said.lastIndex).any {
                    val left = said.lastIndex - it
                    val next = said.getOrNull(it + 1)
                    said[it] in NO_ONE && left <= 1 || said[it] == "nicht" &&
                        (left == 0 || left == 1 && (next in off || next in ON || next in AT_ONCE || next in STAYING) || left == 2 && next in nouns)
                }
            }
        }

        /** "**Nicht** gleich löschen", "I'm **not** going to cancel". */
        private fun isRefusedBefore(said: List<String>, at: Int): Boolean {
            var before = at - 1
            while (before >= 0 && said[before] in AT_ONCE) before--
            if (said.getOrNull(before) == "to") {
                before--
                while (before >= 0 && said[before] in INTENDING) before--
            }
            // "**Can't you** cancel it" asks for it.
            return said.getOrNull(before) in NEVER && !(said[before] in CANT && said[before + 1] == "you")
        }

        /** "Lösch sie **nicht**", "Sag den Termin **nicht** ab", "Lösch **keine** Notizen". */
        private fun isRefusedBehind(said: List<String>, at: Int): Boolean = at == 0 && (1..said.lastIndex).any {
            said[it] in NO_ONE || said[it] == "nicht" && said.getOrNull(it + 1).let { next -> next == null || next in off || next in AT_ONCE || next in STAYING || next in ON && it + 1 == said.lastIndex }
        }

        fun addsDoing(said: List<String>): Boolean = said.indices.any { at ->
            kindAt(said, at).let { it == Kind.MAKES || it == Kind.PUTS || it == Kind.SENDS } && (at + 1..said.lastIndex).any { said[it] in BUYING }
        }

        /** The verb that sends something and the few words that say what, where still more follows. */
        fun orderOf(said: List<String>): List<String>? {
            val from = said.indices.firstOrNull { kindAt(said, it) != null }?.takeIf { kindAt(said, it) == Kind.SENDS } ?: return null
            return if (said.size > from + MOST_ORDER) said.subList(from, from + MOST_ORDER) else null
        }

        fun orders(said: List<String>): Boolean = said.size > 1 && kindAt(said, 0) != null

        /**
         * "**Eine** Notiz bitte", "I need **another** timer for the eggs": one more of a thing, and no verb. Not one
         * there is already, "ein Foto **von** gestern", and nothing that is told: "Ein Kuchen **steht** im Ofen".
         */
        fun asksForOne(said: List<String>): Boolean {
            val wish = said.indices.firstOrNull { kindAt(said, it) == Kind.WISHES }
            val rest = said.drop(if (wish == null) 0 else wish + 1).dropWhile { it in MORE }
            if (rest.size < 2 || rest.first() !in ones) return false
            val behind = rest.drop(2).indexOfFirst { it in WHEREFORE }
            return if (behind < 0) rest.size <= MOST_NAMED else behind + 2 <= MOST_NAMED
        }

        /** The one thing somebody needs who names nothing else: the contract of "I need **my contract**". */
        fun asksForThat(said: List<String>): String? {
            val wish = said.indices.firstOrNull { kindAt(said, it) == Kind.WISHES } ?: return null
            val rest = said.drop(wish + 1).dropWhile { it in MORE }.takeWhile { it !in WHEREFORE }
            return rest.lastOrNull()?.takeIf { rest.size in 2..MOST_NAMED && rest.first() in THOSE }
        }

        private fun kindAt(said: List<String>, at: Int): Kind? = if (isNounAt(said, at)) null else verbs.firstOrNull { it.stands(said, at) }?.kind

        /** Only where both are common: German has few such words, and English hardly any other. */
        fun isVerbalNoun(said: List<String>, at: Int): Boolean = both.isNotEmpty() && at > 0 && said[at] in both && said[at - 1] in nouns

        /** "My **plan**", "I **read** today", but "how do I **change** it". */
        private fun isNounAt(said: List<String>, at: Int): Boolean = when {
            // "**Mail** von Rachel checken": the verb at the end is the order.
            at == 0 -> said[0] in both && said.size > 1 && endings != null && said.last().endsWith(endings) && closing(said) != null
            // "My work **schedule**", "the training **plan**": nothing in front of it that would order or ask.
            at == said.lastIndex && at > 1 && said[0] in nouns && said[0] !in DOERS && (1 until at).none { said[it] in stating || said[it] in DOERS || kindAt(said, it) != null } ->
                verbs.firstOrNull { it.stands(said, at) }?.kind.let { it == Kind.MAKES || it == Kind.SENDS }
            said[at - 1] !in nouns || both.isNotEmpty() && said[at] !in both -> false
            else -> said[at - 1] !in DOERS || said.getOrNull(at - 2) !in HELPERS
        }

        /** "Eier kaufen von der Liste **löschen**": the verb at the end is the order. */
        private fun closing(said: List<String>): Kind? = verbs.firstOrNull { it.stands(said, said.lastIndex) }?.kind

        private fun isGone(said: List<String>): Boolean = gone.any { said.has(it) }

        /** Whether an "and" stands right before the verb, or at most two words before it. */
        private fun isJoined(said: List<String>, at: Int): Boolean = (maxOf(0, at - 2) until at).any { said[it] in JOINING }
    }

    private fun words(text: String): Set<String> = text.split(' ', ',').filter { it.isNotBlank() }.toSet()

    private fun phrases(text: String): List<List<String>> =
        text.split(',').map { it.trim().split(' ') }.sortedByDescending { it.size }

    private fun row(
        kind: Kind, words: String, behind: String = "", next: String = "", isFirst: Boolean = false, isClosing: Boolean = false, before: String = "", then: String = ""
    ) = Verb(kind, words(words), words(behind), words(next), isFirst, isClosing, words(before), words(then))

    /** The forms a German order or wish puts a verb in, from its stem. */
    private fun german(
        kind: Kind, stems: String, behind: String = "", next: String = "", isFirst: Boolean = false, isClosing: Boolean = false, before: String = "", then: String = ""
    ) = Verb(
        kind, words(stems).flatMap { listOf(it, it + "e", it + "en", it + "n", it + "st", it + "t") }.toSet(), words(behind), words(next), isFirst, isClosing,
        words(before), words(then)
    )

    /** What says no to the verb behind it, and what may stand between the two. */
    private val NEVER = words("nicht nie niemals not dont don never cant cannot wont shouldnt mustnt didnt kein keine keinen nichts nix ne nikdy nigdy nic")
    private val NO_ONE = words("kein keine keinen nichts niemand niemanden niemandem")
    private val CANT = words("cant cannot")
    private val AT_ONCE = words("gleich sofort jetzt schon einfach noch wieder doch ja davon just ever even you dare t yet teraz jeszcze jen")
    private val INTENDING = words("going want wanted need have like planning supposed allowed ready you me us")
    private val STAYING = words("mehr und bitte")
    private val PUTTING = setOf(Kind.MAKES, Kind.PUTS, Kind.SENDS, Kind.CARRIES)
    private val LOOKING = setOf(Kind.LOOKS, Kind.OPENS)

    /** "Ruf Oma nicht **an**", but "stell den Wecker nicht **vor** sieben". */
    private val ON = words("an ein auf ab vor")

    /** What somebody cannot do is nothing they refuse: "ich **kann** meine Termine nicht sehen". */
    private val ABLE = words("kann koennen konnte cant cannot couldnt can could moge moglem nemuzu nemohu nejde")
    private val SELVES = words("i we ich wir")

    /** What is wanted instead: "ruf nicht Oma an, **sondern** Opa". */
    private val RATHER = words("sondern lieber stattdessen but instead rather tylko lecz ale zamiast nybrz radeji misto")

    /** "Erinner mich **nicht mehr** daran": something there is already is to stop. */
    private val ANY_MORE = words("mehr anymore more longer juz wiecej uz")

    /** "Schick ihr **nichts**", but "schreib Anna ich komme heute **nicht**". */
    private const val SHORT = 4

    /** What a thing is put on or into that an app keeps: "in den **Kalender**", "**on** my list". */
    private val LISTS = words(
        "kalender liste einkaufsliste merkzettel einkaufszettel zettel calendar list agenda schedule diary kalendarza kalendarz listy liste liscie kalendare kalendar seznam seznamu diare"
    )
    private val ONTO = words("in auf on to onto into do na w v")
    private const val MOST_BEFORE_LIST = 3

    /** What stands before the way something is sent or kept: "**per** Mail", "**as** a note". */
    private val AS = words("per via by als as jako")

    /** Within how many words the next one of "brauchst ... mir ... nicht" stands. */
    private const val MOST_SPARED = 8

    /** Within how many words behind "send" what is sent is named: "send Mike a quick **email**". */
    private const val MOST_OBJECT = 3

    /** How many words an order to look has that says behind a comma what for: "Schau mal bitte nach, ob ...". */
    private const val MOST_LOOKING = 4

    /** How many words say so together: "send an email to mum". */
    private const val MOST_ORDER = 5

    /** Who says that they once kept a thing is looking for it: "Ich hatte mir mal eine Seite **gespeichert**". */
    private val PUT_AWAY = words(
        "gespeichert notiert aufgeschrieben abgelegt gemerkt vermerkt saved wrote written noted stored bookmarked zapisalem zapisalam zanotowalem zanotowalam " +
            "zachowalem zachowalam zapsal zapsala ulozil ulozila poznamenal poznamenala"
    )

    private val ONCE_UPON = words("hatte hatten mal irgendwo had somewhere once ages gdzies kiedys mialem mialam nekde kdysi kdesi")

    /** Whoever says what they mean wants that: "No, **I mean** the calendar". */
    private val MEANING = phrases("ich meine,ich meinte,wir meinen,i mean,i meant,mam na mysli,chodzi mi,chodzilo mi,mam na mysli,myslim,myslel jsem,myslela jsem")

    /** What one does with things one buys, in the shape it has behind another verb: "add **buy** milk". */
    private val BUYING = words("buy kaufen einkaufen besorgen holen kupic koupit")

    /** Whom a sentence may be addressed to before it says anything. */
    private val CALLS = words("hey hi hallo hello ok okay olly siri alexa google cortana jarvis bixby computer assistent assistant asystent asystencie asistent hej czesc ahoj yo")

    /** One of a thing, and at most one word that says which: "eine neue Notiz". */
    private const val MOST_NAMED = 3
    private val MORE = words("noch mal just still jeszcze jeste")

    /** What says that there is only the one. */
    private val THOSE = words("den die das meinen meine mein unseren unsere unser the my our")

    /** What a thing is asked for with that is not there yet: when it is to be, and what for. */
    private val WHEREFORE = words(
        "bitte fuer auf um am in mit bis gegen ab heute morgen uebermorgen please for at on with by until to today tomorrow tonight " +
            "prosze na o w we dla do jutro dzis dzisiaj pojutrze prosim pro v ve s zitra dnes pozitri"
    )

    /** What may follow the small word that closes a German order: "schalte ihn aus **und** ...". */
    private val CLOSING = words("und bitte wenn weil damit denn aber danke dann falls sobald haben")
    private val JOINING = words("und and i a oraz then dann")

    /** "Have that removed", "Do it": the verb of a question, and none. */
    private val NOT_ASKED = words("it this that to not")
    private val ARTICLES = words("a an the")
    private val OWN_THINGS = words("my our the some all")
    private val TIMES = words("today yesterday already just now again tonight this morning evening afternoon night")
    private val ASKER = words("ich wir")

    /** "How **do I** change it": what makes a verb of the word behind the person. */
    private val DOERS = words("i we you")
    private val HELPERS = words("do does did can could should would may must")
    private val GOING = words("go")

    /** "Hab heute meditiert" tells, "Hab ich heute meditiert" asks. */
    private val OWN_STATES = words("habe hab bin war muss hatte weiss kenne")
    private val HOW = words("wie wo")
    private val NO_VERB = words("moechte haette wuerde wolle heute danke bitte aufgabe ausgabe wenne sache")

    private val GERMAN = Grammar(
        spared = phrases("brauchst mich nicht,brauchst mir nicht,musst mich nicht,musst mir nicht"),
        favours = phrases(
            "kannst du,kann du,koenntest du,wuerdest du,magst du,willst du,koennen sie,koennten sie,wuerden sie,ich moechte dass du,ich will dass du," +
                "ich haette gern dass du,ich haette gerne dass du,sei so gut und,sei so lieb und,waeren sie so freundlich und wuerden,ist es moeglich," +
                "waere es moeglich,gibt es einen weg,gibt es eine moeglichkeit,ich wuerde gern,ich wuerde gerne,ich moechte gern,ich moechte gerne,ich moechte," +
                "ich will,ich haette gern,ich haette gerne,ich muss,hilf mir,hilfst du mir"
        ),
        permits = phrases("kann ich,koennte ich,darf ich,koennen wir"),
        ways = phrases("wie kann ich,wie kann man"),
        asking = words(
            "was wann wie wo wer wem wen wessen welche welcher welches welchen welchem wieviel wieviele warum wieso weshalb woher wohin womit worum " +
                "worueber wofuer woran irgendwelche irgendwas irgendetwas ob"
        ),
        leading = words("um zu an in bis seit ab von mit auf fuer bei nach aus ueber wegen unter gegen"),
        states = words(
            "habe hab hast hat haben gibt gibts ist sind war waren bin muss muesste muessen soll sollte darf steht stehen kommt kommen wird werden " +
                "wurde wurden wartet laeuft klingelt faellt findet lebt wohnt hatte hatten kenne kennst kennt weiss weisst stimmt braucht regnet"
        ),
        some = emptySet(),
        shown = words(
            "alle meine mein neueste neuesten aktuelle aktuellen anstehende kommende heutige letzte letzten saemtliche status details infos informationen " +
                "uebersicht ueberblick zusammenfassung"
        ),
        stating = words("hat haben habe ist sind war waren kann koennen soll sollen muss muessen wird werden wurde wurden darf hatte"),
        gone = phrases("nicht mehr,nicht laenger,keine mehr,keinen mehr,kein mehr,findet nicht statt,nicht statt"),
        kept = phrases("vergiss nicht,nicht vergessen,vergesst nicht,nicht zu vergessen,nicht vergesse,keinen fall vergessen,will ich behalten,moechte ich behalten"),
        trash = phrases("in den papierkorb,in papierkorb,in den muell,als geloescht,frei,als abgesagt"),
        fillers = words("bitte mal also so na ja nun und dann doch eben schnell kurz einfach jetzt"),
        off = words("aus weg ab raus"),
        tellers = words("ich wir"),
        ones = words("ein eine einen"),
        own = words("ich mir mich mein meine meinen meinem meiner meines wir uns unser unsere unseren unserem unserer"),
        nouns = words(
            "der die das den dem des ein eine einen einem einer mein meine meinen meinem meiner dein deine deinen deinem deiner unser unsere unseren unserem " +
                "unserer kein keine keinen keiner diese dieser dieses diesen diesem jede jeder jedes jeden jedem alle aller zur zum im am vom"
        ),
        both = words("liste listen mail mails email emails plan plane post suche frage ruf anruf antwort stelle trage lade stopp start check teil teile streich beginn import"),
        fresh = phrases("eine neue,einen neuen,ein neues,eine leere,einen leeren,ein leeres"),
        endings = "en",
        verbs = listOf(
            german(Kind.TAKES, "mach", behind = "weg leer schluss", isClosing = true),
            german(Kind.MAKES, "stopp", behind = "mit zeit"),
            german(Kind.MAKES, "mach", behind = "termin treffen verabredung besprechung meeting date"),
            german(Kind.TAKES, "schalt stell mach dreh knips", behind = "aus ab weg leer", isClosing = true),
            german(Kind.MAKES, "schalt stell mach dreh knips", behind = "ein an", isClosing = true),
            german(Kind.TAKES, "sag blas brich", behind = "ab", isClosing = true),
            german(Kind.TAKES, "nimm nehm schmeiss wirf werf hol raeum tu setz", behind = "raus runter weg herunter leer zurueck", isClosing = true),
            german(Kind.MAKES, "nimm nehm", behind = "auf ein rein hinzu", isClosing = true),
            german(Kind.TAKES, "nimm nehm", behind = "von vom aus"),
            row(Kind.TAKES, "nehmen", before = "von vom aus"),
            german(Kind.TAKES, "weck", behind = "nicht"),
            german(Kind.TAKES, "hoer", behind = "auf"),
            german(Kind.TAKES, "werd", behind = "los"),
            row(Kind.TAKES, "faellt fallen", behind = "aus flach", isFirst = false),
            row(Kind.TAKES, "weg raus", isFirst = true),
            row(Kind.TAKES, "weg", next = "haben mit"),
            row(Kind.TAKES, "kann koennen soll sollen", next = "weg raus"),
            german(
                Kind.TAKES, "loesch entfern streich stornier annullier leer bereinig saeuber verwerf verwirf beseitig deaktivier zerstoer ignorier tilg widerruf " +
                    "ausschalt abschalt ausstell abstell ausmach absag loswerd wegmach rauswerf rausnehm abbrech beend stopp anhalt vergiss durchstreich kuendig " +
                    "zuruecksetz zurueckzieh zuruecknehm auszuschalt abzuschalt abzusag loszuwerd"
            ),
            row(Kind.TAKES, "storno weglassen wegwerfen wegschmeissen geloescht abgesagt entfernt storniert rueckgaengig schluss"),
            german(Kind.LOOKS, "sag erzaehl nenn schick send gib geb", next = "mir uns", behind = "was wann wie wo wer welche welcher welches welchen ob wem worum wieviel"),
            german(Kind.CARRIES, "sag gib geb schick send", behind = "bescheid zeichen erinnerung meldung hinweis warnung"),
            german(Kind.CARRIES, "sag", next = "mir uns", behind = "minuten minute stunde stunden"),
            german(Kind.CARRIES, "sag", next = "mir uns", behind = "dass"),
            german(Kind.LOOKS, "schick send", next = "mir uns"),
            german(Kind.LOOKS, "sag erzaehl nenn gib geb", next = "mir uns bitte die das"),
            row(Kind.LOOKS, "sagen sagst nennen erzaehlen erklaeren mitteilen geben verraten", before = "mir uns"),
            german(Kind.LOOKS, "teil", next = "mir uns"),
            german(Kind.SENDS, "teil", isFirst = true),
            german(Kind.LOOKS, "informier", next = "mich uns"),
            german(Kind.CARRIES, "informier"),
            german(Kind.TAKES, "halt", behind = "an", isClosing = true),
            german(Kind.CARRIES, "halt", behind = "fest"),
            german(Kind.LOOKS, "lass", next = "mich uns", behind = "wissen hoeren sehen"),
            german(Kind.CARRIES, "lass", behind = "wissen"),
            german(Kind.LOOKS, "ruf", behind = "ab auf"),
            german(Kind.LOOKS, "halt", behind = "laufenden"),
            german(Kind.LOOKS, "hol"),
            german(Kind.LOOKS, "list", isFirst = true),
            german(Kind.LOOKS, "list les lies", behind = "auf vor"),
            german(Kind.MAKES, "zaehl", behind = "herunter runter rueckwaerts"),
            german(Kind.MAKES, "hak", behind = "ab"),
            german(Kind.MAKES, "zeichn nehm nimm", behind = "auf", isClosing = true),
            german(Kind.MAKES, "abhak"),
            german(Kind.CARRIES, "markier", behind = "erledigt fertig"),
            german(Kind.OPENS, "oeffn aufmach"),
            german(
                Kind.LOOKS, "zeig pruef ueberpruef check schau guck nachseh nachschau nachguck seh sieh nenn erzaehl les lies vorles auflist " +
                    "find such durchsuch abruf aufruf anzeig beschreib herausfind anseh anschau wiss vorspiel abhoer anhoer raussuch heraussuch " +
                    "nachles nachschlag durchseh kontrollier empfehl empfiehl definier erklaer berechn rechn zaehl"
            ),
            row(Kind.MAKES, "hinzugefuegt aufgenommen eingetragen aufstehen aufwachen eintragen eintrage planen plane teile teilen"),
            row(Kind.SENDS, "mail email plan", isFirst = true),
            german(Kind.SENDS, "ruf", behind = "an"),
            german(Kind.CARRIES, "erinner merk vermerk sag frag anruf"),
            german(Kind.SENDS, "notier schreib schick verschick send versend antwort beantwort maile twitter post verfass aufschreib"),
            german(
                Kind.MAKES, "fueg hinzufueg erstell leg trag einstell buch reservier vereinbar aufnehm speicher weck wecke kauf ergaenz richt einricht " +
                    "kreier wiederhol lad einlad bestell organisier koordinier kopier import anleg vormerk festhalt starte beginn " +
                    "blockier platzier hinterleg benachrichtig einplan diktier erfass festleg eingeb aufnimm nachtrag nachpfleg nachbuch"
            ),
            german(Kind.PUTS, "setz stell mach nimm nehm verschieb verleg aender aktualisier bearbeit pack tu markier"),
            german(Kind.WISHES, "brauch moecht muss will")
        )
    )

    private val ENGLISH = Grammar(
        spared = phrases("dont need to remind me,dont have to remind me,dont need to wake me,dont have to wake me,no need to remind,no need to wake,dont need to tell me,stop reminding me"),
        favours = phrases(
            "can you,could you,would you,will you,can u,i want you to,i need you to,i would like you to,i d like you to,would you mind,go ahead and," +
                "may i ask you to,can i ask you to,can i get you to," +
                "is it possible to,is there a way to,be so kind and,i would like to,i d like to,i want to,i wanna,i would like,i d like,i want,try to," +
                "help me,make sure to,let s,i need to,i have to"
        ),
        permits = phrases("can i,could i,may i,can we"),
        ways = phrases("how do i,how can i,how to,how do you,how would i,where do i,where can i"),
        asking = words("what whats when whens where wheres who whos whom whose which why how any anything anyone whether if"),
        leading = words("at on in by from with for about to until since of"),
        states = words("do does did is are was were am has have had should shall will don dont doesn doesnt didn didnt isn isnt aren arent"),
        some = emptySet(),
        shown = words("all my latest upcoming recent newest current today status details info information summary overview events emails"),
        stating = words("is are was were has have had needs need should can will turns turned"),
        gone = phrases("dont need,do not need,no longer,not need,any longer,any more,anymore,cant make,cannot make,can not make,not happening"),
        kept = phrases("dont let me forget,do not let me forget,dont forget,do not forget,never forget,not to forget,mustnt forget,must not forget,cant forget,cannot forget,shouldnt forget"),
        trash = phrases("to trash,to the trash,in the trash,in the bin,to the bin,as cleared,as canceled,as cancelled"),
        fillers = words("please pls just now and then quickly well so"),
        off = words("off gone"),
        tellers = words("i we"),
        ones = words("a an another one"),
        own = words("i me my mine we us our ours"),
        nouns = words("my the a an this that these those your his her our their any all new next last of no i we they he she"),
        fresh = phrases("a new,up new,an empty,a blank"),
        headings = words("memo reminder task todo errand note"),
        verbs = listOf(
            row(Kind.MAKES, "check tick cross", next = "off"),
            row(Kind.MAKES, "check tick mark", behind = "off done complete completed finished"),
            row(Kind.TAKES, "turn switch shut", behind = "off"),
            row(Kind.CARRIES, "drop", next = "a me him her them"),
            row(Kind.TAKES, "cross strike scratch wipe cut drop taken", behind = "off out from away"),
            row(Kind.TAKES, "take", behind = "off list calendar schedule agenda"),
            row(Kind.TAKES, "not dont never", next = "wake"),
            row(Kind.TAKES, "get", behind = "rid"),
            row(Kind.TAKES, "call", behind = "off"),
            row(Kind.TAKES, "throw", behind = "away out"),
            row(Kind.TAKES, "make", behind = "blank empty"),
            row(Kind.TAKES, "free clean", behind = "up schedule calendar list day"),
            row(
                Kind.TAKES, "delete remove cancel cancels clear erase wipe discard scrap disable deactivate stop dismiss unset undo empty trash destroy drop revoke abort " +
                    "eliminate withdraw kill deleting removing cancelling canceling clearing deleted removed cancelled canceled silenced reset ignore " +
                    "disregard skip forget abolish deletion"
            ),
            row(Kind.CARRIES, "give send", behind = "reminder notice notification alert warning heads shout nudge"),
            row(Kind.CARRIES, "nudge ping", next = "me us"),
            row(Kind.CARRIES, "get put", behind = "phone line", isClosing = true),
            row(Kind.LOOKS, "tell", next = "me us", then = "what whats which who where why how if whether the my our all about any some"),
            row(Kind.CARRIES, "tell remind", next = "me us", behind = "to minutes minute hour hours that"),
            row(Kind.LOOKS, "tell give show send remind email text", next = "me us", behind = "what when where who which how if whether whats"),
            row(Kind.CARRIES, "remind", next = "me us"),
            row(Kind.LOOKS, "tell give show send", next = "me us"),
            row(Kind.CARRIES, "let", behind = "minutes minute hour hours that"),
            row(Kind.CARRIES, "let", next = "me us", behind = "know", isClosing = true),
            row(Kind.LOOKS, "let", next = "me us", behind = "know see hear"),
            row(Kind.CARRIES, "let", behind = "know"),
            row(Kind.LOOKS, "pull bring", behind = "up"),
            row(Kind.OPENS, "go", next = "to through over", isFirst = true),
            row(Kind.OPENS, "get take bring", next = "me us", then = "to"),
            row(Kind.LOOKS, "look", next = "up at for into in over through"),
            row(Kind.LOOKS, "get", next = "my all the latest any"),
            row(Kind.MAKES, "count", behind = "down"),
            row(Kind.LOOKS, "play list count name access", isFirst = true),
            row(Kind.MAKES, "confirm", next = "that"),
            row(Kind.OPENS, "open"),
            row(Kind.LOOKS, "see", next = "my all what if which any when how who whats whether everything their his her"),
            row(
                Kind.LOOKS, "show check read display find search view hear describe explain verify confirm fetch provide know recite " +
                    "refresh retrieve inform browse checking locate recommend define calculate convert"
            ),
            row(Kind.LOOKS, "email mail text message", next = "from about", isFirst = true),
            row(Kind.SENDS, "email mail text message", isFirst = true),
            row(Kind.SENDS, "email text", next = "him her them my mom dad everyone the"),
            row(Kind.CARRIES, "remind tell ask reminding"),
            row(Kind.SENDS, "send write reply respond answer note jot forward tweet post call ring phone"),
            row(
                Kind.MAKES, "add create make schedule plan book arrange save store enter insert include wake start begin compose draft shoot repeat notify " +
                    "alert organize organise invite log record append prepare block reserve order buy generate setup initiate build keep remember scheduling " +
                    "adding sending input added set setting place"
            ),
            row(Kind.PUTS, "put move mark reschedule change edit update rename shift postpone push alter modify extend turn"),
            row(Kind.WISHES, "need needs")
        )
    )

    private val POLISH = Grammar(
        spared = phrases("nie musisz mnie,nie musisz mi,nie trzeba mnie,nie trzeba mi"),
        lasting = words("usuwaj usuwac kasuj kasowac odwoluj odwolywac anuluj anulowac wylaczaj wylaczac zatrzymuj zatrzymywac wyrzucaj wyrzucac wykreslaj skreslaj przerywaj czysc wymazuj"),
        making = words("wysylaj wysylac pisz pisac dzwon dzwonic dodawaj dodawac zapisuj zapisywac ustawiaj ustawiac wpisuj wpisywac wrzucaj notuj wlaczaj wlaczac uruchamiaj uruchamiac"),
        looking = words("otwieraj otwierac pokazuj pokazywac wyswietlaj wyswietlac"),
        favours = phrases(
            "czy mozesz,czy moglbys,czy moglabys,czy mozna,mozesz,moglbys,moglabys,chce zebys,chcialbym zebys,chcialabym zebys,chcialbym,chcialabym,chce," +
                "potrzebuje zebys,zebys,musze,pomoz mi,pomozesz mi,czy pomozesz mi"
        ),
        permits = phrases("czy moge,moge"),
        ways = phrases("jak moge,jak mozna,jak"),
        asking = words(
            "co kiedy gdzie kto kogo komu czyj czyja czyje jaki jaka jakie jakich jakiego jakiej ktory ktora ktore ktorych ktorej ktorego ile ilu " +
                "dlaczego czy czego czym skad dokad czemu jakies jakis"
        ),
        leading = words("o na do od z ze w we przez dla za po u"),
        states = words("mam masz jest sa byl byla bylo byly ma maja pisal pisala napisal napisala dzwonil dzwonila przyszlo przyszla"),
        some = words("jakies jakis jakas jakichs cos ktos"),
        shown = words("wszystkie moje moj moja najnowsze ostatnie nadchodzace aktualne dzisiejsze biezace status szczegoly informacje"),
        stating = words("ma mam jest sa byl byla bylo byly maja powinien powinna powinny musi konczy skonczy"),
        gone = phrases("nie potrzebuje,juz nie,nie potrzebuje juz,nie chce"),
        kept = phrases("nie zapomnij,nie zapomne,nie zapomnialem,nie zapomnialam,nie zapomniec,nie moge zapomniec,nie pozwol,nie daj mi zapomniec"),
        trash = phrases("do kosza,do smietnika,jako wyczyszczone,jako usuniete"),
        fillers = words("prosze no wiec teraz i a tak to"),
        own = words("mam mi mnie moj moja moje moich moim moimi mojej mojego nam nas nasz nasza nasze mamy moge musze"),
        tellers = words("ja my jestem jestesmy ide idziemy jade jedziemy wracam wracamy bylem bylam lubie"),
        fresh = phrases("nowa,nowy,pusta,pusty"),
        ones = words("jeden jedna jedno nowy nowa nowe"),
        every = words("drugi druga drugie trzeci trzecia dwa dwie trzy dzien tydzien miesiac rok godzine godzina poniedzialek wtorek srode czwartek piatek sobote niedziele"),
        verbs = listOf(
            row(Kind.TAKES, "pozbadz pozbyc pozbyj"),
            row(
                Kind.TAKES, "usun usunac skasuj skasowac wykasuj wykasowac anuluj anulowac odwolaj odwolac wyczysc wyczyscic oczysc oczyscic wykresl " +
                    "wykreslic skresl skreslic wyrzuc zlikwiduj wylacz wylaczyc wylaczysz zdejmij wymaz zrezygnuj cofnij dezaktywuj zatrzymaj oproznij odrzuc " +
                    "zniszcz zresetuj zapomnij usuniete usuniety usunieta usunal usunela usuwaj pominmy wycofaj"
            ),
            row(Kind.CARRIES, "daj", behind = "przypomnienie powiadomienie ostrzezenie wiadomosc ze minut minuty godzine godziny"),
            row(Kind.LOOKS, "daj", next = "mi znac"),
            row(Kind.LOOKS, "przeslij przyslij", next = "mi"),
            row(Kind.TAKES, "nie", next = "budz"),
            row(Kind.CARRIES, "powiedz", next = "mi nam", behind = "ze zeby zebym zebysmy"),
            row(Kind.LOOKS, "powiedz", next = "mi nam co kiedy gdzie kto jaki jaka jakie ile ktore czy jak"),
            row(Kind.LOOKS, "powiedziec podac dac", before = "mi nam"),
            row(Kind.LOOKS, "poinformuj", next = "mnie nas"),
            row(Kind.CARRIES, "poinformuj"),
            row(Kind.OPENS, "otworz otworzyc"),
            row(Kind.CARRIES, "powiedz przekaz", behind = "ze zeby"),
            row(
                Kind.LOOKS, "pokaz pokazac sprawdz sprawdzic powiedz podaj wymien przeczytaj odczytaj czytaj wyswietl znajdz wyszukaj poszukaj szukaj " +
                    "opowiedz zobacz zobaczyc wylistuj wiedziec przejrzyj odswiez opisz przedstaw dowiedziec odszukaj wypisz " +
                    "przeczytac znalezc widziec uslyszec informuj sprawdzaj daj polec zdefiniuj wyjasnij wskaz przeszukaj ustal szukam"
            ),
            row(
                Kind.SENDS, "wyslij wyslac napisz napisac odpowiedz odpowiedziec odpisz odpisac zanotuj przeslij poslij zadzwon zadzwonic"
            ),
            row(Kind.CARRIES, "przypomnij przypominaj przypomniec zapytaj spytaj pamietaj zapamietaj"),
            row(
                Kind.MAKES, "dodaj dodac stworz stworzyc utworz utworzyc zrob zrobic zapisz zapisac wpisz wpisac ustaw ustawic nastaw nastawic umow umowic " +
                    "zaplanuj zaplanowac zorganizuj zorganizowac obudz obudzic budz budzic zbudz dopisz zarezerwuj kup kupic zamow wlacz uruchom wprowadz umiesc wstaw " +
                    "powtorz powtarzaj przygotuj zachowaj powiadom powiadomic wrzuc dolacz skopiuj nagraj rozpocznij zacznij wybierz dodana dodane dodany " +
                    "opublikuj zapostuj zatweetuj wstac zarejestruj"
            ),
            row(Kind.PUTS, "przeloz przesun przenies zmien zmienic edytuj zaktualizuj uaktualnij zaznacz oznacz"),
            row(Kind.WISHES, "potrzebuje musze")
        )
    )

    private val CZECH = Grammar(
        spared = phrases("nemusis me,nemusis mi,netreba me,netreba mi"),
        lasting = words("maz mazat rus rusit vypinej vypinat zastavuj zastavovat odstranuj odstranovat vymazavej ukoncuj vyhazuj zahazuj stornuj skrtej vyskrtavej odebirej smaz zrus vypni"),
        making = words("posilej posilat pis psat volej volat pridavej pridavat zapisuj zapisovat nastavuj nastavovat posli napis pridej zapis nastav zavolej zapinej zapinat zapni spoustej spoustet"),
        looking = words("otvirej otvirat otevirej oteviraj ukazuj ukazovat zobrazuj zobrazovat"),
        favours = phrases(
            "muzes,mohl bys,mohla bys,mohl,mohla,chci abys,chtel bych abys,chtela bych abys,chtel bych,chtela bych,chci,musim,pomoz mi,pomuzes mi"
        ),
        permits = phrases("muzu,mohu,mohl bych,mohla bych"),
        ways = phrases("jak muzu,jak mohu,jak se da"),
        asking = words(
            "co kdy kde kdo koho komu ktery ktera ktere kterych jaky jaka jake jakych jakou kolik proc jak ci cim ceho odkud kam jestli zda nejake nejaky"
        ),
        leading = words("v ve na do od z ze s se o za po u pro"),
        states = words("mam mas je jsou byl byla bylo byly ma maji mame prisel prisla prislo psal psala napsal napsala volal volala"),
        some = words("nejake nejaky nejaka nejakou nejakych neco nekdo jeste uz"),
        shown = words("vsechny moje muj nejnovejsi posledni nadchazejici aktualni dnesni stav podrobnosti informace"),
        stating = words("ma mam je jsou byl byla bylo byly maji musi bude slavi oslavi"),
        gone = phrases("uz nepotrebuji,uz nepotrebuju,nepotrebuji,nepotrebuju,uz nechci"),
        kept = phrases("nezapomen,at nezapomenu,nezapomenu,nezapomenout,nesmim zapomenout,nenech me zapomenout"),
        trash = phrases("do kose"),
        fillers = words("prosim tak ted hned a no"),
        own = words("mam mi me mne muj moje moji mych mym mymi mou moja nam nas nase nasi mame muzu musim"),
        tellers = words("ja jsem jsme jdu jdeme jedu jedeme vracim"),
        fresh = phrases("novy,novou,prazdny,prazdnou"),
        ones = words("jeden jednu jedno novy novou nove"),
        every = words("druhy druhou druhe treti dva dve tri den tyden mesic rok hodinu pondeli utery stredu ctvrtek patek sobotu nedeli"),
        verbs = listOf(
            row(Kind.TAKES, "zbav", behind = "me"),
            row(Kind.TAKES, "zbavit"),
            row(
                Kind.TAKES, "smaz smazat vymaz vymazat odstran odstranit zrus zrusit vyskrtni skrtni odeber odebrat vypni vypnout vycisti " +
                    "vyprazdni zahod vyhod stornuj stornovat zastav ukonci nebud nevzbud"
            ),
            row(Kind.CARRIES, "dej", behind = "ze minut minuty hodinu hodiny hodin"),
            row(Kind.CARRIES, "rekni", next = "mi nam", behind = "ze at abych abychom"),
            row(Kind.LOOKS, "rekni", next = "mi nam co kdy kde kdo jaky jaka jake kolik ktere jestli zda jak"),
            row(Kind.LOOKS, "rict dat", before = "mi nam"),
            row(Kind.PUTS, "dej", next = "mi nam", then = "na do"),
            row(Kind.OPENS, "otevri otevrit"),
            row(Kind.LOOKS, "dej", next = "vedet mi"),
            row(Kind.CARRIES, "rekni vyrid", behind = "ze at"),
            row(
                Kind.LOOKS, "ukaz ukazat zobraz zobrazit zkontroluj zkontrolovat rekni rict precti precist vypis najdi najit vyhledej hledej hledat " +
                    "podivej povez vedet videt prohledni jmenuj oznam popis zjisti koukni cti hledam"
            ),
            row(
                Kind.SENDS, "napis napsat posli poslat odpovez odpovedet zaznamenej poznamenej zavolej zavolat spojit spoj"
            ),
            row(Kind.CARRIES, "pripomen pripomenout zeptej upozorni pamatuj zapamatuj"),
            row(
                Kind.MAKES, "pridej pridat vytvor vytvorit udelej udelat zapis zapsat zadej zadat nastav nastavit naplanuj naplanovat domluv domluvit zorganizuj " +
                    "oznac vzbud vzbudit zbudz zbudit probud probudit rezervuj kup koupit objednej zapni spust uloz pripis dopis vloz opakuj"
            ),
            row(Kind.PUTS, "presun zmen dej"),
            row(Kind.WISHES, "potrebuji potrebuju")
        )
    )

    private val GRAMMARS = mapOf("de" to GERMAN, "en" to ENGLISH, "pl" to POLISH, "cs" to CZECH)
}
