package com.nmd.assistantkit.core

import java.util.BitSet
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

/**
 * What is said to the assistant and not to the app: "Was kannst du?", "Hörst du mich ab?", "Du bist toll", "Idiot!".
 *
 * It is what many people say first, and none of it stands in a catalogue - so all of it was "nicht verstanden".
 *
 * **How it is told.** By phrases a sentence has to be, from its first word to its last; what may stand in between
 * says nothing ("eigentlich", "please"). "Kannst du mir helfen" is one, "Kannst du mir helfen, die Koffer zu packen" is
 * read like any other sentence. So nothing is taken away from the app - nor by the phrases that may mean something of
 * its own, a "Verlauf" or a "Hilfe": those count only where no capability goes by that name.
 *
 * **How a phrase is written**, in two files for each language, `assistant-itself` for what is asked about it and
 * `assistant-social` for what is said to it as to a person: its words, `a/b` for one or the other, `(a)` for one that
 * may be missing, `a_b` for two that belong together, `a*` for whatever begins so and `*a` for whatever ends so, `…` for
 * any few words and `…2` for two at most, `BAD` for any of those listed under that name. What `…` stands for belongs to
 * the phrase as far as to the next comma, "Danke für den Wecker" is nothing but thanks - and no word of it does where
 * the phrase has a comma itself: `juhu, …` is "Juhu stell den Wecker" as well. A leading `?` marks a phrase an app may
 * mean something of its own by, a leading `~` one that is heard only where no capability understood the sentence (see
 * [inPassing]), and one with ` ?` behind it needs the question mark: "Alles gut?" asks, "Alles gut" does not.
 */
internal object AssistantItself {

    /**
     * What about it. The later ones, and how it is, are said to it as to a person: of those [room] says how many words
     * more a sentence may have that is answered by them alone (see [inPassing]).
     */
    enum class Topic(val room: Int? = null) {
        CAN, WHO, LISTENING, DATA, OFFLINE, VOICE, UNDO, LEARNING, FORGET, HISTORY, LANGUAGES, WELLBEING(FEW), PRAISE(FEW), WRONG, NEW,
        THANKS(FEW), RUDE(FEW),

        /** "Mist, der Kaffee ist auf dem Sofa": the answer asks what is needed, so it is right whatever follows. */
        SWEARING(LONGEST),
        QUIET(FEW), SORRY(FEW), LAUGHING(SOME), FLIRTING(FEW), FINE(FEW), SAD(FEW), GLAD(SOME), WISH(SOME), THERE(FEW),

        /** Somebody who does not want to live any more. Whatever else is said or open, this comes first (see [needs]). */
        NEED(LONGEST),
        JOKE(FEW), HELLO(FEW), BYE(FEW);

        val isSocial: Boolean get() = room != null
    }

    /**
     * The [topics] of a sentence, and whether there are words in it that may as well be for the app: "Du Idiot, stell den
     * Wecker" is an insult, and somebody who wants the alarm to be set. Then the app is asked first (see [inPassing]).
     */
    class Said(val topics: List<Topic>, val isOpen: Boolean = false)

    /** What [query] says about the assistant - nothing where it speaks of anything else, or of something [index] has itself. */
    fun read(query: String, index: AssistantIndex): Said {
        val found = found(query, index.language)
        if (found.isEmpty() || found.any { it.phrase.topic == Topic.NEED }) return found.said()
        if (index.isItsOwn(query) || found.any { it.phrase.isShared } && index.goesBy(query)) return Said(emptyList())
        // Nobody who dictates says a comma: "Du nervst zeig mir einfach die Notizen".
        return found.said().let { said -> if (said.isOpen || !AssistantManners.holdsRequest(query, index.language)) said else Said(said.topics, isOpen = true) }
    }

    fun of(query: String, index: AssistantIndex): List<Topic> = read(query, index).topics

    /** The same without an app that might mean something of its own. */
    fun read(query: String, language: String): Said = found(query, language).said()
    fun of(query: String, language: String): List<Topic> = read(query, language).topics

