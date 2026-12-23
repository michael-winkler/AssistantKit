package com.nmd.assistantkit.core

import java.time.LocalDate

/**
 * What a sentence leaves out because it was said a moment ago: "Such die Notiz über den Urlaub" -
 * "Lösch **sie**", "Ruf Anna an" - "und schick **ihr** eine Nachricht", "Setz Milch auf die Liste" -
 * "und Butter".
 *
 * **Put back in, not guessed at.** A person who hears "lösch sie" replaces the "sie" and then
 * understands "lösch die Notiz über den Urlaub". That is what happens here: the words of the last
 * request go where the short word stood, and the whole sentence is read like any other. So the
 * reading is as good as that of a sentence said in full - and the host gets a request that names
 * the note, the person and the thing instead of an "it" nobody can look up.
 *
 * Only the **last** request is looked at. What was said three turns ago is not what "it" means.
 */
internal object AssistantMentions {

    /**
     * What a sentence means with the words it points back at written out.
     *
     * @property requests the likeliest first.
     * @property isBare the sentence names nothing itself: "öffne sie". What it seems to say without
     * them is an accident of its verb.
     * @property isToPerson something is to be done to the person who was meant: "schreib ihm lieber".
     */
    class Resolved(val requests: List<String>, val isBare: Boolean, val isToPerson: Boolean = false)

    /**
     * [query] with the words it points back at written out - `null` where it points at nothing.
     *
     * @param said the last request.
     * @param topic what that was about.
     */
    fun resolved(
        query: String,
        said: String,
        topic: AssistantSkill,
        index: AssistantIndex,
        today: LocalDate
    ): Resolved? {
        val words = wordsOf(query)
        if (words.isEmpty() || said.isBlank()) return null
        val earlier = Earlier(said, topic, index, today)
        val door = index.skills.firstOrNull { it.skill.module == topic.module && it.skill.ability == AssistantAbility.OPEN }
            ?.takeIf { topic.module != null && words.any { word -> isVerb(word, topic, index) } }?.title
        // "Zeig mir alle": all of what the talk is about.
        val all = words.indexOfLast { it.plain in ALL }
        val at = words.indices.firstOrNull { pointsBack(words, it, index) }
        val isAll = all >= 0 && at == null && words.filterIndexed { i, _ -> i != all }
            .all { it.plain in index.stopWords || AssistantEngine.isVerb(it.plain, index) }
        if (door != null && isAll) {
            val named = words.take(all + 1).map { it.text } + door + words.drop(all + 1).map { it.text }
            return Resolved(listOf(named.joinToString(" ")), isBare = true)
        }
        if (at == null) return callsNobody(words, query, index, today)?.let { earlier.person }
            ?.let { Resolved(listOf("$it $query"), isBare = false) }

        val word = words[at].plain
        // "Mach daraus eine Aufgabe" names what is to become of it, and wants the words themselves.
        if (word == OUT_OF_IT) return (earlier.content ?: earlier.thing)?.let { mention ->
            Resolved(listOf(words.filterIndexed { i, _ -> i != at }.joinToString(" ") { it.text } + ": " + mention), isBare = false)
        }
        val preposition = JOINED[word]
        val isPersonal = words.any { AssistantContents.isSaidToSomebody(it.plain) }
        // "Leer sie", "lies sie vor": right in front of it at the beginning stands the verb.
        val rest = words.filterIndexed { i, _ -> i != at && !(at == 1 && i == 0) }
            .filterNot { isVerb(it, topic, index) || it.plain in ALL || it === words.last() && it.plain in PARTICLES }
        val besides = AssistantSemantics.read(rest.joinToString(" ") { it.text }, index, today)
        val names = AssistantSemanticCategory.SUBJECT in besides
        val isBare = !names && AssistantSemanticCategory.UNKNOWN !in besides
        val things = (if (names) listOf(earlier.content, earlier.thing) else listOf(earlier.thing, earlier.content)) + door
        // "Only the open ones": the article is there already.
        if (word in ONES) return Resolved(things.filterNotNull().map { mention ->
            val bare = mention.split(' ').dropWhile { AssistantEngine.normalize(it) in ARTICLES || AssistantEngine.normalize(it) in OWNERS }
            words.map { it.text }.toMutableList().apply { this[at] = bare.joinToString(" ") }.joinToString(" ")
        }, isBare)
        val meant = when {
            word in THINGS[index.language].orEmpty() && word !in PEOPLE || preposition != null -> things
            word !in THINGS[index.language].orEmpty() -> listOf(earlier.person)
            isPersonal || earlier.isSaidToSomebody -> listOf(earlier.person) + things
            else -> things + earlier.person
        }
        return Resolved(meant.filterNotNull().distinct().map { mention ->
            val written = if (preposition == null) mention else "$preposition $mention"
            (words.take(at).map { it.text } + (written + words[at].mark) + words.drop(at + 1).map { it.text })
                .joinToString(" ")
        }, isBare, isToPerson = isPersonal && earlier.person != null && meant.first() == earlier.person)
    }

