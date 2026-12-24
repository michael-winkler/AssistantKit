package com.nmd.assistantkit.core

import java.time.LocalDate

/**
 * A sentence that says something and then what is to be done about it: "Der Kaffee ist alle, setz **den**
 * auf die Liste", "I never read that newspaper, cancel **it**", "Der Türcode ist 4711, merk dir **das**".
 *
 * The order at the end names nothing. What it means was said a breath before, in the same sentence, and
 * whoever hears it puts the two together: "setz Kaffee auf die Liste". Taken word by word the shopping
 * list was given "Kaffee ist alle". What an order means that points at the sentence **before** is
 * [AssistantMentions]' business.
 *
 * Read by the words alone: a flow that asks [AssistantContents] for the text has no catalogue at hand.
 */
internal object AssistantWithin {

    /**
     * @property reason what is said first.
     * @property order what is to be done, as it was said.
     * @property thing what the short word in it stands for: "Kaffee", "that newspaper". `null` where it
     * stands for everything said before: "der Türcode ist 4711".
     * @property isListed it is to be put on a list, and none was named: "auf die Liste", "drauf".
     */
    class Found(val reason: String, val order: String, private val pointer: IntRange, val thing: String?, val isLacking: Boolean, val isListed: Boolean) {

        /** The order with the thing in it: "setz Kaffee auf die Liste". */
        val written: String? get() = thing?.let { order.replaceRange(pointer, it) }
    }

    fun of(sentence: String, today: LocalDate): Found? {
        if (sentence.trimEnd().endsWith('?')) return null
        // "Oma hat am dritten Geburtstag, **den dürfen wir nicht vergessen**" says it without an order.
        REMARK.find(sentence)?.takeIf { it.range.first > 0 }?.let { remark ->
            return Found(sentence.substring(0, remark.range.first).trim(), remark.value.trim(*MARKS), 0..0, thing = null, isLacking = false, isListed = false)
        }
        val words = NOT_SPACE.findAll(sentence).map { Word(it.range, it.value.trim(*MARKS), AssistantEngine.normalize(it.value).trim()) }
            .filter { it.plain.isNotEmpty() }.toList()
        val verb = (words.lastIndex - 1 downTo SHORTEST).firstOrNull { isOrder(words, it) && pointer(words, it) != null } ?: return null
        val pointer = pointer(words, verb) ?: return null
        var end = verb
        while (end > 0 && words[end - 1].plain in LEADING) end--
        // "Such die Notiz und lösch sie" are two orders, and the second is about the first.
        if (end < SHORTEST || isOrder(words, 0) || words[0].plain in ASKING || words[0].plain in LOOKING) return null
        // "It would be great if you could jot this down" is one sentence, and says nothing before it.
        if (words[end - 1].plain in JOINED) return null
        val reason = sentence.substring(0, words[end - 1].range.last + 1).trim().trimEnd(*MARKS).replace(ANNOUNCED, "")
        val order = sentence.substring(words[verb].range.first).trim()
        val isTaken = isTaking(words[verb].plain)
        val lacking = AssistantNeeds.of(reason, today, isShared = false)
        val rest = words.drop(pointer + 1).map { it.plain }.filterNot { it in PASSING }
        val isListed = !isTaken && (rest.lastOrNull() in ON_IT || rest.lastOrNull()?.let { last -> LISTS.any(last::endsWith) } == true)
        val at = words[pointer].range.first - words[verb].range.first
        return Found(
            reason, order, at until at + words[pointer].text.length, isListed = isListed, isLacking = lacking != null,
            thing = if (isTaken) thing(reason, today)?.let { asMeant(it, words[pointer].plain) } else lacking?.takeIf { isListed }
        )
    }

    private class Word(val range: IntRange, val text: String, val plain: String)

    private fun isTaking(word: String) = word in TAKING
    private fun isOrder(words: List<Word>, at: Int): Boolean = words[at].plain.let {
        isTaking(it) || it !in FORGETTING && AssistantContents.keeps(listOf(it)) && !AssistantContents.isKept(it) || AssistantContents.isVerbOfPutting(it)
    }

    /** The short word the order at [verb] is about - `null` where it has one of its own. */
    private fun pointer(words: List<Word>, verb: Int): Int? {
        // "Erinnere mich um acht dran", "remind me about it tomorrow".
        if (AssistantContents.keeps(listOf(words[verb].plain))) {
            (verb + 1..words.lastIndex).firstOrNull { words[it].plain in TO_IT || it > verb + 1 && words[it].plain in POINTING && words[it - 1].plain in ABOUT }
                ?.let { at -> return at.takeIf { words.drop(it + 1).none { word -> word.plain in CLAUSES } } }
        }
        val at = (verb + 1..words.lastIndex).firstOrNull { words[it].plain !in PASSING } ?: return null
        val next = words.getOrNull(at + 1)?.plain
        // "Leg **die Reise** mal an": the entry itself, whatever it was called before.
        val isEntry = words[at].plain in TO_ENTRY && next in ENTRIES
        if (!isEntry && (words[at].plain !in POINTING || words[at].plain in ARTICLES && next != null && next !in BEHIND)) return null
        // "Mach das" says nothing about where: only what goes somewhere is to be put there. "Speicher das" says it itself.
        val isPut = !isTaking(words[verb].plain) && AssistantContents.isVerbOfPutting(words[verb].plain) && !AssistantContents.keeps(listOf(words[verb].plain)) &&
            words[verb].plain !in SAVING
        return at.takeIf { !isPut || isEntry || words.drop(at + 1).any { it.plain in ON_IT || it.plain in PLACES } }
    }