    private fun List<Found>.said() = weighed(map { it.phrase.topic }).let { topics ->
        Said(topics, topics != listOf(Topic.NEED) && any { it.open.isNotEmpty() || it.phrase.isShared && it.phrase.topic.isSocial })
    }

    /**
     * What [query] says to the assistant where no capability understood it and hardly anything is left of it: "Danke, du
     * alte Hütte" is a thank-you. "Tut mir leid, wir kommen heute nicht" is none to be answered with "Schon gut!": that
     * asked for something, was not understood, and has to be said to be.
     */
    fun inPassing(query: String, index: AssistantIndex): Topic? {
        if (query.length > LONGEST) return null
        val phrases = phrases(index.language)
        fun phrase(text: String) = phrases.phrase(text, isLoose = true)?.takeUnless { it.phrase.topic !in ANSWERS_ANYTHING && asks(it.open, index) }?.phrase
        phrase(query)?.let { whole -> return whole.topic.takeIf { it.isSocial && !(whole.isShared && index.goesBy(query)) } }

        val (found, rest) = query.split(phrases.breaks).filter { it.isNotBlank() }.map { it to phrase(it) }.partition { it.second != null }
        val left = rest.joinToString(" ") { it.first }
        val topic = weighed(found.mapNotNull { it.second?.topic }).firstOrNull() ?: return heard(query, index)
        val isAnswered = topic.room?.let { it == LONGEST || phrases.wordsIn(left) <= it && !asks(left, index) && !query.asksLast(rest.lastOrNull()?.first) }
        return topic.takeIf { isAnswered == true }
    }

    /**
     * What somebody who knows how people talk hears in [query] where it has none of the phrases written down here
     * ([AssistantKnowledge]): there are more ways to say thanks, or to be rude, than anybody can list, and four languages.
     */
    private fun heard(query: String, index: AssistantIndex): Topic? {
        if (index.isItsOwn(query) || index.goesBy(query)) return null
        val meaning = AssistantKnowledge.meaningOf(query)
        if (meaning.kinds[AssistantKnowledge.none] < LIKELY) return null
        val at = meaning.sayings.indices.maxBy { meaning.sayings[it] }
        val topic = HEARD[AssistantKnowledge.sayings[at]] ?: return null
        return topic.takeIf { meaning.sayings[at] >= if (it == Topic.NEED) SURELY else LIKELY }
    }

    private val HEARD = mapOf(
        "can" to Topic.CAN, "who" to Topic.WHO, "listen" to Topic.LISTENING, "data" to Topic.DATA, "offline" to Topic.OFFLINE, "voice" to Topic.VOICE,
        "undo" to Topic.UNDO, "learn" to Topic.LEARNING, "forget" to Topic.FORGET, "history" to Topic.HISTORY, "langs" to Topic.LANGUAGES,
        "well" to Topic.WELLBEING, "wrong" to Topic.WRONG, "thanks" to Topic.THANKS, "praise" to Topic.PRAISE, "rude" to Topic.RUDE,
        "swear" to Topic.SWEARING, "quiet" to Topic.QUIET, "sorry" to Topic.SORRY, "laugh" to Topic.LAUGHING, "flirt" to Topic.FLIRTING,
        "fine" to Topic.FINE, "sad" to Topic.SAD, "glad" to Topic.GLAD, "wish" to Topic.WISH, "there" to Topic.THERE, "need" to Topic.NEED,
        "joke" to Topic.JOKE, "hello" to Topic.HELLO, "bye" to Topic.BYE
    )
    private const val LIKELY = 0.6f

    /** Whoever is not in need is not to be given the number of a helpline. */
    private const val SURELY = 0.8f

    /** Whether it is [part] of the sentence that its question mark stands behind. */
    private fun String.asksLast(part: String?): Boolean = part != null && trimEnd().endsWith('?') && trimEnd { !it.isLetterOrDigit() }.endsWith(part.trim())