    /**
     * The last request once more with another thing in it: "Setz Milch auf die Einkaufsliste" - "und
     * Butter", "Wann hat Anna Geburtstag" - "und Peter?", "Ruf Peter an" - "nein, Lisa". `null` where
     * [query] is no such thing: it has to be joined to what was said or take it back, and bring a
     * name or a noun and nothing else.
     */
    fun more(query: String, said: String, topic: AssistantSkill, index: AssistantIndex, today: LocalDate): String? {
        val words = wordsOf(query)
        // "Schreib noch Hecke schneiden dazu".
        if (topic.writes && words.any { it.plain in ADDED }) return AssistantContents
            .text(words.filterNot { it.plain in ADDED }.joinToString(" ") { it.text }, today = today)
            ?.let { instead(Earlier(said, topic, index, today).content, it, said) }

        fun joins(word: Word) =
            word.plain in AND[index.language].orEmpty() || word.plain in TOO || word.plain in THEN || word.plain in INSTEAD

        val isJoined = words.firstOrNull()?.let(::joins) == true || words.lastOrNull()?.plain in TOO
        // What is to be written down is never asked for: "und das Wetter?" is another question.
        if (!isJoined || said.isBlank() || topic.writes && '?' in query) return null
        val left = words.dropWhile(::joins).dropLastWhile { it.plain in TOO || it.plain in PLEASE }
        val dates = AssistantPeriods.words(query, today)
        val meaning = AssistantSemantics.read(left.joinToString(" ") { it.text }, index, today).categories
        // "Und lösch die Notiz" is an order of its own.
        if (meaning.any { it in ORDERS || it.isCreating }) return null
        val asks = AssistantEngine.asksQuestion(left.joinToString(" ") { it.text }.trimEnd('?'), index.language)
        if (left.isEmpty() || left.size > MOST_WORDS || asks || left.any {
                it.plain in dates || it.plain.any(Char::isDigit) || AssistantEngine.isVerb(it.plain, index) ||
                    AssistantSemantics.isNegation(it.plain, index) || AssistantContents.keeps(listOf(it.plain)) ||
                    it.plain in THINGS[index.language].orEmpty() && it.plain !in ARTICLES
            }
        ) return null

        val earlier = Earlier(said, topic, index, today)
        val linked = left.takeWhile { it.plain in LINKS }
        val rest = left.drop(linked.size)
        val hasArticle = rest.firstOrNull()?.plain in ARTICLES
        val noun = (if (hasArticle) rest.drop(1) else rest).joinToString(" ") { it.text }.trim(*MARKS).replace(OWNED, "")
        // "Und das Wetter" after the shopping list is as little for it as it was before.
        if (noun.isBlank() || index.scopeModel.outside(noun) > SURELY_OUTSIDE) return null
        // "Wie ist die Nummer von Anna" - "und das Wetter": a name has no article.
        // Only "nein, die Lisa" has one, where somebody was called and it is somebody else.
        val isCorrected = earlier.isSaidToSomebody && words.first().plain in INSTEAD
        val person = earlier.person
            ?.takeIf { !hasArticle || isCorrected || linked.isNotEmpty() && linked.last().plain == earlier.before(it) }
        val content = earlier.content?.takeIf { topic.writes }
        // "Schreib Peter, dass ich später komme" - "und Lisa auch": another person, not another message.
        val old = (if (earlier.isSaidToSomebody) person ?: content else content ?: person) ?: return null
        return instead(old, noun, said)
    }