    /**
     * What [reason] is about: "Das Zeitungsabo" of "Das Zeitungsabo lese ich nie", "the haircut on Friday"
     * of "The haircut on Friday won't work", "Spotify" of "I don't use Spotify anymore".
     */
    private fun thing(reason: String, today: LocalDate): String? {
        val words = NOT_SPACE.findAll(reason).map { Word(it.range, it.value.trim(*MARKS), AssistantEngine.normalize(it.value).trim()) }.toList()
        val dates = AssistantPeriods.words(reason, today)
        fun isNamed(at: Int) = words[at].let { it.text.firstOrNull()?.isUpperCase() == true && it.plain !in dates && it.plain !in SPEAKING && it.plain !in OPENING }
        fun isArticle(at: Int) = words.getOrNull(at)?.plain in OPENING
        val named = (1..words.lastIndex).firstOrNull(::isNamed)
        val (from, to) = when {
            named != null -> {
                var last = named
                while (last < words.lastIndex && isNamed(last + 1)) last++
                (if (isArticle(named - 1)) named - 1 else named) to last
            }
            words[0].plain in SPEAKING -> {
                val start = words.indices.lastOrNull(::isArticle) ?: return null
                val behind = words.indices.lastOrNull { it > start && words[it].plain !in ANY_MORE } ?: return null
                start to behind
            }
            else -> {
                val predicate = (1..words.lastIndex).firstOrNull { words[it].plain.substringBefore(' ') in SAYING } ?: return null
                0 to predicate - 1
            }
        }
        // "Der Friseur am Freitag": which one it is.
        var last = to
        (minOf(words.lastIndex, to + MOST_WHEN) downTo to + 1).firstOrNull {
            AssistantWhen.isWhen(reason.substring(words[to + 1].range.first, words[it].range.last + 1), today)
        }?.let { last = it }
        val said = reason.substring(words[from].range.first, words[last].range.first + words[last].text.length)
        return if (from == 0 && isArticle(0)) said.replaceFirstChar(Char::lowercase) else said
    }

    /** "**Der** Friseur ... sag **den** ab" is "sag den Friseur ab": the short word is in the case the order wants. */
    private fun asMeant(thing: String, pointer: String): String =
        CASES[pointer]?.takeIf { thing.substringBefore(' ') in NAMED }?.let { it + " " + thing.substringAfter(' ') } ?: thing

    private val CASES = mapOf("den" to "den", "ihn" to "den", "die" to "die", "sie" to "die", "das" to "das", "es" to "das")
    private val NAMED = setOf("der", "die", "das", "den", "dem")

    private fun words(list: String): Set<String> = list.split(' ').toSet()

    /** What is said behind a thing that is not to be forgotten, and says nothing more about it. */
    private val REMARK = Regex(
        """,\s*(?:und\s+|and\s+|a\s+|i\s+)?(?:(?:den|die|das|es|ihn|sie)\s+)?(?:(?:dürfen|darf|sollten|sollte|müssen|muss|wollen|will)\s+(?:wir|ich)\s+(?:(?:das|es|den|ihn|sie|ja|dieses jahr|""" +
            """diesmal|auf keinen fall|unbedingt|bloß|bitte|nicht|wieder|schon)\s+)+(?:vergessen|verpassen)|(?:bitte\s+)?(?:nicht|bloß nicht|ja nicht)\s+(?:wieder\s+)?vergessen|""" +
            """(?:we|i)\s+(?:must|can|should|really must|really can)(?:n't|n’t|\s*not)\s+(?:forget|miss)(?:\s+(?:it|that|this|him|her))?(?:\s+(?:again|this time|this year))?|""" +
            """(?:please\s+)?(?:don't|don’t|do not)\s+(?:let\s+(?:me|us)\s+)?forget(?:\s+(?:it|that|this))?(?:\s+again)?|""" +
            """nie\s+(?:możemy|mogę|wolno nam|wolno mi)\s+(?:o\s+(?:tym|nim|niej)\s+)?(?:znowu\s+)?zapomnieć(?:\s+o\s+(?:tym|nim|niej))?|(?:żebyśmy|żebym)\s+(?:znowu\s+)?nie\s+zapomnie\p{L}+|""" +
            """(?:na\s+(?:to|něj|ni)\s+)?(?:nesmíme|nesmím)\s+(?:na\s+(?:to|něj|ni)\s+)?(?:zase\s+)?zapomenout|ať\s+(?:na\s+(?:to|něj|ni)\s+)?nezapomen\p{L}+)\s*[.!]*\s*$""", RegexOption.IGNORE_CASE
    )