    /** Whether [text] is a question or tells to do something. */
    private fun asks(text: String, index: AssistantIndex): Boolean = AssistantEngine.asksQuestion(text, index.language) || AssistantEngine.tokenize(text).any {
        it in phrases(index.language).asking || AssistantEngine.isVerb(it, index) || AssistantContents.isVerbOfPutting(it) || AssistantContents.keeps(listOf(it))
    }

    /** What [text] says to the assistant as to a person - `null` where it says, or may say, anything besides. See [AssistantManners]. */
    fun manner(text: String, language: String): Topic? = onlySaid(text, language)?.takeIf { it in MANNERS }

    /** Whether [text] says nothing more at the end of a request: a goodbye, or "ok" and "passt das" where it is [asked][isAsked]. */
    fun mannerAtEnd(text: String, language: String, isAsked: Boolean): Boolean = onlySaid(text, language).let { it == Topic.BYE || isAsked && it == Topic.FINE }

    /** Whether [text] has all the words of such a phrase, in whatever order. */
    fun mayHoldManner(text: String, language: String): Boolean = phrases(language).mayBe(text) { it in MANNERS || it == Topic.BYE || it == Topic.FINE }

    private fun onlySaid(text: String, language: String): Topic? = phrases(language).phrase(text)?.takeIf { it.open.isEmpty() && !it.phrase.isShared }?.phrase?.topic

    /** Where a sentence is said in parts: at a comma, an "und". */
    fun breaks(language: String): Regex = phrases(language).breaks

    fun saysNothing(text: String, language: String): Boolean = phrases(language).saysNothing(text)

    /** Whether a wish is made with [word]: "bitte", "kannst". */
    fun isAsking(word: String, language: String): Boolean = word in phrases(language).asking

    /** Whether [words] are swearing that says nothing about what is wanted: "verdammt noch mal", "the hell". */
    fun isSworn(words: List<String>, language: String): Boolean = words.joinToString("$JOINED") in phrases(language).sworn

    /** Whether [word] may be one of [isSworn], or is one of [isSwornAt]. */
    fun isPartOfSwearing(word: String, language: String): Boolean = word in phrases(language).swornWords || isSwornAt(word, language)

    /** Whether [word] only swears at what is named behind it: "den **blöden** Zahnarzt". */
    fun isSwornAt(word: String, language: String): Boolean = phrases(language).swornAt.let { all -> word in all || word.indices.any { word.take(it) + STAR in all } }

    /** Whether a capability goes by one of the words of [query]. */
    private fun AssistantIndex.goesBy(query: String): Boolean {
        val line = " ${AssistantEngine.tokenize(query).joinToString(" ")} "
        return skills.any { entry -> entry.keywords.any { it !in stopWords && " $it " in line } }
    }

    /** A question about the assistant is answered, and of what is said to it as to a person only what weighs most. */
    private fun weighed(topics: List<Topic>): List<Topic> {
        val (social, asked) = topics.distinct().partition { it.isSocial }
        val first = social.minByOrNull(WEIGHT::indexOf)
        return if (first == Topic.NEED || asked.isEmpty()) listOfNotNull(first) else asked
    }

    /** A phrase, and what is said beside it, where the app may be meant (see [Phrase.places]). */
    private class Found(val phrase: Phrase, val open: String = "")

    private fun found(query: String, language: String): List<Found> {
        val phrases = phrases(language)
        phrases.need(query)?.let { return listOf(Found(it)) }
        if (query.length > LONGEST) return emptyList()
        signs(query)?.let { return listOf(Found(it)) }
        val whole = phrases.phrase(query)
        // "Wow, du bist ja schlau", "Wer bist du und was kannst du?": every part of it has to be one - or "Danke, danke für
        // die Erinnerung", which has something open as a whole and nothing in its parts.
        val all = if (whole != null && whole.open.isEmpty()) emptyList() else query.split(phrases.breaks).filter { it.isNotBlank() }
        val parts = if (all.size > 1) all.filterNot(phrases::saysNothing) else emptyList()
        if (parts.size !in 1..MOST_PARTS) return listOfNotNull(whole)
        val each = parts.map { phrases.phrase(it) ?: return listOfNotNull(whole) }
        return if (whole == null || each.all { it.open.isEmpty() && it.phrase.topic == whole.phrase.topic }) each else listOf(whole)
    }