    private fun instead(old: String?, new: String, said: String): String? {
        val place = said.indexOf(old ?: return null, ignoreCase = true).takeIf { it >= 0 } ?: return null
        return said.replaceRange(place, place + old.length, new)
    }

    /** The thing [said] was about without what was to be done with it: "Aufgabe Fenster putzen". */
    fun thing(said: String, topic: AssistantSkill, index: AssistantIndex, today: LocalDate): String? =
        Earlier(said, topic, index, today).thing

    /**
     * The last request with another number or time in it: "Stell einen Wecker auf sieben" - "lieber
     * halb acht", "Timer auf 10 Minuten" - "mach 15 draus", "Set an alarm for seven" - "make it
     * eight". `null` where [query] says anything else, or where there was no number to change.
     *
     * What else was said stays: "nein, um acht" after "Erinnere mich um sieben an den Müll" is
     * still about the bins.
     */
    fun changed(query: String, said: String, today: LocalDate): String? {
        val all = wordsOf(query)
        val from = all.indexOfFirst { isValue(it.plain) }.takeIf { it >= 0 } ?: return changedDay(all, query, said, today)
        val to = all.indexOfLast { isValue(it.plain) }
        val first = (from downTo 1).firstOrNull { !isClock(all, it - 1) && all[it - 1].plain !in CLOCK_LINKS } ?: 0
        val last = (to until all.lastIndex).firstOrNull { !isClock(all, it + 1) && all[it + 1].plain !in UNITS } ?: all.lastIndex
        if ((all.take(first) + all.drop(last + 1)).any { it.plain !in CHANGING }) return null
        if ((from..to).any { !isValue(all[it].plain) && !isClock(all, it) && all[it].plain !in UNITS }) return null

        val dates = AssistantPeriods.words(said, today)
        val words = wordsOf(said)
        fun isOld(at: Int) = words[at].plain.let { isValue(it) && it !in dates } || isClock(words, at)
        val start = words.indices.firstOrNull { at ->
            isOld(at) && isValue(words[at].plain) && (at > 0 && (words[at - 1].plain in CLOCK_LINKS || isClock(words, at - 1)) ||
                words.getOrNull(at + 1)?.plain.let { it in UNITS || it in CLOCK_WORDS })
        }
        // "Remind me to water the plants" - "actually at six": there was no time yet.
        if (start == null) return (said.trim() + " " + all.subList(first, last + 1).joinToString(" ") { it.text })
            .takeIf { all[first].plain in CLOCK_LINKS && words.none { isValue(it.plain) } }
        val oldFirst = (start downTo 1).firstOrNull { !isClock(words, it - 1) } ?: 0
        var oldLast = (start until words.lastIndex).firstOrNull { !isOld(it + 1) } ?: words.lastIndex
        val new = all.subList(first, last + 1).dropWhile { it.plain in CLOCK_LINKS }
        if (new.any { it.plain in UNITS } && words.getOrNull(oldLast + 1)?.plain in UNITS) oldLast++
        return (words.take(oldFirst).map { it.text } + new.map { it.text.trim(*MARKS) } + words.drop(oldLast + 1).map { it.text })
            .joinToString(" ")
    }

    /** The same for a day: "Erinnere mich heute Abend an die Tabletten" - "mach morgen draus", "und morgen Abend auch". */
    private fun changedDay(all: List<Word>, query: String, said: String, today: LocalDate): String? {
        val days = AssistantPeriods.words(query, today)
        if (days.isEmpty() || all.none { it.plain in MAKE || AssistantContents.isDayPart(it.plain) }) return null
        val isOnly = all.all { it.plain in days || it.plain in CHANGING || it.plain in DAY_LINKS || AssistantContents.isDayPart(it.plain) }
        if (!isOnly) return null
        val new = all.filter { it.plain !in CHANGING }.joinToString(" ") { it.text }
        return AssistantContextResolver.followUpQuery(AssistantContext(query = said), new, today)
    }

