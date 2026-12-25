package com.nmd.assistantkit.ui

/**
 * What of an answer is drawn, so that nothing stands in it twice.
 *
 * An answer is a whole sentence: it is read out, copied, kept and searched. What it is about may stand beside it as
 * a value or as rows, and then both said the same - "17 × 23 = 391" over a card with "391" and "17 × 23". Whoever
 * reads a thing twice looks for the difference. So the words of the parts are compared, and each thing is drawn where
 * it is seen best: the value large, what was found as rows, and the sentence for what neither of them says.
 *
 * Only what is certainly the same is left out: a "kein" or a "nur" is a word like any other here, and a single word
 * that stands nowhere else keeps the whole sentence.
 */
internal object AssistantOnce {

    /** The texts of an `AssistantHighlight`. */
    class Value(val lead: String, val caption: String, val title: String, val subtitle: String, val isComplete: Boolean)

    /**
     * What is drawn of a sentence and its value.
     *
     * @property lead whether the value is set apart. Where it is not, it stands in the sentence.
     * @property within where in the sentence it does.
     * @property spoken what is read out in the place of a sentence that is not drawn.
     */
    class Drawn(
        val sentence: Boolean, val lead: Boolean = false, val title: Boolean = false, val subtitle: Boolean = false,
        val within: IntRange? = null, val spoken: String = ""
    )

    /**
     * @param question what was asked. "Weihnachten" need not be said again to somebody who asked when it is.
     * @param rows the texts of what was found and stands under the sentence.
     * @param hasList whether an explanation or a choice stands there: the sentence is its heading then.
     */
    fun of(sentence: String, question: String, value: Value? = null, rows: List<String> = emptyList(), hasList: Boolean = false): Drawn {
        val told = words(sentence)
        val asked = words(question)
        val shown = value?.let { words(it.lead) + words(it.title) + words(it.subtitle) }.orEmpty() + rows.flatMap(::words)
        val unit = value?.let { words(it.caption) }.orEmpty()
        // Whoever asked whether tomorrow is free is told so by the sentence, although every word of it was theirs.
        val known = if (hasList || everyWord(question).any { it in ASKING }) shown + asked else shown
        val isSaid = value?.isComplete == true || (value != null || rows.isNotEmpty() || hasList) &&
            told.all { it.isIn(known, unit) }

        if (value == null) return Drawn(sentence = !isSaid, spoken = sentence)
        fun adds(line: String, to: List<String>) = line.isNotBlank() && words(line).let { words -> words.isEmpty() || !words.all { it.isIn(to) } }
        if (isSaid) return Drawn(
            sentence = false, lead = true, title = adds(value.title, to = asked), subtitle = adds(value.subtitle, to = asked),
            spoken = (listOf(sentence.trimEnd('.')) + listOf(value.title, value.subtitle).filter { adds(it, to = told) }).joinToString(". ")
        )
        val isWithin = words(value.lead).let { lead -> lead.isNotEmpty() && lead.all { it.isIn(told) } } &&
            unit.all { short -> told.any { short.isShortFor(it) || short.isPartOf(it) } }
        return Drawn(
            sentence = true, lead = !isWithin, title = adds(value.title, to = told + asked), subtitle = adds(value.subtitle, to = told + asked),
            within = if (isWithin) place(value, sentence) else null
        )
    }

    /**
     * Whether [sentence] says what the line [label]: [value] of a summary does.
     *
     * A number alone may stand there for something else - "Du hast jetzt 3 Notizen" is not "Personen: 3" - so its name
     * has to be there as well.
     */
    fun says(sentence: String, value: String, label: String = ""): Boolean {
        val said = words(sentence)
        val what = words(value)
        if (what.isEmpty()) return value.isBlank()
        return what.all { it.isIn(said) } && (what.singleOrNull()?.all(Char::isDigit) != true || words(label).all { it.isIn(said) })
    }

    /** Whether [sentence] only announces what stands under it as [heading]: "Ich lege eine Notiz an" and "Notiz anlegen". */
    fun announces(sentence: String, heading: String): Boolean {
        val named = words(heading)
        return named.isNotEmpty() && words(sentence).all { word -> word.isIn(named) || word.length >= SHORT_VERB && named.any { word in it } }
    }

    /** Where the value stands in the sentence, with the unit behind or before it. */
    private fun place(value: Value, sentence: String): IntRange? {
        val from = sentence.indexOf(value.lead)
        if (from < 0) return null
        val all = WORD.findAll(sentence).toList()
        val own = all.filter { it.range.first < from + value.lead.length && it.range.last >= from }
        // "3" is not in "30", nor in "3,5".
        if (own.isEmpty() || own.first().range.first < from || own.last().range.last >= from + value.lead.length) return null
        val unit = words(value.caption)
        fun isUnit(match: MatchResult?) = match != null && unit.any { it.isShortFor(match.value.lowercase()) }
        val before = all.getOrNull(all.indexOf(own.first()) - 1).takeIf(::isUnit)
        val behind = all.getOrNull(all.indexOf(own.last()) + 1).takeIf(::isUnit)
        return (before?.range?.first ?: from)..(behind?.range?.last ?: (from + value.lead.length - 1))
    }