    /** What is said without a word: a thumb, a heart, ":-)". */
    private fun signs(text: String): Phrase? {
        val sign = text.filterNot(Char::isWhitespace).lowercase()
        if (sign.isEmpty() || sign !in SMILEYS && sign.any(Char::isLetterOrDigit)) return null
        return SIGNS.firstOrNull { (_, all) -> sign in all || all.any { it.codePointAt(0) > LAST_OF_THE_BASIC && it in sign } }?.first
    }

    /** Reads the phrases of [language] now, so that the first sentence need not wait for them. */
    fun warmUp(language: String) {
        phrases(language)
    }

    /** A sentence that comes while they are read waits for the rest of it, and does not read them once more. */
    private fun phrases(language: String): Phrases = PHRASES.computeIfAbsent(language) { Phrases.read(it) }

    /** The phrases of a language, what says nothing between their words, what [asking] is done with, and where a sentence [breaks]. */
    private class Phrases(
        private val language: String, private val all: List<Phrase>, private val between: Set<String>, val asking: Set<String>, val breaks: Regex,
        val sworn: Set<String>, val swornAt: Set<String>
    ) {

        /** The lists everything that is in one of them is in, as it is written there: "danke", "vielen_dank", "idiot*". */
        private val listsWith: Map<String, List<Words>> = mutableMapOf<String, MutableList<Words>>().also { found ->
            all.flatMapTo(mutableSetOf()) { it.lists }.forEach { list -> list.all.forEach { found.getOrPut(it) { mutableListOf() } += list } }
        }
        private val written: Set<String> = listsWith.keys.flatMapTo(mutableSetOf()) { it.split(JOINED) }
        private val known: Set<String> = written.filterNotTo(mutableSetOf()) { STAR in it } + between
        private val begun: Set<String> = written.filter { it.endsWith(STAR) }.mapTo(mutableSetOf()) { it.dropLast(1) }

        /** What is joined there begins with: "vielen_", "tut_mir_". */
        private val starts: Set<String> = listsWith.keys.flatMapTo(mutableSetOf()) { all -> all.indices.filter { all[it] == JOINED }.map { all.take(it + 1) } }

        /** How many words the longest of what is joined there has. */
        private val most: Int = listsWith.keys.maxOfOrNull { it.split(JOINED).size } ?: 0

        /**
         * Where each phrase is looked for: under the lists of the one part it cannot be without that has the fewest words. There
         * are thousands of phrases, and hardly ever more than a few dozen that a sentence has such a word of.
         */
        private val under: Map<Words, List<Int>> = mutableMapOf<Words, MutableList<Int>>().also { found ->
            all.forEachIndexed { at, phrase -> phrase.sign.forEach { found.getOrPut(it) { mutableListOf() } += at } }
        }

        /** Those a slip is looked for among, by their last letter. */
        private val longer: Map<Char, List<String>> = known.filter { it.length >= SHORT }.groupBy { it.last() }

        /** The phrase [text] is as a whole - one of those for a sentence nobody understood only where [isLoose]. */
        fun phrase(text: String, isLoose: Boolean = false): Found? {
            val said = sentence(text)
            val near = near(said)
            fun first(loose: Boolean) = near.firstNotNullOfOrNull { phrase ->
                if (phrase.isLoose == loose) phrase.places(said, between)?.let { Found(phrase, beside(said, it.toSet())) } else null
            }
            return if (said.words.isEmpty()) null else first(false) ?: if (isLoose) first(true) else null
        }

        /** The first words of what is [sworn]. */
        val swornWords: Set<String> = sworn.mapTo(mutableSetOf()) { it.substringBefore(JOINED) }

        fun mayBe(text: String, isSought: (Topic) -> Boolean): Boolean = near(sentence(text)).any { isSought(it.topic) }

        /** The phrases [said] has all the words of that they cannot be without, in the order they are written in. */
        private fun near(said: Sentence): List<Phrase> {
            val places = BitSet()
            said.all.forEach { list -> under[list]?.forEach(places::set) }
            return generateSequence(places.nextSetBit(0)) { places.nextSetBit(it + 1) }.takeWhile { it >= 0 }.map { all[it] }.filter { it.mayBe(said) }.toList()
        }

        private fun sentence(text: String): Sentence {
            val parts = text.split(breaks).map(::wordsOf)
            val words = parts.flatten()
            val lists = words.indices.map { at -> (at..<minOf(words.size, at + most)).map { listsOf(words.subList(at, it), words[it]) } }
            val begins = parts.runningFold(0) { at, part -> at + part.size }.toSet()
            return Sentence(words, lists, begins, text.trimEnd().endsWith(ASKED), words.isNotEmpty() && AssistantEngine.asksQuestion(words[0], language))
        }

        /** The lists [word] is in with those [before] it: as it is, by how it begins or, alone, by how it ends. */
        private fun listsOf(before: List<String>, word: String): Set<Words> {
            val start = before.joinToString("") { it + JOINED }
            if (start.isNotEmpty() && start !in starts) return emptySet()
            val signs = listOf(start + word) + word.indices.map { start + word.take(it + 1) + STAR } + if (before.isEmpty()) word.indices.map { STAR + word.drop(it) } else emptyList()
            return signs.flatMapTo(mutableSetOf()) { listsWith[it].orEmpty() }
        }

        /** What [said] says beside the phrase that stands at [places] - "" where that is nothing. */
        private fun beside(said: Sentence, places: Set<Int>): String =
            said.words.filterIndexed { at, _ -> at !in places }.takeUnless { between.containsAll(it) }.orEmpty().joinToString(" ")

        /**
         * The phrase a part of [text] is that tells of somebody who does not want to live any more - however long it is and
         * whatever stands beside it, also a request: "Schreib meiner Schwester, ich will nicht mehr leben".
         */
        fun need(text: String): Phrase? = text.split(breaks).firstNotNullOfOrNull { part ->
            val said = sentence(part.take(LONGEST))
            near(said).firstOrNull { it.topic == Topic.NEED && !it.isLoose && it.places(said, between) != null }
        }

        fun saysNothing(text: String): Boolean = wordsIn(text) == 0

        /** How many words of [text] say something. */
        fun wordsIn(text: String): Int = wordsOf(text).count { it !in between }

        /** The words of [text] as they were meant. */
        private fun wordsOf(text: String): List<String> {
            // As they were written, for "Überstunden" is a word and "ueberstunden" is none.
            val written by lazy(LazyThreadSafetyMode.NONE) { WORD.findAll(text).map { it.value }.associateBy { AssistantEngine.normalize(it).trim() } }
            return AssistantEngine.tokenize(text).map { word -> meant(word).takeUnless { it != word && AssistantVectors.isWord(written[word] ?: word) } ?: word }
        }

        /**
         * The word somebody meant who mistyped it or drew it out: "programiert", "rückgänig", "dankeee". Its last letter
         * has to be right - in Polish and in Czech that one tells "du" from "ich".
         */
        private fun meant(word: String): String {
            if (isKnown(word)) return word
            if (DRAWN_OUT in word) return listOf("$1", "$1$1").map { word.replace(DRAWN_OUT, it) }.let { short -> short.firstOrNull(::isKnown) ?: short.first() }
            if (word.length < SHORT) return word
            return longer[word.last()].orEmpty().singleOrNull { it.isSlip(word) } ?: word
        }

        private fun isKnown(word: String) = word in known || (SHORT..word.length).any { word.take(it) in begun }

        /** A letter more, less or changed makes a new word of most short ones: "winzig" is not "witzig", nor "Kasse" "klasse". */
        private fun String.isSlip(word: String): Boolean = AssistantEngine.isTypo(this, word) &&
            (minOf(length, word.length) >= LONG || toList().sorted() == word.toList().sorted() || squeezed() == word.squeezed())

        /** "bescheuert" and "besscheuert": without its double letters. */
        private fun String.squeezed(): String = filterIndexed { at, letter -> at == 0 || letter != this[at - 1] }

        companion object {
            fun read(language: String): Phrases {
                val lists = mutableMapOf<String, MutableList<String>>()
                val said = mutableListOf<Pair<Topic, String>>()
                FILES.forEach { file ->
                    var section = ""
                    AssistantItself::class.java.getResourceAsStream("/com/nmd/assistantkit/$file-$language.txt")?.bufferedReader()?.useLines { lines ->
                        lines.map { it.trim() }.filterNot { it.isEmpty() || it.startsWith('#') }.forEach {
                            when {
                                it.startsWith('[') -> section = it.trim('[', ']')
                                section == BETWEEN || section == ASKING || section == AND || section == section.uppercase(Locale.ROOT) -> lists.getOrPut(section) { mutableListOf() } += it.split(' ')
                                else -> said += Topic.valueOf(section.uppercase(Locale.ROOT)) to it
                            }
                        }
                    }
                }
                val between = lists.remove(BETWEEN).orEmpty().flatMapTo(mutableSetOf()) { it.split('_') }
                val asking = lists.remove(ASKING).orEmpty().toSet()
                // Not where a number goes on: "um 7.30", "3,5".
                val breaks = Regex("""[,.;:!?…]+(?=\s|$)|[;!?…]+|\s+(?:${(listOf("[–-]+") + lists.remove(AND).orEmpty()).joinToString("|")})\s+""", RegexOption.IGNORE_CASE)
                /** The words of a list, and of the lists in it. */
                fun all(name: String): List<String> = lists[name]?.flatMap(::all) ?: listOf(name)
                // Many phrases have a part in common, and many parts a list.
                val named = mutableMapOf<String, Words>()
                val parts = mutableMapOf<String, Part>()
                fun part(written: String) = parts.getOrPut(written) {
                    Part(written) { names ->
                        val (long, short) = names.partition { it in lists }
                        long.map { named.getOrPut(it) { Words(all(it)) } } + listOfNotNull(short.takeIf { it.isNotEmpty() }?.let { named.getOrPut(it.joinToString("/")) { Words(it) } })
                    }
                }
                return Phrases(
                    language, said.map { (topic, phrase) -> Phrase(topic, phrase, ::part) }, between, asking, breaks,
                    sworn = lists[SWORN].orEmpty().toSet(), swornAt = lists[SWORN_AT].orEmpty().toSet()
                )
            }
        }
    }

