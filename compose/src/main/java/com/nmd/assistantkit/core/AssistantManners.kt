package com.nmd.assistantkit.core

import java.time.LocalDate

/**
 * Takes out of a request what is said in it to the assistant as to a person: "**Du Idiot**, stell den Wecker",
 * "Setz Brot auf die Liste **danke dir**", "Where **the hell** are my pictures".
 *
 * **Why.** What is wanted is understood with all of it: the words that say so stand beside it. But the text of a note is
 * what is left when everything that only asks for the note is taken away (see [AssistantContents]). So a list had
 * "Brot, danke dir" on it, and a reminder was called "Milch, du Trottel".
 *
 * **What is taken out.** The phrases [AssistantItself] knows, at the beginning and at the end - whoever dictates has no
 * comma there; swearing wherever it stands; and a swear word before what it is about, "den **blöden** Zahnarzt".
 *
 * **What stays.** What somebody else is to be told, for "Sag Ute, sie ist ein Schatz" praises Ute. What stands
 * behind a colon or between quotation marks, for that is wanted as it is. And a sentence that says nothing else.
 */
internal object AssistantManners {

    fun without(query: String, language: String, today: LocalDate): String =
        if (query.length > LONGEST || !mayHold(query, language)) query else Request(query, language, today).plain()

    /** Whether anything of it can be in [query] at all: in most requests nothing is, and that is seen at a glance. */
    private fun mayHold(query: String, language: String): Boolean = AssistantItself.mayHoldManner(query, language) ||
        AssistantEngine.tokenize(query).any { it in CALLS || it in IMPATIENT || AssistantItself.isPartOfSwearing(it, language) }

    /** Whether [query] wants something of the app besides what it says to the assistant: "Du nervst zeig mir die Notizen". */
    fun holdsRequest(query: String, language: String, today: LocalDate = Assistant.today()): Boolean =
        without(query, language, today).let { it.length < query.length && isRequest(it, language) }

    private class Word(val text: String, val from: Int, val to: Int) {
        val plain: String = AssistantEngine.normalize(text).trim()
        val isCapital: Boolean get() = text.firstOrNull { it.isLetter() }?.isUpperCase() == true
    }

    private class Request(private val query: String, private val language: String, private val today: LocalDate) {

        /** Up to here nobody writes down what is wanted as it is. */
        private val end = WRITTEN.find(query)?.range?.first ?: query.length
        private val isWritten = end < query.length

        /** The parts of the sentence, each from its first letter to its last. */
        private val parts: List<IntRange> = AssistantItself.breaks(language).findAll(query.substring(0, end)).map { it.range }.toList().let { breaks ->
            (listOf(0) + breaks.map { it.last + 1 }).zip(breaks.map { it.first } + end) { from, to ->
                val said = (from until to).filterNot { query[it].isWhitespace() }
                if (said.isEmpty()) IntRange.EMPTY else said.first()..said.last()
            }
        }.filterNot(IntRange::isEmpty)

        /** "Notiz Auto kaputt, so ein Mist": there every word is dictated that does not speak to the assistant. */
        private val isNoted = AssistantEngine.tokenize(query).firstOrNull()?.let(AssistantContents::isKept) == true

        private fun textOf(part: IntRange) = query.substring(part.first, part.last + 1)

        /** What [part] says to the assistant. "Morgen" and "bis Freitag" may be a day as well, and then they are needed. */
        private fun manner(part: IntRange): AssistantItself.Topic? = AssistantItself.manner(textOf(part), language)?.takeUnless {
            AssistantWhen.isWhen(textOf(part), today) || when (it) {
                // "Mathe 7. Klasse" praises nobody.
                AssistantItself.Topic.PRAISE -> ORDINAL.containsMatchIn(query.substring(0, part.first))
                // "Geht es, die Notizen zu zeigen?" goes on behind its comma.
                AssistantItself.Topic.THERE -> part.last < end - 1 && query.substring(part.last + 1).trimStart().startsWith(',')
                else -> false
            }
        }
        private fun isCall(part: IntRange) = AssistantEngine.tokenize(textOf(part)).let { words -> words.isNotEmpty() && words.all(CALLS::contains) }