    /** Whether the word at [at] is said around a time: the "halb" of "halb acht", the "quarter to" of "quarter to seven". */
    private fun isClock(words: List<Word>, at: Int): Boolean = words[at].plain in CLOCK_WORDS ||
        words[at].plain in CLOCK_JOINTS && at > 0 && (words[at - 1].plain in CLOCK_WORDS || isValue(words[at - 1].plain))

    /** Whether [word] is a number or a time: "15", "7:30", "acht". */
    private fun isValue(word: String) = word.firstOrNull()?.isDigit() == true || AssistantTimes.isHour(word)

    /** One word of a sentence, the way it was written, the way it is compared and the mark behind it. */
    private class Word(val text: String, val plain: String) {
        val mark: String get() = text.takeLastWhile { it in MARKS }
    }

    private fun wordsOf(text: String): List<Word> = text.trim().split(SPACE)
        .map { Word(it, AssistantEngine.normalize(it.replace(OWNED, "$1")).trim()) }.filter { it.plain.isNotEmpty() }

    private fun isVerb(word: Word, topic: AssistantSkill, index: AssistantIndex) =
        AssistantEngine.isVerb(word.plain, index) || AssistantEngine.isCalledWith(word.plain, topic, index)

    /**
     * Whether the word at [at] stands for something said before: "lösch **das**", and neither "das
     * Licht aus" nor "erinnere mich **daran**, dass ...", which says itself what it is.
     */
    private fun pointsBack(words: List<Word>, at: Int, index: AssistantIndex): Boolean {
        val word = words[at].plain
        val behind = words.drop(at + 1)
        val isLast = behind.firstOrNull()?.plain
            ?.let {
                it in index.stopWords || it in TOO || it in ALL || AssistantEngine.isVerb(it, index) ||
                    behind.size == 1 && it in PARTICLES
            } ?: true
        return when {
            word == OUT_OF_IT -> true
            // "Wie spät ist es", "gibt es", "what time is it": nobody and nothing is meant.
            word in NOTHING && (words.getOrNull(at - 1)?.plain in SAID_OF_NOTHING || behind.firstOrNull()?.plain in SAID_OF_NOTHING) -> false
            word in JOINED -> words[at].mark.isEmpty() && behind.all { it.plain in index.stopWords }
            words.take(at).any { it.plain in CLAUSES || it.mark.isNotEmpty() } -> false
            word in ARTICLES -> word in THINGS[index.language].orEmpty() && isLast
            // "Können Sie mir die Aufgaben zeigen", "Öffnen Sie die Liste".
            word == "sie" && words.getOrNull(at - 1)?.plain?.endsWith("en") == true -> false
            else -> word in THINGS[index.language].orEmpty() || word in PERSONS[index.language].orEmpty()
        }
    }

    /** "Doch lieber anrufen" - whom, was said before. The sentence itself where it names nobody. */
    private fun callsNobody(words: List<Word>, query: String, index: AssistantIndex, today: LocalDate): String? =
        query.takeIf {
            words.size <= MOST_WORDS && words.any { AssistantContents.isSaidToSomebody(it.plain) } &&
                AssistantSemantics.read(query, index, today).tokens.none {
                    it.category == AssistantSemanticCategory.UNKNOWN && it.rawValue !in ADVERBS
                } && AssistantContents.text(query, today = today) == null
        }

    /** What the last request was about, by its own words. */
    private class Earlier(val said: String, val topic: AssistantSkill, val index: AssistantIndex, val today: LocalDate) {

        private val words = wordsOf(said)
        private val meaning = AssistantSemantics.read(said, index, today)
        private val dates = AssistantPeriods.words(said, today)
        private val strange = meaning.tokens.filter { it.category == AssistantSemanticCategory.UNKNOWN }.map { it.rawValue }.toSet()
        private val known = meaning.tokens.filter { it.category == AssistantSemanticCategory.SUBJECT }.map { it.rawValue }.toSet()