    /**
     * The words of a sentence, the [lists] each of them is in alone, with the next one and so on, and the places where a part
     * of it begins. It [asks] where its first word does.
     */
    private class Sentence(val words: List<String>, val lists: List<List<Set<Words>>>, private val begins: Set<Int>, val isAsked: Boolean, val asks: Boolean) {
        val all: Set<Words> = lists.flatten().flatMapTo(mutableSetOf()) { it }

        fun breaksAt(place: Int): Boolean = place > 0 && place in begins
    }

    private class Phrase(val topic: Topic, said: String, part: (String) -> Part) {

        val isShared = said.startsWith(SHARED)
        val isLoose = said.startsWith(LOOSE)

        private val isAsked = said.endsWith(" $ASKED")
        private val parts = said.removePrefix(SHARED).removePrefix(LOOSE).removeSuffix(ASKED).replace("$BREAK ", " $BREAK").split(' ').filter { it.isNotEmpty() }.map(part)
        private val needed = parts.filterNot { it.isOptional || it.isAny }
        val lists: List<Words> get() = parts.flatMap { it.either }

        /** The lists of the part with the fewest words among those it cannot be without. */
        val sign: List<Words> = needed.minByOrNull { part -> part.either.sumOf { it.all.size } }?.either.orEmpty()