        /** The request alone - or all of the sentence, where there is none in it. */
        fun plain(): String {
            if (parts.isEmpty()) return query
            val from = first() ?: return query
            // "Nochmal, du Trottel: Wecker auf sieben".
            if (from > end) return Request(query.substring(from), language, today).plain()
            val last = if (isWritten) query.length else last(from)
            // Without its last word "Schreib Mama, danke" tells her nothing.
            val isTold = AssistantContents.tellsSomebody(query, today) || last < query.length && AssistantContents.tellsSomebody(query.substring(from, last), today)
            // "Schreib auf, du bist blöd": nothing else is left that could be meant to be written down.
            val to = if (isTold || last < query.length && isBare(query.substring(from, last))) query.length else last
            val left = if (isTold) query.substring(from, to) else swornAt(from, minOf(to, end)) + query.substring(minOf(to, end), to)
            if (left.length == query.length) return query
            // The question mark stood behind what is gone: "Stellst du den Wecker auf sieben, du Schlafmütze?"
            val mark = if (query.trimEnd().endsWith('?') && !left.trimEnd().endsWith('?')) "?" else ""
            return (left.trim { it.isWhitespace() || it in PAUSES }.let { if (from > 0) withoutLead(it) else it } + mark).takeUnless { AssistantItself.saysNothing(it, language) } ?: query
        }

        /** "Danke, und **jetzt** noch Butter": that only led on to it. "Jetzt einen Timer" by itself may mean the hour. */
        private fun withoutLead(text: String): String {
            val words = words(text)
            return words.dropWhile { it.plain in LEADS }.firstOrNull()?.let { text.substring(it.from) } ?: text
        }

        /** Where the request begins behind what is said before it - `null` where there is no request. */
        private fun first(): Int? {
            // "Nochmal, du Trottel: Wecker auf sieben". "Danke: Karte für Oma" has a heading, and no insult is one.
            if (isWritten && query[end] == ':' && parts.any { manner(it)?.isAngry == true } && parts.all { manner(it) != null || isNothing(it) }) return end + 1
            var at = 0
            while (at < parts.size && behindManner(parts[at]) == null) {
                at = (asideFrom(at) ?: break) + 1
                // "Danke, dass du daran gedacht hast, und jetzt …": that is still the thank-you.
                while (at < parts.size && wordOf(parts[at]) in CLAUSES) at++
            }
            // "Danke, bis dann" wants nothing.
            if (at > parts.lastIndex) return null
            // "Danke und Grüße an Oma schreiben": behind an "und" it has to be a request.
            while (at > 0 && (wordOf(parts[at]) in CLAUSES || query.substring(parts[at - 1].last + 1, parts[at].first).any(Char::isLetter) && !asks(query.substring(parts[at].first)))) at--
            return behindManner(parts[at]) ?: parts[at].first
        }

        /** Where a request begins in [part] that has no comma before it: "Du blöde Kiste **stell den Wecker**". */
        private fun behindManner(part: IntRange): Int? {
            val words = words(part.first, part.last + 1)
            return (1..minOf(MOST_WORDS, words.lastIndex)).firstOrNull { asks(query.substring(words[it].from, part.last + 1)) && manner(part.first until words[it - 1].to) != null }?.let { words[it].from }
        }

        /** Whether [part] says something to the assistant, and nothing else. "Geht das?", "ok?" and a goodbye do so only at the end. */
        private fun isAside(part: IntRange, isLast: Boolean = false) = manner(part) != null || isCall(part) ||
            isLast && AssistantItself.mannerAtEnd(textOf(part), language, isAsked = query.trimEnd().endsWith('?')) && !AssistantWhen.isWhen(textOf(part), today)
        private fun isNothing(part: IntRange) = AssistantItself.saysNothing(textOf(part), language)
        private fun wordOf(part: IntRange) = AssistantEngine.tokenize(textOf(part)).firstOrNull()

        /** The last of the parts from the one [at] on that are such a phrase together: "Himmel, Arsch und Zwirn". */
        private fun asideFrom(at: Int): Int? =
            (minOf(parts.lastIndex, at + MOST_TOGETHER) downTo at).firstOrNull { isAside(parts[at].first..parts[it].last, isLast = it == parts.lastIndex) }

