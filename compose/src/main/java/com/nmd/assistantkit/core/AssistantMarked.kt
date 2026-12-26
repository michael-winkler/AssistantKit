package com.nmd.assistantkit.core

/**
 * What a sentence wants written down, told by what each of its words is ([AssistantKnowledge.marksOf]).
 *
 * [AssistantContents] takes away the words that only ask, and what is left is the content. That is exact as long as
 * a sentence is put together the way such sentences mostly are. People also say what they want in the middle of a
 * story - "ich komm Freitag nicht dazu, also das Paket, das muss dann Samstag zur Post" - and there is no list of
 * everything that may stand beside the thing itself. The network has seen how people talk, and says of every word what
 * it is there for.
 */
internal object AssistantMarked {

    /**
     * @property text the words, as they were said.
     * @property sure how sure it is where they begin and end: the share of the word that is least so.
     * @property before the word in front of the first of them, the way words are compared - "dass" opens a clause.
     */
    class Content(val text: String, val sure: Float, val before: String?)

    /** The thing itself, without the days and the times that stand between its words; `null` where nothing is one. */
    fun of(sentence: String): Content? {
        val words = AssistantKnowledge.marksOf(sentence).filter { mark -> mark.place.any { sentence[it].isLetterOrDigit() } }
        val isThing = words.map { it.kind == AssistantMark.Kind.THING }
        if (isThing.none { it }) return null

        val text = StringBuilder()
        var last = -1
        for (at in words.indices.filter(isThing::get)) {
            if (last < 0) text.append(sentence, words[at].place.first, words[at].place.last + 1)
            else if (at == last + 1) text.append(sentence, words[last].place.last + 1, words[at].place.last + 1)
            else text.append(link(words.subList(last + 1, at), sentence)).append(sentence, words[at].place.first, words[at].place.last + 1)
            last = at
        }
        val sure = words.indices.minOf { at -> words[at].share(AssistantMark.Kind.THING).let { if (isThing[at]) it else 1f - it } }
        val first = isThing.indexOf(true)
        return Content(text.toString(), sure, words.getOrNull(first - 1)?.let { AssistantEngine.normalize(sentence.substring(it.place)) })
    }

    /**
     * What to put between two parts of a content that [between] stands between: nothing where that is only a day -
     * "Essen am Samstag mit Lisa" - and else what makes one more thing of it: "Butter ... und dann noch Mehl".
     */
    private fun link(between: List<AssistantMark>, sentence: String): String {
        val said = between.filter { it.kind == AssistantMark.Kind.ASKING }.map { AssistantEngine.normalize(sentence.substring(it.place)) }
        return if (said.isEmpty()) " " else said.firstOrNull { it in AND }?.let { " $it " } ?: ", "
    }

    private val AND = setOf("und", "and", "i", "oraz", "a")
}