        /** Whether what it cannot be without is [said] at all: nearly always it is not, and that is quickly seen. */
        fun mayBe(said: Sentence): Boolean = (!isAsked || said.isAsked) && needed.all { it.either.any(said.all::contains) }

        /** Which words of [said] are its own - `null` where that is another phrase. The one at [passed] was the last that says nothing in it. */
        fun places(said: Sentence, between: Set<String>, at: Int = 0, next: Int = 0, passed: Int = -1): List<Int>? {
            val words = said.words
            val part = parts.getOrNull(next) ?: return if ((at until words.size).all { words[it] in between }) emptyList() else null
            // "Was hat Oma gut gemacht" is no praise: a phrase that begins with whatever was said does not begin with a question.
            if (part.isAny) return (at..if (at == 0 && said.asks) 0 else minOf(words.size, at + part.most)).firstNotNullOfOrNull { to ->
                places(said, between, to, next + 1, if (to > at) to - 1 else passed)?.let { more -> own(part, at until to, said, isLast = more.isEmpty(), passed) + more }
            }
            return part.at(said, at) { behind -> places(said, between, behind, next + 1, passed)?.let { (at until behind) + it } }
                ?: (if (part.isOptional) places(said, between, at, next + 1, passed) else null)
                ?: if (at < words.size && words[at] in between) places(said, between, at + 1, next, at) else null
        }