        /** The first of the parts up to the one [at] that are such a phrase together: "Na also, geht doch". */
        private fun asideUpTo(at: Int): Int? =
            (maxOf(0, at - MOST_TOGETHER)..at).firstOrNull { isAside(parts[it].first..parts[at].last, isLast = at == parts.lastIndex) }

        /** Where the request that begins at [from] ends, before what is said behind it. */
        private fun last(from: Int): Int {
            val start = parts.indexOfLast { it.first <= from }
            var at = parts.lastIndex
            while (at > start && behindManner(parts[at]) == null && !(isNoted && manner(parts[at]) != AssistantItself.Topic.THANKS && !isToYou(parts[at]))) {
                at = maxOf(start, (asideUpTo(at) ?: break) - 1)
            }
            while (at < parts.lastIndex && query.substring(parts[at].last + 1, parts[at + 1].first).any(Char::isLetter) && !isThanks(parts[at + 1])) at++
            val part = parts[at]
            val words = words(maxOf(from, part.first), part.last + 1)
            val behind = (maxOf(1, words.size - MOST_WORDS)..words.lastIndex).firstOrNull { isBehind(words, it) }
            return when {
                behind != null -> words[behind - 1].to
                at < parts.lastIndex -> part.last + 1
                else -> query.length
            }
        }

        /** Whether [text] only says that something is to be written down, and not what. */
        private fun isBare(text: String) = AssistantEngine.tokenize(text).let { words -> words.size <= FEW_WORDS && AssistantContents.keeps(words) && AssistantContents.asked(text, today = today).isNullOrBlank() }

        private fun isToYou(part: IntRange) = wordOf(part) in YOU

        /** "Milch **und danke**" - and "Milch und Merci" are two things to buy. */
        private fun isThanks(part: IntRange) = manner(part) == AssistantItself.Topic.THANKS && textOf(part) !in SWEETS

        /** Whether the words from [at] on are said to the assistant, with no comma before them. */
        private fun isBehind(words: List<Word>, at: Int): Boolean {
            val said = words.drop(at)
            val topic = manner(said.first().from until said.last().to) ?: return false
            val before = words.take(at)
            return when {
                said.first().plain in YOU -> said.size > 1
                // "Song Thank You", "Erinnere mich daran, Oma danke zu sagen", "Kauf ihr ein Merci".
                topic == AssistantItself.Topic.THANKS -> !(said.size > 1 && language == ENGLISH && said.all { it.isCapital }) && before.last().plain !in BEFORE_THANKS && said.last().text !in SWEETS
                topic.isAngry -> !isNoted && isComplete(before)
                else -> false
            }
        }

        /** Whether nothing more has to follow [words]: they end with a number, a day or a place. */
        private fun isComplete(words: List<Word>): Boolean {
            val plain = words.map { it.plain }
            return plain.last().any(Char::isDigit) || (AssistantNumbers.of(plain.last()) ?: 0) > 1 || AssistantContents.placeEndingAt(plain, plain.lastIndex) != null ||
                AssistantDurations.isLength(plain.takeLast(2).joinToString(" ")) || AssistantWhen.isWhen(plain.last(), today)
        }

        /** What stands from [from] to [to] without what is only sworn: "Wo **zum Teufel** sind meine Bilder". */
        private fun swornAt(from: Int, to: Int): String {
            val words = words(from, to)
            val gone = BooleanArray(words.size)
            var at = 0
            while (at < words.size) {
                val many = (minOf(MOST_SWORN, words.size - at) downTo 1).firstOrNull { !isNoted && AssistantItself.isSworn(words.subList(at, at + it).map(Word::plain), language) }
                    ?: 1.takeIf { at in 1..FEW_WORDS && words[at].plain in IMPATIENT && (1 until at).all { place -> words[place].plain in AT_THE_ORDER } }
                val isBefore = !isNoted && many == null && at in 1 until words.lastIndex && words[at].isJoined() && AssistantItself.isSwornAt(words[at].plain, language)
                for (it in at until at + (many ?: if (isBefore) 1 else 0)) gone[it] = true
                at += many ?: 1
            }
            if (gone.none { it } || gone.all { it }) return query.substring(from, to)
            return words.filterIndexed { place, _ -> !gone[place] }.joinToString(" ") { it.text }
        }