    private fun everyWord(text: String): List<String> = WORD.findAll(text.lowercase()).map { it.value }.toList()

    /** The words of [text] that say something. */
    private fun words(text: String): List<String> = everyWord(text).filterNot { it in SAYING_NOTHING }

    /**
     * Whether [others] say this word, whole or in its parts: "Restguthaben" says "Guthaben", and "Ferien" beside the unit
     * "TAGE" says "Ferientage". The other way round something would be lost: "Guthaben" says half of "Restguthaben".
     */
    private fun String.isIn(others: List<String>, units: List<String> = emptyList()): Boolean {
        if (others.any { isLike(it) || isPartOf(it) } || units.any { it.isShortFor(this) }) return true
        return others.any { first ->
            first.length >= SHORT_VERB && startsWith(first) && JOINTS.any { joint ->
                val rest = removePrefix(first)
                rest.startsWith(joint) && rest.removePrefix(joint).let { last ->
                    last.length >= SHORT_VERB && (others.any { last.isLike(it) } || units.any { it.isShortFor(last) })
                }
            }
        }
    }

    /** The same word, with whatever ending. A number is only itself. */
    private fun String.isLike(other: String): Boolean {
        if (this == other) return true
        if (this[0].isDigit() || other[0].isDigit()) return false
        val same = commonPrefixWith(other).length
        return same >= STEM && length - same <= ENDING && other.length - same <= ENDING
    }

    /** "Guthaben" is part of "Restguthaben" - and "bezahlt" none of "unbezahlt", which says the opposite. */
    private fun String.isPartOf(other: String) = length in PART..<other.length && this in other && other.substringBefore(this) !in DENYING

    /** "Okt" for "Oktober", and for "Kalenderwoche" or "června" the consonants of "KW" and "čvn", in their order. */
    private fun String.isShortFor(word: String): Boolean {
        if (isLike(word)) return true
        if (length !in 2..LONGEST_SHORT || word.length <= length) return false
        if (any { it in VOWELS }) return word.startsWith(this)
        var at = 0
        for (letter in word) if (at < length && letter == this[at]) at++ else if (at == 0) return false
        return at == length
    }

    /** A number with its points, commas and colons is one word: "26.12.2026", "09:00". */
    private val WORD = Regex("""\d+(?:[.,:]\d+)*|\p{L}+""")

    /** From here on two words with the same beginning are one word. */
    private const val STEM = 5
    private const val ENDING = 3
    private const val PART = 6
    private const val LONGEST_SHORT = 4
    private const val SHORT_VERB = 4

    private val DENYING = setOf("un", "in", "im", "ir", "dis", "non", "nie", "ne")

    /** What German puts between two words it makes one of. */
    private val JOINTS = listOf("", "s", "es", "n", "en")
    private const val VOWELS = "aeiouyäöüáéěíóúůýąęó"

    /** What asks for something the answer then brings, in the languages of the assistant. */
    private val ASKING = (
        "wann wie wo was wer welche welcher welches welchen wem wen wieviel wieviele zeig zeige " +
            "when how where what who which whose show list " +
            "kiedy jak ile gdzie co kto jaki jaka jakie który która które pokaż " +
            "kdy jak kolik kde co kdo jaký jaká jaké který která které ukaž"
        ).split(' ').toSet()

    /** Small words that hold a sentence together and tell nothing. No denial is among them, no "nur" and no "bis". */
    private val SAYING_NOTHING = (
        "der die das den dem des ein eine einen einem einer eines ist sind war waren bin bist wird werden hat habe hast haben " +
            "du ich er sie es wir ihr dir dich mir mich dein deine deinen deinem deiner deines mein meine meinen meinem meiner " +
            "sich uns euch in im an am auf aus bei beim mit von vom zu zum zur für um und noch etwa ungefähr rund jetzt gerade " +
            "hier da dann also gern gerne klar okay ok uhr so macht " +
            "the a an is are was were am be been has have had you i he she it we they your my his her its our their this that " +
            "these those there here of in on at to for with and about approximately around roughly now still so then sure alright will makes s ve re ll d m " +
            "to jest są był była było były masz mam ma mamy twój twoja twoje twoich twojego twojej mój moja moje ten ta te ci cię mi " +
            "mnie się w we na z ze dla o i a u około jeszcze teraz tu tutaj oto więc dobrze jasne chętnie razem " +
            "je jsou byl byla bylo byly máš mám má máme tvůj tvoje tvá tvé tvých můj moje ti tě mě se si v ve pro při asi ještě teď " +
            "tady zde tak dobře jasně rád ráda"
        ).split(' ').toSet()
}