        /** Those of the words [at] some places that belong to it, where [part] stands for whatever is said there. */
        private fun own(part: Part, at: IntRange, said: Sentence, isLast: Boolean, passed: Int): List<Int> = when {
            isLoose || part.isBehindBreak -> emptyList()
            // "Danke, und noch einen für acht": nor does what is put in between, once there was a comma.
            !isLast -> at.toList().takeIf { (1..at.last + 1).none(said::breaksAt) }.orEmpty()
            // "Danke, für morgen einen Wecker", "Danke, und noch einen für acht": what follows the comma is not all of it its own.
            said.breaksAt(at.first - 1) || (at.first - 1 downTo 1).firstOrNull(said::breaksAt).let { it != null && it <= passed } -> emptyList()
            else -> at.takeWhile { !said.breaksAt(it) }
        }
    }

    /** One word of a phrase, or one of several. */
    private class Part(said: String, lists: (List<String>) -> List<Words>) {
        val isBehindBreak = said.startsWith(BREAK)
        val isOptional = said.removePrefix(BREAK).startsWith('(')
        val isAny = said.trimStart(',', '(').startsWith(ANY)

        /** How many words `…` stands for: `…2` for no more than two. */
        val most = said.filter(Char::isDigit).toIntOrNull() ?: MOST_ANY
        val either: List<Words> = if (isAny) emptyList() else lists(said.trim(',', '(', ')').split('/'))

        /** What [follows] says from behind it on, where it stands at [at]. */
        fun <T> at(said: Sentence, at: Int, follows: (Int) -> T?): T? = said.lists.getOrNull(at)?.withIndex()?.firstNotNullOfOrNull { (more, lists) ->
            if (either.any(lists::contains)) follows(at + more + 1) else null
        }
    }

    /** One word or another, what words begin or end with, and two or three that belong together. */
    private class Words(val all: List<String>)

    private val PHRASES = ConcurrentHashMap<String, Phrases>()
    private val FILES = listOf("assistant-social", "assistant-itself")

    /** Of what is said as to a person, what is answered before the rest: "Danke, frohe Weihnachten" is wished back. */
    private val WEIGHT = listOf(
        Topic.NEED, Topic.RUDE, Topic.QUIET, Topic.SORRY, Topic.JOKE, Topic.SAD, Topic.GLAD, Topic.WISH, Topic.FLIRTING, Topic.THANKS, Topic.PRAISE,
        Topic.LAUGHING, Topic.SWEARING, Topic.WELLBEING, Topic.THERE, Topic.FINE, Topic.BYE, Topic.HELLO
    )