        /** Whether the next word belongs to this one. */
        private fun Word.isJoined() = text.last().isLetter()

        private fun asks(text: String) = isRequest(text, language)

        private fun words(from: Int, to: Int): List<Word> = words(query.substring(from, to), from)
    }

    /** The words of [text], which stands at [from] of the sentence. */
    private fun words(text: String, from: Int = 0): List<Word> = NOT_SPACE.findAll(text).map { Word(it.value, from + it.range.first, from + it.range.last + 1) }.toList()

    /** Whether [text] begins with wanting something of the app: "stell …", "kannst du …", "wann …", "jetzt noch …". */
    private fun isRequest(text: String, language: String): Boolean {
        val words = AssistantEngine.tokenize(text)
        val said = words.dropWhile { it in NEXT || it in POLITE }
        // "Danke für alles, was du gemacht hast" asks nothing.
        if (said.isEmpty() || AssistantEngine.asksQuestion(said[0], language) && said.getOrNull(1) in SUBJECTS) return false
        return (words.first() in NEXT || AssistantAims.opensWithOrder(text, language) || AssistantItself.isAsking(said[0], language) ||
            AssistantEngine.asksQuestion(said[0], language))
    }

    private val AssistantItself.Topic.isAngry: Boolean get() = this == AssistantItself.Topic.RUDE || this == AssistantItself.Topic.SWEARING

    private val NOT_SPACE = Regex("""\S+""")

    /** Where it is written down as it is wanted: behind a colon, in quotation marks. "8:30" has none. */
    private val WRITTEN = Regex(""":(?=\s|\p{L})|[„“”"«»‚]""")
    private const val PAUSES = ",;-–"
    private val ORDINAL = Regex("""\d\.\s*$""")

    /** Who is called before anything is said: "Mann, stell den Wecker". */
    private val CALLS = setOf("mann", "mensch", "alter", "alta", "digga", "digger", "bro", "bruder", "ey", "eyy", "hey", "man", "dude", "mate", "stary", "chlopie", "vole", "hele", "cece", "kamo")
    private val YOU = setOf("du", "ihr", "you", "ya", "ty", "wy", "vy")
    private val SUBJECTS = YOU + setOf("ich", "er", "sie", "es", "wir", "man", "i", "he", "she", "it", "we", "they", "ja", "on", "ona", "my", "oni", "jste", "jsi", "jsem", "jsme")

    /** What leads on to the next thing that is wanted: "Danke, **jetzt noch** Butter". */
    private val NEXT = setOf("jetzt", "dann", "noch", "nun", "now", "then", "next", "teraz", "potem", "jeszcze", "ted", "pak", "jeste")
    private val POLITE = setOf("bitte", "mal", "also", "please", "and", "prosze", "prosim")

    private val LEADS = setOf("jetzt", "dann", "nun", "now", "then", "next", "teraz", "potem", "ted", "pak")

    /** "Erinnere mich **endlich** an Milch" - and "Endlich Urlaub" is what somebody may want to have written down. */
    private val IMPATIENT = setOf("endlich", "gefaelligst", "finally", "wreszcie", "konecne")
    private val AT_THE_ORDER = setOf("mir", "mich", "uns", "jetzt", "doch", "mal", "bitte", "me", "us", "just", "please", "mi", "nam", "nas", "mnie", "juz", "uz", "prosze", "prosim")

    /** Behind these a "danke" is what is to be said or bought. */
    private val BEFORE_THANKS = setOf(
        "sag", "sage", "sagen", "ein", "eine", "einen", "als", "zum", "mit", "fuer", "say", "saying", "a", "the", "big", "as", "for", "with",
        "powiedz", "powiedziec", "jako", "na", "za", "rict", "rekni", "rici"
    )

    /** "Merci" is a box of chocolates as well. */
    private val SWEETS = setOf("Merci")

    /** What goes on with what was said before the comma: "Danke, **dass** du daran gedacht hast". */
    private val CLAUSES = setOf("dass", "weil", "that", "because", "ze", "bo", "protoze")

    private const val ENGLISH = "en"
    private const val MOST_TOGETHER = 2
    private const val FEW_WORDS = 4
    private const val MOST_WORDS = 9
    private const val MOST_SWORN = 4
    private const val LONGEST = 160
}