    /** Verbs that keep what they are said of, wherever that is. */
    private val SAVING = words("speicher speichere sicher sichere save store uloz")

    /** What an entry is called itself, whatever it is about, and what stands before it. */
    private val ENTRIES = words(
        "termin reise eintrag geburtstag ausflug fahrt veranstaltung trip event appointment entry birthday journey wyjazd podroz wydarzenie termin spotkanie urodziny wpis cestu vylet udalost schuzku narozeniny zaznam"
    )
    private val TO_ENTRY = words("den die das the that this ten te to tu tam tuhle tohle ty")

    private val NOT_SPACE = Regex("""\S+""")
    private val MARKS = charArrayOf(',', ';', '.', ':', '!', '-', '–', ' ')

    /** How many words say something, at least: "Došla káva". */
    private const val SHORTEST = 2
    private const val MOST_WHEN = 4

    /** "Mir ist grad was eingefallen, ..." only says that something follows. */
    private val ANNOUNCED = Regex(
        """^(?:mir ist (?:gerade|grad|eben|noch|da)\s*(?:noch\s+)?(?:was|etwas) eingefallen|mir fällt (?:gerade|grad|da|noch)\s*(?:noch\s+)?(?:was|etwas) ein|""" +
            """i(?:'ve|’ve)? just (?:thought of|remembered) something|coś mi się przypomniało|něco mě napadlo)[,:.!]?\s+""", RegexOption.IGNORE_CASE
    )

    /** Verbs that take something away, in the forms an order has. */
    private val TAKING = words(
        "loesch loesche streich streiche kuendige kuendig sag sage storniere stornier entferne entfern verwirf cancel delete drop remove scrap ditch bin " +
            "usun skasuj odwolaj anuluj wykresl smaz zrus vymaz odstran odhlas"
    )

    /** "Vergiss das" keeps nothing. */
    private val FORGETTING = words("vergiss vergesst forget zapomnij zapomen")

    /** The short words, and those of them that may also stand before a thing: "das Auto", "that meeting". */
    private val POINTING = words("den die das es sie ihn dies it that this them those these go ja je to ten te ho ji ty")
    private val ARTICLES = words("den die das dies that this those these to ten te ty")

    /** ... unless one of these follows: "setz das **auf** die Liste". */
    private val BEHIND = words(
        "auf in an ab ein mit mal bitte doch noch auch fest weg raus runter rein drauf dazu rauf hin auch gleich schnell zu fuer morgen heute " +
            "to on into in off from down for please too again tomorrow today out as do na z ze w v prosze prosim jutro zitra"
    )
    private val TO_IT = words("dran daran")
    private val ABOUT = words("about of o na")
    private val CLAUSES = words("dass that ze zeby zebym abych")

    /** What stands between the verb and the short word. */
    private val PASSING = words("mir dir uns mal bitte doch noch auch gleich schnell me us please also mi nam sobie si prosze prosim")

    /** What says that something goes on what is meant anyway: "setz die mit drauf". */
    private val ON_IT = words("drauf dazu rauf hin ein fest rein on in down auf")
    private val PLACES = words("auf in an zu zur zum to on into do na k ke mezi")
    private val LISTS = listOf("liste", "zettel", "list", "listy", "liscie", "seznam", "seznamu", "drauf", "dazu", "rauf")

    /** What leads to the order: "..., also setz ihn bitte ...", "so please ...". */
    private val LEADING = words("und also bitte dann kannst koenntest du so and then please could can you just wiec i a prosze prosim tak takze")
    private val JOINED = words("if whether that wenn falls ob dass gdybys jesli zebys czy kdybys kdyby jestli abys")
    private val ASKING = words("wie was wer wo wann warum how what who where when why co kto gdzie kiedy jak kdo kde kdy")
    private val LOOKING = words("such suche suchen find finde zeig zeige oeffne show find search open look get pokaz znajdz szukaj otworz ukaz najdi hledej otevri")

    /** Who does something with the thing, and is not it. */
    private val SPEAKING = words("ich wir i we ja my man mir mich uns es it")

    /** What a thing begins with. */
    private val OPENING = words(
        "der die das den dem ein eine einen mein meine meinen meinem meiner unser unsere unseren dieser diese dieses diesen the a an my our that this those these " +
            "ten ta te moj moja moje moj muj ma nas nase"
    )

    /** What is said of a thing, behind which it is no longer named. */
    private val SAYING = words(
        "ist sind wird werden war hat haben geht faellt kann klappt passt findet brauch brauche brauchen benutz benutze nutz nutze les lese guck gucke guckt schau schaue " +
            "hoer hoere kostet mag ist is are was were won wont isn isnt aren doesn doesnt don dont will has have hasn didn can cant costs got just isnt s " +
            "jest sa nie juz se je neni jsou uz nebude nebudu byl bylo"
    )
    private val ANY_MORE = words("anymore more any lately now mehr juz wiecej uz ani")
}