    /** The signs that stand for a word. Of several the first in this list is meant: "😂👍" laughs. */
    private val SIGNS: List<Pair<Phrase, Set<String>>> = listOf(
        Topic.RUDE to "🖕 😡 🤬 💩 😠 👿 🤮", Topic.SAD to "😢 😭 😞 😔 🥺 ☹ 🙁 😟 😥 :( :-( :'( ;(", Topic.LAUGHING to "😂 🤣 😆 😹 😅 :d :-d =d",
        Topic.THANKS to "🙏", Topic.FLIRTING to "😘 😍 😚 😗 🥰 💋 💕 💖 💘 💞 ❤ ♥ 🧡 💛 💚 💙 💜 🖤 🤍 💗 💓 💝 🫶 <3 <33 <333 :* :-*",
        Topic.WRONG to "👎", Topic.HELLO to "👋", Topic.PRAISE to "👍 👌 👏 🔥 💯 🎉 🏆 ⭐ 🌟 💪 🤩 🙌 🥇 🤘 ✌ 😎", Topic.FINE to "✅ ✔ ☑ 🆗",
        Topic.GLAD to "😊 🙂 😀 😃 😄 😁 ☺ 😌 😇 😉 😺 🥳 🤗 :) :-) ;) ;-) =) (: :p :-p"
    ).map { (topic, signs) -> Phrase(topic, "") { throw IllegalStateException() } to signs.split(' ').toSet() }
    private val SMILEYS: Set<String> = SIGNS.flatMapTo(mutableSetOf()) { (_, all) -> all.filter { it.codePointAt(0) <= LAST_OF_THE_BASIC } }

    private const val MOST_PARTS = 4

    /**
     * What is said beside a request and is no part of it. Not a "doch nicht", which takes the rest of it back, not a "hör auf",
     * which may be the request, and not how somebody is, which may be why they ask.
     */
    private val MANNERS = setOf(
        Topic.THANKS, Topic.PRAISE, Topic.RUDE, Topic.SWEARING, Topic.SORRY, Topic.HELLO, Topic.LAUGHING, Topic.FLIRTING, Topic.WISH, Topic.THERE
    )

    /** What is right to be answered whatever else was asked for: its answer asks what is needed, or a joke was asked for. */
    private val ANSWERS_ANYTHING = setOf(Topic.RUDE, Topic.SWEARING, Topic.NEED, Topic.JOKE)

    private val WORD = Regex("""\p{L}+""")

    /** "dankeee", "sooo": nobody writes a letter three times who does not draw it out. */
    private val DRAWN_OUT = Regex("""(\p{L})\1{2,}""")

    private const val BETWEEN = "between"

    /** The words a wish is made with: "bitte", "kannst". */
    private const val ASKING = "asking"

    /** Where one part of a sentence ends and the next begins, besides at a comma: "und". */
    private const val AND = "and"

    /** What is sworn in the middle of a request, and at what it is about (see [isSworn] and [isSwornAt]). */
    private const val SWORN = "SWORN"
    private const val SWORN_AT = "SWORNAT"
    private const val SHARED = "?"
    private const val ASKED = "?"
    private const val LOOSE = "~"
    private const val ANY = "…"
    private const val BREAK = ","
    private const val STAR = "*"
    private const val JOINED = '_'

    /** Behind it begin the drawn signs; up to here a sign is made of letters and points. */
    private const val LAST_OF_THE_BASIC = 0x7F

    /** How many words `…` stands for at most, and how long a sentence about the assistant is. */
    private const val MOST_ANY = 8

    private const val FEW = 3
    private const val SOME = 7
    private const val LONGEST = 120

    /** From how many letters on a slip is looked for, and from how many on any letter of it may be wrong. */
    private const val SHORT = 4
    private const val LONG = 9
}