        /** Whether something was done to a person: called, written to, told. */
        val isSaidToSomebody: Boolean = words.any { AssistantContents.isSaidToSomebody(it.plain) }

        /** What was to be written down: the "Milch" of "Setz Milch auf die Einkaufsliste". */
        val content: String? = AssistantContents.text(said, today = today)?.takeIf { it.isNotBlank() }

        /** Whom it was about: the "Anna" of "Ruf Anna an", the "meine Schwester" of "Schreib meiner Schwester". */
        val person: String? = run {
            val end = words.indexOfFirst { it.plain in CLAUSES || ':' in it.mark }.let { if (it < 0) words.size else it }
            val start = (0 until end).firstOrNull { at ->
                isStrange(words[at]) && (at == 0 || words[at - 1].plain !in ABOUT && words.getOrNull(at - 2)?.plain !in ABOUT)
            } ?: return@run null
            val last = (start until end).takeWhile { isStrange(words[it]) }.last()
            val first = if (start > 0 && words[start - 1].plain in OWNERS) start - 1 else start
            words.subList(first, last + 1).joinToString(" ") { it.text }.replace(OWNED, "$1").trim(*MARKS)
        }

        /** The thing itself without what was to be done with it: "die Notiz über den Urlaub". */
        val thing: String? = run {
            fun isNoun(word: Word) = !isVerb(word, topic, index) && word.plain !in AUXILIARY && word.plain !in NEW &&
                (word.plain in known || isStrange(word))
            val start = words.indexOfFirst(::isNoun).takeIf { it >= 0 } ?: return@run null
            val end = words.indexOfLast { isNoun(it) || it.plain in dates }
            // "Mein nächster Termin", "das letzte Foto": which one it is belongs to it.
            val which = (start downTo 1).firstOrNull { !isWhich(words[it - 1]) } ?: 0
            val first = if (which > 0 && words[which - 1].plain.let { it in ARTICLES || it in OWNERS }) which - 1 else which
            words.subList(first, maxOf(start, end) + 1).filterNot { it.plain in AUXILIARY }
                .joinToString(" ") { it.text }.trim(*MARKS)
        }

        private fun isWhich(word: Word) = WHICH.any(word.plain::startsWith)

        /** The word in front of [part]. */
        fun before(part: String): String? =
            wordsOf(said.substringBefore(part)).lastOrNull { it.plain !in ARTICLES }?.plain

        private fun isStrange(word: Word) = word.plain in strange && word.plain !in AUXILIARY && !isVerb(word, topic, index)
    }

    private fun words(list: String): Set<String> = list.split(' ').toSet()

    private val SPACE = Regex("""\s+""")

    /** "Peter's number" is about Peter. */
    private val OWNED = Regex("""['’]s\b(\W*)$""")
    private val MARKS = charArrayOf(',', ';', '.', ':', '!', '?')

    /** From here a word is one nobody asks this app about. */
    private const val SURELY_OUTSIDE = 0.95

    /** How many words such a short sentence has at most. */
    private const val MOST_WORDS = 5

    /** What stands for a thing ... */
    private val THINGS = mapOf(
        "de" to words("es das sie ihn die den"), "en" to words("it them this that those these ones"),
        "pl" to words("to ja je go"), "cs" to words("to ji je ho")
    )

    /** ... and what for a person. */
    private val PERSONS = mapOf(
        "de" to words("ihr ihm ihnen ihn sie er ihre ihren ihrer seine seinen seiner"),
        "en" to words("her him them she he his"),
        "pl" to words("jej jemu mu go ja jego niej niego nia nim"), "cs" to words("ji jemu mu ho jeho jeji ni nej nemu")
    )

    /** Those that may stand for either. */
    private val PEOPLE = words("sie ihn them ja go ji ho")

    private val ORDERS = setOf(
        AssistantSemanticCategory.SHOW, AssistantSemanticCategory.OPEN, AssistantSemanticCategory.SEARCH, AssistantSemanticCategory.CANCEL
    )

    /** A preposition and the thing in one word. */
    private val JOINED = mapOf(
        "daran" to "an", "dran" to "an", "darauf" to "auf", "drauf" to "auf", "damit" to "mit", "darueber" to "über",
        "dafuer" to "für", "davon" to "von"
    )
    private val ADDED = words("dazu hinzu")

    /** The other half of a German verb: "wirf die **weg**", "hak das **ab**". */
    private val PARTICLES = words("weg raus runter fort ab an aus auf vor ein zurueck")

    private val AND = mapOf("de" to words("und"), "en" to words("and"), "pl" to words("i oraz a"), "cs" to words("a i"))
    private val TOO = words("auch noch ausserdem too also as well tez takze jeszcze taky take jeste")

    private val ONES = words("ones")
    private const val OUT_OF_IT = "daraus"

    /** The "it" that stands for nothing and what it stands beside: "es ist", "gibt es", "is it". */
    private val NOTHING = words("es it to")
    private val SAID_OF_NOTHING = words("ist sind war gibt geht wird regnet spaet is was jest je")

    /** Which of several: "der nächste", "das letzte", by their beginnings. */
    private val WHICH = words("naechst letzt next last latest nastepn najbliz ostatni dalsi pristi nejbliz posledni")

    /** What a change of mind, or one more of the same, is said with beside the new value. */
    private val CHANGING = words(
        "nein nee ne ach quatsch sorry moment doch lieber eher besser und noch auch ein einen eine eins mach stell setz " +
            "das es ihn sie draus daraus bitte erst nochmal wieder sagen sag wir " +
            "no wait actually rather instead make change set it that to and another one again too please let s lets say " +
            "nie raczej lepiej jednak zmien zrob ustaw to i jeszcze jeden jedna znowu tez prosze " +
            "radsi radeji vlastne zmen udelej nastav a jeste jednu znovu taky prosim"
    )
    private val CLOCK_LINKS = words("um auf gegen at for o na v ve in za")
    private val CLOCK_WORDS = words("halb viertel dreiviertel uhr half quarter oclock o'clock am pm wpol pul godzinie hodin")
    private val CLOCK_JOINTS = words("to past nach vor do po na")

    /** What a number counts: "10 Minuten", "20 Euro", "78 Kilo". */
    private val UNITS = words(
        "minute minuten stunde stunden sekunden min minutes hour hours seconds minut minuty godzin godziny sekund hodiny hodinu " +
            "tage tagen days dni dnu wochen weeks euro eur cent dollar dollars pound pounds quid zloty zlotych zl korun kc " +
            "kilo kg gramm liter litre litres litry litru km kilometer meter stueck mal times"
    )

    private val MAKE = words("mach draus daraus change make zmien zrob zmen udelej")
    private val DAY_LINKS = words("am den der die on for in the w na v o")
    private val PLEASE = words("bitte please prosze prosim")

    /** What takes back the name that was said: "nein, Lisa". */
    private val INSTEAD = words("nein nee ne no nie nope quatsch falsch ach oh sorry lieber eher actually rather raczej radsi radeji")
    private val THEN = words("then dann danach potem pak potom")
    private val ALL = words("alle alles beide all both wszystkie vsechny")

    /** What a noun is linked to its sentence with. */
    private val LINKS = words("an fuer von mit zu nach bei about for of from with to o do dla od na pro")
    private val ABOUT = words("ueber wegen thema about o")

    private val ARTICLES = words("der die das den dem ein eine einen einem einer the a an this that to")
    private val OWNERS = words("mein meine meinen meinem meiner unser unsere unseren my our moj moja moje mojej muj mou")

    /** What a question or a statement is built with and what is no part of the thing. */
    private val AUXILIARY = words(
        "ist sind war habe hab hat haben ich wir mir mich gibt es do does i we me have has is are was there " +
            "mam jest sa mi mnie je jsou jsem mne"
    )
    private val NEW = words("neue neuen neuer neues neu new nowa nowy nowe nova novy nove novou")

    /** Where the person who is told something ends and what they are told begins. */
    private val CLAUSES = words("dass that ob ze zeby aby if whether")

    /** What a change of mind is said with. */
    private val ADVERBS = words("lieber doch eher besser actually rather instead raczej jednak radsi radeji vlastne")
}
